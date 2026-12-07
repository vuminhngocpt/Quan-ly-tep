package com.vuminhngoc.quanlytep.j2me

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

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

    private var midletInstance: Any? = null
    private val frameBuffer = Bitmap.createBitmap(
        session.screenWidth.coerceAtLeast(240),
        session.screenHeight.coerceAtLeast(320),
        Bitmap.Config.ARGB_8888
    )

    fun start() {
        if (isRunning) return
        Thread {
            val rmsFolder = storage.rmsDir(session.jarId)
            System.setProperty("j2me.rms.dir", rmsFolder.absolutePath)
            System.setProperty("microedition.platform", "NokiaE72-1/054.005")
            System.setProperty("microedition.locale", "vi-VN")

            val loadResult = J2meDexLoader.loadMidletInstance(
                jarFile = jarFile,
                profileDir = storage.profileDir(session.jarId),
                parentClassLoader = javaClass.classLoader!!
            )

            loadResult.onSuccess { instance ->
                midletInstance = instance
                isRunning = true
                runtimeStatus = "Đang chạy: ${jarFile.name}"
                renderBootSplash()

                runCatching {
                    val startAppMethod = instance.javaClass.getDeclaredMethod("startApp").apply {
                        isAccessible = true
                    }
                    startAppMethod.invoke(instance)
                }.onFailure { err ->
                    runtimeStatus = "Lỗi startApp: ${err.cause?.message ?: err.message}"
                }
            }.onFailure { err ->
                isRunning = false
                runtimeStatus = "Không nạp được MIDlet: ${err.message}"
            }
        }.start()
    }

    fun dispatchKeyDown(key: NokiaE72Key, useSecondary: Boolean) {
        val instance = midletInstance ?: return
        runCatching {
            val targetCode = resolveKeyCode(key, useSecondary)
            invokeCurrentDisplayableKey("keyPressed", instance, targetCode)
        }
    }

    fun dispatchKeyUp(key: NokiaE72Key, useSecondary: Boolean) {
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

    private fun invokeCurrentDisplayableKey(methodName: String, midlet: Any, keyCode: Int) {
        val displayCls = Class.forName("javax.microedition.lcdui.Display")
        val midletCls = Class.forName("javax.microedition.midlet.MIDlet")
        val getDisplay = displayCls.getMethod("getDisplay", midletCls)
        val displayObj = getDisplay.invoke(null, midlet) ?: return
        val getCurrent = displayCls.getMethod("getCurrent")
        val currentScreen = getCurrent.invoke(displayObj) ?: return

        val keyMethod = currentScreen.javaClass.getMethod(methodName, Int::class.javaPrimitiveType)
        keyMethod.invoke(currentScreen, keyCode)
    }

    fun renderFrame(bitmap: Bitmap) {
        screenBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun renderBootSplash() {
        val canvas = Canvas(frameBuffer)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
        }
        canvas.drawText("J2ME Runtime Ready", 24f, 60f, paint)
        canvas.drawText(jarFile.name, 24f, 90f, paint)
        screenBitmap = frameBuffer.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun stopAndPersist() {
        isRunning = false
        midletInstance?.let { instance ->
            runCatching {
                val destroyMethod = instance.javaClass.getDeclaredMethod(
                    "destroyApp",
                    Boolean::class.javaPrimitiveType
                ).apply { isAccessible = true }
                destroyMethod.invoke(instance, true)
            }
        }
        midletInstance = null
        if (!frameBuffer.isRecycled) {
            frameBuffer.recycle()
        }
    }
}
