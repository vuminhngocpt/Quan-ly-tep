package com.vuminhngoc.quanlytep.j2me

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

class J2meRuntimeEngine(
    private val jarFile: File,
    private val session: J2meSavedSession,
    private val storage: J2meEmulatorStorage
) {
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
    private var midletInstance: Any? = null

    private var frameBuffer: Bitmap? = null

    private fun unwrapThrowable(t: Throwable): Throwable {
        var cur: Throwable = t
        while (cur is InvocationTargetException && cur.targetException != null) {
            cur = cur.targetException!!
        }
        return cur
    }

    private fun ensureFrameBuffer(): Bitmap? {
        synchronized(lock) {
            if (isStopping.get()) return null
            val current = frameBuffer
            if (current != null && !current.isRecycled) {
                return current
            }
            val w = session.screenWidth.coerceAtLeast(240).coerceAtMost(1280)
            val h = session.screenHeight.coerceAtLeast(320).coerceAtMost(1280)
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
            runCatching(action)
        } else {
            mainHandler.post {
                if (!isStopping.get()) {
                    runCatching(action)
                }
            }
        }
    }

    private fun bindDisplayFrameSink() {
        runCatching {
            val displayCls = Class.forName("javax.microedition.lcdui.Display")
            val w = session.screenWidth.coerceAtLeast(240).coerceAtMost(1280)
            val h = session.screenHeight.coerceAtLeast(320).coerceAtMost(1280)

            val setFrameSinkMethod = runCatching {
                displayCls.getMethod("setFrameSink", java.util.function.Consumer::class.java)
            }.getOrNull()

            if (setFrameSinkMethod != null) {
                val sink = java.util.function.Consumer<Bitmap> { bmp ->
                    if (bmp != null) {
                        renderFrame(bmp)
                    }
                }
                setFrameSinkMethod.invoke(null, sink)
            }

            val getActiveMethod = runCatching {
                displayCls.getMethod("getActiveDisplay")
            }.getOrNull()
            val activeDisplay = getActiveMethod?.invoke(null)
            if (activeDisplay != null) {
                runCatching {
                    val configureMethod = displayCls.getMethod(
                        "configureScreenSize",
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!
                    )
                    configureMethod.invoke(activeDisplay, w, h)
                }
            }
        }
    }

    fun start() {
        if (isRunning) return
        isStopping.set(false)

        Thread {
            runCatching {
                if (isStopping.get()) return@runCatching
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
                    return@runCatching
                }

                val parentLoader = javaClass.classLoader ?: ClassLoader.getSystemClassLoader()
                val loadResult = J2meDexLoader.loadMidletInstance(
                    jarFile = jarFile,
                    profileDir = storage.profileDir(session.jarId),
                    parentClassLoader = parentLoader
                )

                if (isStopping.get()) return@runCatching

                loadResult.onSuccess { instance ->
                    synchronized(lock) {
                        if (isStopping.get()) return@onSuccess
                        midletInstance = instance
                    }

                    bindDisplayFrameSink()
                    renderBootSplash()
                    postUi {
                        if (!isStopping.get()) {
                            isRunning = true
                            runtimeStatus = "Đang chạy: ${jarFile.name}"
                        }
                    }

                    runCatching {
                        val startAppMethod = findMethodInHierarchy(instance.javaClass, "startApp")
                            ?: instance.javaClass.getDeclaredMethod("startApp")
                        startAppMethod.isAccessible = true
                        startAppMethod.invoke(instance)
                    }.onFailure { rawErr ->
                        val rootErr = unwrapThrowable(rawErr)
                        val msg = rootErr.localizedMessage
                            ?: rootErr.message
                            ?: rootErr.javaClass.simpleName
                        postUi {
                            runtimeStatus = "Lỗi startApp (${rootErr.javaClass.simpleName}): $msg"
                        }
                    }
                }.onFailure { rawErr ->
                    val rootErr = unwrapThrowable(rawErr)
                    val msg = rootErr.localizedMessage
                        ?: rootErr.message
                        ?: rootErr.javaClass.simpleName
                    postUi {
                        isRunning = false
                        runtimeStatus = "Không nạp được MIDlet (${rootErr.javaClass.simpleName}): $msg"
                    }
                }
            }.onFailure { rawErr ->
                val rootErr = unwrapThrowable(rawErr)
                val msg = rootErr.localizedMessage
                    ?: rootErr.message
                    ?: rootErr.javaClass.simpleName
                postUi {
                    isRunning = false
                    runtimeStatus = "Lỗi máy ảo J2ME (${rootErr.javaClass.simpleName}): $msg"
                }
            }
        }.start()
    }

    fun dispatchKeyDown(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get()) return
        val instance = midletInstance ?: return
        runCatching {
            val targetCode = resolveKeyCode(key, useSecondary)
            invokeCurrentDisplayableKey("keyPressed", instance, targetCode)
        }
    }

    fun dispatchKeyUp(key: NokiaE72Key, useSecondary: Boolean) {
        if (isStopping.get()) return
        val instance = midletInstance ?: return
        runCatching {
            val targetCode = resolveKeyCode(key, useSecondary)
            invokeCurrentDisplayableKey("keyReleased", instance, targetCode)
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
        val displayObj = getDisplay.invoke(null, midlet) ?: return
        val getCurrent = displayCls.getMethod("getCurrent")
        val currentScreen = getCurrent.invoke(displayObj) ?: return

        val keyMethod = findMethodInHierarchy(
            currentScreen.javaClass,
            methodName,
            Int::class.javaPrimitiveType!!
        ) ?: return
        keyMethod.isAccessible = true
        keyMethod.invoke(currentScreen, keyCode)
    }

    fun renderFrame(bitmap: Bitmap) {
        if (isStopping.get() || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val snapshot = runCatching {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: return

        postUi {
            if (!isStopping.get()) {
                screenBitmap = snapshot
            }
        }
    }

    private fun renderBootSplash() {
        synchronized(lock) {
            if (isStopping.get()) return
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
                if (!isStopping.get()) {
                    screenBitmap = snapshot
                }
            }
        }
    }

    fun stopAndPersist() {
        if (!isStopping.compareAndSet(false, true)) return
        mainHandler.removeCallbacksAndMessages(null)

        val instance = synchronized(lock) {
            val current = midletInstance
            midletInstance = null
            current
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching {
                isRunning = false
                runtimeStatus = "Đã dừng giả lập"
                screenBitmap = null
            }
        } else {
            mainHandler.post {
                runCatching {
                    isRunning = false
                    runtimeStatus = "Đã dừng giả lập"
                    screenBitmap = null
                }
            }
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
