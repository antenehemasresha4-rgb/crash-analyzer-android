package com.antenehe.jetxcompanion

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var input: EditText
    private lateinit var summary: TextView
    private lateinit var countText: TextView
    private lateinit var validation: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::summary.isInitialized) refresh()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(8, 19, 31))
        }
        scroll.addView(root)
        setContentView(scroll)
        root.addView(text("JX / RANGE COMPANION", 13f, 0xFF61E0C0.toInt(), true), margin(0, 0, 0, 8))
        root.addView(text("የJetX ታሪካዊ ክልል", 24f, Color.WHITE, true), margin(0, 0, 0, 4))
        root.addView(text("ከተመዘገቡ ዙሮች የሚሰላ አንድ መስመር ማሳያ።", 14f, 0xFFB4C4D7.toInt()), margin(0, 0, 0, 14))

        val notice = text("አስፈላጊ፦ ይህ የቀጣዩን crash point አይተነብይም። 10ኛ–90ኛ percentile ከመጨረሻዎቹ 200 የተመዘገቡ ውጤቶች የተገኘ የታሪክ ክልል ብቻ ነው። ቀደም ያሉ ውጤቶች ቀጣዩን RNG አይገልጡም።", 13f, 0xFFFFDFA6.toInt())
        notice.setPadding(dp(12), dp(12), dp(12), dp(12))
        notice.setBackgroundColor(0xFF2B271D.toInt())
        root.addView(notice, margin(0, 0, 0, 14))

        input = EditText(this).apply {
            hint = "1.25, 1.08, 2.40"
            setHintTextColor(0xFF8193A8.toInt())
            setTextColor(Color.WHITE)
            textSize = 16f
            singleLine = false
            minLines = 1
            maxLines = 2
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFF11243A.toInt())
        }
        root.addView(input, margin(0, 0, 0, 8))
        root.addView(button("ውጤቶችን መዝግብ", true) {
            val nums = input.text.toString().split(Regex("[,;\\\\s]+"))
                .filter { it.isNotBlank() }.mapNotNull { it.toDoubleOrNull() }
            if (nums.isEmpty() || nums.any { !it.isFinite() || it < 1.0 || it > 1000000.0 }) {
                Toast.makeText(this, "ከ1× በላይ የሆነ multiplier ያስገቡ።", Toast.LENGTH_LONG).show()
            } else {
                RangeStore.append(this, nums)
                input.text.clear()
                refresh()
                Toast.makeText(this, nums.size.toString() + " ውጤት ተመዝግቧል።", Toast.LENGTH_SHORT).show()
            }
        }, margin(0, 0, 0, 8))
        root.addView(button("JSON backup ከweb app አስገባ", false) { pickBackup() }, margin(0, 0, 0, 8))
        root.addView(button("የመጨረሻውን ውጤት መልስ", false) {
            RangeStore.undo(this)
            refresh()
        }, margin(0, 0, 0, 14))

        summary = text("30 ዙር ያስፈልጋል (0/30)", 20f, 0xFFFFD178.toInt(), true)
        summary.setPadding(dp(12), dp(14), dp(12), dp(14))
        summary.setBackgroundColor(0xFF11243A.toInt())
        root.addView(summary, margin(0, 0, 0, 8))
        countText = text("", 13f, 0xFFB4C4D7.toInt())
        root.addView(countText, margin(0, 0, 0, 6))
        validation = text("", 13f, 0xFFB4C4D7.toInt())
        root.addView(validation, margin(0, 0, 0, 16))

        root.addView(button("1. Display over other apps ፈቃድ ስጥ", false) {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            } else Toast.makeText(this, "Overlay permission ተፈቅዷል።", Toast.LENGTH_SHORT).show()
        }, margin(0, 0, 0, 8))
        root.addView(button("2. Start floating one-line strip", true) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "መጀመሪያ Display over other apps ፈቃድ ይስጡ።", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            } else {
                val service = Intent(this, FloatingOverlayService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
            }
        }, margin(0, 0, 0, 8))
        root.addView(button("Stop floating strip", false) {
            stopService(Intent(this, FloatingOverlayService::class.java))
        }, margin(0, 0, 0, 14))
        root.addView(text("የAndroid floating strip ከሌሎች apps በላይ ይታያል። መረጃው በስልክዎ ላይ ብቻ ይቀመጣል፤ app-ው የጌሙን screen አያነብም፣ OCR ወይም hidden RNG አይጠቀምም። ቢያንስ 30 ዙር መመዝገብ ይመከራል።", 12f, 0xFF9EB0C4.toInt()), margin(0, 0, 0, 8))
    }

    private fun refresh() {
        summary.text = RangeStore.line(this)
        countText.text = "የተመዘገቡ ዙሮች: " + RangeStore.count(this) + " · የrange ስሌት: የቅርብ 200"
        validation.text = RangeStore.validationLine(this)
    }

    private fun pickBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 701)
    }

    @Deprecated("Uses document picker for older Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 701 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val source = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val array = try {
                JSONObject(source).optJSONArray("rounds") ?: JSONArray()
            } catch (_: Exception) {
                JSONArray(source)
            }
            val values = ArrayList<Double>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val value = if (item.has("v")) item.optDouble("v", Double.NaN) else item.optDouble("value", Double.NaN)
                if (value.isFinite() && value >= 1.0 && value <= 1000000.0) values.add(value)
            }
            if (values.isEmpty()) {
                Toast.makeText(this, "በbackup ውስጥ ትክክለኛ rounds አልተገኙም።", Toast.LENGTH_LONG).show()
            } else {
                RangeStore.append(this, values)
                refresh()
                Toast.makeText(this, values.size.toString() + " rounds ተጨምረዋል።", Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Backup ፋይሉን ማንበብ አልተቻለም።", Toast.LENGTH_LONG).show()
        }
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
