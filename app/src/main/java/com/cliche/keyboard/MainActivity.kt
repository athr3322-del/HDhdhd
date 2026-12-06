package com.cliche.keyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private val edits = mutableListOf<EditText>()
    private val speeds = mutableListOf<EditText>()
    private lateinit var listBox: LinearLayout
    private var lang = ClicheStore.AR

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = ClicheStore.getLang(this)
        val pad = dp(16)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        fun tv(t: String, size: Float): TextView = TextView(this).apply {
            text = t
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
        }

        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.header)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        root.addView(tv("الهاشمي", 24f))
        root.addView(tv("أول شي فعّل الكيبورد، بعدين اختاره وقت الكتابة.", 14f))
        root.addView(tv("داخل الكيبورد: اضغط 123 ثم اضغط رقم 7 لتظهر الكلايش (ضغطة طويلة على 7 تكتب الرقم 7).", 13f))

        root.addView(Button(this).apply {
            text = "1) تفعيل الكيبورد"
            setOnClickListener {
                this@MainActivity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        })
        root.addView(Button(this).apply {
            text = "2) اختيار الكيبورد للكتابة"
            setOnClickListener {
                val imm = this@MainActivity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        })

        root.addView(tv("الكلايش (${ClicheStore.COUNT}) — الرقم بجنب كل كليشة هو سرعة الكتابة بالميلي ثانية لكل حرف", 15f))

        val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun langBtn(text: String, code: String) {
            langRow.addView(Button(this).apply {
                this.text = text
                setOnClickListener {
                    saveAll()
                    lang = code
                    ClicheStore.setLang(this@MainActivity, lang)
                    buildList()
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        langBtn("عربي", ClicheStore.AR)
        langBtn("English", ClicheStore.EN)
        root.addView(langRow)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        buildList()

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun buildList() {
        listBox.removeAllViews()
        edits.clear()
        speeds.clear()
        for (i in 0 until ClicheStore.COUNT) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

            val e = EditText(this).apply {
                hint = "كليشة ${i + 1}" + if (lang == ClicheStore.EN) " (English)" else ""
                setText(ClicheStore.get(this@MainActivity, lang, i))
                minLines = 1
                maxLines = 6
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                if (lang == ClicheStore.EN) layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            val sp = EditText(this).apply {
                hint = "ms"
                setText(ClicheStore.getSpeed(this@MainActivity, lang, i).toString())
                inputType = InputType.TYPE_CLASS_NUMBER
                gravity = android.view.Gravity.CENTER
            }
            edits.add(e)
            speeds.add(sp)
            line.addView(e, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            line.addView(sp, LinearLayout.LayoutParams(dp(70), LinearLayout.LayoutParams.WRAP_CONTENT))
            listBox.addView(line)
        }
    }

    private fun saveAll() {
        edits.forEachIndexed { i, e ->
            ClicheStore.set(this, lang, i, e.text.toString().trim())
            val ms = speeds[i].text.toString().toIntOrNull() ?: ClicheStore.DEFAULT_SPEED
            ClicheStore.setSpeed(this, lang, i, ms)
        }
    }

    override fun onResume() {
        super.onResume()
        lang = ClicheStore.getLang(this)
        buildList()
    }

    override fun onPause() {
        super.onPause()
        saveAll()
    }
}
