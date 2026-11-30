package com.vuminhngoc.quanlytep.data

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.vuminhngoc.quanlytep.model.FileNode
import com.vuminhngoc.quanlytep.model.formatSize
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumSet
import java.util.Locale

sealed interface RemoteSession {
    val label: String

    suspend fun listDirectory(remotePath: String, showHidden: Boolean): List<FileNode>
    suspend fun openInputStream(remoteFilePath: String): InputStream
    suspend fun openOutputStream(remoteFilePath: String): OutputStream
    suspend fun createDirectory(remoteDirPath: String): Boolean
    suspend fun deletePath(remotePath: String, isDirectory: Boolean): Boolean
    suspend fun renamePath(oldPath: String, newPath: String): Boolean
    fun close()
}

class FtpRemoteSession(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String,
    private val passiveMode: Boolean,
    private val encoding: String
) : RemoteSession {
    override val label: String = "FTP ($host:$port)"
    private val client = FTPClient()
    private val sdf = SimpleDateFormat("dd/MM/yy", Locale.getDefault())

    fun connectAndLogin(): Pair<Boolean, String> {
        return runCatching {
            client.connectTimeout = 5000
            client.defaultTimeout = 8000
            client.controlEncoding = encoding.ifBlank { "UTF-8" }
            client.connect(host, port)

            val loginUser = user.ifBlank { "anonymous" }
            val loginPass = if (user.isBlank() && password.isEmpty()) "anonymous@" else password
            val loggedIn = client.login(loginUser, loginPass)
            if (!loggedIn) {
                val reply = client.replyString?.trim().orEmpty()
                client.disconnect()
                return@runCatching false to "Đăng nhập FTP thất bại${if (reply.isNotEmpty()) ": $reply" else ""}."
            }

            if (passiveMode) {
                client.enterLocalPassiveMode()
            } else {
                client.enterLocalActiveMode()
            }
            client.setFileType(FTP.BINARY_FILE_TYPE)
            true to "Đã kết nối và xác thực FTP tới $host:$port."
        }.getOrElse { e ->
            runCatching { if (client.isConnected) client.disconnect() }
            false to "Lỗi kết nối FTP: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun normalizeFtpPath(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("ftp://")
            .removePrefix("ftps://")
        val idx = cleaned.indexOf('/')
        val pathPart = when {
            cleaned.startsWith("/") -> cleaned
            idx >= 0 -> cleaned.substring(idx)
            else -> "/"
        }
        return if (pathPart.isBlank()) "/" else pathPart
    }

    override suspend fun listDirectory(remotePath: String, showHidden: Boolean): List<FileNode> {
        val target = normalizeFtpPath(remotePath)
        val files = client.listFiles(target) ?: emptyArray()
        return files
            .filter { f ->
                f.name != null &&
                    f.name != "." &&
                    f.name != ".." &&
                    (showHidden || !f.name.startsWith("."))
            }
            .map { f ->
                val full = if (target.endsWith("/")) "$target${f.name}" else "$target/${f.name}"
                val dateStr = f.timestamp?.time?.let { sdf.format(it) } ?: sdf.format(Date())
                FileNode(
                    id = "ftp_${full.hashCode()}_${f.name}",
                    name = f.name,
                    isFolder = f.isDirectory,
                    modified = dateStr,
                    size = if (f.isDirectory) "" else formatSize(f.size.coerceAtLeast(0L)),
                    notes = "FTP: $full",
                    realFilePath = full
                )
            }
    }

    override suspend fun openInputStream(remoteFilePath: String): InputStream {
        val path = normalizeFtpPath(remoteFilePath)
        return client.retrieveFileStream(path)
            ?: throw IllegalStateException("Không mở được luồng đọc FTP: $path (${client.replyString})")
    }

    override suspend fun openOutputStream(remoteFilePath: String): OutputStream {
        val path = normalizeFtpPath(remoteFilePath)
        return client.storeFileStream(path)
            ?: throw IllegalStateException("Không mở được luồng ghi FTP: $path (${client.replyString})")
    }

    override suspend fun createDirectory(remoteDirPath: String): Boolean {
        return client.makeDirectory(normalizeFtpPath(remoteDirPath))
    }

    override suspend fun deletePath(remotePath: String, isDirectory: Boolean): Boolean {
        val path = normalizeFtpPath(remotePath)
        return if (isDirectory) client.removeDirectory(path) else client.deleteFile(path)
    }

    override suspend fun renamePath(oldPath: String, newPath: String): Boolean {
        return client.rename(normalizeFtpPath(oldPath), normalizeFtpPath(newPath))
    }

    override fun close() {
        runCatching {
            if (client.isConnected) {
                client.logout()
                client.disconnect()
            }
        }
    }
}

class SmbRemoteSession(
    private val host: String,
    private val port: Int,
    private val rawShareOrPath: String,
    private val user: String,
    private val password: String
) : RemoteSession {
    override val label: String = "SMB ($host:$port)"
    private val smbClient = SMBClient()
    private var diskShare: DiskShare? = null
    private var shareName: String = "share"
    private var baseSubPath: String = ""
    private val sdf = SimpleDateFormat("dd/MM/yy", Locale.getDefault())

    private fun parseShareAndSubPath(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
            .removePrefix("smb://")
            .replace('\\', '/')
            .trim('/')
        // Hỗ trợ dạng //192.168.1.50/share/docs hoặc share/docs
        val withoutHost = if (trimmed.startsWith(host) || trimmed.startsWith("$host:")) {
            trimmed.substringAfter('/', "")
        } else {
            trimmed
        }
        val parts = withoutHost.split('/').filter { it.isNotBlank() }
        val share = parts.firstOrNull() ?: "share"
        val sub = if (parts.size > 1) parts.drop(1).joinToString("/") else ""
        return share to sub
    }

    fun connectAndAuthenticate(): Pair<Boolean, String> {
        return runCatching {
            val (parsedShare, parsedSub) = parseShareAndSubPath(rawShareOrPath)
            shareName = parsedShare
            baseSubPath = parsedSub

            val connection = smbClient.connect(host, port)
            val auth = if (user.isBlank()) {
                AuthenticationContext.anonymous()
            } else {
                AuthenticationContext(user, password.toCharArray(), "")
            }
            val session = connection.authenticate(auth)
            val share = session.connectShare(shareName) as? DiskShare
                ?: return@runCatching false to "Share \"$shareName\" không phải thư mục chia sẻ đĩa (DiskShare)."

            diskShare = share
            true to "Đã kết nối SMB tới $host:$port (Share: $shareName)."
        }.getOrElse { e ->
            close()
            false to "Lỗi kết nối SMB: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun toSmbRelativePath(path: String): String {
        val clean = path.trim()
            .removePrefix("smb://")
            .replace('\\', '/')
            .trim('/')
        val withoutShare = if (clean == shareName) {
            ""
        } else if (clean.startsWith("$shareName/")) {
            clean.removePrefix("$shareName/")
        } else {
            clean
        }
        return withoutShare.replace('/', '\\')
    }

    override suspend fun listDirectory(remotePath: String, showHidden: Boolean): List<FileNode> {
        val share = diskShare ?: throw IllegalStateException("Chưa kết nối SMB share.")
        val rel = toSmbRelativePath(remotePath).ifBlank { baseSubPath.replace('/', '\\') }
        val entries = share.list(rel)
        val prefix = if (rel.isBlank()) "" else "${rel.replace('\\', '/')}/"

        return entries
            .filter { info ->
                val name = info.fileName
                name != "." &&
                    name != ".." &&
                    (showHidden || !name.startsWith("."))
            }
            .map { info ->
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                val fullRel = "$prefix${info.fileName}"
                val ms = info.changeTime?.toEpochMillis() ?: System.currentTimeMillis()
                FileNode(
                    id = "smb_${shareName}_${fullRel.hashCode()}_${info.fileName}",
                    name = info.fileName,
                    isFolder = isDir,
                    modified = sdf.format(Date(ms)),
                    size = if (isDir) "" else formatSize(info.endOfFile.coerceAtLeast(0L)),
                    notes = "SMB: //$host/$shareName/$fullRel",
                    realFilePath = fullRel
                )
            }
    }

    override suspend fun openInputStream(remoteFilePath: String): InputStream {
        val share = diskShare ?: throw IllegalStateException("Chưa kết nối SMB share.")
        val rel = toSmbRelativePath(remoteFilePath)
        val file = share.openFile(
            rel,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        )
        return file.inputStream
    }

    override suspend fun openOutputStream(remoteFilePath: String): OutputStream {
        val share = diskShare ?: throw IllegalStateException("Chưa kết nối SMB share.")
        val rel = toSmbRelativePath(remoteFilePath)
        val file = share.openFile(
            rel,
            EnumSet.of(AccessMask.GENERIC_WRITE),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            null
        )
        return file.outputStream
    }

    override suspend fun createDirectory(remoteDirPath: String): Boolean {
        val share = diskShare ?: return false
        return runCatching {
            share.mkdir(toSmbRelativePath(remoteDirPath))
            true
        }.getOrDefault(false)
    }

    override suspend fun deletePath(remotePath: String, isDirectory: Boolean): Boolean {
        val share = diskShare ?: return false
        return runCatching {
            val rel = toSmbRelativePath(remotePath)
            if (isDirectory) share.rmdir(rel, true) else share.rm(rel)
            true
        }.getOrDefault(false)
    }

    override suspend fun renamePath(oldPath: String, newPath: String): Boolean {
        // SMBJ rename qua FileInformation/renameTo tùy phiên bản; có thể mở file và gọi renameTo
        val share = diskShare ?: return false
        return runCatching {
            val src = toSmbRelativePath(oldPath)
            val dst = toSmbRelativePath(newPath)
            share.openFile(
                src,
                EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { f ->
                f.rename(dst, true)
            }
            true
        }.getOrDefault(false)
    }

    override fun close() {
        runCatching { diskShare?.close() }
        runCatching { smbClient.close() }
        diskShare = null
    }
}
