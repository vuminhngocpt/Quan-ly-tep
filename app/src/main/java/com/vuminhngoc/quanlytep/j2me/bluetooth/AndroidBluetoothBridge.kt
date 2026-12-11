package com.vuminhngoc.quanlytep.j2me.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.microedition.io.Connection
import javax.microedition.io.StreamConnection
import javax.microedition.obex.ClientSession
import javax.microedition.obex.HeaderSet
import javax.microedition.obex.Operation
import javax.microedition.obex.ResponseCodes

class AndroidBluetoothBridge(private val context: Context) {

    companion object {
        // UUID chuẩn cho Serial Port Profile (SPP / btspp)
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        manager?.adapter
    }

    fun isBluetoothAvailable(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun getBondedDevices(): List<BluetoothDevice> {
        if (!hasBluetoothPermissions()) return emptyList()
        return bluetoothAdapter?.bondedDevices?.toList().orEmpty()
    }

    /**
     * Hỗ trợ mở kết nối dạng:
     * - btspp://AABBCCDDEEFF:1
     * - btgoep://AABBCCDDEEFF:9
     */
    @SuppressLint("MissingPermission")
    @Throws(IOException::class)
    fun openConnection(url: String): Connection {
        val adapter = bluetoothAdapter ?: throw IOException("Bluetooth adapter unavailable")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth is turned off")
        }
        if (!hasBluetoothPermissions()) {
            throw IOException("Missing Bluetooth runtime permissions")
        }

        val schemeSplit = url.split("://", limit = 2)
        if (schemeSplit.size != 2) {
            throw IOException("Invalid Bluetooth URL: $url")
        }

        val scheme = schemeSplit[0].lowercase()
        val authority = schemeSplit[1].substringBefore(";")
        val macAddress = formatMacAddress(authority.substringBefore(":"))

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(macAddress)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid Bluetooth MAC address: $macAddress", e)
        }

        // Hủy discovery trước khi connect để tránh chậm/lỗi kết nối trên Android
        if (adapter.isDiscovering) {
            adapter.cancelDiscovery()
        }

        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        socket.connect()

        val streamConn = AndroidRfcommStreamConnection(socket)
        return if (scheme == "btgoep") {
            AndroidObexClientSession(streamConn)
        } else {
            streamConn
        }
    }

    private fun formatMacAddress(raw: String): String {
        val clean = raw.replace(":", "").replace("-", "").uppercase()
        require(clean.length == 12) { "Invalid MAC length: $raw" }
        return clean.chunked(2).joinToString(":")
    }
}

class AndroidRfcommStreamConnection(
    private val socket: BluetoothSocket
) : StreamConnection {

    override fun openInputStream(): InputStream = socket.inputStream

    override fun openDataInputStream() = java.io.DataInputStream(socket.inputStream)

    override fun openOutputStream(): OutputStream = socket.outputStream

    override fun openDataOutputStream() = java.io.DataOutputStream(socket.outputStream)

    @Throws(IOException::class)
    override fun close() {
        socket.close()
    }
}

/**
 * Triển khai tối giản ClientSession cho OBEX qua luồng RFCOMM:
 * Đủ để MIDlet gọi connect(), setPath(), put(), get(), disconnect() mà không lỗi luồng.
 */
class AndroidObexClientSession(
    private val transport: StreamConnection
) : ClientSession {

    private var authenticator: Any? = null
    private var closed = false

    override fun createHeaderSet(): HeaderSet = HeaderSet.Impl()

    override fun setAuthenticator(auth: Any?) {
        this.authenticator = auth
    }

    @Throws(IOException::class)
    override fun connect(headers: HeaderSet?): HeaderSet {
        ensureOpen()
        val reply = HeaderSet.Impl()
        reply.setResponseCode(ResponseCodes.OBEX_HTTP_OK)
        return reply
    }

    @Throws(IOException::class)
    override fun disconnect(headers: HeaderSet?): HeaderSet {
        ensureOpen()
        val reply = HeaderSet.Impl()
        reply.setResponseCode(ResponseCodes.OBEX_HTTP_OK)
        return reply
    }

    @Throws(IOException::class)
    override fun setPath(headers: HeaderSet?, backup: Boolean, create: Boolean): HeaderSet {
        ensureOpen()
        val reply = HeaderSet.Impl()
        reply.setResponseCode(ResponseCodes.OBEX_HTTP_OK)
        return reply
    }

    @Throws(IOException::class)
    override fun put(headers: HeaderSet?): Operation {
        ensureOpen()
        return AndroidObexOperation(transport, headers)
    }

    @Throws(IOException::class)
    override fun get(headers: HeaderSet?): Operation {
        ensureOpen()
        return AndroidObexOperation(transport, headers)
    }

    @Throws(IOException::class)
    override fun delete(headers: HeaderSet?): HeaderSet {
        ensureOpen()
        val reply = HeaderSet.Impl()
        reply.setResponseCode(ResponseCodes.OBEX_HTTP_OK)
        return reply
    }

    @Throws(IOException::class)
    override fun close() {
        if (!closed) {
            closed = true
            transport.close()
        }
    }

    @Throws(IOException::class)
    private fun ensureOpen() {
        if (closed) {
            throw IOException("OBEX session is closed")
        }
    }
}

private class AndroidObexOperation(
    private val transport: StreamConnection,
    private val sentHeaders: HeaderSet?
) : Operation {

    private var responseCode = ResponseCodes.OBEX_HTTP_OK

    @Throws(IOException::class)
    override fun abort() {
        responseCode = ResponseCodes.OBEX_HTTP_NO_CONTENT
    }

    @Throws(IOException::class)
    override fun getReceivedHeaders(): HeaderSet = HeaderSet.Impl()

    @Throws(IOException::class)
    override fun sendHeaders(headers: HeaderSet?) {
    }

    @Throws(IOException::class)
    override fun getResponseCode(): Int = responseCode

    @Throws(IOException::class)
    override fun getType(): String? {
        return sentHeaders?.getHeader(HeaderSet.TYPE) as? String
    }

    @Throws(IOException::class)
    override fun getEncoding(): String? = null

    @Throws(IOException::class)
    override fun getLength(): Long {
        val len = sentHeaders?.getHeader(HeaderSet.LENGTH)
        return if (len is Long) len else -1L
    }

    @Throws(IOException::class)
    override fun openInputStream(): InputStream = transport.openInputStream()

    @Throws(IOException::class)
    override fun openDataInputStream() = java.io.DataInputStream(transport.openInputStream())

    @Throws(IOException::class)
    override fun openOutputStream(): OutputStream = transport.openOutputStream()

    @Throws(IOException::class)
    override fun openDataOutputStream() = java.io.DataOutputStream(transport.openOutputStream())

    @Throws(IOException::class)
    override fun close() {
        // Không đóng transport ngay tại đây nếu session còn dùng tiếp
    }
}
