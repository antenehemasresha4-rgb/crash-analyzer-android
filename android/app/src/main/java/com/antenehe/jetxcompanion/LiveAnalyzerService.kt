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
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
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
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt
import java.util.Locale

class LiveAnalyzerService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "screen_result_code"
        const val EXTRA_RESULT_DATA = "screen_result_data"
        private const val CHANNEL_ID = "jx_live_analyzer"
        private const val NOTIFICATION_ID = 8120
        private const val SAMPLE_RATE = 16000
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var audioRecord: AudioRecord? = null
    private var audioThread: Thread? = null
    private var windowManager: WindowManager? = null
    private var overlay: LinearLayout? = null
    private var overlayLabel: TextView? = null
    private var panelDetail: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var screenWidth = 0
    private var screenHeight = 0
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
    @Volatile private var lastAudioCueAt = 0L
    @Volatile private var audioRunning = false
    private var audioHadSignal = false
    private var audioStartedAt = 0L
    private var noiseFloorDb = -65.0
    private var audioSamplesSeen = 0
    private val multiplierPattern = Regex("""(?i)(\d{1,5}(?:[.,]\d{1,3})?)\s*[x×]""")

    private val overlayUpdater = object : Runnable {
        override fun run() {
            overlayLabel?.text = RangeStore.panelRange(this@LiveAnalyzerService)
            panelDetail?.text = RangeStore.panelSubtext(this@LiveAnalyzerService) + "  •  " + if (LiveState.isRunning(this@LiveAnalyzerService)) "LIVE OCR" else "PAUSED"
            if (audioRunning && !audioHadSignal &&
                SystemClock.elapsedRealtime() - audioStartedAt > 8000L) {
                LiveState.setAudio(this@LiveAnalyzerService, "audio silent / Chrome may block capture")
            }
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

        val reader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ source -> inspectLatestImage(source) }, workerHandler)

        virtualDisplay = activeProjection.createVirtualDisplay(
            "JX Live Screen Reader",
            screenWidth,
            screenHeight,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            workerHandler
        )
        startPlaybackAudioCapture(activeProjection)
    }

    private fun inspectLatestImage(source: ImageReader) {
        val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return
        val now = SystemClock.elapsedRealtime()
        if (isOcrBusy || now - lastOcrAt < 250L) {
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
            left = (image.width * 0.10f).toInt()
            top = (image.height * 0.24f).toInt()
            right = (image.width * 0.90f).toInt()
            bottom = (image.height * 0.52f).toInt()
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
                val minimumHeight = (height * 0.018).toInt().coerceAtLeast(15)
                if (box.height() < minimumHeight) continue
                val match = multiplierPattern.find(line.text) ?: continue
                val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
                if (!value.isFinite() || value < 1.0 || value > 100000.0) continue
                val centerX = (box.left + box.right) / 2.0 / width
                val centerY = (box.top + box.bottom) / 2.0 / height
                if (centerX < 0.12 || centerX > 0.88 || centerY < 0.08 || centerY > 0.88) continue
                val centerDistance = abs(centerX - 0.5) + abs(centerY - 0.38) * 0.80
                val score = box.height().toDouble() * (1.4 - centerDistance).coerceAtLeast(0.25)
                if (best == null || score > best!!.score) best = MultiplierCandidate(value, score)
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
            val audioRecentlySpiked = now - lastAudioCueAt in 0..2300L
            val silenceWindow = if (audioRecentlySpiked) 1750L else 2850L
            if (now - lastMultiplierAt >= silenceWindow && multiplierSamples >= 2) {
                val source = if (audioRecentlySpiked) "screen reset + audio cue" else "screen reset"
                finishFlight(currentFlightMax!!, source)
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
            val resetReason = if (now - lastAudioCueAt in 0..2000L) "screen reset + audio cue" else "screen reset"
            finishFlight(previous, resetReason)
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
        val hasAudioConfirmation = reason.contains("audio cue") && SystemClock.elapsedRealtime() - lastAudioCueAt < 4000L
        val hasScreenProgress = flightAdvanced || reason.contains("crash label")
        if (value >= 1.0 && value <= 100000.0 && multiplierSamples >= 2 && (hasScreenProgress || hasAudioConfirmation)) {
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

    private fun startPlaybackAudioCapture(activeProjection: MediaProjection) {
        if (Build.VERSION.SDK_INT < 29) {
            LiveState.setAudio(this, "playback audio requires Android 10+")
            return
        }
        try {
            val channelMask = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, channelMask, encoding)
            if (minBytes <= 0) throw IllegalStateException("AudioRecord buffer unavailable")

            val captureConfig = android.media.AudioPlaybackCaptureConfiguration.Builder(activeProjection)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(encoding)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(channelMask)
                .build()

            val recorder = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes((minBytes * 2).coerceAtLeast(8192))
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IllegalStateException("Playback audio capture not initialized")
            }
            recorder.startRecording()
            audioRecord = recorder
            audioRunning = true
            audioStartedAt = SystemClock.elapsedRealtime()
            LiveState.setAudio(this, "audio playback capture active")
            audioThread = Thread({ monitorAudio(recorder) }, "jx-audio-monitor").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            audioRunning = false
            LiveState.setAudio(this, "audio blocked / unavailable: " + (e.message ?: "permission or player policy"))
        }
    }

    private fun monitorAudio(recorder: AudioRecord) {
        val samples = ShortArray(2048)
        while (audioRunning && !Thread.currentThread().isInterrupted) {
            val read = try { recorder.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING) }
            catch (_: Exception) { break }
            if (read <= 0) continue

            var squareSum = 0.0
            for (i in 0 until read) {
                val sample = samples[i].toDouble()
                squareSum += sample * sample
            }
            val rms = sqrt(squareSum / read)
            val db = if (rms <= 0.0) -90.0 else 20.0 * (ln(rms / 32768.0) / ln(10.0))
            audioSamplesSeen += 1
            if (audioSamplesSeen <= 12) {
                noiseFloorDb = if (audioSamplesSeen == 1) db else noiseFloorDb * 0.82 + db * 0.18
                continue
            }

            val isTransient = db > noiseFloorDb + 11.0 && db > -44.0
            if (!isTransient) noiseFloorDb = noiseFloorDb * 0.98 + db * 0.02

            val now = SystemClock.elapsedRealtime()
            if (isTransient && now - lastAudioCueAt > 1750L) {
                lastAudioCueAt = now
                audioHadSignal = true
                mainHandler.post {
                    if (audioRunning) LiveState.setAudio(this, "audio transient detected")
                }
            } else if (now - lastAudioCueAt > 2200L) {
                mainHandler.post {
                    if (audioRunning) LiveState.setAudio(this, if (audioHadSignal) "audio monitored" else "audio capture active")
                }
            }
        }
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val panelWidth = (resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(260))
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
            text = "ቀጣይ ዙር • የተገመተ ክልል"
            textSize = 14f
            setTextColor(0xFFFFD735.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        header.addView(heading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(this).apply {
            text = "×"
            textSize = 23f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(2), 0)
            setOnClickListener { stopSelf() }
        }
        header.addView(close)
        root.addView(header)

        overlayLabel = TextView(this).apply {
            text = RangeStore.panelRange(this@LiveAnalyzerService)
            textSize = 27f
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
            val channel = NotificationChannel(CHANNEL_ID, "JX live screen/audio analyzer", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shown while user-approved screen and game-audio analysis is active."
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
            .setContentText("Screen OCR and playback-audio monitoring are running on this device.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        val wasRunning = LiveState.isRunning(this)
        LiveState.setRunning(this, false)
        if (wasRunning) LiveState.setStatus(this, "Live analysis stopped.")
        mainHandler.removeCallbacks(overlayUpdater)
        audioRunning = false
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        try { audioThread?.interrupt() } catch (_: Exception) {}
        audioThread = null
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
