package com.whisperflow.ai.core.screen

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.service.accessibility.WhisperAccessibilityService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Short-lived `mediaProjection` foreground service that captures a single on-demand screenshot,
 * runs on-device ML Kit text recognition, redacts sensitive tokens locally, and tears down
 * immediately. Never captures in the background.
 */
@AndroidEntryPoint
class ScreenCaptureService : Service() {

    @Inject lateinit var settingsRepository: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var captured = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundProjection()) {
            ScreenCaptureStore.publishError("Could not start screen capture foreground service.")
            ScreenCaptureStore.setScreenShared(false)
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA_INTENT)
        if (resultCode != Activity.RESULT_OK || data == null) {
            ScreenCaptureStore.publishError("Screen capture permission was cancelled.")
            ScreenCaptureStore.setScreenShared(false)
            stopSelf()
            return START_NOT_STICKY
        }

        ScreenCaptureStore.setScreenShared(true)
        captureSingleFrame(resultCode, data)
        return START_NOT_STICKY
    }

    private fun captureSingleFrame(resultCode: Int, data: Intent) {
        try {
            val mgr = getSystemService(MediaProjectionManager::class.java)
            val mp = mgr.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection unavailable")
            projection = mp

            val metrics = resources.displayMetrics
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi

            val thread = HandlerThread("WhisperScreenOcr").apply { start() }
            workerThread = thread
            val handler = Handler(thread.looper)

            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    teardownCapture()
                }
            }, handler)

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            virtualDisplay = mp.createVirtualDisplay(
                "WhisperFlowScreenCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )

            reader.setOnImageAvailableListener({ ir ->
                if (captured) return@setOnImageAvailableListener
                val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                captured = true
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val bmp = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888,
                    )
                    bmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
                    if (cropped !== bmp) bmp.recycle()
                    image.close()
                    teardownCapture()
                    runOcr(cropped)
                } catch (e: Exception) {
                    runCatching { image.close() }
                    AppLogger.e(TAG, "Failed processing captured frame", e)
                    ScreenCaptureStore.publishError("Failed to read screen image.")
                    finishService()
                }
            }, handler)

            handler.postDelayed({
                if (!captured) {
                    captured = true
                    ScreenCaptureStore.publishError("Screen capture timed out.")
                    finishService()
                }
            }, CAPTURE_TIMEOUT_MS)
        } catch (e: Exception) {
            AppLogger.e(TAG, "MediaProjection setup failed", e)
            ScreenCaptureStore.publishError(e.message ?: "Screen capture failed.")
            finishService()
        }
    }

    private fun runOcr(bitmap: Bitmap) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { visionText ->
                scope.launch {
                    val settings = settingsRepository.settings.first()
                    val pkg = WhisperAccessibilityService.instance?.activeWindowPackage()
                    val result = ScreenRedactor.redact(
                        rawText = visionText.text,
                        packageName = pkg,
                        blockedPackages = settings.blockedPackages,
                        blocklistEnabled = settings.blocklistEnabled,
                        source = ScreenSource.MEDIA_PROJECTION,
                    )
                    ScreenCaptureStore.publishSnapshot(result)
                    AppLogger.i(TAG, "OCR capture complete (redacted=${result.redactedCount}, blocked=${result.blocked})")
                    bitmap.recycle()
                    recognizer.close()
                    finishService()
                }
            }
            .addOnFailureListener { err ->
                AppLogger.e(TAG, "ML Kit OCR failed", err)
                ScreenCaptureStore.publishError("On-device text recognition failed.")
                bitmap.recycle()
                recognizer.close()
                finishService()
            }
    }

    private fun teardownCapture() {
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        runCatching { workerThread?.quitSafely() }
        workerThread = null
    }

    private fun finishService() {
        teardownCapture()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ScreenCaptureService is declared in src/full/AndroidManifest.xml; sideload builds guard and omit it.
    @SuppressLint("ForegroundServiceType")
    private fun startForegroundProjection(): Boolean {
        if (!com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) return false
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
            true
        } catch (e: Exception) {
            AppLogger.e(TAG, "startForeground(MEDIA_PROJECTION) failed", e)
            false
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Screen Intelligence", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Screen shared with WhisperFlow")
            .setContentText("Reading visible text once for your request...")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    override fun onDestroy() {
        teardownCapture()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "whisperflow_screen_share"
        private const val NOTIFICATION_ID = 1003
        private const val CAPTURE_TIMEOUT_MS = 3_500L
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA_INTENT = "extra_data_intent"

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA_INTENT, data)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
