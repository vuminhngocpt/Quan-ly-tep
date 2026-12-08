package com.vuminhngoc.quanlytep.j2me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun J2meEmulatorDialog(
    jarFile: File,
    storage: J2meEmulatorStorage,
    onDismiss: () -> Unit
) {
    val safeJarPath = jarFile.absolutePath
    val safeJarName = jarFile.name.ifBlank { "midlet.jar" }
    val stableJarId = remember(safeJarPath, safeJarName) {
        runCatching { storage.buildJarId(safeJarName, safeJarPath) }
            .getOrElse { safeJarName }
    }

    val scope = rememberCoroutineScope()
    val isClosing = remember(safeJarPath, stableJarId) { AtomicBoolean(false) }

    var initError by remember(safeJarPath, stableJarId) { mutableStateOf<String?>(null) }
    var sessionLoaded by remember(safeJarPath, stableJarId) { mutableStateOf(false) }
    var session by remember(safeJarPath, stableJarId) {
        mutableStateOf(
            J2meSavedSession(
                jarId = stableJarId,
                jarName = safeJarName,
                jarPath = safeJarPath,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = 1,
                e72KeypadEnabled = true,
                appStateNotes = "",
                rmsStores = emptyMap()
            )
        )
    }
    var noteDraft by remember(safeJarPath, stableJarId) { mutableStateOf("") }
    var showDataPanel by remember(safeJarPath, stableJarId) { mutableStateOf(false) }
    var lastKeyLog by remember(safeJarPath, stableJarId) {
        mutableStateOf("Sẵn sàng nhận phím Nokia E72")
    }

    LaunchedEffect(safeJarPath, stableJarId) {
        isClosing.set(false)
        sessionLoaded = false
        initError = null

        val loadOutcome = withContext(Dispatchers.IO) {
            runCatching {
                val loaded = storage.loadOrCreateSession(safeJarName, safeJarPath)
                storage.saveSession(loaded, incrementLaunch = true)
            }
        }

        loadOutcome.onSuccess { saved ->
            session = saved
            noteDraft = saved.appStateNotes
            initError = null
            sessionLoaded = true
        }.onFailure { err ->
            val msg = err.localizedMessage ?: err.javaClass.simpleName
            initError = "Không thể khởi tạo phiên J2ME: $msg"
            lastKeyLog = initError.orEmpty()
            sessionLoaded = true
        }
    }

    val engine: J2meRuntimeEngine? = remember(safeJarPath, stableJarId, sessionLoaded) {
        if (!sessionLoaded) {
            null
        } else {
            runCatching {
                J2meRuntimeEngine(
                    jarFile = jarFile,
                    session = session,
                    storage = storage
                )
            }.getOrNull()
        }
    }

    LaunchedEffect(engine, sessionLoaded) {
        if (sessionLoaded && engine == null && initError == null) {
            initError = "Không thể khởi tạo J2ME Runtime Engine"
            lastKeyLog = initError.orEmpty()
        }
    }

    val latestSession by rememberUpdatedState(session)
    val latestNoteDraft by rememberUpdatedState(noteDraft)
    val latestEngine by rememberUpdatedState(engine)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    val formattedTime = remember(session.lastLaunchedEpochMs) {
        if (session.lastLaunchedEpochMs <= 0L) {
            "—"
        } else {
            runCatching {
                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
                    .format(Date(session.lastLaunchedEpochMs))
            }.getOrDefault("—")
        }
    }

    fun closeDialogSafely() {
        if (!isClosing.compareAndSet(false, true)) return
        val activeEngine = latestEngine
        val snapshotSession = latestSession.copy(appStateNotes = latestNoteDraft)
        latestOnDismiss()
        scope.launch(Dispatchers.IO + NonCancellable) {
            runCatching { activeEngine?.stopAndPersist() }
            runCatching { storage.saveSession(snapshotSession) }
        }
    }

    DisposableEffect(engine) {
        if (engine != null && !isClosing.get()) {
            runCatching { engine.start() }.onFailure { err ->
                val msg = err.localizedMessage ?: err.javaClass.simpleName
                initError = "Lỗi khởi động MIDlet: $msg"
                lastKeyLog = initError.orEmpty()
            }
        }
        onDispose {
            val snapshotSession = latestSession.copy(appStateNotes = latestNoteDraft)
            scope.launch(Dispatchers.IO + NonCancellable) {
                runCatching { engine?.stopAndPersist() }
                runCatching { storage.saveSession(snapshotSession) }
            }
        }
    }

    Dialog(
        onDismissRequest = { closeDialogSafely() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0E14))
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.jarName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                    Text(
                        text = "Lần mở #${session.launchCount} • Lưu: $formattedTime",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = session.e72KeypadEnabled,
                        onClick = {
                            val next = session.copy(e72KeypadEnabled = !session.e72KeypadEnabled)
                            session = next
                            scope.launch(Dispatchers.IO) {
                                val saved = runCatching { storage.saveSession(next) }.getOrNull()
                                if (saved != null) {
                                    withContext(Dispatchers.Main) {
                                        session = saved
                                    }
                                }
                            }
                        },
                        label = { Text("E72 Pad", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = showDataPanel,
                        onClick = { showDataPanel = !showDataPanel },
                        label = { Text("Dữ liệu", fontSize = 11.sp) }
                    )
                    TextButton(onClick = { closeDialogSafely() }) {
                        Text("Lưu & Đóng", color = Color(0xFF60A5FA), fontSize = 12.sp)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 6.dp)
                    .background(Color(0xFF111827), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                if (!showDataPanel) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        val statusText = initError
                            ?: engine?.runtimeStatus
                            ?: "Đang khởi tạo máy ảo J2ME..."
                        Text(
                            text = statusText,
                            color = if (initError != null) Color(0xFFF87171) else Color(0xFF34D399),
                            fontSize = 11.sp,
                            maxLines = 2
                        )

                        val activeBitmap = runCatching { engine?.screenBitmap }.getOrNull()
                        val frameData: Pair<ImageBitmap, Float>? = remember(activeBitmap) {
                            if (
                                activeBitmap != null &&
                                !activeBitmap.isRecycled &&
                                activeBitmap.width > 0 &&
                                activeBitmap.height > 0
                            ) {
                                runCatching {
                                    activeBitmap.asImageBitmap() to
                                        (activeBitmap.width.toFloat() / activeBitmap.height.toFloat())
                                            .coerceIn(0.25f, 4f)
                                }.getOrNull()
                            } else {
                                null
                            }
                        }

                        if (frameData != null) {
                            Image(
                                bitmap = frameData.first,
                                contentDescription = "Màn hình giả lập Java ME",
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(frameData.second)
                                    .padding(vertical = 4.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = statusText.ifBlank { "Đang chuẩn bị khung hình MIDP..." },
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Text(
                            text = lastKeyLog,
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0B1220), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    val totalRmsRecords = remember(session.rmsStores) {
                        session.rmsStores.values.sumOf { records -> records.size }
                    }
                    val rmsPathText = remember(session.jarId) {
                        runCatching { storage.rmsDir(session.jarId).absolutePath }
                            .getOrDefault("Không xác định")
                    }
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Dữ liệu lưu trữ bền vững (${session.jarName})",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "Thư mục RMS: $rmsPathText",
                            color = Color(0xFF9CA3AF),
                            fontSize = 11.sp
                        )
                        Text(
                            text = "Bản ghi RMS đã lưu: $totalRmsRecords mục",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = noteDraft,
                            onValueChange = { updatedText: String -> noteDraft = updatedText },
                            label = { Text(text = "Ghi chú / Trạng thái lưu phiên") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val currentSession = session.copy(appStateNotes = noteDraft)
                                    val currentNote = noteDraft
                                    scope.launch(Dispatchers.IO) {
                                        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                                        val cleanNote = currentNote.trim().take(30)
                                        val updated = runCatching {
                                            storage.upsertRmsRecord(
                                                session = currentSession,
                                                storeName = "default_rms",
                                                recordValue = "save@$stamp:$cleanNote"
                                            )
                                        }.getOrNull()
                                        withContext(Dispatchers.Main) {
                                            if (updated != null) {
                                                session = updated
                                                lastKeyLog = "Đã lưu snapshot dữ liệu lúc $stamp"
                                            } else {
                                                lastKeyLog = "Không thể lưu dữ liệu RMS."
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text("Lưu dữ liệu ngay")
                            }
                            OutlinedButton(
                                onClick = {
                                    val targetJarId = session.jarId
                                    scope.launch(Dispatchers.IO) {
                                        val cleared = runCatching {
                                            storage.clearSavedData(
                                                jarId = targetJarId,
                                                jarName = safeJarName,
                                                jarPath = safeJarPath
                                            )
                                        }.getOrNull()
                                        withContext(Dispatchers.Main) {
                                            if (cleared != null) {
                                                session = cleared
                                                noteDraft = ""
                                                lastKeyLog = "Đã xóa dữ liệu lưu của $safeJarName"
                                            } else {
                                                lastKeyLog = "Không thể xóa dữ liệu lưu."
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text("Xóa dữ liệu lưu", color = Color(0xFFF87171))
                            }
                        }
                    }
                }
            }

            if (session.e72KeypadEnabled) {
                NokiaE72KeypadOverlay(
                    onKeyPress = { key, secondary ->
                        runCatching { engine?.dispatchKeyDown(key, secondary) }
                        val label = if (secondary && key.secondaryLabel != null) {
                            key.secondaryLabel
                        } else {
                            key.primaryLabel
                        }
                        lastKeyLog = "KEY_DOWN: $label (code=${key.keyCode})"
                    },
                    onKeyRelease = { key, secondary ->
                        runCatching { engine?.dispatchKeyUp(key, secondary) }
                        lastKeyLog = "KEY_UP: ${key.primaryLabel} (code=${key.keyCode})"
                    }
                )
            }
        }
    }
}
