package com.vuminhngoc.quanlytep.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import com.vuminhngoc.quanlytep.data.FtpRemoteSession
import com.vuminhngoc.quanlytep.data.SeedDataRepository
import com.vuminhngoc.quanlytep.data.SmbRemoteSession
import com.vuminhngoc.quanlytep.model.*
import com.vuminhngoc.quanlytep.ui.theme.LocalExtendedColors
import com.vuminhngoc.quanlytep.viewmodel.FileManagerUiState
import com.vuminhngoc.quanlytep.viewmodel.FileManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

@Composable
fun FileManagerDialogsHost(
    state: FileManagerUiState,
    viewModel: FileManagerViewModel
) {
    state.longPressTarget?.let { target ->
        LongPressQuickDialog(
            item = target,
            selectedCount = state.selectedIds.size,
            hasClipboard = state.clipboard != null,
            onDismiss = { viewModel.dismissLongPressSheet() },
            onCopy = { viewModel.stageClipboard(ClipboardMode.COPY) },
            onMove = { viewModel.stageClipboard(ClipboardMode.MOVE) },
            onPaste = { viewModel.pasteClipboard() },
            onCompress = { viewModel.openCompressModal() },
            onRename = { viewModel.openInfoModal(target) },
            onDetail = { viewModel.openInfoModal(target) },
            onDeselect = {
                viewModel.dismissLongPressSheet()
                viewModel.deselectAll()
                viewModel.showToast("Đã bỏ chọn tất cả mục.")
            },
            onDelete = { viewModel.requestDeleteSelected() }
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
        DocumentViewerDialog(
            item = target,
            onSaveText = { newText -> viewModel.saveDocText(target.id, newText) },
            onToast = { viewModel.showToast(it) },
            onDismiss = { viewModel.closeDocModal() }
        )
    }

    state.archiveModalTarget?.let { target ->
        ArchiveViewerDialog(
            archive = target,
            requiresPassword = state.archiveRequiresPassword,
            password = state.archivePassword,
            errorMessage = state.archiveErrorMessage,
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
                    colors = ButtonDefaults.buttonColors(containerColor = LocalExtendedColors.current.danger)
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
            onDismiss = { viewModel.setShowSettings(false) }
        )
    }
}

private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}

private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.preScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.preScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrDefault(bitmap)
}

private fun decodeBitmapFromStream(
    openStream: () -> InputStream?,
    openExifStream: () -> InputStream? = openStream,
    maxDim: Int = 1600
): ImageBitmap? {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = openStream()?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching<Int> {
            openExifStream()?.use { exifStream ->
                ExifInterface(exifStream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        applyExifOrientation(rawBitmap, orientation).asImageBitmap()
    }.getOrNull()
}

private fun resolveLocalFileCandidates(rawPath: String?): List<File> {
    val raw = rawPath?.trim().orEmpty()
    if (raw.isEmpty() || raw.startsWith("content://")) return emptyList()
    return buildList {
        add(File(raw))
        if (raw.startsWith("/sdcard/")) {
            add(File(raw.replaceFirst("/sdcard/", "/storage/emulated/0/")))
        } else if (raw.startsWith("/storage/emulated/0/")) {
            add(File(raw.replaceFirst("/storage/emulated/0/", "/sdcard/")))
        }
    }
}

private fun loadImageBitmap(context: Context, item: FileNode): ImageBitmap? {
    val raw = item.realFilePath?.trim().orEmpty()
    if (raw.startsWith("content://")) {
        val uri = Uri.parse(raw)
        return decodeBitmapFromStream(
            openStream = { context.contentResolver.openInputStream(uri) },
            openExifStream = { context.contentResolver.openInputStream(uri) }
        )
    }

    val file = resolveLocalFileCandidates(raw).firstOrNull { it.exists() && it.isFile } ?: return null

    return decodeBitmapFromStream(
        openStream = { file.inputStream() },
        openExifStream = { file.inputStream() }
    )
}

private data class PdfRenderedPageResult(
    val pageCount: Int,
    val bitmap: ImageBitmap?,
    val errorMessage: String? = null
)

private fun openPdfDescriptor(context: Context, rawPath: String?): Pair<ParcelFileDescriptor?, String?> {
    val trimmed = rawPath?.trim().orEmpty()
    if (trimmed.isEmpty()) {
        return null to "Không có đường dẫn tệp PDF để mở."
    }

    if (trimmed.startsWith("content://")) {
        val uri = Uri.parse(trimmed)
        return try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) pfd to null
            else null to "Không thể mở luồng tệp PDF từ URI."
        } catch (e: Exception) {
            null to "Lỗi mở tệp PDF: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    val candidates = resolveLocalFileCandidates(trimmed)
    val file = candidates.firstOrNull { it.exists() && it.isFile }
        ?: return null to "Không tìm thấy tệp PDF tại: $trimmed"

    if (!file.canRead()) {
        return null to "Không có quyền đọc tệp PDF trên bộ nhớ (${file.absolutePath})."
    }

    return try {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd to null
    } catch (e: Exception) {
        null to "Không thể mở tệp PDF: ${e.message ?: e.javaClass.simpleName}"
    }
}

private fun renderPdfPageBitmap(
    context: Context,
    rawPath: String?,
    pageIndex: Int,
    maxWidthPx: Int = 1440,
    maxHeightPx: Int = 2048
): PdfRenderedPageResult {
    val (pfd, openError) = openPdfDescriptor(context, rawPath)
    if (pfd == null) {
        return PdfRenderedPageResult(
            pageCount = 0,
            bitmap = null,
            errorMessage = openError ?: "Không thể mở tệp PDF."
        )
    }

    return try {
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val totalPages = renderer.pageCount
                if (totalPages <= 0) {
                    return PdfRenderedPageResult(
                        pageCount = 0,
                        bitmap = null,
                        errorMessage = "Tệp PDF không có trang nào."
                    )
                }
                val safeIndex = pageIndex.coerceIn(0, totalPages - 1)
                renderer.openPage(safeIndex).use { page ->
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val scale = minOf(
                        maxWidthPx.toFloat() / pageW.toFloat(),
                        maxHeightPx.toFloat() / pageH.toFloat(),
                        2.0f
                    ).coerceAtLeast(0.25f)

                    val outW = (pageW * scale).toInt().coerceAtLeast(1)
                    val outH = (pageH * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    PdfRenderedPageResult(
                        pageCount = totalPages,
                        bitmap = bitmap.asImageBitmap(),
                        errorMessage = null
                    )
                }
            }
        }
    } catch (e: Exception) {
        PdfRenderedPageResult(
            pageCount = 0,
            bitmap = null,
            errorMessage = "Lỗi kết xuất trang PDF: ${e.message ?: e.javaClass.simpleName}"
        )
    }
}

private suspend fun checkNetworkEndpoint(
    source: StorageSource,
    rawHost: String,
    rawPath: String,
    rawPort: String,
    rawMode: String,
    rawUser: String,
    rawEncoding: String,
    password: String
): Pair<Boolean, String> {
    val host = rawHost.trim()
        .removePrefix("ftp://")
        .removePrefix("ftps://")
        .removePrefix("smb://")
        .removePrefix("//")
        .substringBefore("/")
        .substringBefore(":")
        .trim()

    if (host.isEmpty()) {
        return false to "Vui lòng nhập địa chỉ IP hoặc Hostname hợp lệ."
    }
    val port = rawPort.trim().toIntOrNull()
    if (port == null || port !in 1..65535) {
        return false to "Cổng kết nối không hợp lệ (${rawPort.trim().ifBlank { "trống" }})."
    }
    val user = rawUser.trim()
    if (user.isNotEmpty() && password.isEmpty()) {
        return false to "Vui lòng nhập mật khẩu cho tài khoản \"$user\"."
    }

    return when (source) {
        StorageSource.FTP -> {
            val passive = !rawMode.contains("active", ignoreCase = true)
            val ftp = FtpRemoteSession(
                host = host,
                port = port,
                user = user,
                password = password,
                passiveMode = passive,
                encoding = rawEncoding.trim().ifBlank { "UTF-8" }
            )
            try {
                val (ok, msg) = ftp.connectAndLogin()
                if (!ok) return false to msg
                val targetPath = rawPath.trim().let { p ->
                    if (p.startsWith("ftp://", ignoreCase = true)) "/" else p.ifBlank { "/" }
                }
                val entries = ftp.listDirectory(targetPath, showHidden = false)
                true to "$msg (${entries.size} mục tại $targetPath)"
            } catch (e: Exception) {
                false to "Lỗi kiểm tra FTP: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                runCatching { ftp.close() }
            }
        }
        StorageSource.SMB, StorageSource.NAS -> {
            val sharePath = rawPath.trim().ifBlank { source.defaultPath }
            val smb = SmbRemoteSession(
                host = host,
                port = port,
                rawShareOrPath = sharePath,
                user = user,
                password = password
            )
            try {
                val (ok, msg) = smb.connectAndAuthenticate()
                if (!ok) return false to msg
                val entries = smb.listDirectory(sharePath, showHidden = false)
                true to "$msg (${entries.size} mục)"
            } catch (e: Exception) {
                false to "Lỗi kiểm tra SMB: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                runCatching { smb.close() }
            }
        }
        else -> false to "Nguồn ${source.label} không hỗ trợ kiểm tra kết nối mạng từ xa."
    }
}

@Composable
private fun BaseModalCard(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    wide: Boolean = false,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalExtendedColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(if (wide) 0.95f else 0.92f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderStrong)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Đóng", tint = colors.text)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.border)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
                HorizontalDivider(modifier = Modifier.padding(top = 12.dp, bottom = 10.dp), color = colors.border)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = footer
                )
            }
        }
    }
}

@Composable
private fun LongPressQuickDialog(
    item: FileNode,
    selectedCount: Int,
    hasClipboard: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onPaste: () -> Unit,
    onCompress: () -> Unit,
    onRename: () -> Unit,
    onDetail: () -> Unit,
    onDeselect: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalExtendedColors.current
    val sub = "${item.detectKind().name}${if (item.size.isNotBlank()) " • ${item.size}" else ""} • Đã chọn $selectedCount mục"

    BaseModalCard(
        title = item.name,
        subtitle = sub,
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
        }
    ) {
        val actions = listOf(
            Triple("Sao chép", true, onCopy),
            Triple("Di chuyển", true, onMove),
            Triple("Dán vào đây", hasClipboard, onPaste),
            Triple("Nén", true, onCompress),
            Triple("Đổi tên", selectedCount == 1, onRename),
            Triple("Chi tiết", true, onDetail),
            Triple("Bỏ chọn", true, onDeselect),
            Triple("Xóa", true, onDelete)
        )
        actions.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { (label, enabled, action) ->
                    val isDanger = label == "Xóa"
                    OutlinedButton(
                        onClick = action,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isDanger) colors.danger.copy(alpha = 0.45f) else colors.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isDanger) colors.danger else colors.text
                        )
                    ) {
                        Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AllSourcesDialog(
    state: FileManagerUiState,
    onSelectSource: (StorageSource) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    BaseModalCard(
        title = "Tất cả nguồn lưu trữ (6)",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
        }
    ) {
        StorageSource.entries.forEach { src ->
            val meta = state.storageMeta[src] ?: SeedDataRepository.defaultMetadataMap().getValue(src)
            val count = state.trees[src]?.size ?: 0
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectSource(src) },
                color = colors.surface2,
                border = BorderStroke(1.dp, if (state.source == src) colors.accent else colors.border),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(src.dotColorHex))
                        )
                        Text(meta.label, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.text)
                    }
                    Text(meta.path, fontSize = 11.5.sp, color = colors.textSecondary)
                    Text("${formatSize(meta.usedBytes)} / ${formatSize(meta.totalBytes)} • $count mục", fontSize = 11.5.sp, color = colors.text)
                }
            }
        }
    }
}

@Composable
private fun CreateItemDialog(
    kind: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    val isTxt = kind == "txt"
    var name by remember { mutableStateOf(if (isTxt) "ghi_chu_moi.txt" else "Thu_Muc_Moi") }
    var body by remember { mutableStateOf("") }

    BaseModalCard(
        title = if (isTxt) "Tạo tệp văn bản mới (.txt)" else "Tạo thư mục mới",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onDismiss) { Text("Hủy") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onConfirm(name, body) }) { Text("Tạo mới") }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Tên mục") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (isTxt) {
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Nội dung văn bản") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ItemInfoDialog(
    item: FileNode,
    detail: FileDetailInfo?,
    onDismiss: () -> Unit,
    onOpenDoc: () -> Unit,
    onSave: (String, String) -> Unit
) {
    val colors = LocalExtendedColors.current
    val kind = item.detectKind()
    var name by remember(item.id) { mutableStateOf(item.name) }
    var notes by remember(item.id) { mutableStateOf(item.notes) }

    val displayFormat = detail?.fileFormat?.ifBlank { kind.name } ?: kind.name
    val displaySize = when {
        detail == null -> item.size
        detail.isComputing -> "Đang tính..."
        detail.formattedSize.isNotBlank() -> detail.formattedSize
        else -> item.size
    }
    val displayFileCount = when {
        detail == null -> if (item.isFolder) "—" else "1 file"
        detail.isComputing -> "Đang đếm..."
        item.isFolder -> "${detail.fileCount} file · ${detail.folderCount} thư mục"
        else -> "${detail.fileCount} file"
    }
    val displayTime = detail?.formattedTime?.ifBlank { item.modified } ?: item.modified
    val displayPath = detail?.fullPath?.ifBlank { item.realFilePath ?: item.name }
        ?: (item.realFilePath ?: item.name)

    BaseModalCard(
        title = if (kind == ItemKind.FOLDER) "Thông tin & Đổi tên thư mục" else "Chi tiết & Đổi tên tệp",
        subtitle = "Loại: ${kind.name} • Cập nhật: ${item.modified}${if (item.size.isNotBlank()) " • ${item.size}" else ""}",
        onDismiss = onDismiss,
        footer = {
            if (kind == ItemKind.DOC) {
                OutlinedButton(onClick = onOpenDoc) { Text("Mở tài liệu") }
                Spacer(Modifier.width(6.dp))
            }
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { onSave(name, notes) }) { Text("Lưu") }
        }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.surface2,
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Định dạng: $displayFormat", fontSize = 12.sp, color = colors.text)
                Text("Dung lượng: $displaySize", fontSize = 12.sp, color = colors.text)
                Text("Số file: $displayFileCount", fontSize = 12.sp, color = colors.text)
                Text("Thời gian: $displayTime", fontSize = 12.sp, color = colors.text)
                Text(
                    text = "Đường dẫn: $displayPath",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Tên") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Ghi chú") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MediaViewerDialog(
    item: FileNode,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    formatTime: (Long) -> String,
    onAttachSurface: (SurfaceHolder?) -> Unit,
    onBindVideoSizeListener: (((width: Int, height: Int) -> Unit)?) -> Unit,
    onTogglePlay: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current
    val kind = item.detectKind()
    val resolvedPath = item.realFilePath?.takeIf { it.isNotBlank() } ?: item.name
    val imageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = item.id,
        key2 = item.realFilePath,
        key3 = kind
    ) {
        value = if (kind == ItemKind.IMAGE) {
            withContext(Dispatchers.IO) { loadImageBitmap(context, item) }
        } else {
            null
        }
    }
    var videoRatio by remember(item.id) { mutableFloatStateOf(16f / 9f) }

    DisposableEffect(item.id, kind) {
        if (kind == ItemKind.VIDEO) {
            onBindVideoSizeListener { w, h ->
                if (w > 0 && h > 0) {
                    videoRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.5f)
                }
            }
        }
        onDispose {
            onBindVideoSizeListener(null)
            onAttachSurface(null)
        }
    }

    BaseModalCard(
        title = item.name,
        subtitle = "${kind.name} • ${item.size} • ${item.modified}",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onPrev) { Text("← Trước") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = onNext) { Text("Tiếp →") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = onDismiss) { Text("Đóng") }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            if (kind == ItemKind.IMAGE && imageBitmap != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        bitmap = imageBitmap!!,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 380.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Text(
                        text = resolvedPath,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (kind == ItemKind.VIDEO) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(videoRatio)
                                .heightIn(min = 170.dp, max = 300.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    SurfaceView(ctx).apply {
                                        holder.addCallback(object : SurfaceHolder.Callback {
                                            override fun surfaceCreated(holder: SurfaceHolder) {
                                                onAttachSurface(holder)
                                            }

                                            override fun surfaceChanged(
                                                holder: SurfaceHolder,
                                                format: Int,
                                                width: Int,
                                                height: Int
                                            ) {
                                                onAttachSurface(holder)
                                            }

                                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                                onAttachSurface(null)
                                            }
                                        })
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        ItemTypeBadge(kind = kind, modifier = Modifier.size(56.dp))
                    }

                    Text(
                        text = item.name,
                        fontWeight = FontWeight.Bold,
                        color = colors.text,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = resolvedPath,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (kind == ItemKind.IMAGE) {
                        Text(
                            text = "Không thể giải mã trực tiếp ảnh từ đường dẫn này.",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (item.notes.isNotBlank()) {
                        Text(
                            text = item.notes,
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (kind == ItemKind.VIDEO || kind == ItemKind.AUDIO) {
                        val safeDuration = durationMs.coerceAtLeast(0L)
                        val safePosition = positionMs.coerceIn(
                            0L,
                            if (safeDuration > 0L) safeDuration else positionMs.coerceAtLeast(0L)
                        )
                        if (safeDuration > 0L) {
                            Slider(
                                value = safePosition.toFloat(),
                                onValueChange = { onSeekTo(it.toLong()) },
                                valueRange = 0f..safeDuration.toFloat(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = "${formatTime(safePosition)} / ${formatTime(safeDuration)}",
                            fontSize = 12.5.sp,
                            color = colors.accentText
                        )
                        Button(onClick = onTogglePlay) {
                            Text(if (isPlaying) "Tạm dừng" else "Phát ngay")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPagePickerDialog(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit
) {
    val colors = LocalExtendedColors.current
    var pageInput by remember(currentPage) { mutableStateOf(currentPage.toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun confirmJump() {
        val parsed = pageInput.trim().toIntOrNull()
        if (parsed == null || parsed !in 1..totalPages) {
            errorMsg = "Nhập số trang từ 1 đến $totalPages"
        } else {
            onSelectPage(parsed)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chọn trang PDF (1 – $totalPages)", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { raw ->
                        pageInput = raw.filter { it.isDigit() }
                        errorMsg = null
                    },
                    label = { Text("Số trang") },
                    singleLine = true,
                    isError = errorMsg != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    keyboardActions = KeyboardActions(onDone = { confirmJump() }),
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let { msg ->
                    Text(text = msg, color = colors.danger, fontSize = 12.sp)
                }
                if (totalPages > 1) {
                    Slider(
                        value = (pageInput.toIntOrNull() ?: currentPage).coerceIn(1, totalPages).toFloat(),
                        onValueChange = {
                            pageInput = it.toInt().coerceIn(1, totalPages).toString()
                            errorMsg = null
                        },
                        valueRange = 1f..totalPages.toFloat(),
                        steps = if (totalPages in 2..30) totalPages - 2 else 0
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { confirmJump() }) { Text("Đi tới") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
private fun PdfFullScreenOverlay(
    fileName: String,
    currentPage: Int,
    totalPages: Int,
    pdfResult: PdfRenderedPageResult?,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onOpenPagePicker: () -> Unit,
    onExitFullScreen: () -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember(currentPage) { mutableFloatStateOf(1f) }
    var offsetX by remember(currentPage) { mutableFloatStateOf(0f) }
    var offsetY by remember(currentPage) { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            if (nextScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    pdfResult == null -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                    pdfResult.bitmap != null -> {
                        Image(
                            bitmap = pdfResult.bitmap,
                            contentDescription = "$fileName - Trang $currentPage",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    }
                    else -> {
                        Text(
                            text = pdfResult.errorMessage ?: "Không thể hiển thị tệp PDF.",
                            color = Color(0xFFFCA5A5),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }

            // Thanh điều khiển trên cùng khi toàn màn hình
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = fileName,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onExitFullScreen, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.FullscreenExit,
                        contentDescription = "Thoát toàn màn hình",
                        tint = Color.White
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Đóng",
                        tint = Color.White
                    )
                }
            }

            // Thanh chuyển trang & chọn trang ở dưới khi toàn màn hình
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF1E1F24).copy(alpha = 0.92f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onPrevPage,
                        enabled = totalPages > 0 && currentPage > 1,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Trang trước",
                            tint = if (totalPages > 0 && currentPage > 1) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = totalPages > 0, onClick = onOpenPagePicker),
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = if (totalPages > 0) "Trang $currentPage / $totalPages" else "Đang tải...",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (totalPages > 0) {
                                Icon(
                                    imageVector = Icons.Outlined.UnfoldMore,
                                    contentDescription = "Chọn trang",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onNextPage,
                        enabled = totalPages > 0 && currentPage < totalPages,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "Trang sau",
                            tint = if (totalPages > 0 && currentPage < totalPages) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentViewerDialog(
    item: FileNode,
    onSaveText: (String) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current
    val ext = getExtension(item.name).ifBlank { "txt" }
    val isPdf = ext in PDF_EXTS
    val initialText = remember(item.id, item.textContent) {
        item.textContent ?: item.notes.ifBlank { "Nội dung tài liệu ${item.name}." }
    }

    var tab by remember(item.id) { mutableStateOf("raw") }
    var fontSize by remember { mutableIntStateOf(13) }
    var lineNums by remember { mutableStateOf(true) }
    var searchQuery by remember(item.id) { mutableStateOf("") }
    var draft by remember(item.id, initialText) { mutableStateOf(initialText) }
    var pdfPageIdx by remember(item.id) { mutableIntStateOf(0) }
    var isPdfFullScreen by remember(item.id) { mutableStateOf(false) }
    var showPagePicker by remember(item.id) { mutableStateOf(false) }
    var pdfZoom by remember(item.id, pdfPageIdx) { mutableFloatStateOf(1f) }
    var pdfPanX by remember(item.id, pdfPageIdx) { mutableFloatStateOf(0f) }
    var pdfPanY by remember(item.id, pdfPageIdx) { mutableFloatStateOf(0f) }

    val pdfResult by produceState<PdfRenderedPageResult?>(
        initialValue = null,
        key1 = item.id to pdfPageIdx,
        key2 = item.realFilePath,
        key3 = isPdf
    ) {
        if (!isPdf) {
            value = null
        } else {
            value = withContext(Dispatchers.IO) {
                renderPdfPageBitmap(
                    context = context,
                    rawPath = item.realFilePath,
                    pageIndex = pdfPageIdx
                )
            }
        }
    }

    val pdfPageCount = pdfResult?.pageCount?.takeIf { it > 0 } ?: 0
    val safePdfPageIdx = if (pdfPageCount > 0) pdfPageIdx.coerceIn(0, pdfPageCount - 1) else 0
    val currentPageNumber = safePdfPageIdx + 1

    LaunchedEffect(pdfPageCount) {
        if (pdfPageCount > 0 && pdfPageIdx >= pdfPageCount) {
            pdfPageIdx = pdfPageCount - 1
        }
    }

    if (isPdf && showPagePicker && pdfPageCount > 0) {
        PdfPagePickerDialog(
            currentPage = currentPageNumber,
            totalPages = pdfPageCount,
            onDismiss = { showPagePicker = false },
            onSelectPage = { targetPage ->
                pdfPageIdx = (targetPage - 1).coerceIn(0, pdfPageCount - 1)
                pdfZoom = 1f
                pdfPanX = 0f
                pdfPanY = 0f
            }
        )
    }

    if (isPdf && isPdfFullScreen) {
        PdfFullScreenOverlay(
            fileName = item.name,
            currentPage = currentPageNumber,
            totalPages = pdfPageCount,
            pdfResult = pdfResult,
            onPrevPage = {
                if (safePdfPageIdx > 0) {
                    pdfPageIdx = safePdfPageIdx - 1
                }
            },
            onNextPage = {
                if (safePdfPageIdx < pdfPageCount - 1) {
                    pdfPageIdx = safePdfPageIdx + 1
                }
            },
            onOpenPagePicker = {
                if (pdfPageCount > 0) showPagePicker = true
            },
            onExitFullScreen = { isPdfFullScreen = false },
            onDismiss = {
                isPdfFullScreen = false
                onDismiss()
            }
        )
        return
    }

    val activeContent = if (isPdf) {
        val pageLabel = if (pdfPageCount > 0) {
            "Trang $currentPageNumber / $pdfPageCount"
        } else {
            "Trang ${pdfPageIdx + 1}"
        }
        "${item.name} ($pageLabel)\n${item.realFilePath ?: item.name}"
    } else if (tab == "edit") draft else initialText

    val hitCount = remember(activeContent, searchQuery, isPdf) {
        if (isPdf) 0
        else {
            val term = searchQuery.trim()
            if (term.isEmpty()) 0
            else Regex(Regex.escape(term), RegexOption.IGNORE_CASE).findAll(activeContent).count()
        }
    }

    BaseModalCard(
        title = item.name,
        subtitle = if (isPdf) {
            val pagesText = if (pdfPageCount > 0) "$pdfPageCount trang" else "PDF"
            "PDF • $pagesText${if (item.size.isNotBlank()) " • ${item.size}" else ""}"
        } else {
            "${ext.uppercase()} • ${item.size} • $hitCount khớp"
        },
        onDismiss = onDismiss,
        wide = true,
        footer = {
            if (isPdf) {
                OutlinedButton(
                    onClick = { isPdfFullScreen = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Fullscreen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Toàn màn hình", fontSize = 12.sp)
                }
                Spacer(Modifier.width(6.dp))
            }
            OutlinedButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(item.name, activeContent))
                onToast(if (isPdf) "Đã sao chép thông tin trang PDF." else "Đã sao chép nội dung tài liệu.")
            }) { Text("Sao chép") }
            if (!isPdf && tab == "edit") {
                Spacer(Modifier.width(6.dp))
                Button(onClick = {
                    onSaveText(draft)
                    tab = "raw"
                }) { Text("Lưu thay đổi") }
            }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
        }
    ) {
        if (!isPdf) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = tab == "raw", onClick = { tab = "raw" }, label = { Text("Văn bản") })
                FilterChip(selected = tab == "edit", onClick = { tab = "edit" }, label = { Text("Chỉnh sửa") })
                FilterChip(selected = false, onClick = { fontSize = (fontSize - 1).coerceAtLeast(10) }, label = { Text("A-") })
                FilterChip(selected = false, onClick = { fontSize = (fontSize + 1).coerceAtMost(20) }, label = { Text("A+") })
                FilterChip(selected = lineNums, onClick = { lineNums = !lineNums }, label = { Text("Số dòng") })
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Tìm từ khóa trong tài liệu...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { if (safePdfPageIdx > 0) pdfPageIdx = safePdfPageIdx - 1 },
                    enabled = pdfPageCount > 0 && safePdfPageIdx > 0
                ) { Text("← Trước") }

                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = pdfPageCount > 0) { showPagePicker = true },
                    shape = CircleShape,
                    color = colors.surface2,
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (pdfPageCount > 0) {
                                "Trang $currentPageNumber / $pdfPageCount"
                            } else {
                                "Đang tải PDF..."
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = colors.text
                        )
                        if (pdfPageCount > 0) {
                            Icon(
                                imageVector = Icons.Outlined.UnfoldMore,
                                contentDescription = "Chọn trang",
                                tint = colors.accentText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { if (safePdfPageIdx < pdfPageCount - 1) pdfPageIdx = safePdfPageIdx + 1 },
                    enabled = pdfPageCount > 0 && safePdfPageIdx < pdfPageCount - 1
                ) { Text("Sau →") }
            }

            if (pdfPageCount > 1) {
                Slider(
                    value = currentPageNumber.toFloat(),
                    onValueChange = { value ->
                        val targetPage = value.toInt().coerceIn(1, pdfPageCount)
                        pdfPageIdx = targetPage - 1
                    },
                    valueRange = 1f..pdfPageCount.toFloat(),
                    steps = if (pdfPageCount in 2..30) pdfPageCount - 2 else 0,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!isPdf && tab == "edit") {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                minLines = 7,
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp),
                modifier = Modifier.fillMaxWidth()
            )
        } else if (isPdf) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFF3F4F6),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFD1D5DB))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp)
                        .padding(10.dp)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextZoom = (pdfZoom * zoom).coerceIn(1f, 3.5f)
                                pdfZoom = nextZoom
                                if (nextZoom > 1f) {
                                    pdfPanX += pan.x
                                    pdfPanY += pan.y
                                } else {
                                    pdfPanX = 0f
                                    pdfPanY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val currentResult = pdfResult
                    when {
                        currentResult == null -> {
                            CircularProgressIndicator()
                        }
                        currentResult.bitmap != null -> {
                            Image(
                                bitmap = currentResult.bitmap,
                                contentDescription = "${item.name} - Trang $currentPageNumber",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 220.dp, max = 400.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                                    .graphicsLayer(
                                        scaleX = pdfZoom,
                                        scaleY = pdfZoom,
                                        translationX = pdfPanX,
                                        translationY = pdfPanY
                                    )
                            )
                        }
                        else -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = currentResult.errorMessage ?: "Không thể hiển thị tệp PDF.",
                                    fontSize = 12.5.sp,
                                    color = Color(0xFFB91C1C),
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = item.realFilePath ?: item.name,
                                    fontSize = 11.sp,
                                    color = Color(0xFF4B5563),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val lines = initialText.lines()
            val formatted = if (lineNums) {
                lines.mapIndexed { idx, line -> "${(idx + 1).toString().padStart(3, ' ')}  $line" }.joinToString("\n")
            } else initialText

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = formatted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSize.sp,
                    color = colors.text
                )
            }
        }
    }
}

@Composable
private fun ArchiveViewerDialog(
    archive: FileNode,
    requiresPassword: Boolean,
    password: String,
    errorMessage: String?,
    onPasswordChange: (String) -> Unit,
    onExtract: (List<ArchiveEntryItem>, Boolean, Boolean, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    val entries = remember(archive.id, archive.archiveEntries) {
        archive.archiveEntries ?: emptyList()
    }
    var filterText by remember { mutableStateOf("") }
    var intoSubfolder by remember { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }
    var selectedNames by remember(archive.id, entries) {
        mutableStateOf(entries.map { it.name }.toSet())
    }

    val showPasswordField = requiresPassword ||
        password.isNotEmpty() ||
        (errorMessage?.contains("mật khẩu", ignoreCase = true) == true)

    val shown = entries.filter { filterText.isBlank() || it.name.contains(filterText, ignoreCase = true) }

    BaseModalCard(
        title = archive.name,
        subtitle = "Tệp nén • ${entries.size} mục • ${archive.size}${if (requiresPassword) " • Có mật khẩu" else ""}",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(
                onClick = {
                    onExtract(entries.filter { it.name in selectedNames }, intoSubfolder, false, password)
                },
                enabled = entries.isNotEmpty()
            ) { Text("Giải nén mục chọn") }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    onExtract(entries, intoSubfolder, true, password)
                },
                enabled = entries.isNotEmpty() || showPasswordField
            ) { Text("Giải nén tất cả") }
        }
    ) {
        if (showPasswordField) {
            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text("Mật khẩu tệp nén") },
                placeholder = { Text("Nhập mật khẩu để giải nén...") },
                singleLine = true,
                visualTransformation = if (showPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showPassword) "Ẩn mật khẩu" else "Hiện mật khẩu"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                fontSize = 12.sp,
                color = colors.danger
            )
        }

        OutlinedTextField(
            value = filterText,
            onValueChange = { filterText = it },
            placeholder = { Text("Lọc mục bên trong tệp nén...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Giải nén vào thư mục con riêng", fontSize = 12.5.sp)
            Switch(checked = intoSubfolder, onCheckedChange = { intoSubfolder = it })
        }
        shown.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selectedNames = if (entry.name in selectedNames) selectedNames - entry.name else selectedNames + entry.name
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Checkbox(
                        checked = entry.name in selectedNames,
                        onCheckedChange = {
                            selectedNames = if (entry.name in selectedNames) selectedNames - entry.name else selectedNames + entry.name
                        }
                    )
                    Text(entry.name, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(entry.size, fontSize = 11.5.sp, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun CompressDialog(
    sourceId: String,
    targets: List<FileNode>,
    onConfirm: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("luu_tru_$sourceId") }
    val formats = listOf("zip", "tar", "tar.gz", "tgz", "7z", "rar")
    var selectedFormat by remember { mutableStateOf("zip") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    BaseModalCard(
        title = "Nén tệp / thư mục",
        subtitle = "Mục sẽ nén (${targets.size}): ${targets.joinToString(", ") { it.name }}",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onDismiss) { Text("Hủy") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onConfirm(name, selectedFormat, password) }) { Text("Bắt đầu nén") }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Tên tệp nén") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text("Định dạng nén:", fontSize = 12.sp, color = LocalExtendedColors.current.textSecondary)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            formats.forEach { fmt ->
                FilterChip(
                    selected = selectedFormat == fmt,
                    onClick = { selectedFormat = fmt },
                    label = { Text(".$fmt") }
                )
            }
        }
        if (selectedFormat == "zip") {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Mật khẩu nén .zip (tùy chọn)") },
                placeholder = { Text("Để trống nếu nén không mật khẩu") },
                singleLine = true,
                visualTransformation = if (showPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showPassword) "Ẩn mật khẩu" else "Hiện mật khẩu"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StorageManagerDialog(
    state: FileManagerUiState,
    onOpenSource: (StorageSource) -> Unit,
    onConfigureNetwork: (StorageSource) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    BaseModalCard(
        title = "Quản lý nguồn lưu trữ",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
        }
    ) {
        StorageSource.entries.forEach { src ->
            val meta = state.storageMeta[src] ?: SeedDataRepository.defaultMetadataMap().getValue(src)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(src.dotColorHex)))
                            Text(meta.label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Text("${meta.path} • ${formatSize(meta.usedBytes)} / ${formatSize(meta.totalBytes)}", fontSize = 11.sp, color = colors.textSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (src.isNetwork) {
                            OutlinedButton(onClick = { onConfigureNetwork(src) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                Text("Cấu hình", fontSize = 11.5.sp)
                            }
                        }
                        Button(onClick = { onOpenSource(src) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Text("Mở", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkConfigDialog(
    source: StorageSource,
    meta: StorageMetadata,
    profiles: List<NetworkProfile>,
    initialPassword: String = "",
    onSave: (String, String, String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    val scope = rememberCoroutineScope()

    var host by remember(source) { mutableStateOf(meta.host) }
    var path by remember(source) { mutableStateOf(meta.path) }
    var port by remember(source) { mutableStateOf(meta.port) }
    var mode by remember(source) { mutableStateOf(meta.mode) }
    var user by remember(source) { mutableStateOf(meta.user) }
    var encoding by remember(source) { mutableStateOf(meta.encoding) }
    var password by remember(source, initialPassword) { mutableStateOf(initialPassword) }
    var showPassword by remember(source) { mutableStateOf(false) }
    var isTesting by remember(source) { mutableStateOf(false) }
    var testSuccess by remember(source) { mutableStateOf<Boolean?>(null) }
    var testResult by remember(source) { mutableStateOf("") }

    BaseModalCard(
        title = "Cấu hình máy chủ ${source.label}",
        subtitle = profiles.firstOrNull()?.let { "Hồ sơ: ${it.name}" },
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(
                enabled = !isTesting,
                onClick = {
                    val snapHost = host
                    val snapPath = path
                    val snapPort = port
                    val snapMode = mode
                    val snapUser = user
                    val snapEncoding = encoding
                    val snapPwd = password
                    isTesting = true
                    testSuccess = null
                    testResult = "Đang kiểm tra kết nối tới ${snapHost.trim()}:${snapPort.trim()}..."
                    scope.launch {
                        val (ok, msg) = withContext(Dispatchers.IO) {
                            checkNetworkEndpoint(
                                source = source,
                                rawHost = snapHost,
                                rawPath = snapPath,
                                rawPort = snapPort,
                                rawMode = snapMode,
                                rawUser = snapUser,
                                rawEncoding = snapEncoding,
                                password = snapPwd
                            )
                        }
                        testSuccess = ok
                        testResult = msg
                        isTesting = false
                    }
                }
            ) { Text(if (isTesting) "Đang kiểm tra..." else "Kiểm tra") }
            Spacer(Modifier.width(6.dp))
            Button(
                enabled = !isTesting,
                onClick = {
                    val cleanHost = host.trim()
                    val cleanPath = path.trim().let { p ->
                        if (source == StorageSource.FTP && p.startsWith("ftp://", ignoreCase = true) && cleanHost.isNotEmpty()) {
                            "/"
                        } else {
                            p
                        }
                    }
                    onSave(cleanHost, cleanPath, port.trim(), mode.trim(), user.trim(), encoding.trim(), password)
                }
            ) { Text("Lưu & Kết nối") }
        }
    ) {
        OutlinedTextField(
            value = host,
            onValueChange = { host = it; testSuccess = null; testResult = "" },
            label = { Text("Địa chỉ IP / Hostname") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = path,
            onValueChange = { path = it },
            label = { Text("Thư mục chia sẻ / Đường dẫn gốc") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = port,
                onValueChange = { port = it; testSuccess = null; testResult = "" },
                label = { Text("Cổng") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = mode,
                onValueChange = { mode = it },
                label = { Text("Chế độ") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = user,
                onValueChange = { user = it; testSuccess = null; testResult = "" },
                label = { Text("Tên đăng nhập") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = encoding,
                onValueChange = { encoding = it },
                label = { Text("Bảng mã") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; testSuccess = null; testResult = "" },
            label = { Text("Mật khẩu") },
            placeholder = { Text("Nhập mật khẩu đăng nhập") },
            singleLine = true,
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showPassword) "Ẩn mật khẩu" else "Hiện mật khẩu"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (testResult.isNotEmpty()) {
            Text(
                text = testResult,
                fontSize = 12.sp,
                color = when (testSuccess) {
                    true -> colors.success
                    false -> colors.danger
                    null -> colors.textSecondary
                }
            )
        }
    }
}

@Composable
private fun SettingsDialog(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current

    BaseModalCard(
        title = "Cài đặt",
        onDismiss = onDismiss,
        footer = {
            Button(onClick = onDismiss) { Text("Hoàn tất") }
        }
    ) {
        Text("GIAO DIỆN & SẮP XẾP", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                    label = { Text(mode.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text("Sắp xếp mục:", fontSize = 12.sp, color = colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            SortOption.entries.forEach { opt ->
                FilterChip(
                    selected = settings.sortBy == opt,
                    onClick = { onUpdateSettings { it.copy(sortBy = opt) } },
                    label = { Text(opt.label) }
                )
            }
        }

        SettingToggleRow("Hiển thị tệp ẩn (bắt đầu bằng dấu chấm)", settings.showHidden) { v ->
            onUpdateSettings { it.copy(showHidden = v) }
        }
        SettingToggleRow("Hiển thị dung lượng & kích thước tệp", settings.showSize) { v ->
            onUpdateSettings { it.copy(showSize = v) }
        }
        SettingToggleRow("Chế độ hiển thị gọn (Compact)", settings.compactMode) { v ->
            onUpdateSettings { it.copy(compactMode = v) }
        }
        SettingToggleRow("Xác nhận trước khi xóa", settings.confirmDelete) { v ->
            onUpdateSettings { it.copy(confirmDelete = v) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClearCache) { Text("Xóa bộ nhớ đệm", fontSize = 12.sp) }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.surface2,
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Quản lý tệp (Android)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Phát triển: Vũ Minh Ngọc", fontSize = 12.sp, color = colors.textSecondary)
                Text("Email: vuminhngocpt@gmail.com", fontSize = 12.sp, color = colors.accentText)
                Text("GitHub: github.com/vuminhngocpt", fontSize = 12.sp, color = colors.accentText)
            }
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
