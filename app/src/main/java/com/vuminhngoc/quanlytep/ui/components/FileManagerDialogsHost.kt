package com.vuminhngoc.quanlytep.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vuminhngoc.quanlytep.model.*
import com.vuminhngoc.quanlytep.ui.theme.LocalExtendedColors
import com.vuminhngoc.quanlytep.viewmodel.FileManagerUiState
import com.vuminhngoc.quanlytep.viewmodel.FileManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FileManagerDialogsHost(
    state: FileManagerUiState,
    viewModel: FileManagerViewModel
) {
    // 1. Trình xem tài liệu / PDF
    state.docModalTarget?.let { doc ->
        val isPdf = doc.name.endsWith(".pdf", ignoreCase = true)
        if (isPdf) {
            val currentPath = state.currentPath()
            val resolvedPdfFile = remember(doc, currentPath) {
                resolvePdfFileNode(doc, currentPath)
            }
            val parsedPageCount = remember(doc.notes, doc.textContent) {
                extractPageCountHint(doc.notes) ?: extractPageCountHint(doc.textContent) ?: 1
            }
            PdfViewerDialog(
                fileName = doc.name,
                fileSizeText = doc.size,
                pdfFile = resolvedPdfFile,
                initialPage = 1,
                totalPagesFallback = parsedPageCount,
                onDismiss = { viewModel.closeDocModal() }
            )
        } else {
            TextDocumentDialog(
                doc = doc,
                onDismiss = { viewModel.closeDocModal() },
                onSave = { newText -> viewModel.saveDocText(doc.id, newText) }
            )
        }
    }

    // 2. Tạo thư mục / tệp .txt mới
    state.createModalKind?.let { kind ->
        val isTxt = kind == "txt"
        var nameInput by remember(kind) { mutableStateOf("") }
        var bodyInput by remember(kind) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { viewModel.closeCreateModal() },
            title = {
                Text(
                    text = if (isTxt) "Tạo tệp văn bản (.txt)" else "Tạo thư mục mới",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text(if (isTxt) "Tên tệp (ví dụ: ghi_chu)" else "Tên thư mục") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isTxt) {
                        OutlinedTextField(
                            value = bodyInput,
                            onValueChange = { bodyInput = it },
                            label = { Text("Nội dung") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmCreate(nameInput, bodyInput) }) {
                    Text("Tạo")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.closeCreateModal() }) {
                    Text("Hủy")
                }
            }
        )
    }

    // 3. Thông tin / Đổi tên / Ghi chú
    state.infoModalTarget?.let { target ->
        ItemInfoDialog(
            item = target,
            detail = state.infoModalDetail,
            onDismiss = { viewModel.closeInfoModal() },
            onSave = { newName, newNotes -> viewModel.saveItemInfo(target.id, newName, newNotes) }
        )
    }

    // 4. Giải nén
    state.archiveModalTarget?.let { archive ->
        ArchiveExtractDialog(
            archive = archive,
            requiresPassword = state.archiveRequiresPassword,
            password = state.archivePassword,
            errorMessage = state.archiveErrorMessage,
            onPasswordChange = { viewModel.updateArchivePassword(it) },
            onDismiss = { viewModel.closeArchiveModal() },
            onExtract = { selectedEntries, intoSubfolder, extractAll, pwd ->
                viewModel.extractArchive(
                    archive = archive,
                    entries = selectedEntries,
                    intoSubfolder = intoSubfolder,
                    extractAll = extractAll,
                    passwordInput = pwd
                )
            }
        )
    }

    // 5. Nén tệp / thư mục
    if (state.showCompressModal) {
        var baseName by remember { mutableStateOf("luu_tru") }
        var ext by remember { mutableStateOf("zip") }
        var password by remember { mutableStateOf("") }
        var showPwd by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { viewModel.closeCompressModal() },
            title = { Text("Nén mục đã chọn", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it },
                        singleLine = true,
                        label = { Text("Tên tệp nén") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("zip", "7z", "tar").forEach { option ->
                            FilterChip(
                                selected = ext == option,
                                onClick = { ext = option },
                                label = { Text(".$option") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        label = { Text("Mật khẩu (tùy chọn)") },
                        visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPwd = !showPwd }) {
                                Icon(
                                    imageVector = if (showPwd) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmCompress(baseName, ext, password) }) {
                    Text("Nén")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.closeCompressModal() }) {
                    Text("Hủy")
                }
            }
        )
    }

    // 6. Xác nhận xóa
    if (state.pendingDeleteIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelDelete() },
            title = { Text("Xác nhận xóa", fontWeight = FontWeight.Bold) },
            text = {
                Text("Bạn có chắc muốn xóa ${state.pendingDeleteIds.size} mục đã chọn không?")
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDelete() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Xóa")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.cancelDelete() }) {
                    Text("Hủy")
                }
            }
        )
    }

    // 7. Cấu hình mạng NAS / SMB / FTP
    state.networkModalSource?.let { netSource ->
        val meta = state.storageMeta[netSource]
        var host by remember(netSource) { mutableStateOf(meta?.host.orEmpty().ifBlank { netSource.defaultHost }) }
        var path by remember(netSource) { mutableStateOf(meta?.path.orEmpty().ifBlank { netSource.defaultPath }) }
        var port by remember(netSource) { mutableStateOf(meta?.port.orEmpty().ifBlank { netSource.defaultPort }) }
        var mode by remember(netSource) { mutableStateOf(meta?.mode.orEmpty().ifBlank { "Passive" }) }
        var user by remember(netSource) { mutableStateOf(meta?.user.orEmpty()) }
        var encoding by remember(netSource) { mutableStateOf(meta?.encoding.orEmpty().ifBlank { "UTF-8" }) }
        var password by remember(netSource) { mutableStateOf(state.networkPasswords[netSource].orEmpty()) }

        AlertDialog(
            onDismissRequest = { viewModel.closeNetworkModal() },
            title = { Text("Kết nối ${netSource.label}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        singleLine = true,
                        label = { Text("Địa chỉ máy chủ (Host)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        label = { Text("Cổng (Port)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        singleLine = true,
                        label = { Text("Thư mục / Share") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        singleLine = true,
                        label = { Text("Tên đăng nhập") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        label = { Text("Mật khẩu") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (netSource == StorageSource.FTP) {
                        OutlinedTextField(
                            value = mode,
                            onValueChange = { mode = it },
                            singleLine = true,
                            label = { Text("Chế độ (Passive / Active)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = encoding,
                            onValueChange = { encoding = it },
                            singleLine = true,
                            label = { Text("Bảng mã (UTF-8)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveNetworkConfig(
                            source = netSource,
                            host = host,
                            path = path,
                            port = port,
                            mode = mode,
                            user = user,
                            encoding = encoding,
                            password = password
                        )
                    }
                ) {
                    Text("Kết nối")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.closeNetworkModal() }) {
                    Text("Hủy")
                }
            }
        )
    }

    // 8. Cài đặt ứng dụng
    if (state.showSettingsModal) {
        val s = state.settings
        AlertDialog(
            onDismissRequest = { viewModel.setShowSettings(false) },
            title = { Text("Cài đặt", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingSwitchRow(
                        title = "Dùng bộ nhớ thực trên thiết bị",
                        checked = s.useRealDeviceStorage,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(useRealDeviceStorage = v) } }
                    )
                    SettingSwitchRow(
                        title = "Hiển thị tệp ẩn (bắt đầu bằng .)",
                        checked = s.showHidden,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(showHidden = v) } }
                    )
                    SettingSwitchRow(
                        title = "Hiển thị dung lượng tệp",
                        checked = s.showSize,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(showSize = v) } }
                    )
                    SettingSwitchRow(
                        title = "Chế độ danh sách gọn",
                        checked = s.compactMode,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(compactMode = v) } }
                    )
                    SettingSwitchRow(
                        title = "Xác nhận trước khi xóa",
                        checked = s.confirmDelete,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(confirmDelete = v) } }
                    )
                    HorizontalDivider()
                    Text("Sắp xếp theo", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SortOption.entries.forEach { opt ->
                            FilterChip(
                                selected = s.sortBy == opt,
                                onClick = { viewModel.updateSettings { it.copy(sortBy = opt) } },
                                label = { Text(opt.label, fontSize = 11.5.sp) }
                            )
                        }
                    }
                    HorizontalDivider()
                    OutlinedButton(
                        onClick = {
                            viewModel.setShowSettings(false)
                            viewModel.restoreDemoData()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Khôi phục dữ liệu mẫu")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.setShowSettings(false) }) {
                    Text("Xong")
                }
            }
        )
    }
}

@Composable
private fun PdfViewerDialog(
    fileName: String,
    fileSizeText: String,
    pdfFile: File?,
    initialPage: Int = 1,
    totalPagesFallback: Int = 1,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    var currentPage by remember(fileName, initialPage) {
        mutableIntStateOf(initialPage.coerceAtLeast(1))
    }
    var pageCount by remember(fileName, pdfFile, totalPagesFallback) {
        mutableIntStateOf(totalPagesFallback.coerceAtLeast(1))
    }
    var renderedBitmap by remember(fileName, pdfFile) {
        mutableStateOf<Bitmap?>(null)
    }
    var errorMessage by remember(fileName, pdfFile) {
        mutableStateOf<String?>(null)
    }
    var isLoading by remember(fileName, pdfFile) {
        mutableStateOf(true)
    }
    var scale by remember(fileName, currentPage) { mutableFloatStateOf(1f) }
    var offsetX by remember(fileName, currentPage) { mutableFloatStateOf(0f) }
    var offsetY by remember(fileName, currentPage) { mutableFloatStateOf(0f) }

    LaunchedEffect(pdfFile, currentPage) {
        isLoading = true
        errorMessage = null
        val targetFile = pdfFile
        if (targetFile == null || !targetFile.exists() || !targetFile.isFile) {
            renderedBitmap = null
            pageCount = totalPagesFallback.coerceAtLeast(1)
            errorMessage = "Không tìm thấy tệp PDF thực trên thiết bị."
            isLoading = false
            return@LaunchedEffect
        }

        val result = withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val count = renderer.pageCount.coerceAtLeast(1)
                val safePage = (currentPage - 1).coerceIn(0, count - 1)
                renderer.openPage(safePage).use { page ->
                    val width = (page.width * 1.5f).toInt().coerceAtLeast(1)
                    val height = (page.height * 1.5f).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    Triple(count, bmp, null as String?)
                }
            } catch (e: Exception) {
                Triple(
                    totalPagesFallback.coerceAtLeast(1),
                    null,
                    e.localizedMessage ?: "Không thể đọc nội dung tệp PDF."
                )
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }

        pageCount = result.first
        if (currentPage > pageCount) {
            currentPage = pageCount
        }
        renderedBitmap = result.second
        errorMessage = result.third
        isLoading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderStrong)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fileName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (fileSizeText.isNotBlank()) {
                                "$fileSizeText • Trang $currentPage / $pageCount"
                            } else {
                                "Trang $currentPage / $pageCount"
                            },
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Đóng", tint = colors.text)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF14161A), RoundedCornerShape(14.dp))
                        .pointerInput(currentPage) {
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
                        isLoading -> CircularProgressIndicator()
                        renderedBitmap != null -> {
                            Image(
                                bitmap = renderedBitmap!!.asImageBitmap(),
                                contentDescription = "$fileName - Trang $currentPage",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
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
                                text = errorMessage ?: "Không thể hiển thị tệp PDF.",
                                color = Color.White,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = { if (currentPage > 1) currentPage-- },
                        enabled = currentPage > 1
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Trước")
                    }

                    Text(
                        text = "$currentPage / $pageCount",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )

                    OutlinedButton(
                        onClick = { if (currentPage < pageCount) currentPage++ },
                        enabled = currentPage < pageCount
                    ) {
                        Text("Sau")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TextDocumentDialog(
    doc: FileNode,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val colors = LocalExtendedColors.current
    var textValue by remember(doc.id, doc.textContent) {
        mutableStateOf(doc.textContent.orEmpty())
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderStrong)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = doc.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Đóng", tint = colors.text)
                    }
                }

                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 240.dp, max = 420.dp),
                    label = { Text("Nội dung văn bản") }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Đóng")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onSave(textValue) }) {
                        Text("Lưu")
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemInfoDialog(
    item: FileNode,
    detail: FileDetailInfo?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember(item.id, item.name) { mutableStateOf(item.name) }
    var notes by remember(item.id, item.notes) { mutableStateOf(item.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chi tiết & Chỉnh sửa", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Tên") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Ghi chú") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (detail != null) {
                    HorizontalDivider()
                    Text("Định dạng: ${detail.fileFormat}", fontSize = 12.sp)
                    Text("Cập nhật: ${detail.formattedTime}", fontSize = 12.sp)
                    Text("Đường dẫn: ${detail.fullPath}", fontSize = 11.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, notes) }) {
                Text("Lưu")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Đóng")
            }
        }
    )
}

@Composable
private fun ArchiveExtractDialog(
    archive: FileNode,
    requiresPassword: Boolean,
    password: String,
    errorMessage: String?,
    onPasswordChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onExtract: (List<ArchiveEntryItem>?, Boolean, Boolean, String) -> Unit
) {
    val colors = LocalExtendedColors.current
    val entries = archive.archiveEntries.orEmpty()
    val selectedNames = remember(archive.id, entries) {
        mutableStateListOf<String>().apply { addAll(entries.map { it.name }) }
    }
    var intoSubfolder by remember(archive.id) { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderStrong)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Giải nén: ${archive.name}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Đóng", tint = colors.text)
                    }
                }

                if (requiresPassword || password.isNotEmpty()) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = onPasswordChange,
                        singleLine = true,
                        label = { Text("Mật khẩu tệp nén") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                errorMessage?.let { err ->
                    Text(text = err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { intoSubfolder = !intoSubfolder },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = intoSubfolder, onCheckedChange = { intoSubfolder = it })
                    Text("Giải nén vào thư mục con mới", fontSize = 12.5.sp)
                }

                if (entries.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(entries, key = { it.name }) { entry ->
                            val isChecked = entry.name in selectedNames
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isChecked) selectedNames.remove(entry.name)
                                        else selectedNames.add(entry.name)
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (entry.name !in selectedNames) selectedNames.add(entry.name)
                                        } else {
                                            selectedNames.remove(entry.name)
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.size.isNotBlank()) {
                                        Text(entry.size, fontSize = 11.sp, color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Hủy")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val chosen = entries.filter { it.name in selectedNames }
                            val extractAll = entries.isEmpty() || chosen.size == entries.size
                            onExtract(chosen, intoSubfolder, extractAll, password)
                        }
                    ) {
                        Text("Giải nén")
                    }
                }
            }
        }
    }
}

private fun resolvePdfFileNode(node: FileNode, currentPath: String): File? {
    val candidates = mutableListOf<File>()
    node.realFilePath?.takeIf { it.isNotBlank() }?.let { raw ->
        candidates.add(File(raw))
        if (raw.startsWith("/sdcard/")) {
            candidates.add(File(raw.replaceFirst("/sdcard/", "/storage/emulated/0/")))
        }
    }
    if (currentPath.isNotBlank()) {
        candidates.add(File(currentPath, node.name))
    }
    return candidates.firstOrNull { it.exists() && it.isFile }
}

private fun extractPageCountHint(raw: String?): Int? {
    if (raw.isNullOrBlank()) return null
    val match = Regex("""(\d+)\s*trang""", RegexOption.IGNORE_CASE).find(raw)
    return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1)
}
