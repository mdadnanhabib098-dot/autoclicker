package com.emotetap

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var statusView: TextView
    private lateinit var posView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(EmoteService.PREFS, MODE_PRIVATE)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        root.addView(label("EmoteTap", 24f, bold = true))
        root.addView(
            label(
                "ভলিউম বাটন চাপলে তোমার সেট করা দুই জায়গায় পরপর ফাস্ট ট্যাপ হবে। " +
                    "আবার চাপলে থেমে যাবে।",
                14f
            )
        )

        // ধাপ ১
        root.addView(label("ধাপ ১: সার্ভিস চালু করো", 18f, bold = true, top = pad))
        statusView = label("", 14f)
        root.addView(statusView)
        root.addView(button("অ্যাক্সেসিবিলিটি সেটিং খুলুন") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(
            label(
                "সেটিংসে EmoteTap খুঁজে চালু করো। Android 13+ এ গ্রে হয়ে থাকলে: " +
                    "ফোন সেটিংস > অ্যাপস > EmoteTap > ⋮ > Allow restricted settings, তারপর আবার চালু করো।",
                12f
            )
        )

        // ধাপ ২
        root.addView(label("ধাপ ২: পজিশন সেট করো", 18f, bold = true, top = pad))
        root.addView(
            label(
                "নিচের বাটন চাপলে স্ক্রিনে ছোট প্যানেল আসবে। গেম খুলে ইমোট হুইল ওপেন করো। " +
                    "প্যানেলের ✥ ধরে টেনে সরানো যায়।\n" +
                    "১ = প্রথম ট্যাপের জায়গা (যেমন ইমোট বাটন)\n" +
                    "২ = দ্বিতীয় ট্যাপের জায়গা (যেমন পছন্দের ইমোট)\n" +
                    "▶ = টেস্ট, ✕ = প্যানেল বন্ধ",
                13f
            )
        )
        root.addView(button("পজিশন প্যানেল দেখাও") {
            val svc = EmoteService.instance
            if (svc == null) {
                Toast.makeText(this, "আগে অ্যাক্সেসিবিলিটি সার্ভিস চালু করো", Toast.LENGTH_LONG).show()
            } else {
                svc.showPanel()
                Toast.makeText(this, "এবার গেমে যাও", Toast.LENGTH_SHORT).show()
            }
        })
        posView = label("", 13f)
        root.addView(posView)

        // ধাপ ৩
        root.addView(label("ধাপ ৩: কোন বাটন", 18f, bold = true, top = pad))
        val group = RadioGroup(this)
        listOf("ভলিউম আপ", "ভলিউম ডাউন", "দুটোই").forEach { t ->
            group.addView(RadioButton(this).apply {
                text = t
                id = View.generateViewId()
            })
        }
        (group.getChildAt(prefs.getInt("key_mode", 2)) as RadioButton).isChecked = true
        group.setOnCheckedChangeListener { g, checkedId ->
            val idx = g.indexOfChild(g.findViewById(checkedId))
            prefs.edit().putInt("key_mode", idx).apply()
        }
        root.addView(group)

        // স্পিড
        root.addView(label("ধাপ ৪: স্পিড", 18f, bold = true, top = pad))
        addSeek(root, "দুই ট্যাপের মাঝে দেরি", "delay", 1, 300, 5, "ms")
        addSeek(root, "একবারে কতবার (১+২ জোড়া)", "count", 1, 50, 10, "বার")

        // টেস্ট মোড
        val test = CheckBox(this).apply {
            text = "টেস্ট মোড: যেকোনো অ্যাপে ভলিউম বাটন কাজ করবে"
            isChecked = prefs.getBoolean("test_mode", false)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean("test_mode", c).apply() }
        }
        root.addView(test)
        root.addView(
            label(
                "টেস্ট মোড বন্ধ থাকলে শুধু Free Fire / Free Fire MAX খোলা থাকলে ভলিউম বাটন " +
                    "ধরবে, অন্য সময় স্বাভাবিক কাজ করবে।",
                12f
            )
        )

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        statusView.text = if (serviceEnabled()) "সার্ভিস: চালু আছে ✅" else "সার্ভিস: বন্ধ ❌"
        updatePositions()
    }

    private fun updatePositions() {
        fun fmt(k: String): String =
            if (prefs.contains("x$k")) "${prefs.getFloat("x$k", 0f).toInt()}, ${prefs.getFloat("y$k", 0f).toInt()}" else "সেট করা নেই"
        posView.text = "পজিশন ১: ${fmt("1")}\nপজিশন ২: ${fmt("2")}"
    }

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.contains(packageName) && it.contains("EmoteService") }
    }

    private fun label(text: String, size: Float, bold: Boolean = false, top: Int = 0): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, top, 0, 8)
        }

    private fun button(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setOnClickListener { onClick() }
        }

    private fun addSeek(
        root: LinearLayout, title: String, key: String,
        min: Int, max: Int, def: Int, unit: String
    ) {
        val cur = prefs.getInt(key, def)
        val tv = label("$title: $cur $unit", 14f)
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = cur - min
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + min
                tv.text = "$title: $v $unit"
                prefs.edit().putInt(key, v).apply()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(tv)
        root.addView(bar)
    }
}
