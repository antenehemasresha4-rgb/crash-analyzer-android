package com.antenehe.jetxcompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.content.pm.ServiceInfo
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class LiveAnalyzerService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "screen_result_code"
        const val EXTRA_RESULT_DATA = "screen_result_data"
        private const val CHANNEL_ID = "jx_live_analyzer"
        private const val NOTIFICATION_ID = 8120
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var windowManager: WindowManager? = null
    private var overlay: LinearLayout? = null
    private var overlayLabel: TextView? = null
    private var panelDetail: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var captureWidth = 0
    private var captureHeight = 0
    private var ocrFrameWidth = 0
    private var ocrFrameHeight = 0
    private var isOcrBusy = false
    private var lastOcrAt = 0L
    private var currentFlightMax: Double? = null
    private var flightStartedAt = 0L
    private var lastMultiplierAt = 0L
    private var multiplierSamples = 0
    private var flightStartValue = 0.0
    private var flightAdvanced = false

    private val overlayUpdater = object : Runnable {
        override fun run() {
            overlayLabel?.text = RangeStore.panelRange(this@LiveAnalyzerService)
            panelDetail?.text = RangeStore.panelSubtext(this@LiveAnalyzerService) + "  •  " + if (LiveState.isRunning(this@LiveAnalyzerService)) "SCREEN READER ACTIVE" else "PAUSED"
            mainHandler.postDelayed(this, 650L)
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            LiveState.setStatus(this@LiveAnalyzerService, "Android screen capture was stopped.")
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        createOverlay()
        workerThread = HandlerThread("jx-live-ocr").apply { start() }
        workerHandler = Handler(workerThread!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode == 0 || resultData == null) {
            LiveState.setStatus(this, "Screen capture permission data missing. Start again from the app.")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            startProjection(resultCode, resultData)
            attachOverlay()
            mainHandler.removeCallbacks(overlayUpdater)
            mainHandler.post(overlayUpdater)
            LiveState.setRunning(this, true)
            LiveState.setStatus(this, "Live screen OCR active. Open Chrome and show JetX.")
        } catch (e: Exception) {
            LiveState.setStatus(this, "Live capture could not start: " + (e.message ?: "unknown error"))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startProjection(resultCode: Int, resultData: Intent) {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val activeProjection = manager.getMediaProjection(resultCode, resultData)
            ?: throw IllegalStateException("Android did not return a screen capture session")
        projection = activeProjection
        activeProjection.registerCallback(projectionCallback, mainHandler)

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels.coerceAtLeast(1)
        screenHeight = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi

        // Downscale the mirrored display before pixels enter the OCR pipeline.
        // 75% dimensions retain readable multiplier glyphs while reducing pixel work by ~44%.
        captureWidth = (screenWidth * 0.75f).toInt().coerceAtLeast(480)
        captureHeight = (screenHeight * 0.75f).toInt().coerceAtLeast(800)
        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ source -> inspectLatestImage(source) }, workerHandler)

        virtualDisplay = activeProjection.createVirtualDisplay(
            "JX Live Screen Reader",
            captureWidth,
            captureHeight,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            workerHandler
        )
    }

    private fun inspectLatestImage(source: ImageReader) {
        val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return
        val now = SystemClock.elapsedRealtime()
        if (isOcrBusy || now - lastOcrAt < 180L) {
            image.close()
            return
        }
        isOcrBusy = true
        lastOcrAt = now

        var bitmap: Bitmap? = null
        try {
            bitmap = imageToBitmap(image)
        } catch (_: Exception) {
            isOcrBusy = false
        } finally {
            image.close()
        }
        val frame = bitmap ?: return
        try {
            recognizer.process(InputImage.fromBitmap(frame, 0))
                .addOnSuccessListener { result -> handleRecognizedText(result) }
                .addOnFailureListener {
                    LiveState.setStatus(this, "OCR frame not readable. Keep the multiplier visible.")
                }
                .addOnCompleteListener {
                    try { frame.recycle() } catch (_: Exception) {}
                    isOcrBusy = false
                }
        } catch (_: Exception) {
            try { frame.recycle() } catch (_: Exception) {}
            isOcrBusy = false
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + (rowPadding / pixelStride)
        val full = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        val buffer = plane.buffer
        buffer.rewind()
        full.copyPixelsFromBuffer(buffer)

        // Portrait JetX: inspect the central flight display, not the recent-round chips,
        // betting controls, or our own floating panel. Landscape falls back to a central ROI.
        val left: Int
        val top: Int
        val right: Int
        val bottom: Int
        if (image.height >= image.width) {
            left = (image.width * 0.18f).toInt()
            top = (image.height * 0.28f).toInt()
            right = (image.width * 0.82f).toInt()
            bottom = (image.height * 0.45f).toInt()
            // Keep the OCR crop around the central flight multiplier; history chips sit above it.
            // Portrait left edge is tightened below to avoid side controls.
        } else {
            left = (image.width * 0.20f).toInt()
            top = (image.height * 0.12f).toInt()
            right = (image.width * 0.80f).toInt()
            bottom = (image.height * 0.88f).toInt()
        }
        val safeRight = right.coerceAtMost(image.width).coerceAtLeast(left + 1)
        val safeBottom = bottom.coerceAtMost(image.height).coerceAtLeast(top + 1)
        val roi = Bitmap.createBitmap(full, left, top, safeRight - left, safeBottom - top)
        full.recycle()
        ocrFrameWidth = roi.width
        ocrFrameHeight = roi.height
        return roi
    }

    private data class MultiplierCandidate(val value: Double, val score: Double)

    private fun chooseMultiplier(result: Text): MultiplierCandidate? {
        var best: MultiplierCandidate? = null
        val width = ocrFrameWidth.toDouble().coerceAtLeast(1.0)
        val height = ocrFrameHeight.toDouble().coerceAtLeast(1.0)
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val normalizedLine = line.text.lowercase(Locale.US)
                if (normalizedLine.contains("live") || normalizedLine.contains("next") || normalizedLine.contains("jx") || normalizedLine.contains("range")) continue
                val box: Rect = line.boundingBox ?: continue
                val centerX = (box.left + box.right) / 2.0 / width
                val centerY = (box.top + box.bottom) / 2.0 / height
                val parsed = JetXMultiplierParser.parseLine(
                    line.text, centerX, centerY, box.height(), width.toInt(), height.toInt()
                ) ?: continue
                if (best == null || parsed.score > best!!.score) {
                    best = MultiplierCandidate(parsed.value, parsed.score)
                }
            }
        }
        return best
    }

    private fun handleRecognizedText(result: Text) {
        val now = SystemClock.elapsedRealtime()
        val lowerText = result.text.lowercase(Locale.US)
        val crashWords = listOf("crashed", "flew away", "busted", "round over", "flight ended", "game over")
        val explicitCrash = crashWords.any { lowerText.contains(it) }
        val candidate = chooseMultiplier(result)

        if (explicitCrash) {
            val finalValue = candidate?.value ?: currentFlightMax
            if (finalValue != null) finishFlight(finalValue, "screen crash label")
            return
        }

        if (candidate != null) {
            updateFlight(candidate.value, now)
        } else if (currentFlightMax != null) {
            if (now - lastMultiplierAt >= 1350L && multiplierSamples >= 2) {
                finishFlight(currentFlightMax!!, "screen reset")
            }
        }
    }

    private fun updateFlight(value: Double, now: Long) {
        val previous = currentFlightMax
        if (previous == null) {
            currentFlightMax = value
            flightStartedAt = now
            flightStartValue = value
            flightAdvanced = false
            lastMultiplierAt = now
            multiplierSamples = 1
        } else if (value <= 1.08 && previous >= 1.18 && now - flightStartedAt > 1400L) {
            finishFlight(previous, "screen reset")
            currentFlightMax = value
            flightStartedAt = now
            flightStartValue = value
            flightAdvanced = false
            lastMultiplierAt = now
            multiplierSamples = 1
        } else {
            if (value >= flightStartValue + 0.02) flightAdvanced = true
            currentFlightMax = maxOf(previous, value)
            lastMultiplierAt = now
            multiplierSamples += 1
        }
        LiveState.setCurrent(this, currentFlightMax)
        LiveState.setStatus(this, "Live multiplier detected from screen OCR.")
    }

    private fun finishFlight(value: Double, reason: String) {
        val hasScreenEvidence = flightAdvanced || reason.contains("crash label")
        if (value >= 1.0 && value <= 100000.0 && multiplierSamples >= 2 && hasScreenEvidence) {
            RangeStore.append(this, listOf(value))
            LiveState.setStatus(this, "Last visible multiplier saved: " + String.format(Locale.US, "%.2f×", value) + " (" + reason + ").")
        }
        currentFlightMax = null
        flightStartedAt = 0L
        flightStartValue = 0.0
        flightAdvanced = false
        lastMultiplierAt = 0L
        multiplierSamples = 0
        LiveState.setCurrent(this, null)
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val panelWidth = (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(260)).coerceAtMost(dp(320))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(0xF20A1422.toInt())
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0xFFFFD735.toInt())
            }
            elevation = dp(8).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heading = TextView(this).apply {
            text = "SCREEN READER • ቀጣይ ክልል"
            textSize = 14f
            setTextColor(0xFFFFD735.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        header.addView(heading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(this).apply {
            text = "×"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(2), 0)
            setOnClickListener { stopSelf() }
        }
        header.addView(close)
        root.addView(header)

        overlayLabel = TextView(this).apply {
            text = RangeStore.panelRange(this@LiveAnalyzerService)
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(3))
            isSingleLine = true
        }
        root.addView(overlayLabel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val detail = TextView(this).apply {
            text = RangeStore.panelSubtext(this@LiveAnalyzerService)
            textSize = 11.5f
            setTextColor(0xFFB9C6D5.toInt())
            gravity = Gravity.CENTER
            isSingleLine = true
        }
        panelDetail = detail
        root.addView(detail)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        overlayParams = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(510)
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        root.setOnTouchListener { view, event ->
            val params = overlayParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (downX - event.rawX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
        overlay = root
    }

    private fun attachOverlay() {
        if (!Settings.canDrawOverlays(this)) throw SecurityException("Display over other apps permission is not enabled")
        val root = overlay ?: return
        try {
            windowManager?.addView(root, overlayParams)
        } catch (e: Exception) {
            throw IllegalStateException("Floating overlay could not be displayed: " + e.message)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "JX live screen reader", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shown while user-approved continuous screen reading is active."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("JX Live Analyzer is active")
            .setContentText("Screen OCR is running locally on this device.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        val wasRunning = LiveState.isRunning(this)
        LiveState.setRunning(this, false)
        if (wasRunning) LiveState.setStatus(this, "Live analysis stopped.")
        mainHandler.removeCallbacks(overlayUpdater)
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.setOnImageAvailableListener(null, null) } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { projection?.unregisterCallback(projectionCallback) } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        try { recognizer.close() } catch (_: Exception) {}
        try { overlay?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        overlay = null
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
        stopForeground(true)
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
