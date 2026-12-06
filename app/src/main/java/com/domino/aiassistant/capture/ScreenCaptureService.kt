package com.domino.aiassistant.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.domino.aiassistant.DominoAssistantApplication
import com.domino.aiassistant.data.repository.GameSessionRecorder
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.GameStateTracker
import com.domino.aiassistant.overlay.FloatingService
import com.domino.aiassistant.strategy.RecommendationEngine
import com.domino.aiassistant.strategy.StrategyStateHolder
import com.domino.aiassistant.vision.ExtractedVisionState
import com.domino.aiassistant.vision.GameStateExtractor
import com.domino.aiassistant.vision.VisionStateHolder
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameProcessor = FrameProcessor()
    private val gameStateExtractor = GameStateExtractor()
    private val gameStateTracker = GameStateTracker()
    private val recommendationEngine = RecommendationEngine()
    private var sessionRecorder: GameSessionRecorder? = null

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    @Volatile
    private var currentSettings: AssistantSettings = AssistantSettings()

    @Volatile
    private var frameIntervalMs: Long = 600L

    @Volatile
    private var confidenceThreshold: Float = 0.75f

    private var currentWidth: Int = 720
    private var currentHeight: Int = 1280
    private var currentDensityDpi: Int = 320
    private var settingsJob: Job? = null
    private var strategyJob: Job? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                stopCaptureAndSelf()
            }
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width <= 0 || height <= 0) return
            mainHandler.post {
                resizeVirtualDisplay(width, height)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        captureThread = HandlerThread("DominoScreenCaptureThread").apply { start() }
        captureHandler = Handler(captureThread!!.looper)

        val app = application as? DominoAssistantApplication
        sessionRecorder = app?.container?.sessionRecorder
        settingsJob = app?.let { dominoApp ->
            serviceScope.launch {
                dominoApp.container.preferencesRepository.settingsFlow.collectLatest { settings ->
                    currentSettings = settings
                    frameIntervalMs = settings.frameRefreshIntervalMs
                    confidenceThreshold = settings.recognitionConfidenceThreshold
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                CaptureStateHolder.setStatus(CaptureStatus.STARTING)
                startAsForegroundService()
                VisionStateHolder.clear()
                gameStateTracker.reset()
                StrategyStateHolder.reset()
                sessionRecorder?.reset()

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData = extractProjectionData(intent)
                if (resultCode != Activity.RESULT_OK || projectionData == null) {
                    CaptureStateHolder.setStatus(
                        CaptureStatus.ERROR,
                        "Missing MediaProjection permission result"
                    )
                    stopCaptureAndSelf()
                    return START_NOT_STICKY
                }

                startProjection(resultCode, projectionData)
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForegroundService() {
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        releaseCaptureResources()
        frameProcessor.reset()

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = try {
            projectionManager.getMediaProjection(resultCode, data)
        } catch (se: SecurityException) {
            CaptureStateHolder.setStatus(CaptureStatus.ERROR, se.message)
            stopCaptureAndSelf()
            return
        }

        if (projection == null) {
            CaptureStateHolder.setStatus(CaptureStatus.ERROR, "MediaProjection returned null")
            stopCaptureAndSelf()
            return
        }

        mediaProjection = projection
        projection.registerCallback(projectionCallback, mainHandler)

        val (width, height, density) = resolveCaptureMetrics()
        currentWidth = width
        currentHeight = height
        currentDensityDpi = density

        setupImageReaderAndDisplay(width, height, density)
        CaptureStateHolder.setStatus(CaptureStatus.CAPTURING)

        if (Settings.canDrawOverlays(this)) {
            val overlayIntent = Intent(this, FloatingService::class.java).apply {
                action = FloatingService.ACTION_SHOW
            }
            startService(overlayIntent)
        }
    }

    private fun setupImageReaderAndDisplay(width: Int, height: Int, densityDpi: Int) {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ availableReader ->
            val image = try {
                availableReader.acquireLatestImage()
            } catch (_: IllegalStateException) {
                null
            } ?: return@setOnImageAvailableListener

            try {
                val telemetry = frameProcessor.processImage(
                    image = image,
                    minIntervalMs = frameIntervalMs,
                    onChangedBitmap = { bmp ->
                        val extracted = gameStateExtractor.extract(bmp, confidenceThreshold)
                        VisionStateHolder.update(extracted)
                        val gameState = gameStateTracker.processVisionState(extracted, currentSettings)
                        if (gameState != null) {
                            scheduleRecommendationAndRecording(extracted, gameState, currentSettings)
                        }
                    }
                )
                if (telemetry != null) {
                    CaptureStateHolder.updateTelemetry(telemetry)
                }
            } finally {
                image.close()
            }
        }, captureHandler)

        imageReader = reader
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            VIRTUAL_DISPLAY_NAME,
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler
        )
    }

    private fun resizeVirtualDisplay(newWidth: Int, newHeight: Int) {
        val (scaledW, scaledH) = scaleCaptureBounds(newWidth, newHeight)
        if (scaledW == currentWidth && scaledH == currentHeight) return
        currentWidth = scaledW
        currentHeight = scaledH

        val oldReader = imageReader
        val newReader = ImageReader.newInstance(scaledW, scaledH, PixelFormat.RGBA_8888, 2)
        newReader.setOnImageAvailableListener({ availableReader ->
            val image = try {
                availableReader.acquireLatestImage()
            } catch (_: IllegalStateException) {
                null
            } ?: return@setOnImageAvailableListener

            try {
                val telemetry = frameProcessor.processImage(
                    image = image,
                    minIntervalMs = frameIntervalMs,
                    onChangedBitmap = { bmp ->
                        val extracted = gameStateExtractor.extract(bmp, confidenceThreshold)
                        VisionStateHolder.update(extracted)
                        val gameState = gameStateTracker.processVisionState(extracted, currentSettings)
                        if (gameState != null) {
                            scheduleRecommendationAndRecording(extracted, gameState, currentSettings)
                        }
                    }
                )
                if (telemetry != null) {
                    CaptureStateHolder.updateTelemetry(telemetry)
                }
            } finally {
                image.close()
            }
        }, captureHandler)

        virtualDisplay?.resize(scaledW, scaledH, currentDensityDpi)
        virtualDisplay?.surface = newReader.surface
        imageReader = newReader
        oldReader?.close()
    }

    private fun resolveCaptureMetrics(): Triple<Int, Int, Int> {
        val density = resources.displayMetrics.densityDpi
        val (rawW, rawH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(WindowManager::class.java)
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width().coerceAtLeast(360) to bounds.height().coerceAtLeast(640)
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels.coerceAtLeast(360) to dm.heightPixels.coerceAtLeast(640)
        }
        val (scaledW, scaledH) = scaleCaptureBounds(rawW, rawH)
        val scaledDensity = ((density * scaledW.toFloat()) / rawW).toInt().coerceAtLeast(160)
        return Triple(scaledW, scaledH, scaledDensity)
    }

    private fun scaleCaptureBounds(rawW: Int, rawH: Int): Pair<Int, Int> {
        val maxShortEdge = 1080
        val shortEdge = minOf(rawW, rawH)
        return if (shortEdge > maxShortEdge) {
            val ratio = maxShortEdge.toFloat() / shortEdge.toFloat()
            val w = (rawW * ratio).toInt().coerceAtLeast(360)
            val h = (rawH * ratio).toInt().coerceAtLeast(360)
            w to h
        } else {
            rawW.coerceAtLeast(360) to rawH.coerceAtLeast(360)
        }
    }

    private fun extractProjectionData(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
    }

    private fun stopCaptureAndSelf() {
        releaseCaptureResources()
        stopService(Intent(this, FloatingService::class.java))
        CaptureStateHolder.setStatus(CaptureStatus.STOPPED)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCaptureResources() {
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null

        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Domino AI Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active screen capture notification for Domino AI Assistant"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, ScreenCaptureService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("مراقبة الشاشة نشطة — جاهز للتحليل فوق WePlay")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "إيقاف", stopIntent)
            .build()
    }

    private fun scheduleRecommendationAndRecording(
        visionState: ExtractedVisionState,
        gameState: GameState,
        settings: AssistantSettings
    ) {
        strategyJob?.cancel()
        strategyJob = serviceScope.launch {
            val rec = recommendationEngine.recommend(gameState, settings.simulationCount)
            StrategyStateHolder.update(rec)
            sessionRecorder?.recordSnapshot(
                visionState = visionState,
                gameState = gameState,
                recommendation = rec,
                settings = settings,
                notes = "Live WePlay Capture"
            )
        }
    }

    override fun onDestroy() {
        strategyJob?.cancel()
        settingsJob?.cancel()
        releaseCaptureResources()
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.domino.aiassistant.capture.ACTION_START"
        const val ACTION_STOP = "com.domino.aiassistant.capture.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"

        private const val CHANNEL_ID = "domino_screen_capture_channel"
        private const val NOTIFICATION_ID = 2048
        private const val VIRTUAL_DISPLAY_NAME = "DominoAssistantDisplay"
    }
}
