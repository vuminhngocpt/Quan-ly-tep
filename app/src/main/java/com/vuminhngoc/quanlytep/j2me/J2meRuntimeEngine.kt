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
    private var runtimeThread: Thread? = null

    @Volatile
    private var keyExecutor: ExecutorService = createKeyExecutor()

    @Volatile
    private var midletInstance: Any? = null

    @Volatile
    private var parsedManifest: ParsedMidletManifest? = null

    @Volatile
    private var hasReceivedMidletFrame = false

    @Volatile
    private var hasFatalError = false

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
        while (true) {
            val next = when (cur) {
                is InvocationTargetException -> cur.targetException
                else -> cur.cause
            }
            if (next == null || next === cur) break
            cur = next
        }
        return cur
    }

    private fun formatError(rawErr: Throwable): String {
        val root = unwrapThrowable(rawErr)
        val detail = root.localizedMessage ?: root.message
        val causeMsg = root.cause?.localizedMessage ?: root.cause?.message
        val traceSummary = root.stackTrace
            .take(5)
            .joinToString(" <- ") { frame ->
                "${frame.className.substringAfterLast('.')}.${frame.methodName}:${frame.lineNumber}"
            }

        val wrapperPrefix = if (root !== rawErr && rawErr !is InvocationTargetException) {
            "${rawErr.javaClass.simpleName}: "
        } else {
            ""
        }

        val base = when {
            !detail.isNullOrBlank() && !causeMsg.isNullOrBlank() && detail != causeMsg ->
                "$wrapperPrefix${root.javaClass.simpleName}: $detail ($causeMsg)"
            !detail.isNullOrBlank() ->
                "$wrapperPrefix${root.javaClass.simpleName}: $detail"
            !causeMsg.isNullOrBlank() ->
                "$wrapperPrefix${root.javaClass.simpleName}: $causeMsg"
            else ->
                "$wrapperPrefix${root.javaClass.simpleName}"
        }
        return if (traceSummary.isNotBlank()) "$base @ [$traceSummary]" else base
    }

    private fun targetWidth(): Int = session.screenWidth.coerceIn(240, 1280)

    private fun targetHeight(): Int = session.screenHeight.coerceIn(320, 1280)

    private fun ensureFrameBufferLocked(): Bitmap? {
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

    private fun postUi(action: () -> Unit) {
        if (isStopping.get()) return
        val wrapped = {
            if (!isStopping.get()) {
                runCatching(action)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            wrapped()
        } else {
            mainHandler.post(wrapped)
        }
    }

    private fun reportFailure(prefix: String, rawErr: Throwable, logMessage: String) {
        val unwrapped = unwrapThrowable(rawErr)
        Log.e(TAG, "$logMessage | raw=${rawErr.javaClass.name}: ${rawErr.message}", rawErr)
        if (unwrapped !== rawErr) {
            Log.e(TAG, "Root cause for $logMessage: ${unwrapped.javaClass.name}: ${unwrapped.message}", unwrapped)
        }
        synchronized(lock) {
            hasFatalError = true
        }
        val errText = formatError(rawErr)
        postUi {
            isRunning = false
            screenBitmap = null
            runtimeStatus = "$prefix ($errText)"
        }
    }

    private fun attachManifestToMidlet(midlet: Any, manifest: ParsedMidletManifest?) {
        if (manifest == null) return
        runCatching {
            val midletCls = Class.forName("javax.microedition.midlet.MIDlet", false, midlet.javaClass.classLoader)
            val setPropsMethod = findMethodInHierarchy(midletCls, "setAppProperties", Map::class.java)
            if (setPropsMethod != null) {
                setPropsMethod.isAccessible = true
                setPropsMethod.invoke(midlet, manifest.properties)
                return
            }
            val field = findFieldInHierarchy(midletCls, "appProperties")
            if (field != null) {
                field.isAccessible = true
                field.set(midlet, manifest.properties)
            }
        }.onFailure { e ->
            Log.w(TAG, "attachManifestToMidlet warning", unwrapThrowable(e))
        }
    }

    private fun findFieldInHierarchy(startClass: Class<*>, name: String): java.lang.reflect.Field? {
        var current: Class<*>? = startClass
        while (current != null) {
            val cls: Class<*> = current
            val found = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (found != null) return found
            current = cls.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(
        startClass: Class<*>,
        name: String,
        vararg paramTypes: Class<*>
    ): Method? {
        var current: Class<*>? = startClass
        while (current != null) {
            val cls: Class<*> = current
            val declared = runCatching {
                cls.getDeclaredMethod(name, *paramTypes)
            }.getOrNull()
            if (declared != null) return declared

            val publicMethod = runCatching {
                cls.getMethod(name, *paramTypes)
            }.getOrNull()
            if (publicMethod != null) return publicMethod

            current = cls.superclass
        }
        return null
    }

    private fun installFrameSinkOnly(classLoader: ClassLoader? = null) {
        if (isStopping.get() || hasFatalError) return
        runCatching {
            val loader = classLoader ?: javaClass.classLoader
            val displayCls = Class.forName("javax.microedition.lcdui.Display", false, loader)
            val setFrameSinkMethod = findMethodInHierarchy(
                displayCls,
                "setFrameSink",
                java.util.function.Consumer::class.java
            )

            if (setFrameSinkMethod != null) {
                setFrameSinkMethod.isAccessible = true
                val sink = java.util.function.Consumer<Bitmap> { bmp ->
                    if (bmp != null && !isStopping.get() && !hasFatalError) {
                        renderFrame(bmp)
                    }
                }
                setFrameSinkMethod.invoke(null, sink)
            }
        }.onFailure { e ->
            Log.w(TAG, "installFrameSinkOnly warning", unwrapThrowable(e))
        }
    }

    private fun syncDisplayAfterStart(midlet: Any? = null) {
        if (isStopping.get() || hasFatalError) return
        runCatching {
            val loader = midlet?.javaClass?.classLoader ?: javaClass.classLoader
            val displayCls = Class.forName("javax.microedition.lcdui.Display", false, loader)
            val w = targetWidth()
            val h = targetHeight()

            var activeDisplay = runCatching {
                val m = findMethodInHierarchy(displayCls, "getActiveDisplay")
                m?.isAccessible = true
                m?.invoke(null)
            }.getOrNull()

            if (activeDisplay == null && midlet != null) {
                activeDisplay = runCatching {
                    val midletCls = Class.forName("javax.microedition.midlet.MIDlet", false, loader)
                    val getDisplay = findMethodInHierarchy(displayCls, "getDisplay", midletCls)
                    getDisplay?.isAccessible = true
                    getDisplay?.invoke(null, midlet)
                }.getOrNull()
            }

            if (activeDisplay != null) {
                runCatching {
                    val configureMethod = findMethodInHierarchy(
                        displayCls,
                        "configureScreenSize",
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!
                    )
                    configureMethod?.isAccessible = true
                    configureMethod?.invoke(activeDisplay, w, h)
                }

                val currentScreen = runCatching {
                    val getCurrent = findMethodInHierarchy(displayCls, "getCurrent")
                    getCurrent?.isAccessible = true
                    getCurrent?.invoke(activeDisplay)
                }.getOrNull()

                if (currentScreen != null) {
                    runCatching {
                        val displayableCls = Class.forName(
                            "javax.microedition.lcdui.Displayable",
                            false,
                            loader
                        )
                        val renderMethod = findMethodInHierarchy(
                            displayCls,
                            "renderDisplayable",
                            displayableCls
                        )
                        renderMethod?.isAccessible = true
                        renderMethod?.invoke(activeDisplay, currentScreen)
                    }
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "syncDisplayAfterStart warning", unwrapThrowable(e))
        }
    }

    fun start() {
        synchronized(lock) {
            if (isRunning || runtimeThread?.isAlive == true) return
            isStopping.set(false)
            hasReceivedMidletFrame = false
            hasFatalError = false
        }
        ensureKeyExecutor()

        val worker = Thread({
            val previousLoader = Thread.currentThread().contextClassLoader
            try {
                if (isStopping.get()) return@Thread
                val rmsFolder = storage.rmsDir(session.jarId)
                if (!rmsFolder.exists()) {
                    runCatching { rmsFolder.mkdirs() }
                }
                runCatching {
                    System.setProperty("j2me.rms.dir", rmsFolder.absolutePath)
                    System.setProperty("j2me.shared.dir", storage.sharedStorageDir().absolutePath)
                    System.setProperty("microedition.platform", "NokiaE72-1/054.005")
                    System.setProperty("microedition.locale", "vi-VN")
                }

                runCatching {
                    storage.saveSession(session, incrementLaunch = true)
                }

                installFrameSinkOnly()

                if (!jarFile.exists() || !jarFile.isFile) {
                    reportFailure(
                        prefix = "Không tìm thấy tệp JAR",
                        rawErr = IllegalStateException("File không tồn tại: ${jarFile.absolutePath}"),
                        logMessage = "JAR missing: ${jarFile.name}"
                    )
                    return@Thread
                }

                parsedManifest = MidletManifestParser.parse(jarFile)

                postUi {
                    if (!hasFatalError) {
                        val displayName = parsedManifest?.name ?: jarFile.name
                        runtimeStatus = "Đang nạp MIDlet: $displayName"
                    }
                }

                val parentLoader = javaClass.classLoader ?: ClassLoader.getSystemClassLoader()
                val loadResult = J2meDexLoader.loadMidletInstance(
                    jarFile = jarFile,
                    profileDir = storage.profileDir(session.jarId),
                    parentClassLoader = parentLoader
                )

                if (isStopping.get() || hasFatalError) return@Thread

                loadResult.onSuccess { instance ->
                    synchronized(lock) {
                        if (isStopping.get() || hasFatalError) return@onSuccess
                        midletInstance = instance
                    }

                    attachManifestToMidlet(instance, parsedManifest)

                    val midletLoader = instance.javaClass.classLoader
                    runCatching {
                        Thread.currentThread().contextClassLoader = midletLoader
                    }

                    installFrameSinkOnly(midletLoader)

                    postUi {
                        if (!hasFatalError) {
                            runtimeStatus = "Đang khởi động MIDlet: ${jarFile.name}"
                        }
                    }

                    var startFailed = false
                    try {
                        val startAppMethod = findMethodInHierarchy(instance.javaClass, "startApp")
                            ?: throw NoSuchMethodException("Không tìm thấy phương thức startApp()")
                        startAppMethod.isAccessible = true
                        startAppMethod.invoke(instance)
                    } catch (rawErr: Throwable) {
                        startFailed = true
                        reportFailure(
                            prefix = "Lỗi startApp",
                            rawErr = rawErr,
                            logMessage = "startApp failed for ${jarFile.name}"
                        )
                    }

                    if (!startFailed && !isStopping.get() && !hasFatalError) {
                        syncDisplayAfterStart(instance)
                    }

                    val shouldShowSplash = synchronized(lock) {
                        !startFailed && !hasReceivedMidletFrame && !isStopping.get() && !hasFatalError
                    }
                    if (shouldShowSplash) {
                        renderBootSplash()
                    }

                    if (!startFailed && !isStopping.get() && !hasFatalError) {
                        val gotFrame = hasReceivedMidletFrame
                        postUi {
                            if (!hasFatalError) {
                                isRunning = true
                                if (!gotFrame && !hasReceivedMidletFrame) {
                                    runtimeStatus = "MIDlet đã khởi động (${jarFile.name}) — chờ vẽ khung hình"
                                }
                            }
                        }
                    }
                }.onFailure { rawErr ->
                    reportFailure(
                        prefix = "Không nạp được MIDlet",
                        rawErr = rawErr,
                        logMessage = "loadMidletInstance failed for ${jarFile.name}"
                    )
                }
            } catch (rawErr: Throwable) {
                reportFailure(
                    prefix = "Lỗi máy ảo J2ME",
                    rawErr = rawErr,
                    logMessage = "J2ME runtime fatal error for ${jarFile.name}"
                )
            } finally {
                runCatching {
                    Thread.currentThread().contextClassLoader = previousLoader
                }
                synchronized(lock) {
                    if (runtimeThread === Thread.currentThread()) {
                        runtimeThread = null
                    }
                }
            }
        }, "J2meRuntimeThread").apply {
            uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, throwable ->
                reportFailure(
                    prefix = "Lỗi luồng MIDlet",
                    rawErr = throwable,
                    logMessage = "Uncaught exception in J2meRuntimeThread"
                )
            }
        }

        synchronized(lock) {
            runtimeThread = worker
        }
        worker.start()
    }

    fun dispatchKeyDown(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get() || hasFatalError) return
        val instance = midletInstance ?: return
        val executor = ensureKeyExecutor()
        runCatching {
            executor.execute {
                if (isStopping.get() || hasFatalError) return@execute
                try {
                    val targetCode = resolveKeyCode(key, useSecondary)
                    invokeCurrentDisplayableKey("keyPressed", instance, targetCode)
                } catch (rawErr: Throwable) {
                    val unwrapped = unwrapThrowable(rawErr)
                    Log.e(TAG, "keyPressed error (code=${key.keyCode})", unwrapped)
                    val errText = formatError(rawErr)
                    postUi {
                        runtimeStatus = "Lỗi phím ($errText)"
                    }
                }
            }
        }
    }

    fun dispatchKeyUp(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get() || hasFatalError) return
        val instance = midletInstance ?: return
        val executor = ensureKeyExecutor()
        runCatching {
            executor.execute {
                if (isStopping.get() || hasFatalError) return@execute
                try {
                    val targetCode = resolveKeyCode(key, useSecondary)
                    invokeCurrentDisplayableKey("keyReleased", instance, targetCode)
                } catch (rawErr: Throwable) {
                    val unwrapped = unwrapThrowable(rawErr)
                    Log.e(TAG, "keyReleased error (code=${key.keyCode})", unwrapped)
                    val errText = formatError(rawErr)
                    postUi {
                        runtimeStatus = "Lỗi phím ($errText)"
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

    private fun invokeCurrentDisplayableKey(methodName: String, midlet: Any, keyCode: Int) {
        val loader = midlet.javaClass.classLoader
        val displayCls = Class.forName("javax.microedition.lcdui.Display", false, loader)
        val midletCls = Class.forName("javax.microedition.midlet.MIDlet", false, loader)
        val getDisplay = findMethodInHierarchy(displayCls, "getDisplay", midletCls)
        getDisplay?.isAccessible = true
        val displayObj = getDisplay?.invoke(null, midlet)
            ?: run {
                val getActive = findMethodInHierarchy(displayCls, "getActiveDisplay")
                getActive?.isAccessible = true
                getActive?.invoke(null)
            }
            ?: return

        val getCurrent = findMethodInHierarchy(displayCls, "getCurrent")
        getCurrent?.isAccessible = true
        val currentScreen = getCurrent?.invoke(displayObj)
        if (currentScreen == null) {
            postUi {
                if (!hasReceivedMidletFrame && !hasFatalError) {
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
        var handledByKeyMethod = false
        if (keyMethod != null) {
            keyMethod.isAccessible = true
            keyMethod.invoke(currentScreen, keyCode)
            handledByKeyMethod = true
        }

        if ("keyPressed" == methodName && !handledByKeyMethod) {
            runCatching {
                val handleKeyMethod = findMethodInHierarchy(
                    displayCls,
                    "handleKeyOnCurrent",
                    Int::class.javaPrimitiveType!!
                )
                handleKeyMethod?.isAccessible = true
                handleKeyMethod?.invoke(displayObj, keyCode)
            }
        }

        val latestScreen = runCatching { getCurrent?.invoke(displayObj) }.getOrNull() ?: currentScreen
        runCatching {
            val displayableCls = Class.forName(
                "javax.microedition.lcdui.Displayable",
                false,
                loader
            )
            val renderMethod = findMethodInHierarchy(
                displayCls,
                "renderDisplayable",
                displayableCls
            )
            renderMethod?.isAccessible = true
            renderMethod?.invoke(displayObj, latestScreen)
        }
    }

    fun renderFrame(bitmap: Bitmap) {
        if (isStopping.get() || hasFatalError || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val snapshot = runCatching {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: return

        synchronized(lock) {
            if (isStopping.get() || hasFatalError) return
            hasReceivedMidletFrame = true
        }
        postUi {
            if (!hasFatalError && !isStopping.get()) {
                screenBitmap = snapshot
                runtimeStatus = "Đang chạy: ${jarFile.name}"
            }
        }
    }

    private fun renderBootSplash() {
        synchronized(lock) {
            if (isStopping.get() || hasReceivedMidletFrame || hasFatalError) return
            val buf = ensureFrameBufferLocked() ?: return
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

            if (hasReceivedMidletFrame || hasFatalError || isStopping.get()) return
            postUi {
                if (!hasReceivedMidletFrame && !hasFatalError && !isStopping.get()) {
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
            runCatching { runtimeThread?.interrupt() }
            runtimeThread = null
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
            Thread({
                try {
                    runCatching {
                        val destroyMethod = findMethodInHierarchy(
                            midlet.javaClass,
                            "destroyApp",
                            Boolean::class.javaPrimitiveType!!
                        ) ?: throw NoSuchMethodException("Không tìm thấy destroyApp(boolean)")
                        destroyMethod.isAccessible = true
                        destroyMethod.invoke(midlet, true)
                    }.onFailure { e ->
                        Log.w(TAG, "destroyApp error", unwrapThrowable(e))
                    }
                } finally {
                    synchronized(lock) {
                        frameBuffer?.let { buf ->
                            if (!buf.isRecycled) {
                                runCatching { buf.recycle() }
                            }
                        }
                        frameBuffer = null
                    }
                }
            }, "J2meDestroyThread").apply {
                isDaemon = true
                start()
            }
        } ?: synchronized(lock) {
            frameBuffer?.let { buf ->
                if (!buf.isRecycled) {
                    runCatching { buf.recycle() }
                }
            }
            frameBuffer = null
        }
    }
}
