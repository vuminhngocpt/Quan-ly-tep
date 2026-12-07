package com.vuminhngoc.quanlytep.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Html
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.webkit.MimeTypeMap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.vuminhngoc.quanlytep.data.FtpRemoteSession
import com.vuminhngoc.quanlytep.data.SeedDataRepository
import com.vuminhngoc.quanlytep.data.SmbRemoteSession
import com.vuminhngoc.quanlytep.j2me.J2meEmulatorDialog
import com.vuminhngoc.quanlytep.j2me.J2meEmulatorStorage
import com.vuminhngoc.quanlytep.model.*
import com.vuminhngoc.quanlytep.ui.theme.LocalExtendedColors
import com.vuminhngoc.quanlytep.viewmodel.ArchiveTaskKind
import com.vuminhngoc.quanlytep.viewmodel.FileManagerUiState
import com.vuminhngoc.quanlytep.viewmodel.FileManagerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

private enum class PdfReadingTheme(val label: String) {
    DARK("Tối"),
    WARM("Ấm"),
    LIGHT("Sáng")
}

private data class PdfPageRenderOutput(
    val pageCount: Int,
    val bitmap: Bitmap?,
    val error: String?
)

private data class EpubExtractOutput(
    val text: String,
    val chapterCount: Int,
    val error: String?
)

private data class ApkEntriesLoadOutput(
    val entries: List<ArchiveEntryItem>,
    val error: String?
)

private data class LongPressActionSpec(
    val label: String,
    val enabled: Boolean,
    val isDanger: Boolean = false,
    val onClick: () -> Unit
)

private fun isJarFileNode(node: FileNode): Boolean =
    !node.isFolder && node.name.endsWith(".jar", ignoreCase = true)

private fun resolveJarFileForEmulator(node: FileNode, currentPath: String): File {
    findLocalFile(node, currentPath)?.let { return it }
    val raw = node.realFilePath?.trim().orEmpty()
    if (raw.isNotEmpty() && !raw.startsWith("content://")) {
        return File(raw)
    }
    return File(currentPath.ifBlank { "/storage/emulated/0/Download" }, node.name)
}

@Composable
fun FileManagerDialogsHost(
    state: FileManagerUiState,
    viewModel: FileManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentPath = state.currentPath()
    var j2meEmulatorTarget by remember { mutableStateOf<FileNode?>(null) }

    state.longPressTarget?.let { target ->
        val isApkFile = !target.isFolder && getExtension(target.name).equals("apk", ignoreCase = true)
        val isJar = isJarFileNode(target)
        LongPressQuickDialog(
            item = target,
            source = state.source,
            currentPath = currentPath,
            selectedCount = state.selectedIds.size,
            hasClipboard = state.clipboard != null,
            onDismiss = { viewModel.dismissLongPressSheet() },
            onSendFile = {
                viewModel.dismissLongPressSheet()
                viewModel.sendSelectedFiles(context, target)
            },
            onCopy = { viewModel.stageClipboard(ClipboardMode.COPY) },
            onMove = { viewModel.stageClipboard(ClipboardMode.MOVE) },
            onPaste = { viewModel.pasteClipboard() },
            onCompress = { viewModel.openCompressModal() },
            onRunJava = if (isJar) {
                {
                    viewModel.dismissLongPressSheet()
                    j2meEmulatorTarget = target
                }
            } else {
                null
            },
            onOpenExternalOverride = if (isJar) {
                {
                    viewModel.dismissLongPressSheet()
                    j2meEmulatorTarget = target
                }
            } else {
                null
            },
            onExtractApk = if (isApkFile) {
                {
                    viewModel.dismissLongPressSheet()
                    scope.launch {
                        runApkExtractionWithProgress(
                            context = context,
                            archive = target,
                            currentPath = currentPath,
                            intoSubfolder = true,
                            selectedNames = null,
                            isCancelled = { viewModel.isArchiveTaskCancelled() },
                            onStart = {
                                viewModel.beginArchiveTask(
                                    kind = ArchiveTaskKind.EXTRACT,
                                    displayName = target.name
                                )
                            },
                            onProgress = { ratio, label ->
                                viewModel.updateOperationProgress(ratio, label)
                            },
                            onEndTask = {
                                viewModel.endArchiveTask()
                            },
                            onFinish = { message, refresh ->
                                viewModel.endArchiveTask()
                                if (refresh) {
                                    viewModel.refreshRealStorageMetadata(state.source)
                                }
                                viewModel.showToast(message)
                            }
                        )
                    }
                }
            } else {
                null
            },
            onRename = { viewModel.openInfoModal(target) },
            onDetail = { viewModel.openInfoModal(target) },
            onDeselect = {
                viewModel.dismissLongPressSheet()
                viewModel.deselectAll()
                viewModel.showToast("Đã bỏ chọn tất cả mục.")
            },
            onDelete = { viewModel.requestDeleteSelected() },
            onToast = { viewModel.showToast(it) }
        )
    }

    j2meEmulatorTarget?.let { jarNode ->
        val jarFile = remember(jarNode.id, jarNode.realFilePath, jarNode.name, currentPath) {
            resolveJarFileForEmulator(jarNode, currentPath)
        }
        val j2meStorage = remember(context.applicationContext) {
            J2meEmulatorStorage(context.applicationContext)
        }
        J2meEmulatorDialog(
            jarFile = jarFile,
            storage = j2meStorage,
            onDismiss = { j2meEmulatorTarget = null }
        )
    }

    if (state.showAllSourcesModal) {
        AllSourcesDialog(
            state = state,
            onSelectSource = {
                viewModel.setShowAllSources(false)
                viewModel.setSource(it)
            },
            onDismiss = { viewModel.setShowAllSources(false) }
        )
    }

    state.createModalKind?.let { kind ->
        CreateItemDialog(
            kind = kind,
            onDismiss = { viewModel.closeCreateModal() },
            onConfirm = { name, body -> viewModel.confirmCreate(name, body) }
        )
    }

    state.infoModalTarget?.let { target ->
        ItemInfoDialog(
            item = target,
            detail = state.infoModalDetail,
            onDismiss = { viewModel.closeInfoModal() },
            onOpenDoc = { viewModel.openDocModal(target) },
            onSave = { name, notes -> viewModel.saveItemInfo(target.id, name, notes) }
        )
    }

    state.mediaModalTarget?.let { target ->
        MediaViewerDialog(
            item = target,
            isPlaying = state.isAudioPlaying,
            positionMs = state.mediaPositionMs,
            durationMs = state.mediaDurationMs,
            formatTime = { ms -> viewModel.formatMediaTime(ms) },
            onAttachSurface = { holder -> viewModel.attachMediaSurface(holder) },
            onBindVideoSizeListener = { listener -> viewModel.setVideoSizeListener(listener) },
            onTogglePlay = { viewModel.toggleAudioPlayback() },
            onSeekTo = { pos -> viewModel.seekAudioTo(pos) },
            onPrev = { viewModel.navigateMedia(-1) },
            onNext = { viewModel.navigateMedia(1) },
            onDismiss = { viewModel.closeMediaModal() }
        )
    }

    state.docModalTarget?.let { target ->
        val ext = getExtension(target.name).ifBlank { "txt" }.lowercase()
        if (ext in PDF_EXTS) {
            val resolvedFile = remember(target.id, target.realFilePath, target.name, currentPath) {
                findLocalFile(target, currentPath)
            }
            val hintPages = remember(target.notes, target.textContent) {
                parsePdfPageHint(target.notes) ?: parsePdfPageHint(target.textContent) ?: 1
            }
            PdfViewerDialog(
                fileName = target.name,
                fileSize = target.size,
                pdfFile = resolvedFile,
                fallbackPages = hintPages,
                onDismiss = { viewModel.closeDocModal() }
            )
        } else if (ext == "epub") {
            val resolvedFile = remember(target.id, target.realFilePath, target.name, currentPath) {
                findLocalFile(target, currentPath)
            }
            EpubViewerDialog(
                item = target,
                epubFile = resolvedFile,
                onToast = { viewModel.showToast(it) },
                onDismiss = { viewModel.closeDocModal() }
            )
        } else {
            DocumentViewerDialog(
                item = target,
                onSaveText = { newText -> viewModel.saveDocText(target.id, newText) },
                onToast = { viewModel.showToast(it) },
                onDismiss = { viewModel.closeDocModal() }
            )
        }
    }

    state.archiveModalTarget?.let { target ->
        ArchiveViewerDialog(
            archive = target,
            currentPath = currentPath,
            requiresPassword = state.archiveRequiresPassword,
            password = state.archivePassword,
            errorMessage = state.archiveErrorMessage,
            isCancelled = { viewModel.isArchiveTaskCancelled() },
            onPasswordChange = { viewModel.updateArchivePassword(it) },
            onExtract = { entries, intoSub, extractAll, pwd ->
                viewModel.extractArchive(
                    archive = target,
                    entries = entries,
                    intoSubfolder = intoSub,
                    extractAll = extractAll,
                    passwordInput = pwd
                )
            },
            onBeginTask = { kind, labelName ->
                viewModel.beginArchiveTask(kind = kind, displayName = labelName)
            },
            onOperationProgress = { ratio, label ->
                viewModel.updateOperationProgress(ratio, label)
            },
            onEndTask = {
                viewModel.endArchiveTask()
            },
            onRefreshStorage = {
                viewModel.refreshRealStorageMetadata(state.source)
            },
            onToast = { viewModel.showToast(it) },
            onDismiss = { viewModel.closeArchiveModal() }
        )
    }

    if (state.showCompressModal) {
        CompressDialog(
            sourceId = state.source.id,
            targets = if (state.selectedIds.isNotEmpty()) {
                state.visibleSortedItems().filter { it.id in state.selectedIds }
            } else {
                state.visibleSortedItems().take(2)
            },
            onConfirm = { baseName, ext, password ->
                viewModel.confirmCompress(baseName, ext, password)
            },
            onDismiss = { viewModel.closeCompressModal() }
        )
    }

    if (state.showStorageManagerModal) {
        StorageManagerDialog(
            state = state,
            onOpenSource = {
                viewModel.setShowStorageManager(false)
                viewModel.setSource(it)
            },
            onConfigureNetwork = { viewModel.openNetworkModal(it) },
            onDismiss = { viewModel.setShowStorageManager(false) }
        )
    }

    state.networkModalSource?.let { netSource ->
        NetworkConfigDialog(
            source = netSource,
            meta = state.storageMeta[netSource] ?: SeedDataRepository.defaultMetadataMap().getValue(netSource),
            profiles = state.profiles[netSource].orEmpty(),
            initialPassword = state.networkPasswords[netSource].orEmpty(),
            onSave = { host, path, port, mode, user, enc, password ->
                viewModel.saveNetworkConfig(
                    source = netSource,
                    host = host,
                    path = path,
                    port = port,
                    mode = mode,
                    user = user,
                    encoding = enc,
                    password = password
                )
            },
            onDismiss = { viewModel.closeNetworkModal() }
        )
    }

    if (state.pendingDeleteIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelDelete() },
            title = { Text("Xác nhận xóa", fontWeight = FontWeight.Bold) },
            text = { Text("Xác nhận xóa ${state.pendingDeleteIds.size} mục đã chọn?") },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDelete() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Xóa ngay", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.cancelDelete() }) {
                    Text("Hủy")
                }
            }
        )
    }

    if (state.showSettingsModal) {
        SettingsDialog(
            settings = state.settings,
            onUpdateSettings = { viewModel.updateSettings(it) },
            onClearCache = { viewModel.showToast("Đã xóa bộ nhớ đệm tìm kiếm.") },
            onRestoreDemoData = { viewModel.restoreDemoData() },
            onDismiss = { viewModel.setShowSettings(false) }
        )
    }
}

@Composable
private fun LongPressQuickDialog(
    item: FileNode,
    source: StorageSource,
    currentPath: String,
    selectedCount: Int,
    hasClipboard: Boolean,
    onDismiss: () -> Unit,
    onSendFile: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onPaste: () -> Unit,
    onCompress: () -> Unit,
    onRunJava: (() -> Unit)? = null,
    onOpenExternalOverride: (() -> Unit)? = null,
    onExtractApk: (() -> Unit)? = null,
    onRename: () -> Unit,
    onDetail: () -> Unit,
    onDeselect: () -> Unit,
    onDelete: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current
    val sub = "${source.label} • ${item.detectKind().name}${if (item.size.isNotBlank()) " • ${item.size}" else ""} • Đã chọn $selectedCount mục"

    BaseModalCard(
        title = item.name,
        subtitle = sub,
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (onOpenExternalOverride != null) {
                            onOpenExternalOverride()
                        } else {
                            openItemWithExternalApp(
                                context = context,
                                item = item,
                                currentPath = currentPath,
                                onToast = onToast
                            )
                        }
                    },
                    enabled = !item.isFolder
                ) {
                    Text("Mở bằng")
                }
                OutlinedButton(onClick = onDismiss) {
                    Text("Đóng")
                }
            }
        }
    ) {
        Button(
            onClick = onSendFile,
            enabled = !item.isFolder,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Send,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("Gửi tệp tin", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        if (onRunJava != null) {
            FilledTonalButton(
                onClick = onRunJava,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Chạy Java (J2ME)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (onExtractApk != null) {
            FilledTonalButton(
                onClick = onExtractApk,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderZip,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Giải nén APK", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        val actions = listOf(
            LongPressActionSpec("Sao chép", true, onClick = onCopy),
            LongPressActionSpec("Di chuyển", true, onClick = onMove),
            LongPressActionSpec("Dán vào đây", hasClipboard, onClick = onPaste),
            LongPressActionSpec("Nén", true, onClick = onCompress),
            LongPressActionSpec("Đổi tên", selectedCount <= 1, onClick = onRename),
            LongPressActionSpec("Chi tiết", true, onClick = onDetail),
            LongPressActionSpec("Bỏ chọn", true, onClick = onDeselect),
            LongPressActionSpec("Xóa", true, isDanger = true, onClick = onDelete)
        )
        actions.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { spec ->
                    OutlinedButton(
                        onClick = spec.onClick,
                        enabled = spec.enabled,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (spec.isDanger) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else colors.border
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (spec.isDanger) MaterialTheme.colorScheme.error else colors.text
                        )
                    ) {
                        Text(spec.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
