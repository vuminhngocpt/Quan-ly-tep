package com.vuminhngoc.quanlytep.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.SurfaceHolder
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.vuminhngoc.quanlytep.data.AudioPlayerController
import com.vuminhngoc.quanlytep.data.AxmlDecoder
import com.vuminhngoc.quanlytep.data.Azw3Reader
import com.vuminhngoc.quanlytep.data.FileDetailReader
import com.vuminhngoc.quanlytep.data.FtpRemoteSession
import com.vuminhngoc.quanlytep.data.RemoteSession
import com.vuminhngoc.quanlytep.data.SeedDataRepository
import com.vuminhngoc.quanlytep.data.SmbRemoteSession
import com.vuminhngoc.quanlytep.model.*
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import net.lingala.zip4j.progress.ProgressMonitor
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val PREFS_NAME = "quan_ly_tep_settings_prefs"
private const val KEY_THEME_MODE = "theme_mode"
private const val KEY_SORT_BY = "sort_by"
private const val KEY_SHOW_HIDDEN = "show_hidden"
private const val KEY_SHOW_SIZE = "show_size"
private const val KEY_COMPACT_MODE = "compact_mode"
private const val KEY_CONFIRM_DELETE = "confirm_delete"
private const val KEY_USE_REAL_STORAGE = "use_real_device_storage"

private const val ISO_SECTOR_SIZE = 2048
private const val MAX_TEXT_READ_BYTES = 4L * 1024L * 1024L

enum class ArchiveTaskKind {
    EXTRACT,
    COMPRESS
}

private class ArchiveTaskCancelledException : Exception("Tác vụ đã bị hủy.")

private data class IsoRawEntry(
    val relativePath: String,
    val isDirectory: Boolean,
    val extentLba: Long,
    val dataLength: Long
)

private fun isIsoName(name: String): Boolean =
    name.lowercase(Locale.ROOT).endsWith(".iso")

private fun getExtension(name: String): String {
    val idx = name.lastIndexOf('.')
    return if (idx >= 0 && idx < name.lastIndex) name.substring(idx + 1) else ""
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes < kb -> "$bytes B"
        bytes < mb -> String.format(Locale.US, "%.1f KB", bytes / kb)
        bytes < gb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        else -> String.format(Locale.US, "%.2f GB", bytes / gb)
    }
}

private fun parseSizeToBytes(sizeText: String): Long {
    val clean = sizeText.trim().uppercase(Locale.ROOT)
    if (clean.isEmpty() || clean == "—" || clean == "TỆP NÉN" || clean == "TỆP 7Z") return 0L
    val regex = Regex("""([\d.,]+)\s*(B|KB|MB|GB|TB)?""")
    val match = regex.find(clean) ?: return 0L
    val numStr = match.groupValues[1].replace(",", ".")
    val num = numStr.toDoubleOrNull() ?: return 0L
    val unit = match.groupValues[2]
    val mult = when (unit) {
        "KB" -> 1024.0
        "MB" -> 1024.0 * 1024.0
        "GB" -> 1024.0 * 1024.0 * 1024.0
        "TB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
        else -> 1.0
    }
    return (num * mult).toLong().coerceAtLeast(0L)
}

private fun todayShort(): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

private fun readLe32(buf: ByteArray, offset: Int): Long {
    if (offset + 4 > buf.size) return 0L
    return ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
}

private fun writeLe32(buf: ByteArray, offset: Int, value: Long) {
    if (offset + 4 > buf.size) return
    val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((value and 0xFFFFFFFFL).toInt()).array()
    System.arraycopy(b, 0, buf, offset, 4)
}

private fun writeBe32(buf: ByteArray, offset: Int, value: Long) {
    if (offset + 4 > buf.size) return
    val b = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt((value and 0xFFFFFFFFL).toInt()).array()
    System.arraycopy(b, 0, buf, offset, 4)
}

private fun writeLe16(buf: ByteArray, offset: Int, value: Int) {
    if (offset + 2 > buf.size) return
    val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort((value and 0xFFFF).toShort()).array()
    System.arraycopy(b, 0, buf, offset, 2)
}

private fun writeBe16(buf: ByteArray, offset: Int, value: Int) {
    if (offset + 2 > buf.size) return
    val b = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort((value and 0xFFFF).toShort()).array()
    System.arraycopy(b, 0, buf, offset, 2)
}

private fun cleanIsoIdentifier(rawId: String, isDir: Boolean): String {
    var s = rawId.substringBefore(';').trim()
    if (!isDir && s.endsWith(".")) {
        s = s.dropLast(1)
    }
    return s.replace('\\', '/').trim('/')
}

private fun parseIsoDirectoryRecords(
    raf: RandomAccessFile,
    startLba: Long,
    dirLength: Long,
    prefixPath: String,
    outEntries: MutableList<IsoRawEntry>,
    maxEntries: Int,
    visitedLbas: MutableSet<Long>,
    isCancelled: () -> Boolean = { false }
) {
    if (isCancelled()) return
    if (dirLength <= 0L || startLba <= 0L || !visitedLbas.add(startLba)) return
    val fileLen = runCatching { raf.length() }.getOrDefault(0L)
    val startOffset = startLba * ISO_SECTOR_SIZE
    if (startOffset < 0L || startOffset >= fileLen) return

    val safeLen = dirLength.coerceAtMost(fileLen - startOffset).coerceAtMost(16L * 1024L * 1024L).toInt()
    if (safeLen <= 0) return
    val buf = ByteArray(safeLen)
    raf.seek(startOffset)
    var totalRead = 0
    while (totalRead < safeLen) {
        if (isCancelled()) return
        val r = raf.read(buf, totalRead, safeLen - totalRead)
        if (r <= 0) break
        totalRead += r
    }

    var pos = 0
    while (pos < totalRead) {
        if (isCancelled()) return
        val recLen = buf[pos].toInt() and 0xFF
        if (recLen == 0) {
            val nextSector = ((pos / ISO_SECTOR_SIZE) + 1) * ISO_SECTOR_SIZE
            if (nextSector <= pos || nextSector >= totalRead) break
            pos = nextSector
            continue
        }
        if (pos + recLen > totalRead || pos + 33 > totalRead) break

        val extLba = readLe32(buf, pos + 2)
        val dataLen = readLe32(buf, pos + 10)
        val flags = buf[pos + 25].toInt() and 0xFF
        val nameLen = buf[pos + 32].toInt() and 0xFF
        val isDir = (flags and 0x02) != 0

        if (nameLen > 0 && pos + 33 + nameLen <= totalRead) {
            val firstByte = buf[pos + 33].toInt() and 0xFF
            val isSelfOrParent = (nameLen == 1 && (firstByte == 0x00 || firstByte == 0x01))
            if (!isSelfOrParent) {
                val rawName = String(buf, pos + 33, nameLen, StandardCharsets.ISO_8859_1)
                val cleanName = cleanIsoIdentifier(rawName, isDir)
                if (cleanName.isNotEmpty()) {
                    val relPath = if (prefixPath.isEmpty()) cleanName else "$prefixPath/$cleanName"
                    if (outEntries.size < maxEntries) {
                        outEntries.add(
                            IsoRawEntry(
                                relativePath = relPath,
                                isDirectory = isDir,
                                extentLba = extLba,
                                dataLength = dataLen
                            )
                        )
                    }
                    if (isDir && extLba > 0L && dataLen > 0L) {
                        parseIsoDirectoryRecords(
                            raf = raf,
                            startLba = extLba,
                            dirLength = dataLen,
                            prefixPath = relPath,
                            outEntries = outEntries,
                            maxEntries = maxEntries,
                            visitedLbas = visitedLbas,
                            isCancelled = isCancelled
                        )
                    }
                }
            }
        }
        pos += recLen
    }
}

private fun scanIsoRawEntries(isoFile: File, maxEntries: Int = 2000): Pair<List<IsoRawEntry>, String?> {
    if (!isoFile.exists() || !isoFile.isFile) {
        return emptyList<IsoRawEntry>() to "Không tìm thấy tệp ISO."
    }
    return runCatching {
        RandomAccessFile(isoFile, "r").use { raf ->
            val len = raf.length()
            val pvdOffset = 16L * ISO_SECTOR_SIZE
            if (len < pvdOffset + ISO_SECTOR_SIZE) {
                return@use emptyList<IsoRawEntry>() to "Tệp ISO quá nhỏ hoặc không hợp lệ."
            }

            val sector = ByteArray(ISO_SECTOR_SIZE)
            raf.seek(pvdOffset)
            raf.readFully(sector)

            val volType = sector[0].toInt() and 0xFF
            val stdId = String(sector, 1, 5, StandardCharsets.US_ASCII)
            if (volType != 1 || stdId != "CD001") {
                return@use emptyList<IsoRawEntry>() to "Tệp ISO không dùng chuẩn ISO-9660 (có thể là UDF/bootable)."
            }

            val rootLba = readLe32(sector, 156 + 2)
            val rootLen = readLe32(sector, 156 + 10)
            val entries = mutableListOf<IsoRawEntry>()
            parseIsoDirectoryRecords(
                raf = raf,
                startLba = rootLba,
                dirLength = rootLen,
                prefixPath = "",
                outEntries = entries,
                maxEntries = maxEntries,
                visitedLbas = mutableSetOf()
            )
            if (entries.isEmpty()) {
                emptyList<IsoRawEntry>() to "Không tìm thấy mục nào trong cấu trúc thư mục ISO."
            } else {
                entries to null
            }
        }
    }.getOrElse { e ->
        emptyList<IsoRawEntry>() to fitDisplayText("Lỗi đọc ISO: ${e.message ?: e.javaClass.simpleName}", 68)
    }
}

private fun fitDisplayText(raw: String, maxChars: Int = 36): String {
    val clean = raw.replace(Regex("""\s+"""), " ").trim()
    if (clean.length <= maxChars) return clean
    return clean.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
}

private fun loadPersistedSettings(context: Context?): AppSettings {
    val default = AppSettings()
    val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return default

    val themeMode = prefs.getString(KEY_THEME_MODE, null)?.let { raw ->
        ThemeMode.entries.firstOrNull { it.name == raw }
    } ?: default.themeMode

    val sortBy = prefs.getString(KEY_SORT_BY, null)?.let { raw ->
        SortOption.entries.firstOrNull { it.name == raw }
    } ?: default.sortBy

    return default.copy(
        themeMode = themeMode,
        sortBy = sortBy,
        showHidden = prefs.getBoolean(KEY_SHOW_HIDDEN, default.showHidden),
        showSize = prefs.getBoolean(KEY_SHOW_SIZE, default.showSize),
        compactMode = prefs.getBoolean(KEY_COMPACT_MODE, default.compactMode),
        confirmDelete = prefs.getBoolean(KEY_CONFIRM_DELETE, default.confirmDelete),
        useRealDeviceStorage = prefs.getBoolean(KEY_USE_REAL_STORAGE, default.useRealDeviceStorage)
    )
}

private fun persistSettings(context: Context?, settings: AppSettings) {
    val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
    prefs.edit()
        .putString(KEY_THEME_MODE, settings.themeMode.name)
        .putString(KEY_SORT_BY, settings.sortBy.name)
        .putBoolean(KEY_SHOW_HIDDEN, settings.showHidden)
        .putBoolean(KEY_SHOW_SIZE, settings.showSize)
        .putBoolean(KEY_COMPACT_MODE, settings.compactMode)
        .putBoolean(KEY_CONFIRM_DELETE, settings.confirmDelete)
        .putBoolean(KEY_USE_REAL_STORAGE, settings.useRealDeviceStorage)
        .apply()
}

data class FileManagerUiState(
    val source: StorageSource = StorageSource.DEVICE,
    val folderStack: List<FolderStep> = emptyList(),
    val history: List<HistoryEntry> = listOf(HistoryEntry(StorageSource.DEVICE, emptyList())),
    val historyIndex: Int = 0,
    val filter: FileFilter = FileFilter.ALL,
    val searchQuery: String = "",
    val viewMode: ViewMode = ViewMode.LIST,
    val selectMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val clipboard: ClipboardState? = null,
    val settings: AppSettings = AppSettings(),
    val storageMeta: Map<StorageSource, StorageMetadata> = SeedDataRepository.defaultMetadataMap(),
    val profiles: Map<StorageSource, List<NetworkProfile>> = SeedDataRepository.defaultProfilesMap(),
    val networkPasswords: Map<StorageSource, String> = emptyMap(),
    val connectedSources: Set<StorageSource> = emptySet(),
    val trees: Map<StorageSource, List<FileNode>> = SeedDataRepository.buildAllSeedTrees(),
    val toastMessage: String? = null,
    val operationProgress: Float? = null,
    val operationLabel: String? = null,
    val activeArchiveTaskKind: ArchiveTaskKind? = null,
    val activeArchiveTaskName: String? = null,
    val showCancelArchiveDialog: Boolean = false,
    val longPressTarget: FileNode? = null,
    val j2meEmulatorTarget: FileNode? = null,
    val showAllSourcesModal: Boolean = false,
    val createModalKind: String? = null,
    val infoModalTarget: FileNode? = null,
    val infoModalDetail: FileDetailInfo? = null,
    val mediaModalTarget: FileNode? = null,
    val isAudioPlaying: Boolean = false,
    val mediaPositionMs: Long = 0L,
    val mediaDurationMs: Long = 0L,
    val docModalTarget: FileNode? = null,
    val archiveModalTarget: FileNode? = null,
    val archiveRequiresPassword: Boolean = false,
    val archivePassword: String = "",
    val archiveErrorMessage: String? = null,
    val showCompressModal: Boolean = false,
    val showStorageManagerModal: Boolean = false,
    val networkModalSource: StorageSource? = null,
    val pendingDeleteIds: List<String> = emptyList(),
    val showSettingsModal: Boolean = false
) {
    val canGoBack: Boolean get() = historyIndex > 0
    val canGoForward: Boolean get() = historyIndex < history.lastIndex
    val canCancelActiveArchiveTask: Boolean
        get() = activeArchiveTaskKind != null && operationProgress != null

    fun currentMetadata(): StorageMetadata =
        storageMeta[source] ?: SeedDataRepository.defaultMetadataMap().getValue(source)

    fun currentPath(): String {
        val root = currentMetadata().path.trimEnd('/')
        if (folderStack.isEmpty()) return root
        return "$root/${folderStack.joinToString("/") { it.name }}"
    }

    fun currentRawItems(): List<FileNode> {
        if (settings.useRealDeviceStorage) {
            if (source in setOf(StorageSource.DEVICE, StorageSource.SD, StorageSource.OTG)) {
                val targetDir = File(currentPath())
                if (targetDir.exists() && targetDir.isDirectory) {
                    return SeedDataRepository.listRealAndroidDirectory(targetDir.absolutePath, settings.showHidden)
                }
            }
            if (source.isNetwork && source in connectedSources) {
                return trees[source].orEmpty()
            }
            return emptyList()
        }
        var list = trees[source].orEmpty()
        for (step in folderStack) {
            val folder = list.find { it.isFolder && (it.id == step.id || it.name == step.name) } ?: return emptyList()
            list = folder.children
        }
        return list
    }

    fun visibleSortedItems(): List<FileNode> {
        val raw = currentRawItems()
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val filtered = raw.filter { item ->
            if (!settings.showHidden && item.name.startsWith(".")) return@filter false
            if (filter != FileFilter.ALL) {
                val expected = when (filter) {
                    FileFilter.FOLDER -> ItemKind.FOLDER
                    FileFilter.IMAGE -> ItemKind.IMAGE
                    FileFilter.VIDEO -> ItemKind.VIDEO
                    FileFilter.AUDIO -> ItemKind.AUDIO
                    FileFilter.DOC -> ItemKind.DOC
                    FileFilter.ARCHIVE -> ItemKind.ARCHIVE
                    FileFilter.ALL -> item.detectKind()
                }
                if (item.detectKind() != expected) return@filter false
            }
            if (q.isNotEmpty()) {
                val hitName = item.name.lowercase(Locale.ROOT).contains(q)
                val hitNotes = item.notes.lowercase(Locale.ROOT).contains(q)
                if (!hitName && !hitNotes) return@filter false
            }
            true
        }
        return when (settings.sortBy) {
            SortOption.TYPE -> filtered.sortedWith(
                compareBy<FileNode> { !it.isFolder }.thenBy { it.name.lowercase(Locale.ROOT) }
            )
            SortOption.DATE -> filtered.sortedByDescending { it.modified }
            SortOption.NAME -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
    }
}

private data class ZipScanResult(
    val entries: List<ArchiveEntryItem>,
    val isEncrypted: Boolean,
    val errorMessage: String? = null
)

private data class ZipExtractOutcome(
    val extractedCount: Int,
    val skippedErrorCount: Int,
    val lastErrorMessage: String? = null,
    val wrongPassword: Boolean = false,
    val cancelled: Boolean = false
)

class FileManagerViewModel(private val appContext: Context? = null) {
    private val initialSettings = loadPersistedSettings(appContext)

    var uiState by mutableStateOf(
        FileManagerUiState(
            settings = initialSettings,
            storageMeta = SeedDataRepository.defaultMetadataMap(appContext)
        )
    )
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val archiveEntriesCache = ConcurrentHashMap<String, List<ArchiveEntryItem>>()
    private val archiveEncryptedCache = ConcurrentHashMap<String, Boolean>()
    private val audioPlayer = AudioPlayerController(appContext)

    private var activeRemoteSource: StorageSource? = null
    private var activeRemoteSession: RemoteSession? = null

    private val archiveCancelFlag = AtomicBoolean(false)
    @Volatile
    private var isArchiveTaskRunning = false
    @Volatile
    private var archiveTaskGeneration = 0L
    @Volatile
    private var activeArchiveThread: Thread? = null
    @Volatile
    private var activeArchiveCreatedSubdir: File? = null
    @Volatile
    private var activeArchiveOutputFile: File? = null
    @Volatile
    private var activeArchiveTempDir: File? = null

    private fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    fun openJavaEmulator(item: FileNode) {
        if (!item.name.endsWith(".jar", ignoreCase = true)) {
            showToast("Chỉ hỗ trợ giả lập Java cho tệp .jar.")
            return
        }
        val resolved = resolveTargetFileForItem(item)
        val finalPath = if (resolved.exists()) {
            resolved.absolutePath
        } else {
            item.realFilePath?.takeIf { it.isNotBlank() } ?: resolved.absolutePath
        }
        uiState = uiState.copy(
            longPressTarget = null,
            j2meEmulatorTarget = item.copy(realFilePath = finalPath)
        )
    }

    fun closeJavaEmulator() {
        uiState = uiState.copy(j2meEmulatorTarget = null)
    }

    internal fun beginArchiveTask(
        kind: ArchiveTaskKind,
        displayName: String,
        createdSubdir: File? = null,
        outputFile: File? = null,
        tempDir: File? = null
    ) {
        archiveCancelFlag.set(false)
        isArchiveTaskRunning = true
        val gen = ++archiveTaskGeneration
        activeArchiveThread = Thread.currentThread()
        activeArchiveCreatedSubdir = createdSubdir
        activeArchiveOutputFile = outputFile
        activeArchiveTempDir = tempDir
        runOnMain {
            if (isArchiveTaskRunning && archiveTaskGeneration == gen && !archiveCancelFlag.get()) {
                uiState = uiState.copy(
                    activeArchiveTaskKind = kind,
                    activeArchiveTaskName = fitDisplayText(displayName, 32),
                    showCancelArchiveDialog = false
                )
            }
        }
    }

    internal fun isArchiveTaskCancelled(): Boolean =
        archiveCancelFlag.get() || Thread.currentThread().isInterrupted

    internal fun endArchiveTask() {
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        finishArchiveTaskState()
        runOnMain {
            uiState = uiState.copy(
                operationProgress = null,
                operationLabel = null,
                activeArchiveTaskKind = null,
                activeArchiveTaskName = null,
                showCancelArchiveDialog = false
            )
        }
    }

    private fun checkArchiveCancelled() {
        if (isArchiveTaskCancelled()) {
            throw ArchiveTaskCancelledException()
        }
    }

    private fun cleanupPartialArchiveArtifacts() {
        val createdSubdir = activeArchiveCreatedSubdir
        val outputFile = activeArchiveOutputFile
        val tempDir = activeArchiveTempDir

        activeArchiveCreatedSubdir = null
        activeArchiveOutputFile = null
        activeArchiveTempDir = null

        if (createdSubdir != null) {
            runCatching { if (createdSubdir.exists()) createdSubdir.deleteRecursively() }
        }
        if (outputFile != null) {
            runCatching { if (outputFile.exists()) outputFile.deleteRecursively() }
        }
        if (tempDir != null) {
            runCatching { if (tempDir.exists()) tempDir.deleteRecursively() }
        }
    }

    private fun finishArchiveTaskState() {
        activeArchiveThread = null
        archiveCancelFlag.set(false)
        activeArchiveCreatedSubdir = null
        activeArchiveOutputFile = null
        activeArchiveTempDir = null
    }

    fun requestCancelArchiveTask() {
        if (!uiState.canCancelActiveArchiveTask) return
        uiState = uiState.copy(showCancelArchiveDialog = true)
    }

    fun dismissCancelArchiveDialog() {
        uiState = uiState.copy(showCancelArchiveDialog = false)
    }

    fun confirmCancelArchiveTask() {
        val kind = uiState.activeArchiveTaskKind ?: run {
            uiState = uiState.copy(showCancelArchiveDialog = false)
            return
        }
        val taskLabel = if (kind == ArchiveTaskKind.EXTRACT) "giải nén" else "nén"
        val targetSource = uiState.source
        val isRealLocal = isRealLocalSource()

        archiveCancelFlag.set(true)
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        val runningThread = activeArchiveThread
        runCatching { runningThread?.interrupt() }

        uiState = uiState.copy(
            showCancelArchiveDialog = false,
            operationProgress = null,
            operationLabel = null,
            activeArchiveTaskKind = null,
            activeArchiveTaskName = null,
            toastMessage = "Đang hủy tác vụ $taskLabel..."
        )

        Thread {
            var waitCount = 0
            while (activeArchiveThread != null && waitCount < 40) {
                try {
                    Thread.sleep(50L)
                } catch (_: InterruptedException) {
                    break
                }
                waitCount++
            }
            cleanupPartialArchiveArtifacts()
            mainHandler.post {
                uiState = uiState.copy(
                    operationProgress = null,
                    operationLabel = null,
                    activeArchiveTaskKind = null,
                    activeArchiveTaskName = null,
                    showCancelArchiveDialog = false,
                    toastMessage = "Đã hủy tác vụ $taskLabel."
                )
                if (isRealLocal) {
                    refreshRealStorageMetadata(targetSource)
                }
            }
        }.start()
    }

    private fun closeActiveRemoteSession() {
        val session = activeRemoteSession
        activeRemoteSession = null
        activeRemoteSource = null
        if (session != null) {
            Thread { runCatching { session.close() } }.start()
        }
    }

    private fun buildRemoteSession(
        source: StorageSource,
        host: String,
        path: String,
        port: Int,
        mode: String,
        user: String,
        encoding: String,
        password: String
    ): Pair<RemoteSession?, Pair<Boolean, String>> {
        return when (source) {
            StorageSource.FTP -> {
                val passive = !mode.contains("active", ignoreCase = true)
                val ftp = FtpRemoteSession(
                    host = host,
                    port = port,
                    user = user,
                    password = password,
                    passiveMode = passive,
                    encoding = encoding
                )
                val status = ftp.connectAndLogin()
                if (status.first) ftp to status else {
                    ftp.close()
                    null to status
                }
            }
            StorageSource.SMB, StorageSource.NAS -> {
                val smb = SmbRemoteSession(
                    host = host,
                    port = port,
                    rawShareOrPath = path,
                    user = user,
                    password = password
                )
                val status = smb.connectAndAuthenticate()
                if (status.first) smb to status else {
                    smb.close()
                    null to status
                }
            }
            else -> null to (false to "Nguồn ${source.label} không hỗ trợ kết nối mạng từ xa.")
        }
    }

    private val audioTicker = object : Runnable {
        override fun run() {
            if (audioPlayer.isPlaying() && uiState.mediaModalTarget != null) {
                uiState = uiState.copy(
                    isAudioPlaying = true,
                    mediaPositionMs = audioPlayer.currentPositionMs()
                )
                mainHandler.postDelayed(this, 400L)
            } else {
                uiState = uiState.copy(isAudioPlaying = false)
            }
        }
    }

    init {
        refreshRealStorageMetadata(StorageSource.DEVICE)
        refreshRealStorageMetadata(StorageSource.SD)
        refreshRealStorageMetadata(StorageSource.OTG)
        refreshRealStorageMetadata(StorageSource.NAS)
        refreshRealStorageMetadata(StorageSource.SMB)
        refreshRealStorageMetadata(StorageSource.FTP)
    }

    private fun startAudioTicker() {
        mainHandler.removeCallbacks(audioTicker)
        mainHandler.postDelayed(audioTicker, 400L)
    }

    private fun stopAudioTicker() {
        mainHandler.removeCallbacks(audioTicker)
    }

    fun formatMediaTime(ms: Long): String = audioPlayer.formatDuration(ms)

    fun attachMediaSurface(holder: SurfaceHolder?) {
        audioPlayer.attachSurfaceHolder(holder)
    }

    fun setVideoSizeListener(listener: ((width: Int, height: Int) -> Unit)?) {
        audioPlayer.setOnVideoSizeChangedListener(listener)
    }

    private fun prepareMediaModal(item: FileNode) {
        audioPlayer.stopAndRelease()
        stopAudioTicker()

        val initialDurationMs = if (item.detectKind() in setOf(ItemKind.AUDIO, ItemKind.VIDEO)) {
            val raw = item.realFilePath?.takeIf { it.isNotBlank() }
            if (raw != null && raw.startsWith("content://")) {
                audioPlayer.readDurationMs(Uri.parse(raw))
            } else {
                val mediaFile = audioPlayer.resolveAudioFile(raw, uiState.currentPath(), item.name)
                mediaFile?.let { audioPlayer.readDurationMs(it) } ?: 0L
            }
        } else {
            0L
        }

        uiState = uiState.copy(
            mediaModalTarget = item,
            isAudioPlaying = false,
            mediaPositionMs = 0L,
            mediaDurationMs = initialDurationMs
        )
    }

    fun toggleAudioPlayback() {
        val target = uiState.mediaModalTarget ?: return
        if (target.detectKind() !in setOf(ItemKind.AUDIO, ItemKind.VIDEO)) return

        val rawPath = target.realFilePath?.takeIf { it.isNotBlank() }
        val currentCurPath = uiState.currentPath()
        val onResult: (Boolean, Long, Long, String?) -> Unit = { playing, posMs, durMs, error ->
            mainHandler.post {
                if (error != null) {
                    stopAudioTicker()
                    uiState = uiState.copy(
                        isAudioPlaying = false,
                        mediaPositionMs = 0L,
                        toastMessage = fitDisplayText(error, 72)
                    )
                } else {
                    val resolvedDur = if (durMs > 0L) durMs else uiState.mediaDurationMs
                    uiState = uiState.copy(
                        isAudioPlaying = playing,
                        mediaPositionMs = posMs,
                        mediaDurationMs = resolvedDur
                    )
                    if (playing) {
                        startAudioTicker()
                    } else {
                        stopAudioTicker()
                    }
                }
            }
        }

        if (rawPath != null && rawPath.startsWith("content://")) {
            audioPlayer.togglePlayUri(Uri.parse(rawPath), onResult)
            return
        }

        val mediaFile = audioPlayer.resolveAudioFile(rawPath, currentCurPath, target.name)
        if (mediaFile == null || !mediaFile.exists()) {
            showToast("Không tìm thấy tệp: ${fitDisplayText(target.name, 26)}")
            return
        }

        audioPlayer.togglePlayFile(mediaFile, onResult)
    }

    fun seekAudioTo(positionMs: Long) {
        if (uiState.mediaModalTarget?.detectKind() !in setOf(ItemKind.AUDIO, ItemKind.VIDEO)) return
        val clamped = audioPlayer.seekTo(positionMs)
        uiState = uiState.copy(mediaPositionMs = clamped)
    }

    fun releasePlayer() {
        archiveCancelFlag.set(true)
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        runCatching { activeArchiveThread?.interrupt() }
        closeActiveRemoteSession()
        mainHandler.removeCallbacksAndMessages(null)
        stopAudioTicker()
        audioPlayer.setOnVideoSizeChangedListener(null)
        audioPlayer.attachSurfaceHolder(null)
        audioPlayer.stopAndRelease()
        uiState = uiState.copy(
            isAudioPlaying = false,
            mediaPositionMs = 0L,
            mediaDurationMs = 0L
        )
    }

    private fun archiveCacheKey(file: File): String =
        "${file.absolutePath}_${file.lastModified()}_${file.length()}"

    fun updateOperationProgress(fraction: Float, label: String) {
        val clamped = fraction.coerceIn(0f, 1f)
        val shortLabel = fitDisplayText(label, 38)
        runOnMain {
            if (isArchiveTaskRunning && !archiveCancelFlag.get()) {
                uiState = uiState.copy(
                    operationProgress = clamped,
                    operationLabel = shortLabel
                )
            }
        }
    }

    fun clearOperationProgress() {
        endArchiveTask()
    }

    private fun postProgress(fraction: Float, prefix: String) {
        val gen = archiveTaskGeneration
        if (!isArchiveTaskRunning || isArchiveTaskCancelled()) return
        val clamped = fraction.coerceIn(0f, 0.99f)
        val percent = (clamped * 100f).toInt().coerceIn(0, 99)
        val shortPrefix = fitDisplayText(prefix, 28)
        mainHandler.post {
            if (isArchiveTaskRunning && archiveTaskGeneration == gen && !archiveCancelFlag.get()) {
                uiState = uiState.copy(
                    operationProgress = clamped,
                    operationLabel = "$shortPrefix • $percent%",
                    toastMessage = "$shortPrefix ($percent%)"
                )
            }
        }
    }

    private fun isRealLocalSource(): Boolean =
        uiState.settings.useRealDeviceStorage &&
            uiState.source in setOf(StorageSource.DEVICE, StorageSource.SD, StorageSource.OTG)

    private fun resolveRealStoragePath(source: StorageSource, fallbackPath: String): String {
        val resolvedByRepo = SeedDataRepository.resolveSourcePath(source, appContext)
        if (resolvedByRepo.isNotBlank() && File(resolvedByRepo).exists()) {
            if (source == StorageSource.OTG) {
                val sdPath = SeedDataRepository.resolveSourcePath(StorageSource.SD, appContext)
                if (resolvedByRepo != sdPath) {
                    return resolvedByRepo
                }
            } else {
                return resolvedByRepo
            }
        }

        return when (source) {
            StorageSource.DEVICE -> if (File(fallbackPath).exists()) fallbackPath else StorageSource.DEVICE.defaultPath
            StorageSource.SD -> {
                val mountedVolumes = SeedDataRepository.findMountedRemovableVolumes(appContext)
                mountedVolumes.firstOrNull()?.absolutePath
                    ?: if (File(fallbackPath).exists()) fallbackPath else StorageSource.SD.defaultPath
            }
            StorageSource.OTG -> StorageSource.OTG.defaultPath
            else -> if (File(fallbackPath).exists()) fallbackPath else source.defaultPath
        }
    }

    private fun buildPathFromParts(source: StorageSource, stack: List<FolderStep>): String {
        val meta = uiState.storageMeta[source] ?: SeedDataRepository.defaultMetadataMap(appContext).getValue(source)
        val root = resolveRealStoragePath(source, meta.path).trimEnd('/')
        if (stack.isEmpty()) return root
        return "$root/${stack.joinToString("/") { it.name }}"
    }

    private fun stripMockHardwareBadge(meta: StorageMetadata, source: StorageSource): StorageMetadata {
        val cleanShortTag = if (
            meta.shortTag.contains("UFS", ignoreCase = true) ||
            meta.shortTag.contains("eMMC", ignoreCase = true) ||
            meta.shortTag.contains("NVMe", ignoreCase = true)
        ) {
            source.label
        } else {
            fitDisplayText(meta.shortTag.ifBlank { source.label }, 24)
        }
        return meta.copy(shortTag = cleanShortTag)
    }

    fun refreshRealStorageMetadata(targetSource: StorageSource = uiState.source) {
        if (!uiState.settings.useRealDeviceStorage) return

        val rawBaseMeta = uiState.storageMeta[targetSource]
            ?: SeedDataRepository.defaultMetadataMap(appContext).getValue(targetSource)
        val baseMeta = stripMockHardwareBadge(rawBaseMeta, targetSource)

        if (targetSource !in setOf(StorageSource.DEVICE, StorageSource.SD, StorageSource.OTG)) {
            uiState = uiState.copy(
                storageMeta = uiState.storageMeta + (
                    targetSource to baseMeta.copy(
                        usedBytes = 0L,
                        totalBytes = 0L
                    )
                )
            )
            return
        }

        val resolvedPath = resolveRealStoragePath(targetSource, baseMeta.path)
        val dir = File(resolvedPath)

        if (!dir.exists() || !dir.isDirectory) {
            val updated = baseMeta.copy(
                path = resolvedPath,
                usedBytes = 0L,
                totalBytes = 0L
            )
            uiState = uiState.copy(
                storageMeta = uiState.storageMeta + (targetSource to updated)
            )
            return
        }

        try {
            val stat = StatFs(dir.absolutePath)
            val total = stat.totalBytes
            val available = stat.availableBytes
            if (total > 0L && available in 0L..total) {
                val updated = baseMeta.copy(
                    path = resolvedPath,
                    usedBytes = total - available,
                    totalBytes = total
                )
                uiState = uiState.copy(
                    storageMeta = uiState.storageMeta + (targetSource to updated)
                )
            } else {
                uiState = uiState.copy(
                    storageMeta = uiState.storageMeta + (
                        targetSource to baseMeta.copy(path = resolvedPath)
                    )
                )
            }
        } catch (_: Exception) {
            uiState = uiState.copy(
                storageMeta = uiState.storageMeta + (
                    targetSource to baseMeta.copy(path = resolvedPath)
                )
            )
        }
    }

    fun showToast(msg: String) {
        uiState = uiState.copy(toastMessage = fitDisplayText(msg, 76))
    }

    fun clearToast() {
        uiState = uiState.copy(toastMessage = null)
    }

    fun setSource(source: StorageSource, recordHistory: Boolean = true) {
        if (activeRemoteSource != null && activeRemoteSource != source) {
            closeActiveRemoteSession()
        }

        val baseHist = if (recordHistory) {
            val sub = uiState.history.take(uiState.historyIndex + 1)
            val snap = HistoryEntry(source, emptyList())
            if (sub.lastOrNull() == snap) sub else sub + snap
        } else uiState.history

        uiState = uiState.copy(
            source = source,
            folderStack = emptyList(),
            selectedIds = emptySet(),
            selectMode = false,
            history = baseHist,
            historyIndex = baseHist.lastIndex
        )
        refreshRealStorageMetadata(source)
    }

    fun goHistory(delta: Int) {
        val nextIdx = uiState.historyIndex + delta
        if (nextIdx !in uiState.history.indices) return
        val entry = uiState.history[nextIdx]
        if (activeRemoteSource != null && activeRemoteSource != entry.source) {
            closeActiveRemoteSession()
        }
        uiState = uiState.copy(
            source = entry.source,
            folderStack = entry.folderStack,
            historyIndex = nextIdx,
            selectedIds = emptySet(),
            selectMode = false
        )
        refreshRealStorageMetadata(entry.source)
    }

    fun navigateCrumb(index: Int) {
        val nextStack = if (index < 0) emptyList() else uiState.folderStack.take(index + 1)
        val sub = uiState.history.take(uiState.historyIndex + 1)
        val snap = HistoryEntry(uiState.source, nextStack)
        val nextHist = if (sub.lastOrNull() == snap) sub else sub + snap
        uiState = uiState.copy(
            folderStack = nextStack,
            history = nextHist,
            historyIndex = nextHist.lastIndex,
            selectedIds = emptySet(),
            selectMode = false
        )
    }

    fun setFilter(filter: FileFilter) {
        uiState = uiState.copy(filter = filter)
    }

    fun setSearchQuery(query: String) {
        uiState = uiState.copy(searchQuery = query)
    }

    fun toggleViewMode() {
        val next = if (uiState.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        uiState = uiState.copy(
            viewMode = next,
            toastMessage = if (next == ViewMode.GRID) "Chế độ lưới" else "Chế độ danh sách"
        )
    }

    fun updateArchivePassword(password: String) {
        uiState = uiState.copy(
            archivePassword = password,
            archiveErrorMessage = null
        )
    }

    private fun isZipLikeName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".xapk") || lower.endsWith(".apks")
    }

    private fun resolveArchiveFile(item: FileNode): File? {
        val candidates = mutableListOf<File>()
        item.realFilePath?.takeIf { it.isNotBlank() }?.let { rawPath ->
            candidates.add(File(rawPath))
            if (rawPath.startsWith("/sdcard/")) {
                candidates.add(File(rawPath.replaceFirst("/sdcard/", "/storage/emulated/0/")))
            }
        }

        val curDir = File(uiState.currentPath())
        candidates.add(File(curDir, item.name))

        uiState.storageMeta[uiState.source]?.path?.takeIf { it.isNotBlank() }?.let { metaRoot ->
            candidates.add(File(metaRoot, item.name))
        }

        candidates.firstOrNull { it.exists() && it.isFile }?.let { return it }

        fun findInDir(dir: File, maxDepth: Int): File? {
            if (!dir.exists() || !dir.isDirectory || maxDepth < 0) return null
            val children = dir.listFiles() ?: return null
            children.firstOrNull { f ->
                f.isFile && f.name.equals(item.name, ignoreCase = true)
            }?.let { return it }
            if (maxDepth == 0) return null
            for (sub in children) {
                if (sub.isDirectory) {
                    findInDir(sub, maxDepth - 1)?.let { return it }
                }
            }
            return null
        }

        findInDir(curDir, maxDepth = 1)?.let { return it }

        val rootPath = resolveRealStoragePath(uiState.source, uiState.currentMetadata().path)
        return findInDir(File(rootPath), maxDepth = 2)
    }

    private fun isTarGzipName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".tar.gz") || lower.endsWith(".tgz")
    }

    private fun openTarStream(tarFile: File, isGzip: Boolean): InputStream {
        val fis = BufferedInputStream(FileInputStream(tarFile), 65536)
        return if (isGzip) BufferedInputStream(GZIPInputStream(fis), 65536) else fis
    }

    private fun scanZipFile(zipFile: File, maxEntries: Int = 1500): ZipScanResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            return ZipScanResult(emptyList(), false, "Không tìm thấy tệp ZIP/APK.")
        }
        val key = archiveCacheKey(zipFile)
        val cachedEntries = archiveEntriesCache[key]
        val cachedEncrypted = archiveEncryptedCache[key]
        if (cachedEntries != null && cachedEncrypted != null) {
            return ZipScanResult(cachedEntries, cachedEncrypted)
        }

        return try {
            val zf = Zip4jFile(zipFile)
            val headers = zf.fileHeaders.orEmpty()
            var hasEncryptedEntry = false
            val result = mutableListOf<ArchiveEntryItem>()

            for (header in headers) {
                if (header.isEncrypted) {
                    hasEncryptedEntry = true
                }
                if (result.size >= maxEntries) continue
                val cleanName = header.fileName.replace('\\', '/').trim('/')
                if (cleanName.isNotEmpty()) {
                    val sizeText = if (header.isDirectory) {
                        ""
                    } else if (header.uncompressedSize >= 0L) {
                        formatSize(header.uncompressedSize)
                    } else {
                        "Tệp nén"
                    }
                    result.add(
                        ArchiveEntryItem(
                            name = cleanName,
                            size = sizeText,
                            isFolder = header.isDirectory
                        )
                    )
                }
            }

            if (result.isNotEmpty()) {
                archiveEntriesCache[key] = result
                archiveEncryptedCache[key] = hasEncryptedEntry
            }
            ZipScanResult(
                entries = result,
                isEncrypted = hasEncryptedEntry,
                errorMessage = if (result.isEmpty()) "Tệp nén trống hoặc không hợp lệ." else null
            )
        } catch (ze: ZipException) {
            ZipScanResult(
                entries = emptyList(),
                isEncrypted = false,
                errorMessage = fitDisplayText("Không đọc được gói nén: ${ze.message ?: "tệp hỏng"}", 68)
            )
        } catch (e: Exception) {
            ZipScanResult(
                entries = emptyList(),
                isEncrypted = false,
                errorMessage = fitDisplayText("Lỗi đọc nén: ${e.message ?: e.javaClass.simpleName}", 68)
            )
        }
    }

    private fun scanIsoArchive(isoFile: File): ZipScanResult {
        if (!isoFile.exists() || !isoFile.isFile) {
            return ZipScanResult(emptyList(), false, "Không tìm thấy tệp ISO.")
        }
        val key = archiveCacheKey(isoFile)
        archiveEntriesCache[key]?.let { return ZipScanResult(it, false) }

        val (rawEntries, err) = scanIsoRawEntries(isoFile)
        val uiEntries = rawEntries.map { raw ->
            ArchiveEntryItem(
                name = raw.relativePath,
                size = if (raw.isDirectory) "" else formatSize(raw.dataLength.coerceAtLeast(0L)),
                isFolder = raw.isDirectory
            )
        }
        if (uiEntries.isNotEmpty()) {
            archiveEntriesCache[key] = uiEntries
        }
        return ZipScanResult(
            entries = uiEntries,
            isEncrypted = false,
            errorMessage = err
        )
    }

    private fun extractIsoFileWithProgress(
        isoFile: File,
        baseDir: File,
        selectedNames: Set<String>,
        extractAll: Boolean,
        onProgress: (Float) -> Unit
    ): Int {
        checkArchiveCancelled()
        val (rawEntries, _) = scanIsoRawEntries(isoFile, maxEntries = 10_000)
        checkArchiveCancelled()

        val targets = rawEntries.filter { entry ->
            val clean = entry.relativePath.replace('\\', '/').trim('/')
            clean.isNotEmpty() && (
                extractAll ||
                    clean in selectedNames ||
                    selectedNames.any { sel -> clean.startsWith("$sel/") }
                )
        }
        if (targets.isEmpty()) return 0

        var extractedCount = 0
        val canonicalBase = baseDir.canonicalPath
        val totalBytes = targets.sumOf { if (it.isDirectory) 0L else it.dataLength.coerceAtLeast(0L) }
        val totalCount = targets.size.coerceAtLeast(1)
        var doneBytes = 0L
        var lastPct = -1
        val buf = ByteArray(65536)

        RandomAccessFile(isoFile, "r").use { raf ->
            val isoLength = raf.length()
            targets.forEachIndexed { idx, entry ->
                checkArchiveCancelled()
                val cleanEntryName = entry.relativePath.replace('\\', '/').trim('/')
                val outFile = resolveUniqueArchiveOutputFile(baseDir, cleanEntryName, entry.isDirectory)
                if (outFile != null) {
                    val canonicalOut = outFile.canonicalPath
                    if (canonicalOut.startsWith("$canonicalBase${File.separator}") || canonicalOut == canonicalBase) {
                        if (entry.isDirectory) {
                            if (outFile.mkdirs() || outFile.exists()) extractedCount++
                        } else {
                            outFile.parentFile?.mkdirs()
                            val startOffset = entry.extentLba * ISO_SECTOR_SIZE
                            val remainingCap = (isoLength - startOffset).coerceAtLeast(0L)
                            val toCopy = entry.dataLength.coerceAtLeast(0L).coerceAtMost(remainingCap)
                            if (startOffset >= 0L && toCopy >= 0L) {
                                try {
                                    raf.seek(startOffset)
                                    var left = toCopy
                                    BufferedOutputStream(FileOutputStream(outFile), 65536).use { bos ->
                                        while (left > 0L) {
                                            checkArchiveCancelled()
                                            val chunk = left.coerceAtMost(buf.size.toLong()).toInt()
                                            val n = raf.read(buf, 0, chunk)
                                            if (n <= 0) break
                                            bos.write(buf, 0, n)
                                            left -= n
                                            doneBytes += n
                                            if (totalBytes > 0L) {
                                                val pct = ((doneBytes.toFloat() / totalBytes.toFloat()) * 100f)
                                                    .toInt()
                                                    .coerceIn(0, 99)
                                                if (pct != lastPct) {
                                                    lastPct = pct
                                                    onProgress(pct / 100f)
                                                }
                                            }
                                        }
                                        bos.flush()
                                    }
                                    extractedCount++
                                } catch (ce: ArchiveTaskCancelledException) {
                                    runCatching { if (outFile.exists()) outFile.delete() }
                                    throw ce
                                } catch (_: Exception) {
                                    runCatching { if (outFile.exists()) outFile.delete() }
                                }
                            }
                        }
                    }
                }
                if (totalBytes <= 0L) {
                    val pct = (((idx + 1).toFloat() / totalCount.toFloat()) * 100f)
                        .toInt()
                        .coerceIn(0, 99)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct / 100f)
                    }
                }
            }
        }
        return extractedCount
    }

    private fun sanitizeIsoName(rawName: String, isDir: Boolean): String {
        val ascii = Normalizer.normalize(rawName, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .uppercase(Locale.ROOT)
            .replace(Regex("""[^A-Z0-9._-]"""), "_")
            .trim('_')
            .ifBlank { if (isDir) "DIR" else "FILE" }
        return if (isDir) {
            ascii.replace('.', '_').take(31)
        } else {
            val dotIdx = ascii.lastIndexOf('.')
            if (dotIdx > 0) {
                val stem = ascii.substring(0, dotIdx).replace('.', '_').take(24)
                val ext = ascii.substring(dotIdx + 1).replace('.', '_').take(6)
                if (ext.isNotEmpty()) "$stem.$ext" else stem
            } else {
                ascii.take(31)
            }
        }
    }

    private fun compressLocalSourcesToIso(
        sourceFiles: List<File>,
        outIsoFile: File,
        onRangeProgress: (Float) -> Unit
    ): Boolean {
        checkArchiveCancelled()

        data class IsoBuildNode(
            val isoName: String,
            val isDir: Boolean,
            val sourceFile: File?,
            val children: MutableList<IsoBuildNode> = mutableListOf(),
            var lba: Long = 0L,
            var byteSize: Long = 0L
        )

        fun buildNodeTree(file: File, usedNames: MutableSet<String>): IsoBuildNode? {
            checkArchiveCancelled()
            if (!file.exists()) return null
            val isDir = file.isDirectory
            var base = sanitizeIsoName(file.name, isDir)
            if (base.lowercase(Locale.ROOT) in usedNames) {
                var idx = 1
                while ("${base}_$idx".lowercase(Locale.ROOT) in usedNames) idx++
                base = "${base}_$idx"
            }
            usedNames.add(base.lowercase(Locale.ROOT))

            val node = IsoBuildNode(
                isoName = base,
                isDir = isDir,
                sourceFile = file,
                byteSize = if (isDir) 0L else file.length().coerceAtLeast(0L)
            )
            if (isDir) {
                val childUsed = mutableSetOf<String>()
                file.listFiles()?.sortedBy { it.name.lowercase(Locale.ROOT) }?.forEach { ch ->
                    buildNodeTree(ch, childUsed)?.let { node.children.add(it) }
                }
            }
            return node
        }

        val rootUsed = mutableSetOf<String>()
        val rootChildren = sourceFiles.mapNotNull { buildNodeTree(it, rootUsed) }
        if (rootChildren.isEmpty()) return false

        val allDirs = mutableListOf<IsoBuildNode>()
        val allFiles = mutableListOf<IsoBuildNode>()
        fun collectNodes(node: IsoBuildNode) {
            if (node.isDir) {
                allDirs.add(node)
                node.children.forEach { collectNodes(it) }
            } else {
                allFiles.add(node)
            }
        }
        rootChildren.forEach { collectNodes(it) }

        fun buildDirRecordBytes(
            recName: String,
            isDir: Boolean,
            lba: Long,
            sizeBytes: Long,
            isSpecial: Boolean
        ): ByteArray {
            val idBytes = if (isSpecial) {
                byteArrayOf(recName.toInt().toByte())
            } else {
                recName.toByteArray(StandardCharsets.ISO_8859_1)
            }
            val rawLen = 33 + idBytes.size + (if (!isSpecial && idBytes.size % 2 == 0) 1 else 0)
            val rec = ByteArray(rawLen)
            rec[0] = rawLen.toByte()
            writeLe32(rec, 2, lba)
            writeBe32(rec, 6, lba)
            writeLe32(rec, 10, sizeBytes)
            writeBe32(rec, 14, sizeBytes)
            val cal = Calendar.getInstance()
            rec[18] = (cal.get(Calendar.YEAR) - 1900).coerceAtLeast(0).toByte()
            rec[19] = (cal.get(Calendar.MONTH) + 1).toByte()
            rec[20] = cal.get(Calendar.DAY_OF_MONTH).toByte()
            rec[21] = cal.get(Calendar.HOUR_OF_DAY).toByte()
            rec[22] = cal.get(Calendar.MINUTE).toByte()
            rec[23] = cal.get(Calendar.SECOND).toByte()
            rec[25] = (if (isDir) 0x02 else 0x00).toByte()
            writeLe16(rec, 28, 1)
            writeBe16(rec, 30, 1)
            rec[32] = idBytes.size.toByte()
            System.arraycopy(idBytes, 0, rec, 33, idBytes.size)
            return rec
        }

        fun packRecordsToSectors(records: List<ByteArray>): ByteArray {
            val out = ByteArrayOutputStream()
            var curSector = ByteArray(ISO_SECTOR_SIZE)
            var pos = 0
            for (r in records) {
                if (pos + r.size > ISO_SECTOR_SIZE) {
                    out.write(curSector)
                    curSector = ByteArray(ISO_SECTOR_SIZE)
                    pos = 0
                }
                System.arraycopy(r, 0, curSector, pos, r.size)
                pos += r.size
            }
            if (pos > 0 || out.size() == 0) {
                out.write(curSector)
            }
            return out.toByteArray()
        }

        val rootLba = 18L

        fun computeDirSectors(children: List<IsoBuildNode>, selfLba: Long, parentLba: Long): ByteArray {
            val recs = mutableListOf<ByteArray>()
            recs.add(buildDirRecordBytes("\u0000", true, selfLba, 0L, isSpecial = true))
            recs.add(buildDirRecordBytes("\u0001", true, parentLba, 0L, isSpecial = true))
            for (ch in children) {
                recs.add(buildDirRecordBytes(ch.isoName, ch.isDir, ch.lba, ch.byteSize, isSpecial = false))
            }
            val packed = packRecordsToSectors(recs)
            val dirSize = packed.size.toLong()
            writeLe32(packed, 10, dirSize)
            writeBe32(packed, 14, dirSize)
            return packed
        }

        var nextLba = rootLba + 1L
        for (d in allDirs) {
            d.lba = nextLba
            nextLba += 1L
        }
        for (f in allFiles) {
            f.lba = nextLba
            val fileSectors = ((f.byteSize + ISO_SECTOR_SIZE - 1L) / ISO_SECTOR_SIZE).coerceAtLeast(1L)
            nextLba += fileSectors
        }

        val dirBytesByNode = HashMap<IsoBuildNode, ByteArray>()
        for (d in allDirs) {
            val rawPacked = computeDirSectors(d.children, d.lba, rootLba)
            d.byteSize = rawPacked.size.toLong()
            dirBytesByNode[d] = rawPacked
        }
        val rootPacked = computeDirSectors(rootChildren, rootLba, rootLba)
        val rootSize = rootPacked.size.toLong()
        val totalVolumeSectors = nextLba.coerceAtLeast(19L)

        val pvd = ByteArray(ISO_SECTOR_SIZE)
        pvd[0] = 1
        System.arraycopy("CD001".toByteArray(StandardCharsets.US_ASCII), 0, pvd, 1, 5)
        pvd[6] = 1
        val sysId = "ANDROID".padEnd(32, ' ').toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(sysId, 0, pvd, 8, 32)
        val volId = "QUANLYTEP_ISO".padEnd(32, ' ').toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(volId, 0, pvd, 40, 32)
        writeLe32(pvd, 80, totalVolumeSectors)
        writeBe32(pvd, 84, totalVolumeSectors)
        writeLe16(pvd, 120, 1)
        writeBe16(pvd, 122, 1)
        writeLe16(pvd, 124, 1)
        writeBe16(pvd, 126, 1)
        writeLe16(pvd, 128, ISO_SECTOR_SIZE)
        writeBe16(pvd, 130, ISO_SECTOR_SIZE)
        val rootRec = buildDirRecordBytes("\u0000", true, rootLba, rootSize, isSpecial = true)
        System.arraycopy(rootRec, 0, pvd, 156, rootRec.size.coerceAtMost(34))
        pvd[881] = 1

        val terminator = ByteArray(ISO_SECTOR_SIZE)
        terminator[0] = 255.toByte()
        System.arraycopy("CD001".toByteArray(StandardCharsets.US_ASCII), 0, terminator, 1, 5)
        terminator[6] = 1

        val totalFileBytes = allFiles.sumOf { it.byteSize }.coerceAtLeast(1L)
        var writtenFileBytes = 0L
        var lastPct = -1
        val buf = ByteArray(65536)

        fun reportIso(ratio: Float, force: Boolean = false) {
            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) return
            val clamped = ratio.coerceIn(0f, 1f)
            val pct = (clamped * 100f).toInt()
            if (force || pct != lastPct) {
                lastPct = pct
                onRangeProgress(clamped)
            }
        }

        reportIso(0f, force = true)
        BufferedOutputStream(FileOutputStream(outIsoFile), 65536).use { bos ->
            bos.write(ByteArray(16 * ISO_SECTOR_SIZE))
            bos.write(pvd)
            bos.write(terminator)
            bos.write(rootPacked)
            for (d in allDirs) {
                checkArchiveCancelled()
                val bytes = dirBytesByNode[d] ?: ByteArray(ISO_SECTOR_SIZE)
                bos.write(bytes)
            }
            for (f in allFiles) {
                checkArchiveCancelled()
                val src = f.sourceFile ?: continue
                var fileWritten = 0L
                BufferedInputStream(FileInputStream(src), 65536).use { bis ->
                    while (true) {
                        checkArchiveCancelled()
                        val n = bis.read(buf)
                        if (n <= 0) break
                        bos.write(buf, 0, n)
                        fileWritten += n
                        writtenFileBytes += n
                        reportIso(writtenFileBytes.toFloat() / totalFileBytes.toFloat())
                    }
                }
                val rem = (ISO_SECTOR_SIZE - (fileWritten % ISO_SECTOR_SIZE)) % ISO_SECTOR_SIZE
                if (rem > 0L) {
                    bos.write(ByteArray(rem.toInt()))
                }
            }
            checkArchiveCancelled()
            bos.flush()
        }
        checkArchiveCancelled()
        reportIso(1f, force = true)
        return outIsoFile.exists() && outIsoFile.length() > 0L
    }

    private fun splitNameAndExt(rawName: String): Pair<String, String> {
        val match = Regex("""(\.tar\.gz|\.[^.]+)$""", RegexOption.IGNORE_CASE).find(rawName)
        return if (match != null) {
            val ext = match.value
            rawName.removeSuffix(ext) to ext
        } else {
            rawName to ""
        }
    }

    private fun sanitizeEntrySegment(rawSegment: String): String {
        val cleaned = rawSegment
            .replace(Regex("""[\u0000-\u001F\\:*?"<>|]"""), "_")
            .trim()
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
            return "muc_giai_nen"
        }
        if (cleaned.length <= 180) return cleaned
        val (stem, ext) = splitNameAndExt(cleaned)
        val maxStemLen = (180 - ext.length).coerceAtLeast(16)
        return stem.take(maxStemLen).trimEnd() + ext
    }

    private fun nextAvailableFile(parent: File, rawName: String, isFolder: Boolean): File {
        var candidate = File(parent, rawName)
        if (!candidate.exists()) return candidate

        if (isFolder) {
            var idx = 1
            while (true) {
                val alt = File(parent, "$rawName ($idx)")
                if (!alt.exists()) return alt
                idx++
            }
        } else {
            val (stem, ext) = splitNameAndExt(rawName)
            var idx = 1
            while (true) {
                val alt = File(parent, "$stem ($idx)$ext")
                if (!alt.exists()) return alt
                idx++
            }
        }
    }

    private fun resolveUniqueArchiveOutputFile(
        baseDir: File,
        cleanEntryName: String,
        isDirectory: Boolean
    ): File? {
        val rawParts = cleanEntryName.replace('\\', '/').trim('/').split('/')
            .filter { it.isNotEmpty() && it != "." }
        if (rawParts.isEmpty() || rawParts.any { it == ".." }) return null

        val safeParts = rawParts.map { sanitizeEntrySegment(it) }
        var curDir = baseDir
        for (i in 0 until safeParts.lastIndex) {
            val seg = safeParts[i]
            val segFile = File(curDir, seg)
            curDir = when {
                !segFile.exists() -> {
                    if (!segFile.mkdirs() && !segFile.exists()) return null
                    segFile
                }
                segFile.isDirectory -> segFile
                else -> {
                    val altDir = nextAvailableFile(curDir, seg, isFolder = true)
                    if (!altDir.mkdirs() && !altDir.exists()) return null
                    altDir
                }
            }
        }

        val leafName = safeParts.last()
        return if (isDirectory) {
            nextAvailableFile(curDir, leafName, isFolder = true)
        } else {
            nextAvailableFile(curDir, leafName, isFolder = false)
        }
    }

    private fun isWrongZipPasswordError(message: String?, type: ZipException.Type?): Boolean {
        if (type == ZipException.Type.WRONG_PASSWORD) return true
        val lower = (message ?: "").lowercase(Locale.ROOT)
        return "wrong password" in lower ||
            "empty or null password" in lower ||
            "invalid aes" in lower ||
            "password required" in lower ||
            "incorrect password" in lower
    }

    private fun extractZipHeadersWithProgress(
        zf: Zip4jFile,
        matchingHeaders: List<FileHeader>,
        baseDir: File,
        statusPrefix: String
    ): ZipExtractOutcome {
        var extractedCount = 0
        var skippedErrorCount = 0
        var lastErrorMsg: String? = null

        val totalToExtract = matchingHeaders.size.coerceAtLeast(1)
        val totalBytes = matchingHeaders.sumOf {
            if (it.isDirectory) 0L else it.uncompressedSize.coerceAtLeast(0L)
        }
        var doneBytes = 0L
        var lastPct = -1
        val canonicalBase = baseDir.canonicalPath
        val buf = ByteArray(65536)

        matchingHeaders.forEachIndexed { idx, header ->
            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) {
                return ZipExtractOutcome(
                    extractedCount = extractedCount,
                    skippedErrorCount = skippedErrorCount,
                    cancelled = true
                )
            }

            val cleanEntryName = header.fileName.replace('\\', '/').trim('/')
            val outFile = resolveUniqueArchiveOutputFile(baseDir, cleanEntryName, header.isDirectory)

            if (outFile != null) {
                val canonicalOut = outFile.canonicalPath
                if (canonicalOut.startsWith("$canonicalBase${File.separator}") || canonicalOut == canonicalBase) {
                    if (header.isDirectory) {
                        if (outFile.mkdirs() || outFile.exists()) {
                            extractedCount++
                        } else {
                            skippedErrorCount++
                        }
                    } else {
                        outFile.parentFile?.mkdirs()
                        var wroteOk = false
                        try {
                            zf.getInputStream(header).use { input ->
                                BufferedOutputStream(FileOutputStream(outFile), 65536).use { bos ->
                                    while (true) {
                                        if (!isArchiveTaskRunning || isArchiveTaskCancelled()) {
                                            throw ArchiveTaskCancelledException()
                                        }
                                        val n = input.read(buf)
                                        if (n <= 0) break
                                        bos.write(buf, 0, n)
                                        doneBytes += n
                                        if (totalBytes > 0L && isArchiveTaskRunning) {
                                            val pct = ((doneBytes.toFloat() / totalBytes.toFloat()) * 100f)
                                                .toInt()
                                                .coerceIn(0, 99)
                                            if (pct != lastPct) {
                                                lastPct = pct
                                                postProgress(pct / 100f, statusPrefix)
                                            }
                                        }
                                    }
                                    bos.flush()
                                }
                            }
                            wroteOk = outFile.exists()
                        } catch (_: ArchiveTaskCancelledException) {
                            runCatching { if (outFile.exists()) outFile.delete() }
                            return ZipExtractOutcome(
                                extractedCount = extractedCount,
                                skippedErrorCount = skippedErrorCount,
                                cancelled = true
                            )
                        } catch (ze: ZipException) {
                            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                return ZipExtractOutcome(
                                    extractedCount = extractedCount,
                                    skippedErrorCount = skippedErrorCount,
                                    cancelled = true
                                )
                            }
                            if (isWrongZipPasswordError(ze.message, ze.type)) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                return ZipExtractOutcome(
                                    extractedCount = extractedCount,
                                    skippedErrorCount = skippedErrorCount + 1,
                                    lastErrorMessage = "Mật khẩu giải nén không đúng.",
                                    wrongPassword = true
                                )
                            }
                            runCatching { if (outFile.exists()) outFile.delete() }
                            skippedErrorCount++
                            lastErrorMsg = if ((ze.message ?: "").contains("ZLIB", ignoreCase = true)) {
                                "Luồng nén ZLIB bị thiếu dữ liệu ở một số mục."
                            } else {
                                fitDisplayText("Lỗi luồng nén: ${ze.message ?: "tệp hỏng"}", 64)
                            }
                        } catch (_: EOFException) {
                            runCatching { if (outFile.exists()) outFile.delete() }
                            skippedErrorCount++
                            lastErrorMsg = "Tệp nén bị cắt cụt dữ liệu ở một số mục."
                        } catch (ioe: IOException) {
                            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                return ZipExtractOutcome(
                                    extractedCount = extractedCount,
                                    skippedErrorCount = skippedErrorCount,
                                    cancelled = true
                                )
                            }
                            val ioLower = (ioe.message ?: "").lowercase(Locale.ROOT)
                            if ("password" in ioLower || "aes" in ioLower || "decrypt" in ioLower) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                return ZipExtractOutcome(
                                    extractedCount = extractedCount,
                                    skippedErrorCount = skippedErrorCount + 1,
                                    lastErrorMessage = "Mật khẩu giải nén không đúng.",
                                    wrongPassword = true
                                )
                            }
                            runCatching { if (outFile.exists()) outFile.delete() }
                            skippedErrorCount++
                            lastErrorMsg = if ("zlib" in ioLower) {
                                "Luồng nén ZLIB bị thiếu dữ liệu ở một số mục."
                            } else {
                                fitDisplayText("Lỗi đọc/ghi mục ${outFile.name}: ${ioe.message ?: "lỗi I/O"}", 64)
                            }
                        } catch (e: Exception) {
                            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                return ZipExtractOutcome(
                                    extractedCount = extractedCount,
                                    skippedErrorCount = skippedErrorCount,
                                    cancelled = true
                                )
                            }
                            runCatching { if (outFile.exists()) outFile.delete() }
                            skippedErrorCount++
                            lastErrorMsg = fitDisplayText(
                                "Lỗi mục ${outFile.name}: ${e.message ?: e.javaClass.simpleName}",
                                64
                            )
                        }

                        if (wroteOk) {
                            extractedCount++
                        }
                    }
                }
            }

            if (totalBytes <= 0L && isArchiveTaskRunning) {
                val pct = (((idx + 1).toFloat() / totalToExtract.toFloat()) * 100f)
                    .toInt()
                    .coerceIn(0, 99)
                if (pct != lastPct) {
                    lastPct = pct
                    postProgress(pct / 100f, statusPrefix)
                }
            }
        }

        return ZipExtractOutcome(
            extractedCount = extractedCount,
            skippedErrorCount = skippedErrorCount,
            lastErrorMessage = lastErrorMsg,
            wrongPassword = false,
            cancelled = !isArchiveTaskRunning || isArchiveTaskCancelled()
        )
    }

    private fun scanSevenZFile(sevenZFile: File, password: String = "", maxEntries: Int = 1500): ZipScanResult {
        if (!sevenZFile.exists() || !sevenZFile.isFile) {
            return ZipScanResult(emptyList(), false, "Không tìm thấy tệp 7Z.")
        }
        val key = archiveCacheKey(sevenZFile)
        val cachedEntries = archiveEntriesCache[key]
        val cachedEncrypted = archiveEncryptedCache[key]
        if (password.isEmpty() && cachedEntries != null && cachedEncrypted != null && !cachedEncrypted) {
            return ZipScanResult(cachedEntries, cachedEncrypted)
        }

        return try {
            val szf = if (password.isNotEmpty()) {
                SevenZFile(sevenZFile, password.toCharArray())
            } else {
                SevenZFile(sevenZFile)
            }
            val result = mutableListOf<ArchiveEntryItem>()
            var hasEncryptedEntry = false

            szf.use { archiveReader ->
                while (true) {
                    val entry = archiveReader.nextEntry ?: break
                    if (!entry.hasStream() && !entry.isDirectory) {
                        hasEncryptedEntry = true
                    }
                    if (result.size >= maxEntries) continue
                    val cleanName = entry.name.orEmpty().replace('\\', '/').trim('/')
                    if (cleanName.isNotEmpty()) {
                        val sizeText = if (entry.isDirectory) {
                            ""
                        } else if (entry.size >= 0L) {
                            formatSize(entry.size)
                        } else {
                            "Tệp 7Z"
                        }
                        result.add(
                            ArchiveEntryItem(
                                name = cleanName,
                                size = sizeText,
                                isFolder = entry.isDirectory
                            )
                        )
                    }
                }
            }

            if (result.isNotEmpty()) {
                archiveEntriesCache[key] = result
                archiveEncryptedCache[key] = hasEncryptedEntry
            }
            ZipScanResult(
                entries = result,
                isEncrypted = hasEncryptedEntry,
                errorMessage = if (result.isEmpty()) "Tệp 7Z trống." else null
            )
        } catch (_: PasswordRequiredException) {
            archiveEncryptedCache[key] = true
            ZipScanResult(
                entries = emptyList(),
                isEncrypted = true,
                errorMessage = "Tệp 7Z có mật khẩu. Nhập mật khẩu để giải nén."
            )
        } catch (e: Exception) {
            val msgLower = (e.message ?: "").lowercase(Locale.ROOT)
            val looksEncrypted = "password" in msgLower || "encrypted" in msgLower || "aes" in msgLower
            if (looksEncrypted) {
                archiveEncryptedCache[key] = true
                ZipScanResult(
                    entries = emptyList(),
                    isEncrypted = true,
                    errorMessage = "Tệp 7Z có mật khẩu hoặc mật khẩu chưa đúng."
                )
            } else {
                ZipScanResult(
                    entries = emptyList(),
                    isEncrypted = false,
                    errorMessage = fitDisplayText("Lỗi đọc 7Z: ${e.message ?: e.javaClass.simpleName}", 68)
                )
            }
        }
    }

    private fun extractSevenZFileWithProgress(
        sevenZFile: File,
        baseDir: File,
        selectedNames: Set<String>,
        extractAll: Boolean,
        passwordInput: String,
        onProgress: (Float) -> Unit
    ): Int {
        checkArchiveCancelled()
        var extractedCount = 0
        val canonicalBase = baseDir.canonicalPath
        val buf = ByteArray(65536)
        var lastReportedPct = -1

        val szf = if (passwordInput.isNotEmpty()) {
            SevenZFile(sevenZFile, passwordInput.toCharArray())
        } else {
            SevenZFile(sevenZFile)
        }

        szf.use { archiveReader ->
            val totalFileBytes = sevenZFile.length().coerceAtLeast(1L)
            var processedRawBytes = 0L

            while (true) {
                checkArchiveCancelled()
                val entry: SevenZArchiveEntry = archiveReader.nextEntry ?: break
                val cleanEntryName = entry.name.orEmpty().replace('\\', '/').trim('/')
                if (!entry.isDirectory && entry.size > 0L) {
                    processedRawBytes += entry.size
                }
                if (cleanEntryName.isEmpty()) continue

                val matchesSelection = extractAll ||
                    cleanEntryName in selectedNames ||
                    selectedNames.any { sel: String -> cleanEntryName.startsWith("$sel/") }
                if (!matchesSelection) continue

                val outFile = resolveUniqueArchiveOutputFile(baseDir, cleanEntryName, entry.isDirectory)
                if (outFile != null) {
                    val canonicalOut = outFile.canonicalPath
                    if (canonicalOut.startsWith("$canonicalBase${File.separator}") || canonicalOut == canonicalBase) {
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                            extractedCount++
                        } else {
                            outFile.parentFile?.mkdirs()
                            try {
                                archiveReader.getInputStream(entry).use { entryStream ->
                                    BufferedOutputStream(FileOutputStream(outFile), 65536).use { bos ->
                                        while (true) {
                                            checkArchiveCancelled()
                                            val n = entryStream.read(buf)
                                            if (n <= 0) break
                                            bos.write(buf, 0, n)
                                        }
                                        bos.flush()
                                    }
                                }
                                extractedCount++
                            } catch (ce: ArchiveTaskCancelledException) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                                throw ce
                            } catch (_: Exception) {
                                runCatching { if (outFile.exists()) outFile.delete() }
                            }
                        }
                        val ratio = (processedRawBytes.toFloat() / (totalFileBytes * 2f).coerceAtLeast(1f))
                            .coerceIn(0.01f, 0.99f)
                        val pct = (ratio * 100f).toInt()
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            onProgress(ratio)
                        }
                    }
                }
            }
        }
        return extractedCount
    }

    private fun parseTarOctal(buf: ByteArray, offset: Int, length: Int): Long {
        var value = 0L
        var foundDigit = false
        val end = (offset + length).coerceAtMost(buf.size)
        for (i in offset until end) {
            val b = buf[i].toInt() and 0xFF
            if (b == 0 || b == ' '.code) {
                if (foundDigit) break
                continue
            }
            if (b in '0'.code..'7'.code) {
                foundDigit = true
                value = (value shl 3) + (b - '0'.code)
            }
        }
        return value
    }

    private fun readCString(buf: ByteArray, offset: Int, length: Int): String {
        val end = (offset + length).coerceAtMost(buf.size)
        var len = 0
        while (offset + len < end && buf[offset + len].toInt() != 0) {
            len++
        }
        return String(buf, offset, len, StandardCharsets.UTF_8).trim()
    }

    private fun readFullyBlock(input: InputStream, block: ByteArray): Boolean {
        var total = 0
        while (total < block.size) {
            checkArchiveCancelled()
            val read = input.read(block, total, block.size - total)
            if (read <= 0) return false
            total += read
        }
        return true
    }

    private fun skipBytesExact(input: InputStream, count: Long) {
        var remaining = count
        val buf = ByteArray(65536)
        while (remaining > 0L) {
            checkArchiveCancelled()
            val toRead = remaining.coerceAtMost(buf.size.toLong()).toInt()
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            remaining -= n
        }
    }

    private fun readTarEntries(tarFile: File, isGzip: Boolean = false, maxEntries: Int = 1000): List<ArchiveEntryItem> {
        if (!tarFile.exists() || !tarFile.isFile) return emptyList()
        val key = archiveCacheKey(tarFile)
        archiveEntriesCache[key]?.let { return it }

        val parsed = runCatching {
            val result = mutableListOf<ArchiveEntryItem>()
            val header = ByteArray(512)
            openTarStream(tarFile, isGzip).use { stream ->
                while (result.size < maxEntries) {
                    if (!readFullyBlock(stream, header)) break
                    if (header.all { it.toInt() == 0 }) break

                    val rawName = readCString(header, 0, 100)
                    val prefix = readCString(header, 345, 155)
                    val fullName = (if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                        .replace('\\', '/')
                        .trim('/')
                    val size = parseTarOctal(header, 124, 12)
                    val typeFlag = if (header.size > 156) header[156].toInt() and 0xFF else 0
                    val isDir = typeFlag == '5'.code || rawName.endsWith("/")

                    if (fullName.isNotEmpty()) {
                        result.add(
                            ArchiveEntryItem(
                                name = fullName,
                                size = if (isDir) "" else formatSize(size),
                                isFolder = isDir
                            )
                        )
                    }

                    val dataBlocks = (size + 511L) / 512L
                    skipBytesExact(stream, dataBlocks * 512L)
                }
            }
            result
        }.getOrDefault(emptyList())

        if (parsed.isNotEmpty()) {
            archiveEntriesCache[key] = parsed
        }
        return parsed
    }

    private fun extractTarFileWithProgress(
        tarFile: File,
        baseDir: File,
        selectedNames: Set<String>,
        extractAll: Boolean,
        isGzip: Boolean,
        onProgress: (Float) -> Unit
    ): Int {
        checkArchiveCancelled()
        var extractedCount = 0
        val header = ByteArray(512)
        val canonicalBase = baseDir.canonicalPath
        val totalFileBytes = tarFile.length().coerceAtLeast(1L)
        val rawFileStream = FileInputStream(tarFile)
        val channel = rawFileStream.channel
        val stream: InputStream = if (isGzip) {
            BufferedInputStream(GZIPInputStream(BufferedInputStream(rawFileStream, 65536)), 65536)
        } else {
            BufferedInputStream(rawFileStream, 65536)
        }
        var lastReportedPct = -1

        fun reportCurrentProgress() {
            val ratio = if (!isGzip) {
                (channel.position().toFloat() / totalFileBytes.toFloat()).coerceIn(0f, 0.99f)
            } else {
                (extractedCount.coerceAtMost(99) / 100f)
            }
            val pct = (ratio * 100f).toInt()
            if (pct != lastReportedPct) {
                lastReportedPct = pct
                onProgress(ratio)
            }
        }

        stream.use {
            while (true) {
                checkArchiveCancelled()
                if (!readFullyBlock(stream, header)) break
                if (header.all { it.toInt() == 0 }) break

                val rawName = readCString(header, 0, 100)
                val prefix = readCString(header, 345, 155)
                val cleanEntryName = (if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                    .replace('\\', '/')
                    .trim('/')
                val size = parseTarOctal(header, 124, 12)
                val typeFlag = if (header.size > 156) header[156].toInt() and 0xFF else 0
                val isDir = typeFlag == '5'.code || rawName.endsWith("/")
                val dataBlocks = (size + 511L) / 512L
                val paddedBytes = dataBlocks * 512L

                val matchesSelection = cleanEntryName.isNotEmpty() && (
                    extractAll ||
                        cleanEntryName in selectedNames ||
                        selectedNames.any { sel -> cleanEntryName.startsWith("$sel/") }
                    )

                if (matchesSelection) {
                    val outFile = resolveUniqueArchiveOutputFile(baseDir, cleanEntryName, isDir)
                    if (outFile != null) {
                        val canonicalOut = outFile.canonicalPath
                        if (canonicalOut.startsWith("$canonicalBase${File.separator}") || canonicalOut == canonicalBase) {
                            if (isDir) {
                                outFile.mkdirs()
                                extractedCount++
                                skipBytesExact(stream, paddedBytes)
                            } else {
                                outFile.parentFile?.mkdirs()
                                var left = size
                                val buf = ByteArray(65536)
                                try {
                                    BufferedOutputStream(FileOutputStream(outFile), 65536).use { bos ->
                                        while (left > 0L) {
                                            checkArchiveCancelled()
                                            val toRead = left.coerceAtMost(buf.size.toLong()).toInt()
                                            val n = stream.read(buf, 0, toRead)
                                            if (n <= 0) break
                                            bos.write(buf, 0, n)
                                            left -= n
                                        }
                                        bos.flush()
                                    }
                                } catch (ce: ArchiveTaskCancelledException) {
                                    runCatching { if (outFile.exists()) outFile.delete() }
                                    throw ce
                                }
                                val remainder = paddedBytes - size
                                if (remainder > 0L) skipBytesExact(stream, remainder)
                                extractedCount++
                            }
                            reportCurrentProgress()
                        } else {
                            skipBytesExact(stream, paddedBytes)
                        }
                    } else {
                        skipBytesExact(stream, paddedBytes)
                    }
                } else {
                    skipBytesExact(stream, paddedBytes)
                }
            }
        }
        return extractedCount
    }

    private fun resolveTargetFileForItem(item: FileNode): File {
        val curDir = File(uiState.currentPath())
        val inCur = File(curDir, item.name)
        if (inCur.exists()) return inCur

        item.realFilePath?.takeIf { it.isNotBlank() }?.let { raw ->
            val direct = File(raw)
            if (direct.exists()) return direct
            if (raw.startsWith("/sdcard/")) {
                val alt = File(raw.replaceFirst("/sdcard/", "/storage/emulated/0/"))
                if (alt.exists()) return alt
            }
        }
        return inCur
    }

    private fun cleanupOldShareCache(context: Context) {
        val shareCacheDir = File(context.cacheDir, "share_cache")
        if (!shareCacheDir.exists() || !shareCacheDir.isDirectory) return
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        shareCacheDir.listFiles()?.forEach { oldFile ->
            if (oldFile.isFile && oldFile.lastModified() < cutoff) {
                runCatching { oldFile.delete() }
            }
        }
    }

    private fun resolveShareableFile(item: FileNode): File? {
        val direct = resolveTargetFileForItem(item)
        if (direct.exists() && direct.isFile) return direct

        val candidateDirs = mutableSetOf<File>()
        val metaRoot = resolveRealStoragePath(uiState.source, uiState.currentMetadata().path)
        if (metaRoot.isNotBlank()) {
            candidateDirs.add(File(metaRoot))
            if (uiState.folderStack.isNotEmpty()) {
                candidateDirs.add(File(metaRoot, uiState.folderStack.joinToString("/") { it.name }))
            }
        }
        listOf("/storage", "/mnt/media_rw").forEach { baseMount ->
            val mountDir = File(baseMount)
            if (mountDir.exists() && mountDir.isDirectory) {
                mountDir.listFiles()?.forEach { vol ->
                    if (vol.isDirectory && vol.name !in setOf("emulated", "self", "runtime", "asec", "obb")) {
                        candidateDirs.add(vol)
                        if (uiState.folderStack.isNotEmpty()) {
                            candidateDirs.add(File(vol, uiState.folderStack.joinToString("/") { it.name }))
                        }
                    }
                }
            }
        }

        fun searchByName(dir: File, depth: Int): File? {
            if (!dir.exists() || !dir.isDirectory || depth < 0) return null
            val children = dir.listFiles() ?: return null
            children.firstOrNull { it.isFile && it.name.equals(item.name, ignoreCase = true) }?.let { return it }
            if (depth == 0) return null
            for (sub in children) {
                if (sub.isDirectory) {
                    searchByName(sub, depth - 1)?.let { return it }
                }
            }
            return null
        }

        for (dir in candidateDirs) {
            val found = searchByName(dir, depth = 2)
            if (found != null && found.exists() && found.isFile) return found
        }
        return null
    }

    private fun buildShareUri(context: Context, file: File): Uri? {
        val authority = "${context.packageName}.shareprovider"
        runCatching {
            return FileProvider.getUriForFile(context, authority, file)
        }

        return runCatching {
            cleanupOldShareCache(context)
            val shareCacheDir = File(context.cacheDir, "share_cache").apply {
                if (!exists()) mkdirs()
            }
            val safeName = sanitizeEntrySegment(file.name)
            val tempFile = File(shareCacheDir, "${System.currentTimeMillis()}_$safeName")
            BufferedInputStream(FileInputStream(file), 65536).use { input ->
                BufferedOutputStream(FileOutputStream(tempFile), 65536).use { output ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                }
            }
            FileProvider.getUriForFile(context, authority, tempFile)
        }.getOrNull()
    }

    private fun readLocalTextUtf8(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        if (file.length() > MAX_TEXT_READ_BYTES) {
            return "Tệp quá lớn (${formatSize(file.length())}) để hiển thị trực tiếp (giới hạn ${formatSize(MAX_TEXT_READ_BYTES)})."
        }
        return runCatching {
            val rawBytes = BufferedInputStream(FileInputStream(file), 65536).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(65536)
                var totalRead = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    totalRead += n
                    if (totalRead > MAX_TEXT_READ_BYTES) {
                        return@use null
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            } ?: return "Tệp vượt quá giới hạn đọc văn bản (${formatSize(MAX_TEXT_READ_BYTES)})."

            if (AxmlDecoder.isBinaryAxml(rawBytes)) {
                AxmlDecoder.decodeToXml(rawBytes)
                    ?: "Không thể giải mã cấu trúc AXML nhị phân của tệp này."
            } else {
                String(rawBytes, StandardCharsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun openAzw3Document(item: FileNode) {
        val currentText = item.textContent
        val loadingText = if (!currentText.isNullOrBlank()) {
            currentText
        } else {
            "Đang đọc ${fitDisplayText(item.name, 26)}..."
        }
        val loadingNode = item.copy(textContent = loadingText)
        uiState = uiState.copy(docModalTarget = loadingNode)

        val targetFile = resolveTargetFileForItem(item)
        Thread {
            val extracted = runCatching {
                Azw3Reader.extractReadableText(targetFile)
            }.getOrElse { err ->
                "Không thể đọc tệp \"${fitDisplayText(item.name, 26)}\": ${err.message ?: err.javaClass.simpleName}"
            }
            mainHandler.post {
                val activeModal = uiState.docModalTarget
                if (activeModal != null && activeModal.id == item.id) {
                    uiState = uiState.copy(
                        docModalTarget = activeModal.copy(textContent = extracted)
                    )
                }
            }
        }.start()
    }

    fun onItemClick(item: FileNode) {
        if (uiState.selectMode || uiState.selectedIds.isNotEmpty()) {
            toggleSelectId(item.id)
            return
        }
        if (Azw3Reader.isAzw3File(item.name)) {
            openAzw3Document(item)
            return
        }
        if (item.name.endsWith(".epub", ignoreCase = true)) {
            openDocModal(item)
            return
        }
        when (item.detectKind()) {
            ItemKind.FOLDER -> {
                val nextStack = uiState.folderStack + FolderStep(item.id, item.name)
                val sub = uiState.history.take(uiState.historyIndex + 1)
                val snap = HistoryEntry(uiState.source, nextStack)
                val nextHist = sub + snap
                uiState = uiState.copy(
                    folderStack = nextStack,
                    history = nextHist,
                    historyIndex = nextHist.lastIndex
                )
                if (uiState.source.isNetwork && uiState.source in uiState.connectedSources) {
                    val targetPath = item.realFilePath ?: nextStack.joinToString("/") { it.name }
                    refreshRemoteDirectory(uiState.source, targetPath)
                }
            }
            ItemKind.ARCHIVE -> {
                val isZip = isZipLikeName(item.name)
                val isSevenZ = item.name.endsWith(".7z", ignoreCase = true)
                val isGzipTar = isTarGzipName(item.name)
                val isTar = isGzipTar || item.name.endsWith(".tar", ignoreCase = true)
                val isIso = isIsoName(item.name)

                if (isRealLocalSource() && (isZip || isSevenZ || isTar || isIso)) {
                    val archiveFile = resolveArchiveFile(item)
                    if (archiveFile != null && archiveFile.exists()) {
                        val syncedItem = item.copy(realFilePath = archiveFile.absolutePath)
                        val key = archiveCacheKey(archiveFile)
                        val cached = archiveEntriesCache[key]
                        val cachedEncrypted = archiveEncryptedCache[key] ?: false
                        if (cached != null) {
                            uiState = uiState.copy(
                                archiveModalTarget = syncedItem.copy(archiveEntries = cached),
                                archiveRequiresPassword = cachedEncrypted,
                                archivePassword = "",
                                archiveErrorMessage = if (cachedEncrypted) "Tệp nén có mật khẩu." else null,
                                toastMessage = null
                            )
                            return
                        }

                        uiState = uiState.copy(
                            archiveModalTarget = syncedItem.copy(archiveEntries = emptyList()),
                            archiveRequiresPassword = cachedEncrypted,
                            archivePassword = "",
                            archiveErrorMessage = null,
                            toastMessage = "Đang đọc danh sách mục..."
                        )
                        Thread {
                            when {
                                isZip -> {
                                    val scan = scanZipFile(archiveFile)
                                    val updatedItem = syncedItem.copy(archiveEntries = scan.entries)
                                    mainHandler.post {
                                        if (uiState.archiveModalTarget?.id == item.id) {
                                            uiState = uiState.copy(
                                                archiveModalTarget = updatedItem,
                                                archiveRequiresPassword = scan.isEncrypted,
                                                archiveErrorMessage = when {
                                                    scan.isEncrypted -> "Tệp nén có mật khẩu. Nhập mật khẩu để giải nén."
                                                    scan.entries.isEmpty() -> scan.errorMessage ?: "Không đọc được danh sách mục."
                                                    else -> null
                                                },
                                                toastMessage = if (scan.entries.isEmpty() && !scan.isEncrypted) {
                                                    scan.errorMessage ?: "Không đọc được danh sách mục."
                                                } else {
                                                    null
                                                }
                                            )
                                        }
                                    }
                                }
                                isSevenZ -> {
                                    val scan = scanSevenZFile(archiveFile)
                                    val updatedItem = syncedItem.copy(archiveEntries = scan.entries)
                                    mainHandler.post {
                                        if (uiState.archiveModalTarget?.id == item.id) {
                                            uiState = uiState.copy(
                                                archiveModalTarget = updatedItem,
                                                archiveRequiresPassword = scan.isEncrypted,
                                                archiveErrorMessage = when {
                                                    scan.isEncrypted -> "Tệp 7Z có mật khẩu. Nhập mật khẩu để giải nén."
                                                    scan.entries.isEmpty() -> scan.errorMessage ?: "Không đọc được danh sách 7Z."
                                                    else -> null
                                                },
                                                toastMessage = if (scan.entries.isEmpty() && !scan.isEncrypted) {
                                                    scan.errorMessage ?: "Không đọc được danh sách 7Z."
                                                } else {
                                                    null
                                                }
                                            )
                                        }
                                    }
                                }
                                isIso -> {
                                    val scan = scanIsoArchive(archiveFile)
                                    val updatedItem = syncedItem.copy(archiveEntries = scan.entries)
                                    mainHandler.post {
                                        if (uiState.archiveModalTarget?.id == item.id) {
                                            uiState = uiState.copy(
                                                archiveModalTarget = updatedItem,
                                                archiveRequiresPassword = false,
                                                archiveErrorMessage = if (scan.entries.isEmpty()) {
                                                    scan.errorMessage ?: "Không đọc được cấu trúc ISO."
                                                } else {
                                                    null
                                                },
                                                toastMessage = if (scan.entries.isEmpty()) {
                                                    scan.errorMessage ?: "Không đọc được cấu trúc ISO."
                                                } else {
                                                    null
                                                }
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    val realEntries = readTarEntries(archiveFile, isGzip = isGzipTar)
                                    val updatedItem = syncedItem.copy(archiveEntries = realEntries)
                                    mainHandler.post {
                                        if (uiState.archiveModalTarget?.id == item.id) {
                                            uiState = uiState.copy(
                                                archiveModalTarget = updatedItem,
                                                archiveRequiresPassword = false,
                                                archiveErrorMessage = if (realEntries.isEmpty()) "Không đọc được danh sách mục." else null,
                                                toastMessage = if (realEntries.isEmpty()) "Không đọc được danh sách mục." else null
                                            )
                                        }
                                    }
                                }
                            }
                        }.start()
                    } else {
                        uiState = uiState.copy(
                            archiveModalTarget = item.copy(archiveEntries = emptyList()),
                            archiveRequiresPassword = false,
                            archivePassword = "",
                            archiveErrorMessage = "Không tìm thấy tệp trên bộ nhớ.",
                            toastMessage = "Không tìm thấy tệp trên bộ nhớ."
                        )
                    }
                } else if (isRealLocalSource()) {
                    uiState = uiState.copy(
                        archiveModalTarget = item.copy(archiveEntries = emptyList()),
                        archiveRequiresPassword = false,
                        archivePassword = "",
                        archiveErrorMessage = "Chưa hỗ trợ đọc trực tiếp .${getExtension(item.name).lowercase(Locale.ROOT)}."
                    )
                } else {
                    uiState = uiState.copy(
                        archiveModalTarget = item,
                        archiveRequiresPassword = false,
                        archivePassword = "",
                        archiveErrorMessage = null
                    )
                }
            }
            ItemKind.DOC -> openDocModal(item)
            ItemKind.IMAGE, ItemKind.VIDEO, ItemKind.AUDIO -> prepareMediaModal(item)
            ItemKind.FILE -> openInfoModal(item)
        }
    }

    fun onItemLongPress(item: FileNode) {
        val nextSelected = uiState.selectedIds + item.id
        uiState = uiState.copy(
            selectMode = true,
            selectedIds = nextSelected,
            longPressTarget = item
        )
    }

    fun dismissLongPressSheet() {
        uiState = uiState.copy(longPressTarget = null)
    }

    fun toggleSelectId(id: String) {
        val next = if (id in uiState.selectedIds) uiState.selectedIds - id else uiState.selectedIds + id
        uiState = uiState.copy(
            selectedIds = next,
            selectMode = next.isNotEmpty()
        )
    }

    fun setSelectMode(enabled: Boolean) {
        uiState = uiState.copy(
            selectMode = enabled,
            selectedIds = if (enabled) uiState.selectedIds else emptySet()
        )
    }

    fun selectAllVisible() {
        val ids = uiState.visibleSortedItems().map { it.id }.toSet()
        uiState = uiState.copy(
            selectedIds = ids,
            selectMode = ids.isNotEmpty()
        )
    }

    fun deselectAll() {
        uiState = uiState.copy(selectedIds = emptySet(), selectMode = false)
    }

    private fun resolveShareMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isBlank()) return "*/*"
        if (ext == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun sendSelectedFiles(context: Context, target: FileNode? = null) {
        val visibleItems = uiState.visibleSortedItems()
        val chosen = when {
            target != null && target.id in uiState.selectedIds && uiState.selectedIds.size > 1 ->
                visibleItems.filter { it.id in uiState.selectedIds }
            target != null -> listOf(target)
            uiState.selectedIds.isNotEmpty() -> visibleItems.filter { it.id in uiState.selectedIds }
            else -> emptyList()
        }

        if (chosen.isEmpty()) {
            showToast("Chọn tệp cần gửi.")
            return
        }

        val fileNodes = chosen.filterNot { it.isFolder }
        if (fileNodes.isEmpty()) {
            showToast("Không hỗ trợ gửi trực tiếp thư mục.")
            return
        }

        val resolvedFiles = fileNodes.mapNotNull { node ->
            resolveShareableFile(node)
        }

        if (resolvedFiles.isEmpty()) {
            showToast(
                if (isRealLocalSource()) {
                    "Không tìm thấy tệp trên bộ nhớ để gửi."
                } else {
                    "Chỉ hỗ trợ gửi tệp có trên bộ nhớ thiết bị."
                }
            )
            return
        }

        val uris = ArrayList<Uri>(resolvedFiles.size)
        for (file in resolvedFiles) {
            val uri = buildShareUri(context, file) ?: continue
            uris.add(uri)
        }

        if (uris.isEmpty()) {
            showToast("Không tạo được liên kết chia sẻ tệp.")
            return
        }

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = resolveShareMimeType(resolvedFiles.first().name)
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooserTitle = if (uris.size == 1) {
            "Gửi ${fitDisplayText(resolvedFiles.first().name, 26)}"
        } else {
            "Gửi ${uris.size} tệp"
        }

        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val launched = runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

        uiState = uiState.copy(
            longPressTarget = null,
            toastMessage = if (launched) null else "Không mở được ứng dụng gửi tệp."
        )
    }

    fun stageClipboard(mode: ClipboardMode) {
        val chosen = uiState.visibleSortedItems().filter { it.id in uiState.selectedIds }
        if (chosen.isEmpty()) {
            showToast("Chọn ít nhất một mục.")
            return
        }
        val clip = ClipboardState(
            mode = mode,
            fromSource = uiState.source,
            fromStack = uiState.folderStack,
            sourceItemIds = chosen.map { it.id },
            items = chosen.map { it.deepClone() }
        )
        uiState = uiState.copy(
            clipboard = clip,
            selectMode = false,
            selectedIds = emptySet(),
            longPressTarget = null,
            toastMessage = if (mode == ClipboardMode.MOVE) {
                "Đã chọn di chuyển ${chosen.size} mục. Mở thư mục đích rồi nhấn Dán."
            } else {
                "Đã sao chép ${chosen.size} mục vào bộ nhớ tạm."
            }
        )
    }

    private fun computeFileTreeBytes(target: File): Long {
        if (!target.exists()) return 0L
        if (target.isFile) return target.length().coerceAtLeast(0L)
        var total = 0L
        val children = target.listFiles() ?: return 0L
        for (child in children) {
            total += computeFileTreeBytes(child)
        }
        return total
    }

    fun pasteClipboard() {
        val clip = uiState.clipboard ?: run {
            showToast("Bộ nhớ tạm trống.")
            return
        }

        if (isRealLocalSource()) {
            val destDir = File(uiState.currentPath())
            if (!destDir.exists()) {
                destDir.mkdirs()
            }
            if (!destDir.exists() || !destDir.canWrite()) {
                showToast("Không có quyền ghi thư mục ${fitDisplayText(destDir.name, 20)}.")
                return
            }

            val existingNames = (destDir.list()?.map { it.lowercase(Locale.ROOT) } ?: emptyList())
                .toMutableSet()
            val originBasePath = buildPathFromParts(clip.fromSource, clip.fromStack)
            val isMove = clip.mode == ClipboardMode.MOVE
            val statusPrefix = if (isMove) {
                "Di chuyển ${clip.items.size} mục"
            } else {
                "Sao chép ${clip.items.size} mục"
            }
            val targetSource = uiState.source
            isArchiveTaskRunning = true

            uiState = uiState.copy(
                longPressTarget = null,
                operationProgress = 0f,
                operationLabel = "$statusPrefix • 0%",
                toastMessage = "$statusPrefix (0%)"
            )

            Thread {
                var successCount = 0
                var failCount = 0

                fun uniqueRealName(desired: String, isFolder: Boolean): String {
                    if (desired.lowercase(Locale.ROOT) !in existingNames) {
                        existingNames.add(desired.lowercase(Locale.ROOT))
                        return desired
                    }
                    if (isFolder) {
                        var idx = 1
                        while ("$desired ($idx)".lowercase(Locale.ROOT) in existingNames) idx++
                        val out = "$desired ($idx)"
                        existingNames.add(out.lowercase(Locale.ROOT))
                        return out
                    }
                    val match = Regex("""(\.tar\.gz|\.[^.]+)$""", RegexOption.IGNORE_CASE).find(desired)
                    return if (match != null) {
                        val ext = match.value
                        val stem = desired.removeSuffix(ext)
                        var idx = 1
                        while ("$stem ($idx)$ext".lowercase(Locale.ROOT) in existingNames) idx++
                        val out = "$stem ($idx)$ext"
                        existingNames.add(out.lowercase(Locale.ROOT))
                        out
                    } else {
                        var idx = 1
                        while ("$desired ($idx)".lowercase(Locale.ROOT) in existingNames) idx++
                        val out = "$desired ($idx)"
                        existingNames.add(out.lowercase(Locale.ROOT))
                        out
                    }
                }

                val sourceEntries = clip.items.mapNotNull { node ->
                    val srcFile = File(node.realFilePath ?: "$originBasePath/${node.name}")
                    if (srcFile.exists()) {
                        Pair(srcFile, computeFileTreeBytes(srcFile))
                    } else {
                        failCount++
                        null
                    }
                }
                val totalBytes = sourceEntries.sumOf { it.second }
                val totalItems = sourceEntries.size.coerceAtLeast(1)
                var copiedBytes = 0L
                var completedItems = 0
                var lastPct = -1

                fun publishProgress(forceRatio: Float? = null) {
                    val ratio = forceRatio ?: if (totalBytes > 0L) {
                        (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                    } else {
                        (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 0.99f)
                    }
                    val pct = (ratio * 100f).toInt()
                    if (pct != lastPct || forceRatio != null) {
                        lastPct = pct
                        postProgress(ratio, statusPrefix)
                    }
                }

                fun copyFileOrDir(src: File, dst: File): Boolean {
                    if (!src.exists()) return false
                    if (src.isDirectory) {
                        if (!dst.exists() && !dst.mkdirs()) return false
                        val children = src.listFiles() ?: return true
                        for (child in children) {
                            if (!copyFileOrDir(child, File(dst, child.name))) {
                                return false
                            }
                        }
                        return true
                    } else {
                        dst.parentFile?.mkdirs()
                        val buf = ByteArray(65536)
                        BufferedInputStream(FileInputStream(src), 65536).use { input ->
                            BufferedOutputStream(FileOutputStream(dst), 65536).use { output ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    output.write(buf, 0, n)
                                    copiedBytes += n
                                    publishProgress()
                                }
                            }
                        }
                        return dst.exists()
                    }
                }

                for ((srcFile, _) in sourceEntries) {
                    val finalName = uniqueRealName(srcFile.name, srcFile.isDirectory)
                    val dstFile = File(destDir, finalName)
                    val copied = runCatching { copyFileOrDir(srcFile, dstFile) }.getOrDefault(false)
                    if (copied) {
                        if (isMove) {
                            val deletedSrc = runCatching { srcFile.deleteRecursively() }.getOrDefault(false)
                            if (deletedSrc) {
                                successCount++
                            } else {
                                failCount++
                            }
                        } else {
                            successCount++
                        }
                    } else {
                        runCatching { if (dstFile.exists()) dstFile.deleteRecursively() }
                        failCount++
                    }
                    completedItems++
                    publishProgress()
                }

                isArchiveTaskRunning = false
                archiveTaskGeneration++
                val destLabel = fitDisplayText(destDir.name.ifBlank { "thư mục" }, 20)
                val msg = when {
                    successCount > 0 && failCount == 0 && isMove ->
                        "Đã di chuyển $successCount mục sang \"$destLabel\" (100%)."
                    successCount > 0 && failCount == 0 ->
                        "Đã sao chép $successCount mục sang \"$destLabel\" (100%)."
                    successCount > 0 ->
                        "Xong $successCount mục, lỗi $failCount mục."
                    else ->
                        "Không ghi được tệp. Kiểm tra quyền bộ nhớ."
                }

                mainHandler.post {
                    uiState = uiState.copy(
                        clipboard = if (isMove && successCount > 0) null else clip,
                        operationProgress = null,
                        operationLabel = null,
                        toastMessage = fitDisplayText(msg, 76)
                    )
                    refreshRealStorageMetadata(targetSource)
                }
            }.start()
            return
        }

        val targetList = uiState.currentRawItems().toMutableList()
        val inserted = mutableListOf<FileNode>()

        for (rawNode in clip.items) {
            val cloned = rawNode.deepClone()
            val dedupedName = deduplicateName(cloned.name, cloned.isFolder, targetList)
            val finalNode = cloned.copy(name = dedupedName)
            targetList.add(0, finalNode)
            inserted.add(finalNode)
        }

        var nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, targetList)
        var movedNote = ""
        if (clip.mode == ClipboardMode.MOVE) {
            val originList = getItemsAt(nextTrees, clip.fromSource, clip.fromStack)
                .filterNot { it.id in clip.sourceItemIds }
            nextTrees = replaceItemsAt(nextTrees, clip.fromSource, clip.fromStack, originList)
            movedNote = " (đã di chuyển)"
        }

        val addedBytes = inserted.sumOf { if (it.isFolder) 4096L else parseSizeToBytes(it.size) }
        val meta = uiState.currentMetadata()
        val updatedMeta = meta.copy(
            usedBytes = (meta.usedBytes + addedBytes).coerceAtMost((meta.totalBytes * 0.96).toLong())
        )

        uiState = uiState.copy(
            trees = nextTrees,
            storageMeta = uiState.storageMeta + (uiState.source to updatedMeta),
            clipboard = if (clip.mode == ClipboardMode.MOVE) null else clip,
            longPressTarget = null,
            operationProgress = null,
            operationLabel = null,
            toastMessage = "Đã dán ${inserted.size} mục$movedNote (100%)."
        )
    }

    fun openCreateModal(kind: String) {
        uiState = uiState.copy(createModalKind = kind)
    }

    fun closeCreateModal() {
        uiState = uiState.copy(createModalKind = null)
    }

    private fun uniqueNameAgainstSet(desired: String, isFolder: Boolean, usedLower: Set<String>): String {
        if (desired.lowercase(Locale.ROOT) !in usedLower) return desired
        if (isFolder) {
            var idx = 1
            while ("$desired ($idx)".lowercase(Locale.ROOT) in usedLower) idx++
            return "$desired ($idx)"
        }
        val match = Regex("""(\.tar\.gz|\.[^.]+)$""", RegexOption.IGNORE_CASE).find(desired)
        if (match != null) {
            val ext = match.value
            val stem = desired.removeSuffix(ext)
            var idx = 1
            while ("$stem ($idx)$ext".lowercase(Locale.ROOT) in usedLower) idx++
            return "$stem ($idx)$ext"
        }
        var idx = 1
        while ("$desired ($idx)".lowercase(Locale.ROOT) in usedLower) idx++
        return "$desired ($idx)"
    }

    fun confirmCreate(rawName: String, textBody: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            showToast("Vui lòng nhập tên hợp lệ.")
            return
        }
        val isTxt = uiState.createModalKind == "txt"
        val baseDesired = if (isTxt) {
            if (trimmed.contains('.')) trimmed else "$trimmed.txt"
        } else {
            trimmed
        }

        if (isRealLocalSource()) {
            val targetDir = File(uiState.currentPath())
            if (!targetDir.exists()) {
                runCatching { targetDir.mkdirs() }
            }
            if (!targetDir.exists() || !targetDir.isDirectory || !targetDir.canWrite()) {
                showToast("Không có quyền ghi thư mục hiện tại.")
                return
            }

            val existingNames = targetDir.list()?.map { it.lowercase(Locale.ROOT) }?.toSet() ?: emptySet()
            val finalName = uniqueNameAgainstSet(baseDesired, !isTxt, existingNames)
            val outFile = File(targetDir, finalName)
            val targetSource = uiState.source
            val shortName = fitDisplayText(finalName, 24)

            uiState = uiState.copy(createModalKind = null)

            Thread {
                val createResult: Pair<Boolean, String> = runCatching {
                    if (isTxt) {
                        val bytes = textBody.toByteArray(StandardCharsets.UTF_8)
                        outFile.outputStream().use { fos ->
                            fos.write(bytes)
                            fos.flush()
                        }
                        if (outFile.exists() && outFile.isFile) {
                            true to "Đã tạo tệp \"$shortName\"."
                        } else {
                            false to "Không tạo được tệp \"$shortName\"."
                        }
                    } else {
                        val ok = outFile.mkdirs() || (outFile.exists() && outFile.isDirectory)
                        if (ok) {
                            true to "Đã tạo thư mục \"$shortName\"."
                        } else {
                            false to "Không tạo được thư mục \"$shortName\"."
                        }
                    }
                }.getOrElse { e ->
                    runCatching { if (outFile.exists()) outFile.delete() }
                    val reason = fitDisplayText(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName, 36)
                    false to "Lỗi tạo \"$shortName\": $reason"
                }

                mainHandler.post {
                    showToast(createResult.second)
                    if (createResult.first) {
                        refreshRealStorageMetadata(targetSource)
                    }
                }
            }.start()
            return
        }

        val session = activeRemoteSession
        if (uiState.source.isNetwork && uiState.source in uiState.connectedSources && session != null) {
            val currentList = uiState.currentRawItems()
            val usedLower = currentList.map { it.name.lowercase(Locale.ROOT) }.toSet()
            val finalName = uniqueNameAgainstSet(baseDesired, !isTxt, usedLower)
            val baseRemote = uiState.currentPath().trimEnd('/')
            val remoteTarget = if (baseRemote.isBlank()) "/$finalName" else "$baseRemote/$finalName"
            val src = uiState.source
            val showHidden = uiState.settings.showHidden
            val shortName = fitDisplayText(finalName, 24)

            uiState = uiState.copy(createModalKind = null)

            Thread {
                val result: Pair<Boolean, String> = runCatching {
                    runBlocking {
                        if (isTxt) {
                            val bytes = textBody.toByteArray(StandardCharsets.UTF_8)
                            session.openOutputStream(remoteTarget).use { out ->
                                out.write(bytes)
                                out.flush()
                            }
                            true to "Đã tạo tệp \"$shortName\" trên ${src.label}."
                        } else {
                            val ok = session.createDirectory(remoteTarget)
                            if (ok) {
                                true to "Đã tạo thư mục \"$shortName\" trên ${src.label}."
                            } else {
                                false to "Không tạo được thư mục \"$shortName\"."
                            }
                        }
                    }
                }.getOrElse { e ->
                    false to fitDisplayText("Lỗi tạo trên ${src.label}: ${e.message ?: e.javaClass.simpleName}", 68)
                }

                mainHandler.post {
                    showToast(result.second)
                    if (result.first && activeRemoteSession === session && uiState.source == src) {
                        Thread {
                            runCatching {
                                val updated = runBlocking {
                                    session.listDirectory(baseRemote.ifBlank { "/" }, showHidden)
                                }
                                mainHandler.post {
                                    if (uiState.source == src) {
                                        uiState = uiState.copy(trees = uiState.trees + (src to updated))
                                    }
                                }
                            }
                        }.start()
                    }
                }
            }.start()
            return
        }

        val currentList = uiState.currentRawItems().toMutableList()
        val finalName = deduplicateName(baseDesired, !isTxt, currentList)
        val shortName = fitDisplayText(finalName, 24)

        val newNode = if (isTxt) {
            FileNode(
                name = finalName,
                isFolder = false,
                size = formatSize(textBody.toByteArray(StandardCharsets.UTF_8).size.toLong()),
                notes = "Tệp văn bản mới",
                textContent = textBody
            )
        } else {
            FileNode(name = finalName, isFolder = true)
        }
        currentList.add(0, newNode)
        val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
        uiState = uiState.copy(
            trees = nextTrees,
            createModalKind = null,
            toastMessage = if (isTxt) "Đã tạo tệp \"$shortName\"." else "Đã tạo thư mục \"$shortName\"."
        )
    }

    fun openInfoModal(item: FileNode) {
        val initialPath = item.realFilePath?.takeIf { it.isNotBlank() }
            ?: "${uiState.currentPath()}/${item.name}"
        uiState = uiState.copy(
            infoModalTarget = item,
            infoModalDetail = FileDetailInfo(
                fileFormat = FileDetailReader.detectFileFormat(item),
                formattedTime = item.modified.ifBlank { "—" },
                fullPath = initialPath,
                isComputing = true
            ),
            longPressTarget = null
        )
        val basePath = uiState.currentPath()
        val ctx = appContext
        Thread {
            val detail = FileDetailReader.readDetails(ctx, item, basePath)
            mainHandler.post {
                if (uiState.infoModalTarget?.id == item.id) {
                    uiState = uiState.copy(infoModalDetail = detail)
                }
            }
        }.start()
    }

    fun closeInfoModal() {
        uiState = uiState.copy(infoModalTarget = null, infoModalDetail = null)
    }

    fun saveItemInfo(targetId: String, newName: String, newNotes: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            showToast("Tên không được để trống.")
            return
        }
        val targetItem = uiState.currentRawItems().find { it.id == targetId }
        if (targetItem != null && isRealLocalSource()) {
            val currentPath = targetItem.realFilePath ?: "${uiState.currentPath()}/${targetItem.name}"
            val oldFile = File(currentPath)
            if (oldFile.exists() && oldFile.name != trimmed) {
                val parentDir = oldFile.parentFile ?: File(uiState.currentPath())
                val newFile = File(parentDir, trimmed)
                if (newFile.exists()) {
                    showToast("Đã tồn tại tên \"${fitDisplayText(trimmed, 24)}\".")
                    return
                }
                if (!oldFile.renameTo(newFile)) {
                    showToast("Không thể đổi tên tệp.")
                    return
                }
            }
        }

        val currentList = uiState.currentRawItems().map { item ->
            if (item.id == targetId) {
                val updatedRealPath = if (isRealLocalSource()) {
                    val baseReal = item.realFilePath ?: "${uiState.currentPath()}/${item.name}"
                    val parent = File(baseReal).parent
                    if (parent != null) "$parent/$trimmed" else item.realFilePath
                } else {
                    item.realFilePath
                }
                item.copy(
                    name = trimmed,
                    notes = newNotes.trim(),
                    modified = todayShort(),
                    realFilePath = updatedRealPath
                )
            } else item
        }
        val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
        uiState = uiState.copy(
            trees = nextTrees,
            infoModalTarget = null,
            infoModalDetail = null,
            selectedIds = emptySet(),
            selectMode = false,
            toastMessage = "Đã lưu thông tin mục."
        )
    }

    fun closeMediaModal() {
        audioPlayer.setOnVideoSizeChangedListener(null)
        audioPlayer.attachSurfaceHolder(null)
        audioPlayer.stopAndRelease()
        stopAudioTicker()
        uiState = uiState.copy(
            mediaModalTarget = null,
            isAudioPlaying = false,
            mediaPositionMs = 0L,
            mediaDurationMs = 0L
        )
    }

    fun navigateMedia(delta: Int) {
        val current = uiState.mediaModalTarget ?: return
        val mediaItems = uiState.visibleSortedItems().filter {
            it.detectKind() in setOf(ItemKind.IMAGE, ItemKind.VIDEO, ItemKind.AUDIO)
        }
        val idx = mediaItems.indexOfFirst { it.id == current.id }
        val nextIdx = idx + delta
        if (idx >= 0 && nextIdx in mediaItems.indices) {
            prepareMediaModal(mediaItems[nextIdx])
        }
    }

    fun openDocModal(item: FileNode) {
        val resolvedFile = if (isRealLocalSource()) resolveTargetFileForItem(item) else null
        val initialNode = if (resolvedFile != null && resolvedFile.exists()) {
            item.copy(realFilePath = resolvedFile.absolutePath)
        } else {
            item
        }
        uiState = uiState.copy(docModalTarget = initialNode, infoModalTarget = null, infoModalDetail = null)

        if (isRealLocalSource() && resolvedFile != null) {
            val currentSource = uiState.source
            val currentStack = uiState.folderStack
            Thread {
                val diskText = readLocalTextUtf8(resolvedFile) ?: return@Thread
                val actualSize = formatSize(resolvedFile.length().coerceAtLeast(0L))
                mainHandler.post {
                    val updatedNode = initialNode.copy(
                        realFilePath = resolvedFile.absolutePath,
                        textContent = diskText,
                        size = actualSize
                    )
                    val updatedList = getItemsAt(uiState.trees, currentSource, currentStack).map { row ->
                        if (row.id == item.id) updatedNode else row
                    }
                    val nextTrees = if (updatedList.isNotEmpty()) {
                        replaceItemsAt(uiState.trees, currentSource, currentStack, updatedList)
                    } else {
                        uiState.trees
                    }
                    uiState = uiState.copy(
                        trees = nextTrees,
                        docModalTarget = if (uiState.docModalTarget?.id == item.id) updatedNode else uiState.docModalTarget
                    )
                }
            }.start()
        }
    }

    fun closeDocModal() {
        uiState = uiState.copy(docModalTarget = null)
    }

    fun saveDocText(itemId: String, newContent: String) {
        val targetItem = uiState.currentRawItems().find { it.id == itemId }
            ?: uiState.docModalTarget?.takeIf { it.id == itemId }
        val bytes = newContent.toByteArray(StandardCharsets.UTF_8)
        val formattedSize = formatSize(bytes.size.toLong())
        val updatedDate = todayShort()

        if (targetItem != null && isRealLocalSource()) {
            val targetFile = resolveTargetFileForItem(targetItem)
            val parentDir = targetFile.parentFile
            if (parentDir != null && !parentDir.exists()) {
                runCatching { parentDir.mkdirs() }
            }
            if (parentDir == null || !parentDir.exists() || !parentDir.canWrite() || (targetFile.exists() && !targetFile.canWrite())) {
                showToast("Không có quyền ghi tệp \"${fitDisplayText(targetItem.name, 22)}\".")
                return
            }

            val currentList = uiState.currentRawItems().map { item ->
                if (item.id == itemId) {
                    item.copy(
                        realFilePath = targetFile.absolutePath,
                        textContent = newContent,
                        size = formattedSize,
                        modified = updatedDate
                    )
                } else item
            }
            val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
            val updatedItem = currentList.find { it.id == itemId }
            val targetSource = uiState.source
            val targetStack = uiState.folderStack
            val shortName = fitDisplayText(targetItem.name, 24)

            uiState = uiState.copy(
                trees = nextTrees,
                docModalTarget = updatedItem,
                toastMessage = "Đang lưu \"$shortName\"..."
            )

            Thread {
                val writeResult: Pair<Boolean, String> = runCatching {
                    BufferedOutputStream(FileOutputStream(targetFile), 65536).use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                    if (targetFile.exists() && targetFile.isFile) {
                        true to "Đã lưu \"$shortName\"."
                    } else {
                        false to "Không ghi được \"$shortName\"."
                    }
                }.getOrElse { err ->
                    false to fitDisplayText("Lỗi lưu \"$shortName\": ${err.message ?: err.javaClass.simpleName}", 68)
                }

                mainHandler.post {
                    val verifiedText = if (writeResult.first) {
                        readLocalTextUtf8(targetFile) ?: newContent
                    } else {
                        newContent
                    }
                    val actualSize = if (writeResult.first && targetFile.exists()) {
                        formatSize(targetFile.length().coerceAtLeast(0L))
                    } else {
                        formattedSize
                    }
                    val syncedList = getItemsAt(uiState.trees, targetSource, targetStack).map { item ->
                        if (item.id == itemId) {
                            item.copy(
                                realFilePath = targetFile.absolutePath,
                                textContent = verifiedText,
                                size = actualSize
                            )
                        } else item
                    }
                    val syncedTrees = if (syncedList.isNotEmpty()) {
                        replaceItemsAt(uiState.trees, targetSource, targetStack, syncedList)
                    } else {
                        uiState.trees
                    }
                    val syncedDoc = uiState.docModalTarget?.let { doc ->
                        if (doc.id == itemId) {
                            doc.copy(
                                realFilePath = targetFile.absolutePath,
                                textContent = verifiedText,
                                size = actualSize
                            )
                        } else doc
                    }
                    uiState = uiState.copy(
                        trees = syncedTrees,
                        docModalTarget = syncedDoc,
                        toastMessage = writeResult.second
                    )
                    if (writeResult.first) {
                        refreshRealStorageMetadata(targetSource)
                    }
                }
            }.start()
            return
        }

        val session = activeRemoteSession
        if (targetItem != null && uiState.source.isNetwork && uiState.source in uiState.connectedSources && session != null) {
            val baseRemote = uiState.currentPath().trimEnd('/')
            val remotePath = targetItem.realFilePath?.takeIf { it.isNotBlank() }
                ?: if (baseRemote.isBlank()) "/${targetItem.name}" else "$baseRemote/${targetItem.name}"
            val src = uiState.source
            val shortName = fitDisplayText(targetItem.name, 24)

            val currentList = uiState.currentRawItems().map { item ->
                if (item.id == itemId) {
                    item.copy(
                        textContent = newContent,
                        size = formattedSize,
                        modified = updatedDate
                    )
                } else item
            }
            val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
            val updatedItem = currentList.find { it.id == itemId }

            uiState = uiState.copy(
                trees = nextTrees,
                docModalTarget = updatedItem,
                toastMessage = "Đang lưu \"$shortName\"..."
            )

            Thread {
                val writeResult: Pair<Boolean, String> = runCatching {
                    runBlocking {
                        session.openOutputStream(remotePath).use { out ->
                            out.write(bytes)
                            out.flush()
                        }
                    }
                    true to "Đã lưu \"$shortName\" (${src.label})."
                }.getOrElse { err ->
                    false to fitDisplayText("Lỗi lưu: ${err.message ?: err.javaClass.simpleName}", 68)
                }

                mainHandler.post {
                    showToast(writeResult.second)
                    if (writeResult.first && activeRemoteSession === session && uiState.source == src) {
                        refreshRemoteDirectory(src, baseRemote.ifBlank { "/" })
                    }
                }
            }.start()
            return
        }

        val currentList = uiState.currentRawItems().map { item ->
            if (item.id == itemId) {
                item.copy(
                    textContent = newContent,
                    size = formattedSize,
                    modified = updatedDate
                )
            } else item
        }
        val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
        val updatedItem = currentList.find { it.id == itemId }
        val shortName = fitDisplayText(updatedItem?.name ?: "tài liệu", 24)
        uiState = uiState.copy(
            trees = nextTrees,
            docModalTarget = updatedItem,
            toastMessage = "Đã lưu \"$shortName\"."
        )
    }

    fun closeArchiveModal() {
        uiState = uiState.copy(
            archiveModalTarget = null,
            archiveRequiresPassword = false,
            archivePassword = "",
            archiveErrorMessage = null
        )
    }

    fun extractArchive(
        archive: FileNode,
        entries: List<ArchiveEntryItem>?,
        intoSubfolder: Boolean,
        extractAll: Boolean = false,
        passwordInput: String = uiState.archivePassword
    ) {
        if (uiState.canCancelActiveArchiveTask) {
            showToast("Đang có tác vụ nén/giải nén chạy. Hãy hủy hoặc chờ hoàn tất.")
            return
        }

        val archiveList = archive.archiveEntries.orEmpty()
        val effectiveEntries = if (extractAll && archiveList.isNotEmpty()) {
            archiveList
        } else {
            entries.orEmpty()
        }

        if (!extractAll && effectiveEntries.isEmpty()) {
            showToast("Chọn ít nhất một mục để giải nén.")
            return
        }

        if (isRealLocalSource()) {
            val archiveFile = resolveArchiveFile(archive)
            if (archiveFile == null || !archiveFile.exists()) {
                showToast("Không tìm thấy tệp nén.")
                return
            }
            val isZip = isZipLikeName(archive.name)
            val isSevenZ = archive.name.endsWith(".7z", ignoreCase = true)
            val isGzipTar = isTarGzipName(archive.name)
            val isTar = isGzipTar || archive.name.endsWith(".tar", ignoreCase = true)
            val isIso = isIsoName(archive.name)
            if (!isZip && !isSevenZ && !isTar && !isIso) {
                showToast("Hỗ trợ giải nén .zip, .apk, .7z, .tar, .tar.gz, .tgz, .iso.")
                return
            }

            if (isZip) {
                val zfCheck = runCatching { Zip4jFile(archiveFile) }.getOrNull()
                val needsPassword = zfCheck?.isEncrypted == true || uiState.archiveRequiresPassword
                if (needsPassword && passwordInput.isEmpty()) {
                    val currentEntries = archive.archiveEntries.orEmpty().ifEmpty {
                        uiState.archiveModalTarget?.archiveEntries.orEmpty()
                    }
                    uiState = uiState.copy(
                        archiveModalTarget = archive.copy(archiveEntries = currentEntries),
                        archiveRequiresPassword = true,
                        archiveErrorMessage = "Tệp nén có mật khẩu. Nhập mật khẩu để giải nén.",
                        toastMessage = "Nhập mật khẩu tệp nén."
                    )
                    return
                }
            } else if (isSevenZ) {
                val key = archiveCacheKey(archiveFile)
                val needsPassword = (archiveEncryptedCache[key] == true || uiState.archiveRequiresPassword) && archiveList.isEmpty()
                if (needsPassword && passwordInput.isEmpty()) {
                    val currentEntries = archive.archiveEntries.orEmpty().ifEmpty {
                        uiState.archiveModalTarget?.archiveEntries.orEmpty()
                    }
                    uiState = uiState.copy(
                        archiveModalTarget = archive.copy(archiveEntries = currentEntries),
                        archiveRequiresPassword = true,
                        archiveErrorMessage = "Tệp 7Z có mật khẩu. Nhập mật khẩu để giải nén.",
                        toastMessage = "Nhập mật khẩu tệp 7Z."
                    )
                    return
                }
            }

            val parentDir = File(uiState.currentPath())
            val existingNames = (parentDir.list()?.map { it.lowercase(Locale.ROOT) } ?: emptyList()).toSet()
            val rawBaseSubName = archive.name.replace(
                Regex("""\.(tar\.gz|zip|apk|xapk|apks|tar|tgz|7z|rar|iso)$""", RegexOption.IGNORE_CASE),
                ""
            ) + "_giai_nen"
            val baseSubName = sanitizeEntrySegment(rawBaseSubName)
            var finalSubName = baseSubName
            var subIdx = 1
            while (finalSubName.lowercase(Locale.ROOT) in existingNames) {
                finalSubName = "$baseSubName ($subIdx)"
                subIdx++
            }

            val baseDir = if (intoSubfolder) {
                File(parentDir, finalSubName).apply { mkdirs() }
            } else {
                parentDir
            }

            if (!baseDir.exists() || !baseDir.canWrite()) {
                showToast("Không có quyền ghi vào thư mục đích.")
                return
            }

            val selectedNames = if (extractAll) {
                emptySet()
            } else {
                effectiveEntries.map { it.name.replace('\\', '/').trim('/') }.toSet()
            }

            val statusPrefix = "Giải nén ${fitDisplayText(archive.name, 22)}"
            val targetSource = uiState.source
            archiveCancelFlag.set(false)
            isArchiveTaskRunning = true
            archiveTaskGeneration++
            activeArchiveCreatedSubdir = if (intoSubfolder) baseDir else null
            activeArchiveOutputFile = null
            activeArchiveTempDir = null

            uiState = uiState.copy(
                archiveModalTarget = null,
                archiveErrorMessage = null,
                operationProgress = 0f,
                operationLabel = "$statusPrefix • 0%",
                activeArchiveTaskKind = ArchiveTaskKind.EXTRACT,
                activeArchiveTaskName = fitDisplayText(archive.name, 32),
                showCancelArchiveDialog = false,
                toastMessage = "$statusPrefix (0%)"
            )

            val worker = Thread {
                beginArchiveTask(
                    kind = ArchiveTaskKind.EXTRACT,
                    displayName = archive.name,
                    createdSubdir = if (intoSubfolder) baseDir else null
                )

                var extractedCount = 0
                var skippedErrorCount = 0
                var errorReason: String? = null
                var wrongPassword = false
                var wasCancelled = false

                val ok = try {
                    checkArchiveCancelled()
                    when {
                        isZip -> {
                            val zf = if (passwordInput.isNotEmpty()) {
                                Zip4jFile(archiveFile, passwordInput.toCharArray())
                            } else {
                                Zip4jFile(archiveFile)
                            }

                            val allHeaders = zf.fileHeaders.orEmpty()
                            val matchingHeaders = allHeaders.filter { header ->
                                val cleanEntryName = header.fileName.replace('\\', '/').trim('/')
                                cleanEntryName.isNotEmpty() && (
                                    extractAll ||
                                        cleanEntryName in selectedNames ||
                                        selectedNames.any { sel -> cleanEntryName.startsWith("$sel/") }
                                    )
                            }

                            val outcome = extractZipHeadersWithProgress(
                                zf = zf,
                                matchingHeaders = matchingHeaders,
                                baseDir = baseDir,
                                statusPrefix = statusPrefix
                            )
                            extractedCount = outcome.extractedCount
                            skippedErrorCount = outcome.skippedErrorCount
                            wrongPassword = outcome.wrongPassword
                            errorReason = outcome.lastErrorMessage
                            if (outcome.cancelled) {
                                throw ArchiveTaskCancelledException()
                            }
                            !wrongPassword && extractedCount > 0
                        }
                        isSevenZ -> {
                            extractedCount = extractSevenZFileWithProgress(
                                sevenZFile = archiveFile,
                                baseDir = baseDir,
                                selectedNames = selectedNames,
                                extractAll = extractAll,
                                passwordInput = passwordInput,
                                onProgress = { ratio -> postProgress(ratio, statusPrefix) }
                            )
                            extractedCount > 0
                        }
                        isIso -> {
                            extractedCount = extractIsoFileWithProgress(
                                isoFile = archiveFile,
                                baseDir = baseDir,
                                selectedNames = selectedNames,
                                extractAll = extractAll,
                                onProgress = { ratio -> postProgress(ratio, statusPrefix) }
                            )
                            extractedCount > 0
                        }
                        else -> {
                            extractedCount = extractTarFileWithProgress(
                                tarFile = archiveFile,
                                baseDir = baseDir,
                                selectedNames = selectedNames,
                                extractAll = extractAll,
                                isGzip = isGzipTar,
                                onProgress = { ratio -> postProgress(ratio, statusPrefix) }
                            )
                            extractedCount > 0
                        }
                    }
                } catch (_: ArchiveTaskCancelledException) {
                    wasCancelled = true
                    false
                } catch (ze: ZipException) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                        false
                    } else if (isWrongZipPasswordError(ze.message, ze.type)) {
                        wrongPassword = true
                        errorReason = "Mật khẩu giải nén không đúng."
                        false
                    } else if ((ze.message ?: "").contains("ZLIB", ignoreCase = true)) {
                        errorReason = "Luồng nén ZLIB bị thiếu dữ liệu hoặc tệp hỏng."
                        false
                    } else {
                        errorReason = fitDisplayText("Lỗi nén: ${ze.message ?: "tệp hỏng"}", 68)
                        false
                    }
                } catch (_: PasswordRequiredException) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                    } else {
                        wrongPassword = true
                        errorReason = "Mật khẩu 7Z không đúng hoặc còn thiếu."
                    }
                    false
                } catch (_: SecurityException) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                    } else {
                        errorReason = "Bị từ chối quyền ghi bộ nhớ."
                    }
                    false
                } catch (e: Exception) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                        false
                    } else {
                        val msgLower = (e.message ?: "").lowercase(Locale.ROOT)
                        if (isSevenZ && ("password" in msgLower || "encrypted" in msgLower || "aes" in msgLower)) {
                            wrongPassword = true
                            errorReason = "Mật khẩu 7Z không đúng."
                        } else {
                            errorReason = fitDisplayText("Lỗi giải nén: ${e.message ?: e.javaClass.simpleName}", 68)
                        }
                        false
                    }
                } finally {
                    isArchiveTaskRunning = false
                    archiveTaskGeneration++
                    if (wasCancelled) {
                        cleanupPartialArchiveArtifacts()
                    }
                    finishArchiveTaskState()
                }

                if (wasCancelled) {
                    mainHandler.post {
                        uiState = uiState.copy(
                            operationProgress = null,
                            operationLabel = null,
                            activeArchiveTaskKind = null,
                            activeArchiveTaskName = null,
                            showCancelArchiveDialog = false,
                            toastMessage = "Đã hủy tác vụ giải nén."
                        )
                        refreshRealStorageMetadata(targetSource)
                    }
                    return@Thread
                }

                if (intoSubfolder && extractedCount == 0 && !wrongPassword) {
                    runCatching { if (baseDir.exists()) baseDir.deleteRecursively() }
                }

                val shortSub = fitDisplayText(finalSubName, 20)
                val resultMsg = when {
                    wrongPassword -> errorReason ?: "Mật khẩu giải nén không đúng."
                    extractedCount > 0 && skippedErrorCount > 0 && intoSubfolder ->
                        "Đã giải nén $extractedCount mục vào \"$shortSub\" (bỏ qua $skippedErrorCount mục lỗi)."
                    extractedCount > 0 && skippedErrorCount > 0 ->
                        "Đã giải nén $extractedCount mục (bỏ qua $skippedErrorCount mục lỗi)."
                    ok && intoSubfolder -> "Đã giải nén $extractedCount mục vào \"$shortSub\" (100%)."
                    ok -> "Đã giải nén $extractedCount mục (100%)."
                    errorReason != null -> errorReason
                    else -> "Không có mục nào được trích xuất."
                }

                mainHandler.post {
                    if (wrongPassword) {
                        val currentEntries = archive.archiveEntries.orEmpty().ifEmpty {
                            uiState.archiveModalTarget?.archiveEntries.orEmpty()
                        }
                        uiState = uiState.copy(
                            archiveModalTarget = archive.copy(archiveEntries = currentEntries),
                            archiveRequiresPassword = true,
                            archiveErrorMessage = resultMsg,
                            operationProgress = null,
                            operationLabel = null,
                            activeArchiveTaskKind = null,
                            activeArchiveTaskName = null,
                            showCancelArchiveDialog = false,
                            toastMessage = fitDisplayText(resultMsg, 76)
                        )
                    } else {
                        uiState = uiState.copy(
                            archiveRequiresPassword = false,
                            archivePassword = "",
                            archiveErrorMessage = null,
                            operationProgress = null,
                            operationLabel = null,
                            activeArchiveTaskKind = null,
                            activeArchiveTaskName = null,
                            showCancelArchiveDialog = false,
                            toastMessage = fitDisplayText(resultMsg, 76)
                        )
                        if (extractedCount > 0) {
                            refreshRealStorageMetadata(targetSource)
                        }
                    }
                }
            }
            activeArchiveThread = worker
            worker.start()
            return
        }

        val currentList = uiState.currentRawItems().toMutableList()
        val extractedNodes = effectiveEntries.map { en ->
            FileNode(
                name = en.name.substringAfterLast('/').ifBlank { "tep_giai_nen.txt" },
                isFolder = en.isFolder,
                size = en.size.ifBlank { "1,2 KB" },
                notes = "Giải nén từ ${archive.name}",
                textContent = "Nội dung trích xuất từ ${archive.name}: ${en.name}"
            )
        }

        if (intoSubfolder) {
            val baseName = archive.name.replace(
                Regex("""\.(tar\.gz|zip|apk|xapk|apks|tar|tgz|7z|rar|iso)$""", RegexOption.IGNORE_CASE),
                ""
            ) + "_giai_nen"
            val folderName = deduplicateName(baseName, true, currentList)
            currentList.add(0, FileNode(name = folderName, isFolder = true, children = extractedNodes))
        } else {
            extractedNodes.asReversed().forEach { node ->
                val name = deduplicateName(node.name, node.isFolder, currentList)
                currentList.add(0, node.copy(name = name))
            }
        }
        val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, currentList)
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        uiState = uiState.copy(
            trees = nextTrees,
            archiveModalTarget = null,
            archiveRequiresPassword = false,
            archivePassword = "",
            archiveErrorMessage = null,
            operationProgress = null,
            operationLabel = null,
            activeArchiveTaskKind = null,
            activeArchiveTaskName = null,
            showCancelArchiveDialog = false,
            toastMessage = if (intoSubfolder) {
                "Đã giải nén ${extractedNodes.size} mục vào thư mục con (100%)."
            } else {
                "Đã giải nén ${extractedNodes.size} mục (100%)."
            }
        )
    }

    fun openCompressModal() {
        uiState = uiState.copy(showCompressModal = true, longPressTarget = null)
    }

    fun closeCompressModal() {
        uiState = uiState.copy(showCompressModal = false)
    }

    private fun collectLocalZipEntries(root: File, baseFolder: File): List<Pair<File, String>> {
        if (!root.exists()) return emptyList()
        if (root.isFile) {
            return listOf(root to root.name)
        }
        val result = mutableListOf<Pair<File, String>>()
        val rootRel = baseFolder.name.ifBlank { "thu_muc" }
        fun walk(cur: File, rel: String) {
            checkArchiveCancelled()
            val children = cur.listFiles().orEmpty()
            if (children.isEmpty()) {
                result.add(cur to "$rel/")
                return
            }
            for (child in children) {
                checkArchiveCancelled()
                val nextRel = "$rel/${child.name}"
                if (child.isDirectory) {
                    walk(child, nextRel)
                } else if (child.isFile) {
                    result.add(child to nextRel)
                }
            }
        }
        walk(root, rootRel)
        return result
    }

    private fun compressLocalSourcesToZip(
        sourceFiles: List<File>,
        outZipFile: File,
        password: String,
        onRangeProgress: (Float) -> Unit
    ): Boolean {
        checkArchiveCancelled()
        val allEntries = sourceFiles.flatMap { collectLocalZipEntries(it, it) }
        if (allEntries.isEmpty()) return false

        val totalBytes = allEntries.sumOf { (f, _) -> if (f.isFile) f.length().coerceAtLeast(0L) else 0L }
        val totalEntries = allEntries.size.coerceAtLeast(1)
        var doneBytes = 0L
        var doneEntries = 0
        var lastInnerPct = -1

        fun reportInner(ratio: Float, force: Boolean = false) {
            if (!isArchiveTaskRunning || isArchiveTaskCancelled()) return
            val clamped = ratio.coerceIn(0f, 1f)
            val pct = (clamped * 100f).toInt()
            if (force || pct != lastInnerPct) {
                lastInnerPct = pct
                onRangeProgress(clamped)
            }
        }

        reportInner(0f, force = true)

        if (password.isEmpty()) {
            val buf = ByteArray(65536)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZipFile), 65536)).use { zos ->
                for ((srcFile, entryName) in allEntries) {
                    checkArchiveCancelled()
                    if (srcFile.isDirectory) {
                        val dirName = if (entryName.endsWith("/")) entryName else "$entryName/"
                        zos.putNextEntry(ZipEntry(dirName))
                        zos.closeEntry()
                        doneEntries++
                    } else {
                        zos.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(srcFile), 65536).use { bis ->
                            while (true) {
                                checkArchiveCancelled()
                                val n = bis.read(buf)
                                if (n <= 0) break
                                zos.write(buf, 0, n)
                                doneBytes += n
                                val ratio = if (totalBytes > 0L) {
                                    doneBytes.toFloat() / totalBytes.toFloat()
                                } else {
                                    doneEntries.toFloat() / totalEntries.toFloat()
                                }
                                reportInner(ratio)
                            }
                        }
                        zos.closeEntry()
                        doneEntries++
                    }
                    val ratio = if (totalBytes > 0L) {
                        doneBytes.toFloat() / totalBytes.toFloat()
                    } else {
                        doneEntries.toFloat() / totalEntries.toFloat()
                    }
                    reportInner(ratio)
                }
            }
        } else {
            val encParams = ZipParameters().apply {
                compressionMethod = CompressionMethod.DEFLATE
                compressionLevel = CompressionLevel.NORMAL
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
            val zf = Zip4jFile(outZipFile, password.toCharArray()).apply {
                isRunInThread = true
            }
            val monitor = zf.progressMonitor

            try {
                sourceFiles.forEachIndexed { idx, srcFile ->
                    checkArchiveCancelled()
                    val itemEntries = collectLocalZipEntries(srcFile, srcFile)
                    val itemBytes = itemEntries.sumOf { (f, _) -> if (f.isFile) f.length().coerceAtLeast(0L) else 0L }
                    val baseRatio = if (totalBytes > 0L) {
                        doneBytes.toFloat() / totalBytes.toFloat()
                    } else {
                        idx.toFloat() / sourceFiles.size.coerceAtLeast(1).toFloat()
                    }
                    val spanRatio = if (totalBytes > 0L) {
                        itemBytes.toFloat() / totalBytes.toFloat()
                    } else {
                        1f / sourceFiles.size.coerceAtLeast(1).toFloat()
                    }

                    if (srcFile.isDirectory) {
                        zf.addFolder(srcFile, encParams)
                    } else {
                        zf.addFile(srcFile, encParams)
                    }

                    while (monitor.state == ProgressMonitor.State.BUSY) {
                        if (isArchiveTaskCancelled()) {
                            runCatching { monitor.isCancelAllTasks = true }
                            throw ArchiveTaskCancelledException()
                        }
                        val innerPct = (monitor.percentDone.coerceIn(0, 100)) / 100f
                        reportInner(baseRatio + spanRatio * innerPct)
                        try {
                            Thread.sleep(120L)
                        } catch (_: InterruptedException) {
                            runCatching { monitor.isCancelAllTasks = true }
                            throw ArchiveTaskCancelledException()
                        }
                    }

                    if (isArchiveTaskCancelled()) {
                        throw ArchiveTaskCancelledException()
                    }

                    if (monitor.result == ProgressMonitor.Result.ERROR) {
                        throw monitor.exception ?: RuntimeException("Lỗi nén ZIP có mật khẩu.")
                    }

                    doneBytes += itemBytes
                    doneEntries += itemEntries.size.coerceAtLeast(1)
                    val doneRatio = if (totalBytes > 0L) {
                        doneBytes.toFloat() / totalBytes.toFloat()
                    } else {
                        doneEntries.toFloat() / totalEntries.toFloat()
                    }
                    reportInner(doneRatio)
                }
            } catch (e: Exception) {
                runCatching { monitor.isCancelAllTasks = true }
                throw e
            }
        }

        checkArchiveCancelled()
        reportInner(1f, force = true)
        return outZipFile.exists() && outZipFile.length() > 0L
    }

    fun confirmCompress(baseNameInput: String, ext: String, password: String = "") {
        if (uiState.canCancelActiveArchiveTask) {
            showToast("Đang có tác vụ nén/giải nén chạy. Hãy hủy hoặc chờ hoàn tất.")
            return
        }

        val cur = uiState.currentRawItems().toMutableList()
        val chosen = if (uiState.selectedIds.isNotEmpty()) {
            cur.filter { it.id in uiState.selectedIds }
        } else {
            cur.take(2)
        }
        if (chosen.isEmpty()) {
            showToast("Không có mục nào để nén.")
            return
        }
        val cleanBase = baseNameInput.trim()
            .replace(Regex("""\.(tar\.gz|zip|tar|tgz|7z|rar|iso)$""", RegexOption.IGNORE_CASE), "")
            .ifBlank { "luu_tru_${uiState.source.id}" }

        val cleanExt = ext.trim().lowercase(Locale.ROOT).ifBlank { "zip" }
        val isIsoExt = cleanExt == "iso"
        val isZipExt = cleanExt == "zip"

        if (!isZipExt && !isIsoExt && (isRealLocalSource() || uiState.source.isNetwork)) {
            showToast("Định dạng .$cleanExt chưa hỗ trợ, hãy chọn .zip hoặc .iso.")
            return
        }

        if (isRealLocalSource()) {
            val basePath = uiState.currentPath()
            val targetDir = File(basePath)
            if (!targetDir.exists() || !targetDir.canWrite()) {
                showToast("Không thể ghi tệp nén vào thư mục.")
                return
            }
            val existingNames = (targetDir.list()?.map { it.lowercase(Locale.ROOT) } ?: emptyList()).toSet()
            var finalFileName = "$cleanBase.$cleanExt"
            var idx = 1
            while (finalFileName.lowercase(Locale.ROOT) in existingNames) {
                finalFileName = "$cleanBase ($idx).$cleanExt"
                idx++
            }
            val outFile = File(targetDir, finalFileName)
            val shortZipName = fitDisplayText(finalFileName, 22)
            val statusPrefix = "Nén $shortZipName"
            val targetSource = uiState.source

            archiveCancelFlag.set(false)
            isArchiveTaskRunning = true
            archiveTaskGeneration++
            activeArchiveCreatedSubdir = null
            activeArchiveOutputFile = outFile
            activeArchiveTempDir = null

            uiState = uiState.copy(
                showCompressModal = false,
                selectedIds = emptySet(),
                selectMode = false,
                operationProgress = 0f,
                operationLabel = "$statusPrefix • 0%",
                activeArchiveTaskKind = ArchiveTaskKind.COMPRESS,
                activeArchiveTaskName = fitDisplayText(finalFileName, 32),
                showCancelArchiveDialog = false,
                toastMessage = "$statusPrefix (0%)"
            )

            val worker = Thread {
                beginArchiveTask(
                    kind = ArchiveTaskKind.COMPRESS,
                    displayName = finalFileName,
                    outputFile = outFile
                )

                var lastPct = -1
                fun reportLocal(ratio: Float, force: Boolean = false) {
                    if (!isArchiveTaskRunning || isArchiveTaskCancelled()) return
                    val clamped = ratio.coerceIn(0f, 1f)
                    val pct = (clamped * 100f).toInt()
                    if (force || pct != lastPct) {
                        lastPct = pct
                        postProgress(clamped, statusPrefix)
                    }
                }

                var wasCancelled = false
                val created = try {
                    checkArchiveCancelled()
                    val sourceFiles = chosen.mapNotNull { node ->
                        val f = File(node.realFilePath ?: "$basePath/${node.name}")
                        if (f.exists()) f else null
                    }
                    if (sourceFiles.isEmpty()) {
                        false
                    } else {
                        reportLocal(0f, force = true)
                        val ok = if (isIsoExt) {
                            compressLocalSourcesToIso(
                                sourceFiles = sourceFiles,
                                outIsoFile = outFile,
                                onRangeProgress = { innerRatio ->
                                    reportLocal(innerRatio * 0.99f)
                                }
                            )
                        } else {
                            compressLocalSourcesToZip(
                                sourceFiles = sourceFiles,
                                outZipFile = outFile,
                                password = password,
                                onRangeProgress = { innerRatio ->
                                    reportLocal(innerRatio * 0.99f)
                                }
                            )
                        }
                        if (ok && !isArchiveTaskCancelled()) {
                            reportLocal(1f, force = true)
                        }
                        ok && !isArchiveTaskCancelled()
                    }
                } catch (_: ArchiveTaskCancelledException) {
                    wasCancelled = true
                    false
                } catch (_: Exception) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                    }
                    false
                } finally {
                    isArchiveTaskRunning = false
                    archiveTaskGeneration++
                    if (wasCancelled || !outFile.exists() || outFile.length() == 0L) {
                        runCatching { if (outFile.exists()) outFile.delete() }
                    }
                    finishArchiveTaskState()
                }

                if (wasCancelled) {
                    mainHandler.post {
                        uiState = uiState.copy(
                            operationProgress = null,
                            operationLabel = null,
                            activeArchiveTaskKind = null,
                            activeArchiveTaskName = null,
                            showCancelArchiveDialog = false,
                            toastMessage = "Đã hủy tác vụ nén."
                        )
                        refreshRealStorageMetadata(targetSource)
                    }
                    return@Thread
                }

                val msg = if (created) {
                    if (!isIsoExt && password.isNotEmpty()) {
                        "Đã nén có mật khẩu \"$shortZipName\" (100%)."
                    } else {
                        "Đã nén \"$shortZipName\" (100%)."
                    }
                } else {
                    "Nén thất bại. Kiểm tra quyền và dung lượng."
                }
                mainHandler.post {
                    uiState = uiState.copy(
                        operationProgress = null,
                        operationLabel = null,
                        activeArchiveTaskKind = null,
                        activeArchiveTaskName = null,
                        showCancelArchiveDialog = false,
                        toastMessage = fitDisplayText(msg, 76)
                    )
                    if (created) {
                        refreshRealStorageMetadata(targetSource)
                    }
                }
            }
            activeArchiveThread = worker
            worker.start()
            return
        }

        val session = activeRemoteSession
        if (uiState.source.isNetwork && uiState.source in uiState.connectedSources && session != null) {
            val usedLower = cur.map { it.name.lowercase(Locale.ROOT) }.toSet()
            val finalFileName = uniqueNameAgainstSet("$cleanBase.$cleanExt", false, usedLower)
            val baseRemote = uiState.currentPath().trimEnd('/')
            val remoteZipTarget = if (baseRemote.isBlank()) "/$finalFileName" else "$baseRemote/$finalFileName"
            val shortZipName = fitDisplayText(finalFileName, 22)
            val statusPrefix = "Nén $shortZipName"
            val targetSource = uiState.source
            val showHidden = uiState.settings.showHidden
            val cacheRoot = File(appContext?.cacheDir ?: File(System.getProperty("java.io.tmpdir", "/tmp")), "remote_compress_${System.currentTimeMillis()}")
            val outArchiveLocal = File(cacheRoot, finalFileName)

            archiveCancelFlag.set(false)
            isArchiveTaskRunning = true
            archiveTaskGeneration++
            activeArchiveCreatedSubdir = null
            activeArchiveOutputFile = outArchiveLocal
            activeArchiveTempDir = cacheRoot

            uiState = uiState.copy(
                showCompressModal = false,
                selectedIds = emptySet(),
                selectMode = false,
                operationProgress = 0f,
                operationLabel = "$statusPrefix • 0%",
                activeArchiveTaskKind = ArchiveTaskKind.COMPRESS,
                activeArchiveTaskName = fitDisplayText(finalFileName, 32),
                showCancelArchiveDialog = false,
                toastMessage = "$statusPrefix (0%)"
            )

            val worker = Thread {
                beginArchiveTask(
                    kind = ArchiveTaskKind.COMPRESS,
                    displayName = finalFileName,
                    outputFile = outArchiveLocal,
                    tempDir = cacheRoot
                )

                var lastPct = -1
                fun reportNetwork(ratio: Float, force: Boolean = false) {
                    if (!isArchiveTaskRunning || isArchiveTaskCancelled()) return
                    val clamped = ratio.coerceIn(0f, 1f)
                    val pct = (clamped * 100f).toInt()
                    if (force || pct != lastPct) {
                        lastPct = pct
                        postProgress(clamped, statusPrefix)
                    }
                }

                var wasCancelled = false
                val created = try {
                    checkArchiveCancelled()
                    cacheRoot.mkdirs()
                    runBlocking {
                        data class RemoteItemSpec(
                            val node: FileNode,
                            val remotePath: String,
                            val localPath: File,
                            val sizeBytes: Long
                        )

                        val totalKnownBytes = chosen.sumOf {
                            if (it.isFolder) 0L else parseSizeToBytes(it.size).coerceAtLeast(0L)
                        }
                        val totalItems = chosen.size.coerceAtLeast(1)
                        var downloadedBytes = 0L
                        var downloadedItems = 0
                        val buf = ByteArray(65536)

                        fun reportDownload() {
                            if (isArchiveTaskCancelled()) return
                            val dlRatio = if (totalKnownBytes > 0L) {
                                (downloadedBytes.toFloat() / totalKnownBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                (downloadedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
                            }
                            reportNetwork(dlRatio * 0.45f)
                        }

                        suspend fun downloadRemoteTree(
                            remotePath: String,
                            localTarget: File,
                            isFolder: Boolean,
                            knownSize: Long
                        ) {
                            checkArchiveCancelled()
                            if (!isFolder) {
                                localTarget.parentFile?.mkdirs()
                                var fileDone = 0L
                                session.openInputStream(remotePath).use { input ->
                                    BufferedOutputStream(FileOutputStream(localTarget), 65536).use { output ->
                                        while (true) {
                                            checkArchiveCancelled()
                                            val n = input.read(buf)
                                            if (n <= 0) break
                                            output.write(buf, 0, n)
                                            fileDone += n
                                            downloadedBytes += n
                                            reportDownload()
                                        }
                                    }
                                }
                                if (knownSize <= 0L && fileDone > 0L) {
                                    downloadedItems++
                                    reportDownload()
                                }
                            } else {
                                localTarget.mkdirs()
                                val children = session.listDirectory(remotePath, showHidden = true)
                                if (children.isEmpty()) {
                                    downloadedItems++
                                    reportDownload()
                                    return
                                }
                                for (child in children) {
                                    checkArchiveCancelled()
                                    val childRemote = child.realFilePath?.takeIf { it.isNotBlank() }
                                        ?: "${remotePath.trimEnd('/')}/${child.name}"
                                    val childLocal = File(localTarget, child.name)
                                    downloadRemoteTree(
                                        remotePath = childRemote,
                                        localTarget = childLocal,
                                        isFolder = child.isFolder,
                                        knownSize = parseSizeToBytes(child.size)
                                    )
                                }
                            }
                        }

                        reportNetwork(0f, force = true)
                        val downloadedSources = mutableListOf<File>()
                        for (node in chosen) {
                            checkArchiveCancelled()
                            val rPath = node.realFilePath?.takeIf { it.isNotBlank() }
                                ?: "${baseRemote.ifBlank { "/" }.trimEnd('/')}/${node.name}"
                            val lPath = File(cacheRoot, "src/${node.name}")
                            val spec = RemoteItemSpec(
                                node = node,
                                remotePath = rPath,
                                localPath = lPath,
                                sizeBytes = parseSizeToBytes(node.size)
                            )
                            downloadRemoteTree(
                                remotePath = spec.remotePath,
                                localTarget = spec.localPath,
                                isFolder = spec.node.isFolder,
                                knownSize = spec.sizeBytes
                            )
                            if (spec.localPath.exists()) {
                                downloadedSources.add(spec.localPath)
                            }
                            if (totalKnownBytes <= 0L) {
                                downloadedItems++
                                reportDownload()
                            }
                        }

                        if (downloadedSources.isEmpty()) return@runBlocking false
                        checkArchiveCancelled()

                        val packOk = if (isIsoExt) {
                            compressLocalSourcesToIso(
                                sourceFiles = downloadedSources,
                                outIsoFile = outArchiveLocal,
                                onRangeProgress = { inner ->
                                    reportNetwork(0.45f + inner * 0.49f)
                                }
                            )
                        } else {
                            compressLocalSourcesToZip(
                                sourceFiles = downloadedSources,
                                outZipFile = outArchiveLocal,
                                password = password,
                                onRangeProgress = { zipInner ->
                                    reportNetwork(0.45f + zipInner * 0.49f)
                                }
                            )
                        }
                        if (!packOk) return@runBlocking false
                        checkArchiveCancelled()

                        val zipTotalBytes = outArchiveLocal.length().coerceAtLeast(1L)
                        var uploadedBytes = 0L
                        BufferedInputStream(FileInputStream(outArchiveLocal), 65536).use { input ->
                            BufferedOutputStream(session.openOutputStream(remoteZipTarget), 65536).use { output ->
                                while (true) {
                                    checkArchiveCancelled()
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    output.write(buf, 0, n)
                                    uploadedBytes += n
                                    val upRatio = (uploadedBytes.toFloat() / zipTotalBytes.toFloat()).coerceIn(0f, 1f)
                                    reportNetwork(0.94f + upRatio * 0.05f)
                                }
                            }
                        }

                        if (!isArchiveTaskCancelled()) {
                            val refreshed = session.listDirectory(baseRemote.ifBlank { "/" }, showHidden)
                            mainHandler.post {
                                if (uiState.source == targetSource) {
                                    uiState = uiState.copy(trees = uiState.trees + (targetSource to refreshed))
                                }
                            }
                            reportNetwork(1f, force = true)
                            true
                        } else {
                            false
                        }
                    }
                } catch (_: ArchiveTaskCancelledException) {
                    wasCancelled = true
                    false
                } catch (_: Exception) {
                    if (isArchiveTaskCancelled()) {
                        wasCancelled = true
                    }
                    false
                } finally {
                    isArchiveTaskRunning = false
                    archiveTaskGeneration++
                    runCatching { cacheRoot.deleteRecursively() }
                    finishArchiveTaskState()
                }

                if (wasCancelled) {
                    mainHandler.post {
                        uiState = uiState.copy(
                            operationProgress = null,
                            operationLabel = null,
                            activeArchiveTaskKind = null,
                            activeArchiveTaskName = null,
                            showCancelArchiveDialog = false,
                            toastMessage = "Đã hủy tác vụ nén."
                        )
                    }
                    return@Thread
                }

                val msg = if (created) {
                    if (!isIsoExt && password.isNotEmpty()) {
                        "Đã nén có mật khẩu \"$shortZipName\" (100%)."
                    } else {
                        "Đã nén \"$shortZipName\" (100%)."
                    }
                } else {
                    "Nén trên ${targetSource.label} thất bại."
                }

                mainHandler.post {
                    uiState = uiState.copy(
                        operationProgress = null,
                        operationLabel = null,
                        activeArchiveTaskKind = null,
                        activeArchiveTaskName = null,
                        showCancelArchiveDialog = false,
                        toastMessage = fitDisplayText(msg, 76)
                    )
                }
            }
            activeArchiveThread = worker
            worker.start()
            return
        }

        val fileName = deduplicateName("$cleanBase.$cleanExt", false, cur)
        val shortZipName = fitDisplayText(fileName, 22)
        val archiveNode = FileNode(
            name = fileName,
            isFolder = false,
            size = "4,4 MB",
            notes = if (!isIsoExt && password.isNotEmpty()) "Nén có mật khẩu ${chosen.size} mục (.$cleanExt)" else "Nén ${chosen.size} mục (.$cleanExt)",
            archiveEntries = chosen.map { ArchiveEntryItem(it.name, it.size.ifBlank { "1,0 MB" }, it.isFolder) }
        )
        cur.add(0, archiveNode)
        val nextTrees = replaceItemsAt(uiState.trees, uiState.source, uiState.folderStack, cur)
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        uiState = uiState.copy(
            trees = nextTrees,
            showCompressModal = false,
            selectedIds = emptySet(),
            selectMode = false,
            operationProgress = null,
            operationLabel = null,
            activeArchiveTaskKind = null,
            activeArchiveTaskName = null,
            showCancelArchiveDialog = false,
            toastMessage = "Đã nén \"$shortZipName\" (100%)."
        )
    }

    fun requestDeleteSelected() {
        val ids = uiState.selectedIds.toList()
        if (ids.isEmpty()) {
            showToast("Chọn mục cần xóa.")
            return
        }
        uiState = uiState.copy(longPressTarget = null)
        if (uiState.settings.confirmDelete) {
            uiState = uiState.copy(pendingDeleteIds = ids)
        } else {
            deleteItems(ids)
        }
    }

    fun cancelDelete() {
        uiState = uiState.copy(pendingDeleteIds = emptyList())
    }

    fun confirmDelete() {
        deleteItems(uiState.pendingDeleteIds)
    }

    private fun deleteItems(ids: List<String>) {
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        val currentSource = uiState.source
        val currentStack = uiState.folderStack
        val currentBasePath = uiState.currentPath()
        val rawItems = uiState.currentRawItems()

        if (isRealLocalSource()) {
            val targets = rawItems.filter { it.id in idSet }
            uiState = uiState.copy(
                pendingDeleteIds = emptyList(),
                selectedIds = emptySet(),
                selectMode = false,
                toastMessage = "Đang xóa ${ids.size} mục..."
            )

            Thread {
                var failedCount = 0
                val deletedIds = mutableSetOf<String>()
                for (item in targets) {
                    val path = item.realFilePath ?: "$currentBasePath/${item.name}"
                    val file = File(path)
                    if (!file.exists()) {
                        deletedIds.add(item.id)
                    } else {
                        val deleted = runCatching { file.deleteRecursively() }.getOrDefault(false)
                        if (deleted && !file.exists()) {
                            deletedIds.add(item.id)
                        } else {
                            failedCount++
                        }
                    }
                }

                mainHandler.post {
                    val latestList = getItemsAt(uiState.trees, currentSource, currentStack)
                    val kept = latestList.filterNot { it.id in deletedIds }
                    val nextTrees = if (latestList.isNotEmpty()) {
                        replaceItemsAt(uiState.trees, currentSource, currentStack, kept)
                    } else {
                        uiState.trees
                    }
                    val msg = when {
                        failedCount == 0 -> "Đã xóa ${ids.size} mục."
                        failedCount < ids.size -> "Đã xóa ${ids.size - failedCount}/${ids.size} mục."
                        else -> "Không xóa được tệp. Kiểm tra quyền bộ nhớ."
                    }
                    uiState = uiState.copy(
                        trees = nextTrees,
                        pendingDeleteIds = emptyList(),
                        selectedIds = emptySet(),
                        selectMode = false,
                        toastMessage = msg
                    )
                    if (failedCount < ids.size) {
                        refreshRealStorageMetadata(currentSource)
                    }
                }
            }.start()
            return
        }

        val kept = rawItems.filterNot { it.id in idSet }
        val nextTrees = replaceItemsAt(uiState.trees, currentSource, currentStack, kept)
        uiState = uiState.copy(
            trees = nextTrees,
            pendingDeleteIds = emptyList(),
            selectedIds = emptySet(),
            selectMode = false,
            toastMessage = "Đã xóa ${ids.size} mục."
        )
    }

    fun setShowAllSources(show: Boolean) {
        uiState = uiState.copy(showAllSourcesModal = show)
    }

    fun setShowStorageManager(show: Boolean) {
        uiState = uiState.copy(showStorageManagerModal = show)
    }

    fun openNetworkModal(source: StorageSource) {
        uiState = uiState.copy(networkModalSource = source, showStorageManagerModal = false)
    }

    fun closeNetworkModal() {
        uiState = uiState.copy(networkModalSource = null)
    }

    private fun refreshRemoteDirectory(source: StorageSource, remotePath: String) {
        val session = activeRemoteSession
        if (session == null || activeRemoteSource != source) return
        val showHidden = uiState.settings.showHidden
        Thread {
            runCatching {
                runBlocking {
                    session.listDirectory(remotePath, showHidden)
                }
            }.onSuccess { nodes ->
                mainHandler.post {
                    if (uiState.source == source) {
                        uiState = uiState.copy(
                            trees = uiState.trees + (source to nodes)
                        )
                    }
                }
            }.onFailure { err ->
                mainHandler.post {
                    if (uiState.source == source) {
                        uiState = uiState.copy(
                            toastMessage = fitDisplayText("Lỗi tải thư mục: ${err.message ?: err.javaClass.simpleName}", 68)
                        )
                    }
                }
            }
        }.start()
    }

    fun saveNetworkConfig(
        source: StorageSource,
        host: String,
        path: String,
        port: String,
        mode: String,
        user: String,
        encoding: String,
        password: String = ""
    ) {
        val base = uiState.storageMeta[source] ?: SeedDataRepository.defaultMetadataMap(appContext).getValue(source)
        val finalHost = host.trim().ifBlank { source.defaultHost }
        val finalPath = path.trim().ifBlank { source.defaultPath }
        val finalPort = port.trim().ifBlank { source.defaultPort }
        val finalUser = user.trim().ifBlank { "admin" }
        val rawUserInput = user.trim()

        val shortHost = fitDisplayText(finalHost, 18)
        val updatedMeta = base.copy(
            host = finalHost,
            path = finalPath,
            port = finalPort,
            mode = mode,
            user = finalUser,
            encoding = encoding,
            shortTag = fitDisplayText(
                "${source.label} • $shortHost${if (finalPort.isNotEmpty()) ":$finalPort" else ""}",
                28
            )
        )
        val newProfile = NetworkProfile(
            name = "${source.label}_$finalHost",
            host = finalHost,
            path = finalPath,
            port = finalPort,
            mode = mode,
            user = finalUser,
            encoding = encoding
        )

        closeActiveRemoteSession()

        uiState = uiState.copy(
            storageMeta = uiState.storageMeta + (source to updatedMeta),
            profiles = uiState.profiles + (source to listOf(newProfile)),
            networkPasswords = uiState.networkPasswords + (source to password),
            connectedSources = uiState.connectedSources - source,
            networkModalSource = null,
            toastMessage = fitDisplayText("Đang kết nối ${source.label} ($shortHost:$finalPort)...", 72)
        )
        setSource(source, recordHistory = true)

        val portInt = finalPort.toIntOrNull()
        val showHidden = uiState.settings.showHidden

        Thread {
            if (finalHost.isBlank() || portInt == null || portInt !in 1..65535) {
                mainHandler.post {
                    uiState = uiState.copy(
                        connectedSources = uiState.connectedSources - source,
                        toastMessage = "Địa chỉ hoặc cổng ${source.label} không hợp lệ."
                    )
                }
                return@Thread
            }
            if (rawUserInput.isNotBlank() && password.isBlank()) {
                mainHandler.post {
                    uiState = uiState.copy(
                        connectedSources = uiState.connectedSources - source,
                        toastMessage = fitDisplayText("Nhập mật khẩu cho \"$rawUserInput\".", 68)
                    )
                }
                return@Thread
            }

            val (session, status) = buildRemoteSession(
                source = source,
                host = finalHost,
                path = finalPath,
                port = portInt,
                mode = mode,
                user = rawUserInput,
                encoding = encoding,
                password = password
            )

            if (session == null) {
                mainHandler.post {
                    uiState = uiState.copy(
                        connectedSources = uiState.connectedSources - source,
                        toastMessage = fitDisplayText(status.second, 72)
                    )
                }
                return@Thread
            }

            val remoteNodes = runCatching {
                runBlocking {
                    session.listDirectory(finalPath, showHidden)
                }
            }.getOrElse { err ->
                session.close()
                mainHandler.post {
                    uiState = uiState.copy(
                        connectedSources = uiState.connectedSources - source,
                        toastMessage = fitDisplayText("Lỗi liệt kê: ${err.message ?: err.javaClass.simpleName}", 68)
                    )
                }
                return@Thread
            }

            mainHandler.post {
                activeRemoteSession = session
                activeRemoteSource = source
                uiState = uiState.copy(
                    connectedSources = uiState.connectedSources + source,
                    trees = uiState.trees + (source to remoteNodes),
                    toastMessage = fitDisplayText("${status.second} (${remoteNodes.size} mục)", 72)
                )
            }
        }.start()
    }

    fun setShowSettings(show: Boolean) {
        uiState = uiState.copy(showSettingsModal = show)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(uiState.settings)
        uiState = uiState.copy(settings = updated)
        persistSettings(appContext, updated)
        if (updated.useRealDeviceStorage) {
            refreshRealStorageMetadata(uiState.source)
        }
    }

    fun restoreDemoData() {
        archiveCancelFlag.set(true)
        isArchiveTaskRunning = false
        archiveTaskGeneration++
        runCatching { activeArchiveThread?.interrupt() }
        finishArchiveTaskState()
        closeActiveRemoteSession()
        audioPlayer.setOnVideoSizeChangedListener(null)
        audioPlayer.attachSurfaceHolder(null)
        audioPlayer.stopAndRelease()
        stopAudioTicker()
        val keptSettings = loadPersistedSettings(appContext).copy(themeMode = uiState.settings.themeMode)
        persistSettings(appContext, keptSettings)
        val keptSource = uiState.source
        uiState = FileManagerUiState(
            source = keptSource,
            storageMeta = SeedDataRepository.defaultMetadataMap(appContext),
            settings = keptSettings,
            j2meEmulatorTarget = null,
            toastMessage = "Đã khôi phục dữ liệu mẫu."
        )
    }

    private fun getItemsAt(
        trees: Map<StorageSource, List<FileNode>>,
        source: StorageSource,
        stack: List<FolderStep>
    ): List<FileNode> {
        var list = trees[source].orEmpty()
        for (step in stack) {
            val match = list.find { it.isFolder && (it.id == step.id || it.name == step.name) } ?: return emptyList()
            list = match.children
        }
        return list
    }

    private fun replaceItemsAt(
        trees: Map<StorageSource, List<FileNode>>,
        source: StorageSource,
        stack: List<FolderStep>,
        newItems: List<FileNode>
    ): Map<StorageSource, List<FileNode>> {
        val rootList = trees[source].orEmpty()
        val updatedRoot = updateChildrenRecursive(rootList, stack, 0, newItems)
        return trees + (source to updatedRoot)
    }

    private fun updateChildrenRecursive(
        currentLevel: List<FileNode>,
        stack: List<FolderStep>,
        depth: Int,
        newItems: List<FileNode>
    ): List<FileNode> {
        if (depth >= stack.size) return newItems
        val targetStep = stack[depth]
        return currentLevel.map { node ->
            if (node.isFolder && (node.id == targetStep.id || node.name == targetStep.name)) {
                node.copy(children = updateChildrenRecursive(node.children, stack, depth + 1, newItems))
            } else {
                node
            }
        }
    }

    private fun deduplicateName(desired: String, isFolder: Boolean, existing: List<FileNode>): String {
        val used = existing.map { it.name.lowercase(Locale.ROOT) }.toSet()
        if (desired.lowercase(Locale.ROOT) !in used) return desired
        if (isFolder) {
            var idx = 1
            while ("$desired ($idx)".lowercase(Locale.ROOT) in used) idx++
            return "$desired ($idx)"
        }
        val match = Regex("""(\.tar\.gz|\.[^.]+)$""", RegexOption.IGNORE_CASE).find(desired)
        if (match != null) {
            val ext = match.value
            val stem = desired.removeSuffix(ext)
            var idx = 1
            while ("$stem ($idx)$ext".lowercase(Locale.ROOT) in used) idx++
            return "$stem ($idx)$ext"
        }
        var idx = 1
        while ("$desired ($idx)".lowercase(Locale.ROOT) in used) idx++
        return "$desired ($idx)"
    }
}
