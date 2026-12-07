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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun J2meEmulatorDialog(
    jarFile: File,
    storage: J2meEmulatorStorage,
    onDismiss: () -> Unit
) {
    var session by remember(jarFile.absolutePath) {
        val loaded = storage.loadOrCreateSession(jarFile.name, jarFile.absolutePath)
        mutableStateOf(storage.saveSession(loaded, incrementLaunch = true))
    }

    val engine = remember(jarFile.absolutePath, session.jarId) {
        J2meRuntimeEngine(
            jarFile = jarFile,
            session = session,
            storage = storage
        )
    }

    var lastKeyLog by remember(session.jarId) {
        mutableStateOf("Sẵn sàng nhận phím Nokia E72")
    }
    var noteDraft by remember(session.jarId) {
        mutableStateOf(session.appStateNotes)
    }
    var showDataPanel by remember(session.jarId) {
        mutableStateOf(false)
    }

    val latestSession by rememberUpdatedState(session)
    val latestNoteDraft by rememberUpdatedState(noteDraft)

    val formattedTime = remember(session.lastLaunchedEpochMs) {
        if (session.lastLaunchedEpochMs <= 0L) {
            "—"
        } else {
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                .format(Date(session.lastLaunchedEpochMs))
        }
    }

    fun persistCurrentState() {
        engine.stopAndPersist()
        val updated = storage.saveSession(
            latestSession.copy(appStateNotes = latestNoteDraft)
        )
        session = updated
    }

    DisposableEffect(engine) {
        engine.start()
        onDispose {
            engine.stopAndPersist()
            storage.saveSession(
                latestSession.copy(appStateNotes = latestNoteDraft)
            )
        }
    }

    Dialog(
        onDismissRequest = {
            persistCurrentState()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0E14))
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Thanh điều khiển trên cùng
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
                            session = storage.saveSession(
                                session.copy(e72KeypadEnabled = !session.e72KeypadEnabled)
                            )
                        },
                        label = { Text("E72 Pad", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = showDataPanel,
                        onClick = { showDataPanel = !showDataPanel },
                        label = { Text("Dữ liệu", fontSize = 11.sp) }
                    )
                    TextButton(
                        onClick = {
                            persistCurrentState()
                            onDismiss()
                        }
                    ) {
                        Text("Lưu & Đóng", color = Color(0xFF60A5FA), fontSize = 12.sp)
                    }
                }
            }

            // Vùng màn hình MIDP hoặc tab quản lý dữ liệu lưu trữ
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
                        Text(
                            text = engine.runtimeStatus,
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            maxLines = 1
                        )

                        val bmp = engine.screenBitmap
                        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Màn hình giả lập Java ME",
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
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
                                    text = engine.runtimeStatus.ifBlank { "Đang chuẩn bị khung hình MIDP..." },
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
                        session.rmsStores.values.sumOf { it.size }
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
                            text = "Thư mục RMS: ${storage.rmsDir(session.jarId).absolutePath}",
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
                            onValueChange = { noteDraft = it },
                            label = { Text("Ghi chú / Trạng thái lưu phiên") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                                    val cleanNote = noteDraft.trim().take(30)
                                    session = storage.upsertRmsRecord(
                                        session = session.copy(appStateNotes = noteDraft),
                                        storeName = "default_rms",
                                        recordValue = "save@$stamp:$cleanNote"
                                    )
                                    lastKeyLog = "Đã lưu snapshot dữ liệu lúc $stamp"
                                }
                            ) {
                                Text("Lưu dữ liệu ngay")
                            }
                            OutlinedButton(
                                onClick = {
                                    session = storage.clearSavedData(
                                        jarId = session.jarId,
                                        jarName = jarFile.name,
                                        jarPath = jarFile.absolutePath
                                    )
                                    noteDraft = ""
                                    lastKeyLog = "Đã xóa dữ liệu lưu của ${jarFile.name}"
                                }
                            ) {
                                Text("Xóa dữ liệu lưu", color = Color(0xFFF87171))
                            }
                        }
                    }
                }
            }

            // Bàn phím ảo Nokia E72
            if (session.e72KeypadEnabled) {
                NokiaE72KeypadOverlay(
                    onKeyPress = { key, secondary ->
                        engine.dispatchKeyDown(key, secondary)
                        val label = if (secondary && key.secondaryLabel != null) {
                            key.secondaryLabel
                        } else {
                            key.primaryLabel
                        }
                        lastKeyLog = "KEY_DOWN: $label (code=${key.keyCode})"
                    },
                    onKeyRelease = { key, secondary ->
                        engine.dispatchKeyUp(key, secondary)
                        lastKeyLog = "KEY_UP: ${key.primaryLabel} (code=${key.keyCode})"
                    }
                )
            }
        }
    }
}