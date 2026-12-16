package com.antenehe.jetxcompanion

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var rounds: TextView
    private var pendingOverlayPermission = false

    companion object {
        private const val REQUEST_OVERLAY = 401
        private const val REQUEST_CAPTURE = 403
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            refresh()
            if (pendingOverlayPermission) {
                pendingOverlayPermission = false
                if (Settings.canDrawOverlays(this)) requestScreenCapture()
                else status.text = "Overlay permission አልተፈቀደም።"
            }
        }
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(8, 19, 31))
        }
        scroll.addView(root)
        // Android 15+ enforces edge-to-edge for apps targeting API 35+.
        // Apply system-bar insets so controls remain visible on modern devices.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        }
        setContentView(scroll)
        scroll.requestApplyInsets()

        root.addView(text("JX / LIVE SCREEN ANALYZER", 13f, 0xFF61E0C0.toInt(), true), margin(0, 0, 0, 8))
        root.addView(text("KonjoBet JetX – Live Reader", 24f, Color.WHITE, true), margin(0, 0, 0, 6))
        root.addView(text("Chrome ላይ የሚታየውን JetX multiplier በቀጥታ Screen Capture + OCR ያነባል። የተነበበው ውጤት በስልኩ ላይ ብቻ ይተነተናል።", 14f, 0xFFB4C4D7.toInt()), margin(0, 0, 0, 14))

        val privacy = text("ፈቃዶች፦ Display over other apps እና Android Screen Capture ብቻ። Android የScreen Capture ማረጋገጫውን “recording or casting” ብሎ ሊጠራው ይችላል፤ ይህ app ምንም video/audio ፋይል አይቀርጽም። ስክሪኑ በRAM ውስጥ በአካባቢው OCR ይነበባል፤ ወደ server አይላክም።", 13f, 0xFFFFDFA6.toInt())
        privacy.setPadding(dp(12), dp(12), dp(12), dp(12))
        privacy.setBackgroundColor(0xFF2B271D.toInt())
        root.addView(privacy, margin(0, 0, 0, 14))

        status = text("Live analysis ገና አልተጀመረም።", 14f, 0xFF61E0C0.toInt(), true)
        status.setPadding(dp(12), dp(12), dp(12), dp(12))
        status.setBackgroundColor(0xFF11243A.toInt())
        root.addView(status, margin(0, 0, 0, 8))

        rounds = text("", 13f, 0xFFB4C4D7.toInt())
        root.addView(rounds, margin(0, 0, 0, 16))

        root.addView(button("1. Allow floating overlay", false) {
            if (!Settings.canDrawOverlays(this)) {
                pendingOverlayPermission = true
                startActivityForResult(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)),
                    REQUEST_OVERLAY
                )
            } else {
                Toast.makeText(this, "Overlay permission ቀድሞ ተፈቅዷል።", Toast.LENGTH_SHORT).show()
            }
        }, margin(0, 0, 0, 8))

        root.addView(button("2. START CONTINUOUS SCREEN READER", true) {
            startLiveFlow()
        }, margin(0, 0, 0, 8))

        root.addView(button("STOP LIVE ANALYSIS", false) {
            stopService(Intent(this, LiveAnalyzerService::class.java))
            stopService(Intent(this, FloatingOverlayService::class.java))
            LiveState.setRunning(this, false)
            refresh()
        }, margin(0, 0, 0, 14))

        root.addView(text("እንዴት ይሰራል፦ START ከተጫነ በኋላ Android የScreen capture ፈቃድ ይጠይቃል። በsystem dialog ውስጥ Start now በመጫን ሙሉ screen እንዲጋራ ይፍቀዱ፣ ከዚያ Chrome ውስጥ KonjoBet JetX ይክፈቱ። Floating panel የተነበቡ ዙሮች ሲበቁ FORECAST ACTIVE እና የቁጥር ክልሉን ያሳያል። ይህ የታሪክ ክልል ነው፤ RNG ቀጣዩን በረራ በእርግጠኝነት አይተነብይም።", 13f, 0xFF9EB0C4.toInt()), margin(0, 0, 0, 8))

        root.addView(text("ገደቦች፦ OCR ቁጥሩ በግልጽ ካልታየ ሊያመልጠው ይችላል። የታሪክ ክልሉ የቀጣዩን RNG ውጤት አያውቅም። ይህ ቀጣዩን RNG አያውቅም እና ውርርድ ውጤት ዋስትና አይሰጥም።", 12f, 0xFF9EB0C4.toInt()), margin(0, 12, 0, 8))
    }

    private fun startLiveFlow() {
        if (!Settings.canDrawOverlays(this)) {
            pendingOverlayPermission = true
            startActivityForResult(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)),
                REQUEST_OVERLAY
            )
            return
        }
        requestScreenCapture()
    }

    private fun requestScreenCapture() {
        // Android may label this consent "recording or casting". We inspect frames in memory only.
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE)
    }

    @Deprecated("Uses Android's compatibility Activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                val service = Intent(this, LiveAnalyzerService::class.java).apply {
                    putExtra(LiveAnalyzerService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(LiveAnalyzerService.EXTRA_RESULT_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service)
                else startService(service)
                LiveState.setRunning(this, true)
                status.text = "SCREEN READER ACTIVATED • Chrome ውስጥ JetX ይክፈቱ።"
            } else {
                status.text = "Screen capture ፈቃድ ተሰርዟል።"
            }
        } else if (requestCode == REQUEST_OVERLAY && !Settings.canDrawOverlays(this)) {
            pendingOverlayPermission = false
            status.text = "Display over other apps permission ያስፈልጋል።"
        }
    }

    private fun refresh() {
        if (!::status.isInitialized) return
        val liveStatus = LiveState.status(this)
        if (liveStatus.isNotBlank()) status.text = liveStatus
        rounds.text = "የተማሩ/የተመዘገቡ rounds: " + RangeStore.count(this) +
            " · " + RangeStore.line(this)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun button(label: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(if (primary) 0xFF06231D.toInt() else Color.WHITE)
            setBackgroundColor(if (primary) 0xFF61E0C0.toInt() else 0xFF1B3B49.toInt())
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    private fun margin(left: Int, top: Int, right: Int, bottom: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
