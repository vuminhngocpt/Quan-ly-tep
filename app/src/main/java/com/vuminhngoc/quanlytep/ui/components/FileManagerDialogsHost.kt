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
        val fallbackJarFile = remember(jarNode.id, jarNode.realFilePath, jarNode.name, currentPath) {
            val raw = jarNode.realFilePath?.trim().orEmpty()
            if (raw.isNotEmpty() && !raw.startsWith("content://")) {
                File(raw)
            } else {
                File(currentPath.ifBlank { "/storage/emulated/0/Download" }, jarNode.name)
            }
        }
        var jarFile by remember(jarNode.id, jarNode.realFilePath, jarNode.name, currentPath) {
            mutableStateOf(fallbackJarFile)
        }

        LaunchedEffect(jarNode.id, jarNode.realFilePath, jarNode.name, currentPath) {
            val resolved = withContext(Dispatchers.IO) {
                runCatching {
                    findLocalFile(jarNode, currentPath) ?: fallbackJarFile
                }.getOrDefault(fallbackJarFile)
            }
            jarFile = resolved
        }

        val j2meStorage = remember(context.applicationContext) {
            runCatching { J2meEmulatorStorage(context.applicationContext) }.getOrNull()
        }

        if (j2meStorage != null) {
            runCatching {
                J2meEmulatorDialog(
                    jarFile = jarFile,
                    storage = j2meStorage,
                    onDismiss = { j2meEmulatorTarget = null }
                )
            }.onFailure {
                j2meEmulatorTarget = null
                viewModel.showToast(
                    "Không thể mở trình giả lập J2ME: ${it.localizedMessage ?: it.javaClass.simpleName}"
                )
            }
        } else {
            LaunchedEffect(jarNode.id) {
                j2meEmulatorTarget = null
                viewModel.showToast("Không thể khởi tạo bộ nhớ trình giả lập J2ME.")
            }
        }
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

private fun buildShareFileName(item: FileNode, fallback: String = "shared_file"): String {
    val sanitized = item.name.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").ifBlank { fallback }
    val tag = item.id.replace(Regex("""[^a-zA-Z0-9_-]"""), "").takeLast(6)
    return if (tag.isNotBlank()) "${tag}_$sanitized" else sanitized
}

private fun openArchiveInputStream(
    context: Context,
    archive: FileNode,
    currentPath: String
): InputStream? {
    val raw = archive.realFilePath?.trim().orEmpty()
    if (raw.startsWith("content://")) {
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(raw))
        }.getOrNull()
    }
    val file = findLocalFile(archive, currentPath) ?: return null
    return runCatching { file.inputStream() }.getOrNull()
}

private fun readApkEntriesSync(inputStream: InputStream): ApkEntriesLoadOutput {
    return try {
        val list = mutableListOf<ArchiveEntryItem>()
        ZipInputStream(BufferedInputStream(inputStream, 65536)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val cleanName = entry.name.trimEnd('/')
                if (cleanName.isNotEmpty()) {
                    val sizeLabel = if (entry.isDirectory) {
                        "Thư mục"
                    } else if (entry.size >= 0L) {
                        formatSize(entry.size)
                    } else {
                        "—"
                    }
                    list.add(
                        ArchiveEntryItem(
                            name = entry.name,
                            size = sizeLabel,
                            isFolder = entry.isDirectory
                        )
                    )
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        ApkEntriesLoadOutput(
            entries = list.sortedBy { it.name.lowercase() },
            error = null
        )
    } catch (e: Exception) {
        ApkEntriesLoadOutput(
            entries = emptyList(),
            error = e.localizedMessage ?: "Không thể đọc cấu trúc tệp APK."
        )
    }
}

private fun resolveApkOutputBaseDir(
    context: Context,
    archive: FileNode,
    currentPath: String
): File {
    val localFile = findLocalFile(archive, currentPath)
    val parent = localFile?.parentFile
    if (parent != null && parent.exists() && parent.canWrite()) {
        return parent
    }
    if (currentPath.isNotBlank() && !currentPath.startsWith("content://")) {
        val dir = File(currentPath)
        if (dir.exists() && dir.canWrite()) return dir
    }
    val downloadDir = File("/storage/emulated/0/Download")
    if (downloadDir.exists() && downloadDir.canWrite()) return downloadDir
    return File(context.getExternalFilesDir(null) ?: context.filesDir, "ExtractedApk").apply { mkdirs() }
}

private fun countApkEntriesSync(
    inputStream: InputStream,
    selectedNames: Set<String>?
): Int {
    var total = 0
    ZipInputStream(BufferedInputStream(inputStream, 65536)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            val shouldExtract = selectedNames == null || entry.name in selectedNames
            if (shouldExtract && !entry.isDirectory) {
                total++
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return total.coerceAtLeast(1)
}

private suspend fun extractApkWithProgressSync(
    context: Context,
    archive: FileNode,
    currentPath: String,
    baseOutDir: File,
    intoSubfolder: Boolean,
    selectedNames: Set<String>?,
    isCancelled: () -> Boolean,
    onProgress: suspend (Float, String) -> Unit
): Result<Pair<File, Int>> {
    val stem = archive.name
        .substringBeforeLast('.')
        .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        .ifBlank { "app_apk" }
    val destination = if (intoSubfolder) {
        File(baseOutDir, "${stem}_extracted")
    } else {
        baseOutDir
    }
    val createdSubfolder = intoSubfolder && !destination.exists()
    val createdFiles = mutableListOf<File>()

    return try {
        destination.mkdirs()
        val canonicalDest = destination.canonicalFile
        val shortName = archive.name.take(22)
        val statusPrefix = "Giải nén $shortName"

        if (isCancelled()) {
            throw CancellationException("Đã hủy giải nén tệp APK.")
        }
        onProgress(0f, "$statusPrefix • 0%")

        val totalEntries = openArchiveInputStream(context, archive, currentPath)?.use { countStream ->
            countApkEntriesSync(countStream, selectedNames)
        } ?: 1

        var extractedCount = 0
        var lastPct = -1
        val buf = ByteArray(65536)

        val stream = openArchiveInputStream(context, archive, currentPath)
            ?: throw IllegalStateException("Không tìm thấy luồng dữ liệu của tệp APK.")

        stream.use { raw ->
            ZipInputStream(BufferedInputStream(raw, 65536)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (isCancelled()) {
                        zis.closeEntry()
                        throw CancellationException("Đã hủy giải nén tệp APK.")
                    }
                    val shouldExtract = selectedNames == null || entry.name in selectedNames
                    if (shouldExtract) {
                        val target = File(canonicalDest, entry.name).canonicalFile
                        if (target.path.startsWith(canonicalDest.path + File.separator) || target.path == canonicalDest.path) {
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                if (!target.exists()) {
                                    createdFiles.add(target)
                                }
                                BufferedOutputStream(target.outputStream(), 65536).use { out ->
                                    while (true) {
                                        if (isCancelled()) {
                                            throw CancellationException("Đã hủy giải nén tệp APK.")
                                        }
                                        val n = zis.read(buf)
                                        if (n <= 0) break
                                        out.write(buf, 0, n)
                                    }
                                    out.flush()
                                }
                                extractedCount++
                                val ratio = (extractedCount.toFloat() / totalEntries.toFloat()).coerceIn(0f, 0.99f)
                                val pct = (ratio * 100f).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(ratio, "$statusPrefix • $pct%")
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        if (isCancelled()) {
            throw CancellationException("Đã hủy giải nén tệp APK.")
        }
        onProgress(1f, "$statusPrefix • 100%")
        Result.success(destination to extractedCount)
    } catch (e: CancellationException) {
        if (createdSubfolder) {
            runCatching { destination.deleteRecursively() }
        } else {
            createdFiles.forEach { partial ->
                runCatching { if (partial.exists()) partial.delete() }
            }
        }
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private suspend fun runApkExtractionWithProgress(
    context: Context,
    archive: FileNode,
    currentPath: String,
    intoSubfolder: Boolean,
    selectedNames: Set<String>?,
    isCancelled: () -> Boolean,
    onStart: () -> Unit,
    onProgress: (Float, String) -> Unit,
    onEndTask: () -> Unit,
    onFinish: (String, Boolean) -> Unit
) {
    val shortName = archive.name.take(22)
    onStart()
    onProgress(0f, "Giải nén $shortName • 0%")

    try {
        val baseDir = withContext(Dispatchers.IO) {
            resolveApkOutputBaseDir(context, archive, currentPath)
        }
        val result = withContext(Dispatchers.IO) {
            extractApkWithProgressSync(
                context = context,
                archive = archive,
                currentPath = currentPath,
                baseOutDir = baseDir,
                intoSubfolder = intoSubfolder,
                selectedNames = selectedNames,
                isCancelled = isCancelled,
                onProgress = { ratio, label ->
                    withContext(Dispatchers.Main) {
                        onProgress(ratio, label)
                    }
                }
            )
        }

        withContext(Dispatchers.Main) {
            onEndTask()
            result.fold(
                onSuccess = { (outFolder, count) ->
                    onFinish("Đã giải nén $count mục vào thư mục ${outFolder.name} (100%)", true)
                },
                onFailure = { err ->
                    if (err is CancellationException) {
                        onFinish("Đã hủy giải nén ${archive.name} và dọn dẹp dữ liệu dở.", true)
                    } else {
                        onFinish(err.localizedMessage ?: "Giải nén tệp APK thất bại.", false)
                    }
                }
            )
        }
    } finally {
        withContext(Dispatchers.Main) {
            onEndTask()
        }
    }
}

private fun guessMimeTypeFromName(fileName: String, kind: ItemKind? = null): String {
    val ext = getExtension(fileName).lowercase()
    when (ext) {
        "apk" -> return "application/vnd.android.package-archive"
        "iso" -> return "application/x-iso9660-image"
        "md", "markdown" -> return "text/markdown"
        "json" -> return "application/json"
        "csv" -> return "text/csv"
        "log", "txt" -> return "text/plain"
        "xml" -> return "application/xml"
        "html", "htm" -> return "text/html"
        "pdf" -> return "application/pdf"
        "epub" -> return "application/epub+zip"
        "zip" -> return "application/zip"
    }
    if (ext.isNotEmpty()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
    }
    return when (kind) {
        ItemKind.IMAGE -> "image/*"
        ItemKind.VIDEO -> "video/*"
        ItemKind.AUDIO -> "audio/*"
        ItemKind.DOC -> "text/plain"
        else -> "*/*"
    }
}

private fun resolveUriForExternalApp(
    context: Context,
    item: FileNode,
    currentPath: String = ""
): Uri? {
    val authority = "${context.packageName}.fileprovider"
    val raw = item.realFilePath?.trim().orEmpty()
    val shareFileName = buildShareFileName(item)

    if (raw.startsWith("content://")) {
        val parsed = Uri.parse(raw)
        val directFileUri = runCatching {
            context.contentResolver.openInputStream(parsed)?.use { input ->
                val shareDir = File(context.cacheDir, "external_open").apply { mkdirs() }
                val cachedCopy = File(shareDir, shareFileName)
                cachedCopy.outputStream().use { output -> input.copyTo(output) }
                FileProvider.getUriForFile(context, authority, cachedCopy)
            }
        }.getOrNull()
        return directFileUri ?: parsed
    }

    val existingFile = findLocalFile(item, currentPath)
    val targetFile = if (existingFile != null && existingFile.exists() && existingFile.isFile) {
        existingFile
    } else if (!item.isFolder && item.textContent != null) {
        val shareDir = File(context.cacheDir, "external_open").apply { mkdirs() }
        File(shareDir, buildShareFileName(item, "tai_lieu.txt")).apply {
            writeText(item.textContent, Charsets.UTF_8)
        }
    } else {
        null
    } ?: return null

    if (!targetFile.exists() || !targetFile.isFile) return null

    val directUri = runCatching {
        FileProvider.getUriForFile(context, authority, targetFile)
    }.getOrNull()
    if (directUri != null) return directUri

    val shareDir = File(context.cacheDir, "external_open").apply { mkdirs() }
    val cachedCopy = File(shareDir, shareFileName)
    return runCatching {
        targetFile.inputStream().use { input ->
            cachedCopy.outputStream().use { output -> input.copyTo(output) }
        }
        FileProvider.getUriForFile(context, authority, cachedCopy)
    }.getOrNull()
}

private fun openItemWithExternalApp(
    context: Context,
    item: FileNode,
    currentPath: String = "",
    onToast: (String) -> Unit
) {
    if (item.isFolder) {
        onToast("Thư mục không thể mở bằng ứng dụng ngoài.")
        return
    }

    val uri = resolveUriForExternalApp(
        context = context,
        item = item,
        currentPath = currentPath
    )
    if (uri == null) {
        onToast("Không tìm thấy tệp trên bộ nhớ hoặc không tạo được URI chia sẻ.")
        return
    }

    val mimeType = guessMimeTypeFromName(item.name, item.detectKind())
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val allAppsIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "*/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val chooserIntent = Intent.createChooser(viewIntent, "Mở \"${item.name}\" bằng").apply {
        putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(allAppsIntent))
    }

    try {
        context.startActivity(chooserIntent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent.createChooser(allAppsIntent, "Mở \"${item.name}\" bằng"))
        } catch (_: ActivityNotFoundException) {
            onToast("Không có ứng dụng nào trong máy hỗ trợ mở tệp này.")
        } catch (e: Exception) {
            onToast("Không thể mở tệp: ${e.localizedMessage ?: "Lỗi không xác định"}")
        }
    } catch (e: Exception) {
        onToast("Không thể mở tệp: ${e.localizedMessage ?: "Lỗi không xác định"}")
    }
}

private fun findLocalFile(node: FileNode, currentPath: String): File? {
    val candidates = linkedSetOf<File>()
    val rawPath = node.realFilePath?.trim().orEmpty()

    if (rawPath.isNotEmpty() && !rawPath.startsWith("content://")) {
        candidates.add(File(rawPath))
        if (rawPath.startsWith("/sdcard/")) {
            candidates.add(File(rawPath.replaceFirst("/sdcard/", "/storage/emulated/0/")))
        } else if (rawPath.startsWith("/storage/emulated/0/")) {
            candidates.add(File(rawPath.replaceFirst("/storage/emulated/0/", "/sdcard/")))
        }
    }

    if (currentPath.isNotBlank() && !currentPath.startsWith("content://")) {
        candidates.add(File(currentPath, node.name))
    }

    val mountRoots = listOf(File("/storage"), File("/mnt/media_rw"), File("/mnt"))
    for (root in mountRoots) {
        if (root.exists() && root.isDirectory) {
            root.listFiles()?.forEach { vol ->
                if (vol.isDirectory && vol.name !in setOf("emulated", "self", "runtime", "asec", "obb")) {
                    candidates.add(File(vol, node.name))
                    candidates.add(File(File(vol, "Download"), node.name))
                    candidates.add(File(File(vol, "DCIM"), node.name))
                    candidates.add(File(File(vol, "Documents"), node.name))
                    vol.listFiles()?.take(30)?.forEach { sub ->
                        if (sub.isDirectory) {
                            candidates.add(File(sub, node.name))
                        }
                    }
                }
            }
        }
    }

    val commonDirs = listOf(
        "/storage/emulated/0/Download",
        "/storage/emulated/0/DCIM/Screenshots",
        "/storage/emulated/0/DCIM/Camera",
        "/storage/emulated/0/Documents",
        "/storage/emulated/0"
    )
    for (dir in commonDirs) {
        candidates.add(File(dir, node.name))
    }

    return candidates.firstOrNull { file ->
        runCatching { file.exists() && file.isFile }.getOrDefault(false)
    }
}

private fun parsePdfPageHint(text: String?): Int? {
    if (text.isNullOrBlank()) return null
    val match = Regex("""(\d+)\s*trang""", RegexOption.IGNORE_CASE).find(text)
    val value = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
    return value.coerceAtLeast(1)
}

private fun extractEpubTextSync(context: Context, file: File): EpubExtractOutput {
    return try {
        val entries = linkedMapOf<String, String>()
        val tempRoot = File(context.cacheDir, "epub_verify").apply { mkdirs() }
        val canonicalRoot = tempRoot.canonicalFile

        ZipInputStream(file.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val lower = entry.name.lowercase()
                    if (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) {
                        val safeEntryFile = File(canonicalRoot, entry.name).canonicalFile
                        if (safeEntryFile.path.startsWith(canonicalRoot.path + File.separator)) {
                            val rawHtml = String(zis.readBytes(), Charsets.UTF_8)
                            val cleaned = htmlToReadableText(rawHtml)
                            if (cleaned.isNotBlank()) {
                                entries[entry.name] = cleaned
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (entries.isEmpty()) {
            EpubExtractOutput(
                text = "",
                chapterCount = 0,
                error = "Không tìm thấy nội dung chương văn bản trong tệp EPUB."
            )
        } else {
            val ordered = entries.entries.sortedBy { it.key.lowercase() }
            val combined = buildString {
                ordered.forEachIndexed { index, (name, body) ->
                    if (index > 0) append("\n\n────────────────────\n\n")
                    val shortTitle = name.substringAfterLast('/')
                    append("[$shortTitle]\n\n")
                    append(body)
                }
            }
            EpubExtractOutput(
                text = combined,
                chapterCount = ordered.size,
                error = null
            )
        }
    } catch (e: Exception) {
        EpubExtractOutput(
            text = "",
            chapterCount = 0,
            error = e.localizedMessage ?: "Không thể đọc tệp EPUB."
        )
    }
}

private fun htmlToReadableText(rawHtml: String): String {
    val withoutScripts = rawHtml
        .replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</(p|div|h[1-6]|li|tr|blockquote|section|article)>""", RegexOption.IGNORE_CASE), "\n\n")

    val plain = Html.fromHtml(withoutScripts, Html.FROM_HTML_MODE_LEGACY).toString()
    return plain
        .replace("\r\n", "\n")
        .replace(Regex("""[ \t]+"""), " ")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()
}

private fun renderPdfPageSync(
    file: File,
    pageIndexZeroBased: Int,
    fallbackPages: Int
): PdfPageRenderOutput {
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    try {
        pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        val total = renderer.pageCount.coerceAtLeast(1)
        val safeIdx = pageIndexZeroBased.coerceIn(0, total - 1)
        renderer.openPage(safeIdx).use { page ->
            val targetWidth = (page.width * 1.5f).toInt().coerceIn(1, 3072)
            val targetHeight = (page.height * 1.5f).toInt().coerceIn(1, 4096)
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return PdfPageRenderOutput(
                pageCount = total,
                bitmap = bitmap,
                error = null
            )
        }
    } catch (e: Exception) {
        return PdfPageRenderOutput(
            pageCount = fallbackPages.coerceAtLeast(1),
            bitmap = null,
            error = e.localizedMessage ?: "Không thể mở hoặc hiển thị tệp PDF."
        )
    } finally {
        try {
            renderer?.close()
        } catch (_: Exception) {
        }
        try {
            pfd?.close()
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun EpubViewerDialog(
    item: FileNode,
    epubFile: File?,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current

    var loading by remember(item.id, epubFile) { mutableStateOf(true) }
    var chapterCount by remember(item.id, epubFile) { mutableIntStateOf(0) }
    var extractedText by remember(item.id, epubFile) {
        mutableStateOf(item.textContent.orEmpty())
    }
    var errorText by remember(item.id, epubFile) { mutableStateOf<String?>(null) }

    var fontSize by remember { mutableIntStateOf(15) }
    var readingTheme by remember { mutableStateOf(PdfReadingTheme.DARK) }
    var showControls by remember { mutableStateOf(true) }

    fun nextReadingTheme(current: PdfReadingTheme): PdfReadingTheme {
        return when (current) {
            PdfReadingTheme.DARK -> PdfReadingTheme.WARM
            PdfReadingTheme.WARM -> PdfReadingTheme.LIGHT
            PdfReadingTheme.LIGHT -> PdfReadingTheme.DARK
        }
    }

    LaunchedEffect(item.id, epubFile) {
        loading = true
        errorText = null
        val target = epubFile
        if (target == null || !target.exists() || !target.isFile) {
            if (item.textContent.isNullOrBlank()) {
                errorText = "Không tìm thấy tệp EPUB trên thiết bị."
            } else {
                extractedText = item.textContent
            }
            loading = false
            return@LaunchedEffect
        }

        val out = withContext(Dispatchers.IO) {
            extractEpubTextSync(context, target)
        }
        chapterCount = out.chapterCount
        if (out.error != null && out.text.isBlank()) {
            errorText = out.error
        } else {
            extractedText = out.text
        }
        loading = false
    }

    val readerBg = when (readingTheme) {
        PdfReadingTheme.DARK -> Color(0xFF101318)
        PdfReadingTheme.WARM -> Color(0xFF231D14)
        PdfReadingTheme.LIGHT -> Color(0xFFF7F5EE)
    }
    val readerTextColor = when (readingTheme) {
        PdfReadingTheme.DARK -> Color(0xFFE6EAF0)
        PdfReadingTheme.WARM -> Color(0xFFF0E2C8)
        PdfReadingTheme.LIGHT -> Color(0xFF1A1C20)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            color = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = showControls) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Đóng",
                                tint = colors.text,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaText = if (chapterCount > 0) {
                                "${item.size} • $chapterCount phần"
                            } else {
                                item.size
                            }
                            Text(
                                text = metaText,
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        TextButton(
                            onClick = { fontSize = (fontSize - 1).coerceAtLeast(12) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("A-", fontSize = 11.5.sp)
                        }

                        TextButton(
                            onClick = { fontSize = (fontSize + 1).coerceAtMost(24) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("A+", fontSize = 11.5.sp)
                        }

                        FilledTonalButton(
                            onClick = { readingTheme = nextReadingTheme(readingTheme) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Contrast,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(readingTheme.label, fontSize = 11.5.sp)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(readerBg)
                        .pointerInput(item.id) {
                            detectTapGestures(
                                onTap = { showControls = !showControls }
                            )
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    contentAlignment = if (loading || errorText != null) Alignment.Center else Alignment.TopStart
                ) {
                    if (loading) {
                        CircularProgressIndicator()
                    } else if (errorText != null && extractedText.isBlank()) {
                        Text(
                            text = errorText.orEmpty(),
                            color = readerTextColor,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = extractedText.ifBlank { "Không có nội dung hiển thị." },
                            color = readerTextColor,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.55f).sp
                        )
                    }
                }

                AnimatedVisibility(visible = showControls) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText(item.name, extractedText))
                                onToast("Đã sao chép nội dung sách EPUB.")
                            },
                            enabled = extractedText.isNotBlank(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Sao chép", fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Đóng", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfViewerDialog(
    fileName: String,
    fileSize: String,
    pdfFile: File?,
    fallbackPages: Int = 1,
    onDismiss: () -> Unit
) {
    val colors = LocalExtendedColors.current
    val focusManager = LocalFocusManager.current
    val safeFallback = fallbackPages.coerceAtLeast(1)

    var pageNumber by remember(fileName, pdfFile) { mutableIntStateOf(1) }
    var totalPages by remember(fileName, pdfFile, safeFallback) { mutableIntStateOf(safeFallback) }
    var pageBitmap by remember(fileName, pdfFile) { mutableStateOf<Bitmap?>(null) }
    var errorText by remember(fileName, pdfFile) { mutableStateOf<String?>(null) }
    var loading by remember(fileName, pdfFile) { mutableStateOf(true) }

    var readingTheme by remember { mutableStateOf(PdfReadingTheme.DARK) }
    var showControls by remember { mutableStateOf(true) }

    var pageInput by remember(fileName, pdfFile) { mutableStateOf("1") }
    var sliderPosition by remember(fileName, pdfFile) { mutableFloatStateOf(1f) }
    var isScrubbing by remember(fileName, pdfFile) { mutableStateOf(false) }

    var zoomScale by remember(fileName, pageNumber) { mutableFloatStateOf(1f) }
    var panX by remember(fileName, pageNumber) { mutableFloatStateOf(0f) }
    var panY by remember(fileName, pageNumber) { mutableFloatStateOf(0f) }

    fun nextReadingTheme(current: PdfReadingTheme): PdfReadingTheme {
        return when (current) {
            PdfReadingTheme.DARK -> PdfReadingTheme.WARM
            PdfReadingTheme.WARM -> PdfReadingTheme.LIGHT
            PdfReadingTheme.LIGHT -> PdfReadingTheme.DARK
        }
    }

    fun jumpToPage(targetRaw: Int) {
        val clamped = targetRaw.coerceIn(1, totalPages.coerceAtLeast(1))
        pageInput = clamped.toString()
        if (!isScrubbing) {
            sliderPosition = clamped.toFloat()
        }
        if (clamped != pageNumber) {
            pageNumber = clamped
        }
    }

    fun submitPageInput() {
        val parsed = pageInput.trim().toIntOrNull()
        if (parsed != null) {
            jumpToPage(parsed)
        } else {
            pageInput = pageNumber.toString()
        }
        focusManager.clearFocus()
    }

    LaunchedEffect(pageNumber, totalPages, isScrubbing) {
        val safePage = pageNumber.coerceIn(1, totalPages.coerceAtLeast(1))
        pageInput = safePage.toString()
        if (!isScrubbing) {
            sliderPosition = safePage.toFloat()
        }
    }

    LaunchedEffect(pdfFile, pageNumber) {
        loading = true
        errorText = null
        val target = pdfFile
        if (target == null || !target.exists() || !target.isFile) {
            totalPages = safeFallback
            pageBitmap = null
            errorText = "Không tìm thấy tệp PDF trên bộ nhớ thiết bị."
            loading = false
            return@LaunchedEffect
        }

        val output = withContext(Dispatchers.IO) {
            renderPdfPageSync(
                file = target,
                pageIndexZeroBased = pageNumber - 1,
                fallbackPages = safeFallback
            )
        }
        val count = output.pageCount.coerceAtLeast(1)
        totalPages = count
        if (pageNumber > count) {
            pageNumber = count
            pageInput = count.toString()
            if (!isScrubbing) {
                sliderPosition = count.toFloat()
            }
        }
        pageBitmap = output.bitmap
        errorText = output.error
        loading = false
    }

    val canvasBgColor = when (readingTheme) {
        PdfReadingTheme.DARK -> Color(0xFF0E1013)
        PdfReadingTheme.WARM -> Color(0xFF231E16)
        PdfReadingTheme.LIGHT -> Color(0xFF1A1D22)
    }
    val pageTintFilter = when (readingTheme) {
        PdfReadingTheme.DARK -> ColorFilter.tint(Color(0xFFD8DCE3), blendMode = BlendMode.Multiply)
        PdfReadingTheme.WARM -> ColorFilter.tint(Color(0xFFF3E2C1), blendMode = BlendMode.Multiply)
        PdfReadingTheme.LIGHT -> null
    }
    val headerMeta = if (fileSize.isNotBlank()) {
        "$fileSize • $pageNumber/$totalPages"
    } else {
        "$pageNumber/$totalPages"
    }
    val displayedScrubPage = if (isScrubbing) {
        sliderPosition.roundToInt().coerceIn(1, totalPages.coerceAtLeast(1))
    } else {
        pageNumber
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            color = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = showControls) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Đóng",
                                tint = colors.text,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = fileName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = headerMeta,
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (zoomScale > 1f) {
                            TextButton(
                                onClick = {
                                    zoomScale = 1f
                                    panX = 0f
                                    panY = 0f
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("100%", fontSize = 11.5.sp)
                            }
                        }

                        FilledTonalButton(
                            onClick = { readingTheme = nextReadingTheme(readingTheme) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Contrast,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(readingTheme.label, fontSize = 11.5.sp)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(canvasBgColor)
                        .pointerInput(pageNumber) {
                            detectTapGestures(
                                onTap = { showControls = !showControls }
                            )
                        }
                        .pointerInput(pageNumber) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                                zoomScale = nextZoom
                                if (nextZoom > 1f) {
                                    panX += pan.x
                                    panY += pan.y
                                } else {
                                    panX = 0f
                                    panY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = pageBitmap
                    if (loading) {
                        CircularProgressIndicator()
                    } else if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "$fileName - Trang $pageNumber",
                            contentScale = ContentScale.Fit,
                            colorFilter = pageTintFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp)
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale,
                                    translationX = panX,
                                    translationY = panY
                                )
                        )
                    } else {
                        Text(
                            text = errorText ?: "Không thể hiển thị nội dung tệp PDF.",
                            color = Color.White,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showControls) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (totalPages > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "$displayedScrubPage",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.text
                                )
                                Slider(
                                    value = sliderPosition.coerceIn(1f, totalPages.toFloat()),
                                    onValueChange = { value ->
                                        isScrubbing = true
                                        sliderPosition = value
                                        pageInput = value.roundToInt().coerceIn(1, totalPages).toString()
                                    },
                                    onValueChangeFinished = {
                                        val target = sliderPosition.roundToInt().coerceIn(1, totalPages)
                                        isScrubbing = false
                                        jumpToPage(target)
                                    },
                                    valueRange = 1f..totalPages.toFloat(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(26.dp)
                                )
                                Text(
                                    text = "$totalPages",
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (pageNumber > 1) {
                                        jumpToPage(pageNumber - 1)
                                    }
                                },
                                enabled = pageNumber > 1,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text("Trước", fontSize = 12.sp)
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedTextField(
                                    value = pageInput,
                                    onValueChange = { raw ->
                                        pageInput = raw.filter { it.isDigit() }.take(6)
                                    },
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { submitPageInput() }
                                    ),
                                    modifier = Modifier
                                        .width(56.dp)
                                        .heightIn(min = 36.dp)
                                )
                                Text(
                                    text = "/ $totalPages",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.text
                                )
                                FilledTonalButton(
                                    onClick = { submitPageInput() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Đi", fontSize = 12.sp)
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    if (pageNumber < totalPages) {
                                        jumpToPage(pageNumber + 1)
                                    }
                                },
                                enabled = pageNumber < totalPages,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Sau", fontSize = 12.sp)
                                Spacer(Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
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
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        transformed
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
            val activeImage = imageBitmap
            if (kind == ItemKind.IMAGE && activeImage != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        bitmap = activeImage,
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
private fun DocumentViewerDialog(
    item: FileNode,
    onSaveText: (String) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current
    val ext = getExtension(item.name).ifBlank { "txt" }
    val initialText = remember(item.id, item.textContent) {
        item.textContent ?: item.notes.ifBlank { "Nội dung tài liệu ${item.name}." }
    }

    var tab by remember(item.id) { mutableStateOf("raw") }
    var fontSize by remember { mutableIntStateOf(13) }
    var lineNums by remember { mutableStateOf(true) }
    var searchQuery by remember(item.id) { mutableStateOf("") }
    var draft by remember(item.id, initialText) { mutableStateOf(initialText) }
    var readingTheme by remember { mutableStateOf(PdfReadingTheme.DARK) }
    var showControls by remember { mutableStateOf(true) }

    val activeContent = if (tab == "edit") draft else initialText
    val hitCount = remember(activeContent, searchQuery) {
        val term = searchQuery.trim()
        if (term.isEmpty()) 0
        else Regex(Regex.escape(term), RegexOption.IGNORE_CASE).findAll(activeContent).count()
    }

    fun nextReadingTheme(current: PdfReadingTheme): PdfReadingTheme {
        return when (current) {
            PdfReadingTheme.DARK -> PdfReadingTheme.WARM
            PdfReadingTheme.WARM -> PdfReadingTheme.LIGHT
            PdfReadingTheme.LIGHT -> PdfReadingTheme.DARK
        }
    }

    val readerBg = when (readingTheme) {
        PdfReadingTheme.DARK -> Color(0xFF101318)
        PdfReadingTheme.WARM -> Color(0xFF231D14)
        PdfReadingTheme.LIGHT -> Color(0xFFF7F5EE)
    }
    val readerTextColor = when (readingTheme) {
        PdfReadingTheme.DARK -> Color(0xFFE6EAF0)
        PdfReadingTheme.WARM -> Color(0xFFF0E2C8)
        PdfReadingTheme.LIGHT -> Color(0xFF1A1C20)
    }

    val subtitleText = buildString {
        append(ext.uppercase())
        if (item.size.isNotBlank()) append(" • ${item.size}")
        append(" • $hitCount khớp")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            color = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = showControls) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 38.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Đóng",
                                    tint = colors.text,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            FilledTonalButton(
                                onClick = { readingTheme = nextReadingTheme(readingTheme) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Contrast,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(readingTheme.label, fontSize = 11.5.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(selected = tab == "raw", onClick = { tab = "raw" }, label = { Text("Văn bản") })
                            FilterChip(selected = tab == "edit", onClick = { tab = "edit" }, label = { Text("Chỉnh sửa") })
                            FilterChip(selected = false, onClick = { fontSize = (fontSize - 1).coerceAtLeast(10) }, label = { Text("A-") })
                            FilterChip(selected = false, onClick = { fontSize = (fontSize + 1).coerceAtMost(22) }, label = { Text("A+") })
                            FilterChip(selected = lineNums, onClick = { lineNums = !lineNums }, label = { Text("Số dòng") })
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Tìm từ khóa trong tài liệu...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (tab == "edit") {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = LocalTextStyle.current.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.45f).sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    val lines = activeContent.lines()
                    val formatted = if (lineNums) {
                        lines.mapIndexed { idx, line -> "${(idx + 1).toString().padStart(3, ' ')}  $line" }.joinToString("\n")
                    } else activeContent

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(readerBg)
                            .pointerInput(item.id) {
                                detectTapGestures(
                                    onTap = { showControls = !showControls }
                                )
                            }
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Text(
                            text = formatted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.45f).sp,
                            color = readerTextColor
                        )
                    }
                }

                AnimatedVisibility(visible = showControls) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText(item.name, activeContent))
                                onToast("Đã sao chép nội dung tài liệu.")
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Sao chép", fontSize = 12.sp)
                        }
                        if (tab == "edit") {
                            Spacer(Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    onSaveText(draft)
                                    tab = "raw"
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Lưu thay đổi", fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Đóng", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveViewerDialog(
    archive: FileNode,
    currentPath: String,
    requiresPassword: Boolean,
    password: String,
    errorMessage: String?,
    isCancelled: () -> Boolean,
    onPasswordChange: (String) -> Unit,
    onExtract: (List<ArchiveEntryItem>, Boolean, Boolean, String) -> Unit,
    onBeginTask: (ArchiveTaskKind, String) -> Unit,
    onOperationProgress: (Float, String) -> Unit,
    onEndTask: () -> Unit,
    onRefreshStorage: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalExtendedColors.current
    val scope = rememberCoroutineScope()
    val isApk = remember(archive.name) {
        getExtension(archive.name).equals("apk", ignoreCase = true)
    }

    var loadedEntries by remember(archive.id, archive.archiveEntries) {
        mutableStateOf(archive.archiveEntries ?: emptyList())
    }
    var loadingEntries by remember(archive.id, isApk) {
        mutableStateOf(isApk && archive.archiveEntries.isNullOrEmpty())
    }
    var localLoadError by remember(archive.id) { mutableStateOf<String?>(null) }
    var extractingApk by remember(archive.id) { mutableStateOf(false) }
    var apkExtractProgress by remember(archive.id) { mutableStateOf<Float?>(null) }
    var apkExtractLabel by remember(archive.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(archive.id, currentPath, isApk) {
        if (isApk && archive.archiveEntries.isNullOrEmpty()) {
            loadingEntries = true
            localLoadError = null
            val res = withContext(Dispatchers.IO) {
                val stream = openArchiveInputStream(context, archive, currentPath)
                if (stream == null) {
                    ApkEntriesLoadOutput(
                        entries = emptyList(),
                        error = "Không thể mở tệp APK để đọc danh sách mục."
                    )
                } else {
                    stream.use { readApkEntriesSync(it) }
                }
            }
            loadedEntries = res.entries
            localLoadError = res.error
            loadingEntries = false
        }
    }

    var filterText by remember { mutableStateOf("") }
    var intoSubfolder by remember { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }
    var selectedNames by remember(archive.id, loadedEntries) {
        mutableStateOf(loadedEntries.map { it.name }.toSet())
    }

    val showPasswordField = requiresPassword ||
        password.isNotEmpty() ||
        (errorMessage?.contains("mật khẩu", ignoreCase = true) == true)

    val shown = loadedEntries.filter { filterText.isBlank() || it.name.contains(filterText, ignoreCase = true) }

    fun handleExtractAction(extractAll: Boolean) {
        val chosenEntries = if (extractAll) {
            loadedEntries
        } else {
            loadedEntries.filter { it.name in selectedNames }
        }

        if (isApk) {
            if (!extractAll && chosenEntries.isEmpty()) {
                onToast("Vui lòng chọn ít nhất một mục để giải nén.")
                return
            }
            extractingApk = true
            localLoadError = null
            apkExtractProgress = 0f
            apkExtractLabel = "Giải nén ${archive.name.take(22)} • 0%"

            scope.launch {
                runApkExtractionWithProgress(
                    context = context,
                    archive = archive,
                    currentPath = currentPath,
                    intoSubfolder = intoSubfolder,
                    selectedNames = if (extractAll) null else selectedNames,
                    isCancelled = isCancelled,
                    onStart = {
                        onBeginTask(ArchiveTaskKind.EXTRACT, archive.name)
                    },
                    onProgress = { ratio, label ->
                        apkExtractProgress = ratio
                        apkExtractLabel = label
                        onOperationProgress(ratio, label)
                    },
                    onEndTask = {
                        extractingApk = false
                        apkExtractProgress = null
                        apkExtractLabel = null
                        onEndTask()
                    },
                    onFinish = { message, ok ->
                        extractingApk = false
                        apkExtractProgress = null
                        apkExtractLabel = null
                        onEndTask()
                        if (ok && !isCancelled()) {
                            onRefreshStorage()
                            onToast(message)
                            onDismiss()
                        } else {
                            if (!ok) {
                                localLoadError = message
                            }
                            onToast(message)
                        }
                    }
                )
            }
        } else {
            onExtract(chosenEntries, intoSubfolder, extractAll, password)
        }
    }

    BaseModalCard(
        title = archive.name,
        subtitle = "${if (isApk) "Gói APK" else "Tệp nén"} • ${loadedEntries.size} mục • ${archive.size}${if (requiresPassword) " • Có mật khẩu" else ""}",
        onDismiss = onDismiss,
        footer = {
            OutlinedButton(
                onClick = { handleExtractAction(extractAll = false) },
                enabled = !loadingEntries && !extractingApk && loadedEntries.isNotEmpty()
            ) { Text("Giải nén mục chọn") }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = { handleExtractAction(extractAll = true) },
                enabled = !loadingEntries && !extractingApk && (loadedEntries.isNotEmpty() || showPasswordField)
            ) {
                val pctText = apkExtractProgress?.let { "${(it * 100f).toInt()}%" }
                Text(
                    if (extractingApk) {
                        if (pctText != null) "Đang giải nén $pctText" else "Đang giải nén..."
                    } else {
                        "Giải nén tất cả"
                    }
                )
            }
        }
    ) {
        val currentApkPct = apkExtractProgress
        if (currentApkPct != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = apkExtractLabel ?: "Đang giải nén...",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${(currentApkPct * 100f).toInt()}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.accentText
                        )
                    }
                    LinearProgressIndicator(
                        progress = { currentApkPct.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
        }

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

        val effectiveError = errorMessage ?: localLoadError
        if (!effectiveError.isNullOrBlank()) {
            Text(
                text = effectiveError,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error
            )
        }

        OutlinedTextField(
            value = filterText,
            onValueChange = { filterText = it },
            placeholder = { Text("Lọc mục bên trong ${if (isApk) "APK" else "tệp nén"}...") },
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

        if (loadingEntries) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Đang đọc cấu trúc tệp APK...", fontSize = 12.5.sp, color = colors.textSecondary)
            }
        } else {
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
}

@Composable
private fun CompressDialog(
    sourceId: String,
    targets: List<FileNode>,
    onConfirm: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("luu_tru_$sourceId") }
    val formats = listOf("zip", "iso", "tar", "tar.gz", "tgz", "7z", "rar")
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
                    false -> MaterialTheme.colorScheme.error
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
    onRestoreDemoData: () -> Unit,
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
            OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                Text("Xóa bộ nhớ đệm", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onRestoreDemoData()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Khôi phục mẫu", fontSize = 12.sp)
            }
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
