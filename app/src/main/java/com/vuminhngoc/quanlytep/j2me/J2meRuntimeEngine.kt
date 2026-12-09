package com.vuminhngoc.quanlytep.j2me

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class J2meRuntimeEngine(
    private val jarFile: File,
    private val session: J2meSavedSession,
    private val storage: J2meEmulatorStorage
) {
    companion object {
        private const val TAG = "J2meRuntimeEngine"
    }

    var screenBitmap by mutableStateOf<Bitmap?>(null)
        private set

    var runtimeStatus by mutableStateOf("Đang khởi tạo máy ảo J2ME...")
        private set

    var isRunning by mutableStateOf(false)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val isStopping = AtomicBoolean(false)

    @Volatile
    private var keyExecutor: ExecutorService = createKeyExecutor()

    @Volatile
    private var midletInstance: Any? = null

    @Volatile
    private var hasReceivedMidletFrame = false

    private var frameBuffer: Bitmap? = null

    private fun createKeyExecutor(): ExecutorService {
        return Executors.newSingleThreadExecutor { r ->
            Thread(r, "J2meKeyThread").apply { isDaemon = true }
        }
    }

    private fun ensureKeyExecutor(): ExecutorService {
        synchronized(lock) {
            if (keyExecutor.isShutdown || keyExecutor.isTerminated) {
                keyExecutor = createKeyExecutor()
            }
            return keyExecutor
        }
    }

    private fun unwrapThrowable(t: Throwable): Throwable {
        var cur: Throwable = t
        while (cur is InvocationTargetException && cur.targetException != null) {
            cur = cur.targetException!!
        }
        return cur
    }

    private fun formatError(rawErr: Throwable): String {
        val root = unwrapThrowable(rawErr)
        val detail = root.localizedMessage ?: root.message
        val causeMsg = root.cause?.localizedMessage ?: root.cause?.message
        return when {
            !detail.isNullOrBlank() && !causeMsg.isNullOrBlank() && detail != causeMsg ->
                "${root.javaClass.simpleName}: $detail ($causeMsg)"
            !detail.isNullOrBlank() ->
                "${root.javaClass.simpleName}: $detail"
            !causeMsg.isNullOrBlank() ->
                "${root.javaClass.simpleName}: $causeMsg"
            else ->
                root.javaClass.simpleName
        }
    }

    private fun targetWidth(): Int = session.screenWidth.coerceAtLeast(240).coerceAtMost(1280)

    private fun targetHeight(): Int = session.screenHeight.coerceAtLeast(320).coerceAtMost(1280)

    private fun ensureFrameBuffer(): Bitmap? {
        synchronized(lock) {
            if (isStopping.get()) return null
            val w = targetWidth()
            val h = targetHeight()
            val current = frameBuffer
            if (current != null && !current.isRecycled && current.width == w && current.height == h) {
                return current
            }
            if (current != null && !current.isRecycled) {
                runCatching { current.recycle() }
            }
            val created = runCatching {
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            }.getOrNull()
            frameBuffer = created
            return created
        }
    }

    private fun postUi(action: () -> Unit) {
        if (isStopping.get()) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!isStopping.get()) {
                runCatching(action)
            }
        } else {
            mainHandler.post {
                if (!isStopping.get()) {
                    runCatching(action)
                }
            }
        }
    }

    private fun bindDisplayFrameSink(midlet: Any? = null) {
        runCatching {
            val displayCls = Class.forName("javax.microedition.lcdui.Display")
            val w = targetWidth()
            val h = targetHeight()

            val setFrameSinkMethod = runCatching {
                displayCls.getMethod("setFrameSink", java.util.function.Consumer::class.java)
            }.getOrNull()

            if (setFrameSinkMethod != null) {
                val sink = java.util.function.Consumer<Bitmap> { bmp ->
                    if (bmp != null && !isStopping.get()) {
                        hasReceivedMidletFrame = true
                        renderFrame(bmp)
                    }
                }
                setFrameSinkMethod.invoke(null, sink)
            }

            var activeDisplay = runCatching {
                displayCls.getMethod("getActiveDisplay").invoke(null)
            }.getOrNull()

            if (activeDisplay == null && midlet != null) {
                activeDisplay = runCatching {
                    val midletCls = Class.forName("javax.microedition.midlet.MIDlet")
                    val getDisplay = displayCls.getMethod("getDisplay", midletCls)
                    getDisplay.invoke(null, midlet)
                }.getOrNull()
            }

            if (activeDisplay != null) {
                runCatching {
                    val configureMethod = displayCls.getMethod(
                        "configureScreenSize",
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!
                    )
                    configureMethod.invoke(activeDisplay, w, h)
                }

                val currentScreen = runCatching {
                    displayCls.getMethod("getCurrent").invoke(activeDisplay)
                }.getOrNull()

                if (currentScreen != null) {
                    runCatching {
                        val renderMethod = displayCls.getMethod(
                            "renderDisplayable",
                            Class.forName("javax.microedition.lcdui.Displayable")
                        )
                        renderMethod.invoke(activeDisplay, currentScreen)
                    }
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "bindDisplayFrameSink warning", e)
        }
    }

    fun start() {
        if (isRunning) return
        isStopping.set(false)
        hasReceivedMidletFrame = false
        ensureKeyExecutor()

        Thread({
            val previousLoader = Thread.currentThread().contextClassLoader
            try {
                if (isStopping.get()) return@Thread
                val rmsFolder = storage.rmsDir(session.jarId)
                if (!rmsFolder.exists()) {
                    runCatching { rmsFolder.mkdirs() }
                }
                runCatching {
                    System.setProperty("j2me.rms.dir", rmsFolder.absolutePath)
                    System.setProperty("microedition.platform", "NokiaE72-1/054.005")
                    System.setProperty("microedition.locale", "vi-VN")
                }

                bindDisplayFrameSink()

                if (!jarFile.exists() || !jarFile.isFile) {
                    postUi {
                        isRunning = false
                        runtimeStatus = "Không tìm thấy tệp JAR: ${jarFile.name}"
                    }
                    return@Thread
                }

                postUi {
                    if (!isStopping.get()) {
                        runtimeStatus = "Đang nạp MIDlet: ${jarFile.name}"
                    }
                }

                val parentLoader = javaClass.classLoader ?: ClassLoader.getSystemClassLoader()
                val loadResult = J2meDexLoader.loadMidletInstance(
                    jarFile = jarFile,
                    profileDir = storage.profileDir(session.jarId),
                    parentClassLoader = parentLoader
                )

                if (isStopping.get()) return@Thread

                loadResult.onSuccess { instance ->
                    synchronized(lock) {
                        if (isStopping.get()) return@onSuccess
                        midletInstance = instance
                    }

                    runCatching {
                        Thread.currentThread().contextClassLoader = instance.javaClass.classLoader
                    }

                    bindDisplayFrameSink(instance)

                    postUi {
                        if (!isStopping.get()) {
                            runtimeStatus = "Đang khởi động MIDlet: ${jarFile.name}"
                        }
                    }

                    var startFailed = false
                    runCatching {
                        val startAppMethod = findMethodInHierarchy(instance.javaClass, "startApp")
                            ?: instance.javaClass.getDeclaredMethod("startApp")
                        startAppMethod.isAccessible = true
                        startAppMethod.invoke(instance)
                    }.onFailure { rawErr ->
                        startFailed = true
                        val unwrapped = unwrapThrowable(rawErr)
                        Log.e(TAG, "startApp failed for ${jarFile.name}", unwrapped)
                        val errText = formatError(rawErr)
                        postUi {
                            isRunning = false
                            runtimeStatus = "Lỗi startApp ($errText)"
                        }
                    }

                    if (!startFailed && !isStopping.get()) {
                        bindDisplayFrameSink(instance)
                    }

                    if (!startFailed && !hasReceivedMidletFrame && !isStopping.get()) {
                        renderBootSplash()
                    }

                    if (!startFailed && !isStopping.get()) {
                        postUi {
                            if (!isStopping.get()) {
                                isRunning = true
                                runtimeStatus = if (hasReceivedMidletFrame) {
                                    "Đang chạy: ${jarFile.name}"
                                } else {
                                    "MIDlet đã khởi động (${jarFile.name}) — chờ vẽ khung hình"
                                }
                            }
                        }
                    }
                }.onFailure { rawErr ->
                    val unwrapped = unwrapThrowable(rawErr)
                    Log.e(TAG, "loadMidletInstance failed for ${jarFile.name}", unwrapped)
                    val errText = formatError(rawErr)
                    postUi {
                        isRunning = false
                        runtimeStatus = "Không nạp được MIDlet ($errText)"
                    }
                }
            } catch (rawErr: Throwable) {
                val unwrapped = unwrapThrowable(rawErr)
                Log.e(TAG, "J2ME runtime fatal error for ${jarFile.name}", unwrapped)
                val errText = formatError(rawErr)
                postUi {
                    isRunning = false
                    runtimeStatus = "Lỗi máy ảo J2ME ($errText)"
                }
            } finally {
                runCatching {
                    Thread.currentThread().contextClassLoader = previousLoader
                }
            }
        }, "J2meRuntimeThread").apply {
            uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, throwable ->
                val unwrapped = unwrapThrowable(throwable)
                Log.e(TAG, "Uncaught exception in J2meRuntimeThread", unwrapped)
                val errText = formatError(throwable)
                postUi {
                    if (!isStopping.get()) {
                        isRunning = false
                        runtimeStatus = "Lỗi luồng MIDlet ($errText)"
                    }
                }
            }
            start()
        }
    }

    fun dispatchKeyDown(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get()) return
        val instance = midletInstance ?: return
        val executor = ensureKeyExecutor()
        runCatching {
            executor.execute {
                if (isStopping.get()) return@execute
                runCatching {
                    val targetCode = resolveKeyCode(key, useSecondary)
                    invokeCurrentDisplayableKey("keyPressed", instance, targetCode)
                }.onFailure { rawErr ->
                    val unwrapped = unwrapThrowable(rawErr)
                    Log.e(TAG, "keyPressed error (key=${key.label}, code=${key.keyCode})", unwrapped)
                    val errText = formatError(rawErr)
                    postUi {
                        if (!isStopping.get()) {
                            runtimeStatus = "Lỗi phím ($errText)"
                        }
                    }
                }
            }
        }
    }

    fun dispatchKeyUp(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get()) return
        val instance = midletInstance ?: return
        val executor = ensureKeyExecutor()
        runCatching {
            executor.execute {
                if (isStopping.get()) return@execute
                runCatching {
                    val targetCode = resolveKeyCode(key, useSecondary)
                    invokeCurrentDisplayableKey("keyReleased", instance, targetCode)
                }.onFailure { rawErr ->
                    val unwrapped = unwrapThrowable(rawErr)
                    Log.e(TAG, "keyReleased error (key=${key.label}, code=${key.keyCode})", unwrapped)
                    val errText = formatError(rawErr)
                    postUi {
                        if (!isStopping.get()) {
                            runtimeStatus = "Lỗi phím ($errText)"
                        }
                    }
                }
            }
        }
    }

    private fun resolveKeyCode(key: NokiaE72Key, useSecondary: Boolean): Int {
        if (useSecondary && key.secondaryLabel?.length == 1) {
            return key.secondaryLabel.first().code
        }
        return key.keyCode
    }

    private fun findMethodInHierarchy(startClass: Class<*>, name: String, vararg paramTypes: Class<*>): Method? {
        var current: Class<*>? = startClass
        while (current != null) {
            val cls = current
            val found = runCatching {
                cls.getDeclaredMethod(name, *paramTypes)
            }.getOrNull()
            if (found != null) return found
            current = cls.superclass
        }
        return null
    }

    private fun invokeCurrentDisplayableKey(methodName: String, midlet: Any, keyCode: Int) {
        val displayCls = Class.forName("javax.microedition.lcdui.Display")
        val midletCls = Class.forName("javax.microedition.midlet.MIDlet")
        val getDisplay = displayCls.getMethod("getDisplay", midletCls)
        val displayObj = getDisplay.invoke(null, midlet)
            ?: displayCls.getMethod("getActiveDisplay").invoke(null)
            ?: return

        val getCurrent = displayCls.getMethod("getCurrent")
        val currentScreen = getCurrent.invoke(displayObj)
        if (currentScreen == null) {
            postUi {
                if (!isStopping.get() && !hasReceivedMidletFrame) {
                    runtimeStatus = "Chưa có màn hình MIDlet (Display.getCurrent() = null)"
                }
            }
            return
        }

        val keyMethod = findMethodInHierarchy(
            currentScreen.javaClass,
            methodName,
            Int::class.javaPrimitiveType!!
        )
        if (keyMethod != null) {
            keyMethod.isAccessible = true
            keyMethod.invoke(currentScreen, keyCode)
        }

        runCatching {
            val renderMethod = displayCls.getMethod(
                "renderDisplayable",
                Class.forName("javax.microedition.lcdui.Displayable")
            )
            renderMethod.invoke(displayObj, currentScreen)
        }
    }

    fun renderFrame(bitmap: Bitmap) {
        if (isStopping.get() || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val snapshot = runCatching {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: return

        hasReceivedMidletFrame = true
        postUi {
            if (!isStopping.get()) {
                screenBitmap = snapshot
                runtimeStatus = "Đang chạy: ${jarFile.name}"
            }
        }
    }

    private fun renderBootSplash() {
        synchronized(lock) {
            if (isStopping.get() || hasReceivedMidletFrame) return
            val buf = ensureFrameBuffer() ?: return
            if (buf.isRecycled) return
            val snapshot = runCatching {
                val canvas = Canvas(buf)
                canvas.drawColor(Color.BLACK)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 18f
                }
                canvas.drawText("J2ME Runtime Ready", 24f, 60f, paint)
                canvas.drawText(jarFile.name, 24f, 90f, paint)
                buf.copy(Bitmap.Config.ARGB_8888, false)
            }.getOrNull() ?: return

            postUi {
                if (!isStopping.get() && !hasReceivedMidletFrame) {
                    screenBitmap = snapshot
                }
            }
        }
    }

    fun stopAndPersist() {
        if (!isStopping.compareAndSet(false, true)) return
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(lock) {
            runCatching { keyExecutor.shutdownNow() }
        }

        val instance = synchronized(lock) {
            val current = midletInstance
            midletInstance = null
            current
        }

        val resetUi = {
            isRunning = false
            runtimeStatus = "Đã dừng giả lập"
            screenBitmap = null
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(resetUi)
        } else {
            mainHandler.post { runCatching(resetUi) }
        }

        instance?.let { midlet ->
            runCatching {
                val destroyMethod = findMethodInHierarchy(
                    midlet.javaClass,
                    "destroyApp",
                    Boolean::class.javaPrimitiveType!!
                ) ?: midlet.javaClass.getDeclaredMethod("destroyApp", Boolean::class.javaPrimitiveType)
                destroyMethod.isAccessible = true
                destroyMethod.invoke(midlet, true)
            }.onFailure { e ->
                Log.w(TAG, "destroyApp error", unwrapThrowable(e))
            }
        }

        synchronized(lock) {
            frameBuffer?.let { buf ->
                if (!buf.isRecycled) {
                    runCatching { buf.recycle() }
                }
            }
            frameBuffer = null
        }
    }
}
