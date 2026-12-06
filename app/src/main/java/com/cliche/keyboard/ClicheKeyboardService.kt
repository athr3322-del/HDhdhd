package com.cliche.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class ClicheKeyboardService : InputMethodService() {

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val SPEEDS = intArrayOf(
            10, 20, 30, 40, 60, 80, 100, 130, 160, 200, 300, 400, 500, 700, 1000, 1500, 2000
        )
        private val BG_COLORS = listOf("#1E2229", "#000000", "#2B1B3D", "#14301F", "#3A1C1C", "#E9ECF2")
        private val KEY_COLORS = listOf("#4B5C7D", "#6B4FA0", "#2E7D5B", "#B5543F", "#555B66", "#FFFFFF", "#D8B4F8")
        private val TEXT_COLORS = listOf("#FFFFFF", "#000000", "#FFD54F", "#9FD6B0", "#F1DEFE")
        private val FONT_NAMES = listOf("عادي", "عريض", "Serif", "Mono", "حر")
    }

    private val handler = Handler(Looper.getMainLooper())

    // ---- الثيم (يتغير من الإعدادات)
    private var cBg = Color.parseColor("#1E2229")
    private var cKey = Color.parseColor("#4B5C7D")
    private var cText = Color.WHITE
    private var cFn = Color.parseColor("#39475F")
    private var cPress = Color.parseColor("#7C8DB0")
    private val cGreen = Color.parseColor("#2E9E5B")
    private val cRed = Color.parseColor("#C0473F")
    private var keyTf: Typeface = Typeface.DEFAULT
    private var keySp = 20f
    private var contentDp = 210

    // ---- حالة الواجهة
    private var lang = ClicheStore.AR
    private var shift = false
    private var symbols = false
    private var panelOpen = false
    private var settingsOpen = false
    private var settingsScrollY = 0
    private var editSlot = -1
    private var editLang = ClicheStore.AR
    private var editSpeed = ClicheStore.DEFAULT_SPEED
    private val editBuf = StringBuilder()

    // ---- حالة التشغيل
    private var running = false
    private var typing = false
    private var waitingSend = false
    private var sawText = false
    private var pos = 0
    private var queue: List<Int> = emptyList()
    private var runLang = ClicheStore.AR
    private var curChars: List<String> = emptyList()
    private var curSpeed = 80L
    private var typeIdx = 0

    private lateinit var content: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var statusTv: TextView
    private lateinit var stopBtn: TextView
    private lateinit var panelBtn: TextView
    private lateinit var editHeader: LinearLayout
    private lateinit var editBufTv: TextView
    private lateinit var speedTv: TextView
    private var settingsScroll: ScrollView? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------ الثيم

    private fun mix(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) * (1 - t) + Color.red(b) * t).toInt()
        val g = (Color.green(a) * (1 - t) + Color.green(b) * t).toInt()
        val bl = (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun lum(c: Int): Float =
        (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

    private fun typefaceFor(i: Int): Typeface = when (i) {
        1 -> Typeface.DEFAULT_BOLD
        2 -> Typeface.SERIF
        3 -> Typeface.MONOSPACE
        4 -> Typeface.create("cursive", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }

    private fun loadTheme() {
        cBg = ClicheStore.getInt(this, "bg", Color.parseColor(BG_COLORS[0]))
        cKey = ClicheStore.getInt(this, "key", Color.parseColor(KEY_COLORS[0]))
        cText = ClicheStore.getInt(this, "tx", Color.WHITE)
        cFn = mix(cKey, Color.BLACK, 0.25f)
        cPress = if (lum(cKey) > 0.6f) mix(cKey, Color.BLACK, 0.18f) else mix(cKey, Color.WHITE, 0.25f)
        keyTf = typefaceFor(ClicheStore.getInt(this, "font", 0))
        keySp = ClicheStore.getInt(this, "ts", 20).toFloat()
        contentDp = ClicheStore.getInt(this, "h", 210)
        lang = ClicheStore.getLang(this)
    }

    private fun rebuildView() {
        settingsScrollY = settingsScroll?.scrollY ?: settingsScrollY
        setInputView(onCreateInputView())
    }

    // ---------------------------------------------------------------- الواجهة

    override fun onCreateInputView(): View {
        loadTheme()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(2), dp(2), dp(2), dp(4))
        }

        // الشريط العلوي (مخفي إلا وقت القائمة أو التشغيل)
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        panelBtn = label("⌨ رجوع", cFn, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(104), MATCH).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            setOnClickListener { showKeys() }
        }
        statusTv = TextView(this).apply {
            setTextColor(Color.parseColor("#9FD6B0"))
            textSize = 13f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
        }
        stopBtn = label("⏹ إيقاف", cRed, 13f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(90), MATCH).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            setOnClickListener { stopRun(false) }
            visibility = View.GONE
        }
        topBar.addView(panelBtn)
        topBar.addView(statusTv)
        topBar.addView(stopBtn)
        root.addView(topBar, LinearLayout.LayoutParams(MATCH, dp(42)))

        // شريط تعديل الكليشة
        editBufTv = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setBackgroundColor(mix(cBg, Color.WHITE, 0.08f))
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addKey(btnRow, "إلغاء", 1f, cFn) { editSlot = -1; showPanel() }
        addKey(btnRow, "مسح", 1f, cFn) { editBuf.setLength(0); refreshEdit() }
        addKey(btnRow, "لصق", 1f, cFn) { pasteIntoEdit() }
        addKey(btnRow, "حفظ ✓", 1.3f, cGreen) { saveEdit() }

        val speedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addKey(speedRow, "أبطأ 🐢", 1f, cFn) { changeSpeed(+1) }
        speedTv = label("", cBg, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(0, MATCH, 1.4f).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
        }
        speedRow.addView(speedTv)
        addKey(speedRow, "أسرع 🐇", 1f, cFn) { changeSpeed(-1) }

        editHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        editHeader.addView(editBufTv, LinearLayout.LayoutParams(MATCH, dp(46)).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        })
        editHeader.addView(btnRow, LinearLayout.LayoutParams(MATCH, dp(40)))
        editHeader.addView(speedRow, LinearLayout.LayoutParams(MATCH, dp(38)))
        root.addView(editHeader, LinearLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT))

        // المحتوى (أزرار الكيبورد أو القوائم)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH, dp(contentDp)))

        showContent()
        return root
    }

    private fun showContent() {
        content.removeAllViews()
        settingsScroll = null
        val v = when {
            settingsOpen -> buildSettings()
            panelOpen -> buildPanel()
            else -> buildKeys()
        }
        content.addView(v, MATCH, MATCH)
        refreshChrome()
    }

    private fun showKeys() {
        panelOpen = false
        settingsOpen = false
        showContent()
    }

    private fun showPanel() {
        panelOpen = true
        settingsOpen = false
        showContent()
    }

    private fun showSettings() {
        settingsOpen = true
        panelOpen = false
        showContent()
    }

    private fun refreshChrome() {
        val editing = editSlot >= 0
        val menuOpen = panelOpen || settingsOpen
        topBar.visibility = if (!editing && (menuOpen || running)) View.VISIBLE else View.GONE
        editHeader.visibility = if (editing) View.VISIBLE else View.GONE
        panelBtn.visibility = if (menuOpen) View.VISIBLE else View.GONE
        stopBtn.visibility = if (running) View.VISIBLE else View.GONE
        statusTv.text = if (running) {
            "كليشة ${pos + 1} من ${queue.size}" +
                (if (typing) " — يكتب…" else if (waitingSend) " — ارسلها" else "")
        } else ""
        if (editing) refreshEdit()
    }

    private fun refreshEdit() {
        val tag = if (editLang == ClicheStore.EN) "English" else "عربي"
        if (editBuf.isEmpty()) {
            editBufTv.text = "اكتب الكليشة رقم ${editSlot + 1} ($tag)…"
            editBufTv.setTextColor(Color.GRAY)
        } else {
            editBufTv.text = editBuf.toString()
            editBufTv.setTextColor(cText)
        }
        speedTv.text = "⏱ $editSpeed م.ث/حرف"
    }

    private fun changeSpeed(dir: Int) {
        editSpeed = if (dir > 0) {
            SPEEDS.firstOrNull { it > editSpeed } ?: SPEEDS.last()      // أبطأ
        } else {
            SPEEDS.lastOrNull { it < editSpeed } ?: SPEEDS.first()      // أسرع
        }
        refreshEdit()
    }

    // ------------------------------------------------------------ أدوات الرسم

    private fun bg(color: Int): StateListDrawable {
        fun shape(c: Int) = GradientDrawable().apply {
            setColor(c)
            cornerRadius = dp(6).toFloat()
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(cPress))
            addState(intArrayOf(), shape(color))
        }
    }

    private fun label(text: String, color: Int, size: Float = -1f): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.setTextColor(cText)
        tv.typeface = keyTf
        tv.textSize = if (size < 0) keySp else size
        tv.gravity = Gravity.CENTER
        tv.background = bg(color)
        tv.isClickable = true
        return tv
    }

    private fun addKey(
        row: LinearLayout,
        text: String,
        weight: Float,
        color: Int = cKey,
        onTap: (View) -> Unit
    ): TextView {
        val k = label(text, color)
        k.layoutParams = LinearLayout.LayoutParams(0, MATCH, weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        }
        k.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onTap(it)
        }
        row.addView(k)
        return k
    }

    private fun spacer(row: LinearLayout, weight: Float) {
        row.addView(View(this), LinearLayout.LayoutParams(0, MATCH, weight))
    }

    private fun newRow(parent: LinearLayout): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        parent.addView(r)
        return r
    }

    private fun repeatOnHold(v: View, action: () -> Unit) {
        val h = Handler(Looper.getMainLooper())
        val r = object : Runnable {
            override fun run() {
                action()
                h.postDelayed(this, 60)
            }
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    action()
                    h.postDelayed(r, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    h.removeCallbacks(r)
                }
            }
            true
        }
    }

    // ------------------------------------------------------- أزرار الكيبورد

    private fun buildKeys(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL

        val en = lang == ClicheStore.EN
        val enLetters = en && !symbols

        val pages = when {
            !en && !symbols -> listOf("ضصقفغعهخحج", "شسيبلاتنمك", "ظطذدزروةث")
            !en && symbols -> listOf("1234567890", "ءئؤىأإآپچگ", "ژڤ؟!:؛-/@")
            en && !symbols -> listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            else -> listOf("1234567890", "@#\$%&-+()/", "*\"':;!?_=")
        }

        pages.forEachIndexed { idx, chars ->
            val row = newRow(root)
            if (enLetters && idx == 1) spacer(row, 0.5f)
            if (enLetters && idx == 2) {
                addKey(row, "⇧", 1.5f, if (shift) cGreen else cFn) {
                    shift = !shift
                    showKeys()
                }
            }
            chars.forEach { ch ->
                val shown = if (enLetters && shift) ch.uppercaseChar() else ch
                val k = addKey(row, shown.toString(), 1f) {
                    if (symbols && idx == 0 && ch == '7' && editSlot < 0) {
                        // رقم 7 = يفتح الأزرار والكلايش
                        showPanel()
                    } else {
                        typeText(shown.toString())
                        if (enLetters && shift) {
                            shift = false
                            showKeys()
                        }
                    }
                }
                if (symbols && idx == 0 && ch == '7') {
                    // ضغطة طويلة = يكتب رقم 7 فعلياً
                    k.setOnLongClickListener {
                        typeText("7")
                        true
                    }
                }
            }
            if (idx == 2) {
                val del = addKey(row, "⌫", if (enLetters) 1.5f else 1f, cFn) { }
                repeatOnHold(del) { backspace() }
            }
            if (enLetters && idx == 1) spacer(row, 0.5f)
        }

        val bottom = newRow(root)
        addKey(bottom, "⚙", 1f, cFn) { showSettings() }
        addKey(bottom, if (symbols) (if (en) "abc" else "ابج") else "123", 1.3f, cFn) {
            symbols = !symbols
            shift = false
            showKeys()
        }
        addKey(bottom, "🌐", 1f, cFn) {
            lang = if (lang == ClicheStore.AR) ClicheStore.EN else ClicheStore.AR
            ClicheStore.setLang(this, lang)
            shift = false
            showKeys()
        }
        addKey(bottom, if (en) "," else "،", 0.8f, cFn) { typeText(if (en) "," else "،") }
        addKey(bottom, if (en) "English" else "العربية", 3f) { typeText(" ") }
        addKey(bottom, ".", 0.8f, cFn) { typeText(".") }
        addKey(bottom, "⏎", 1.3f, cFn) { enter() }
        return root
    }

    // ------------------------------------------------------- قائمة الكلايش

    private fun buildPanel(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        root.addView(top, LinearLayout.LayoutParams(MATCH, dp(46)))

        val startBtn = label(
            if (running) "⏹  إيقاف" else "▶  بدأ",
            if (running) cRed else cGreen,
            18f
        )
        startBtn.layoutParams = LinearLayout.LayoutParams(0, MATCH, 2f).apply {
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }
        startBtn.setOnClickListener {
            if (running) stopRun(false) else startRun()
        }
        top.addView(startBtn)

        fun langBtn(text: String, code: String) {
            val b = label(text, if (lang == code) cGreen else cFn, 15f)
            b.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f).apply {
                setMargins(dp(2), dp(4), dp(2), dp(4))
            }
            b.setOnClickListener {
                lang = code
                ClicheStore.setLang(this, lang)
                symbols = false
                shift = false
                showPanel()
            }
            top.addView(b)
        }
        langBtn("عربي", ClicheStore.AR)
        langBtn("English", ClicheStore.EN)

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL

        for (i in 0 until ClicheStore.COUNT) {
            val value = ClicheStore.get(this, lang, i)
            val blank = value.isBlank()

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = bg(cFn)
            row.layoutParams = LinearLayout.LayoutParams(MATCH, dp(42)).apply {
                setMargins(dp(4), dp(2), dp(4), dp(2))
            }

            val speed = TextView(this)
            speed.text = if (blank) "" else "⏱${ClicheStore.getSpeed(this, lang, i)}"
            speed.setTextColor(Color.parseColor("#9FD6B0"))
            speed.textSize = 11f
            speed.gravity = Gravity.CENTER
            speed.layoutParams = LinearLayout.LayoutParams(dp(54), MATCH)

            val preview = TextView(this)
            preview.text = if (blank) "فارغة — اضغط لإضافة كليشة" else value.replace("\n", " ")
            preview.setTextColor(if (blank) Color.GRAY else cText)
            preview.typeface = keyTf
            preview.textSize = 15f
            preview.maxLines = 1
            preview.ellipsize = TextUtils.TruncateAt.END
            preview.gravity = Gravity.CENTER_VERTICAL or Gravity.END
            preview.setPadding(dp(10), 0, dp(10), 0)
            preview.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)

            val num = TextView(this)
            num.text = "${i + 1}"
            num.setTextColor(cText)
            num.textSize = 16f
            num.gravity = Gravity.CENTER
            num.layoutParams = LinearLayout.LayoutParams(dp(36), MATCH)

            row.addView(speed)
            row.addView(preview)
            row.addView(num)
            row.setOnClickListener { startEdit(i) }
            list.addView(row)
        }

        val scroll = ScrollView(this)
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        return root
    }

    private fun startEdit(i: Int) {
        editSlot = i
        editLang = lang
        editBuf.setLength(0)
        editBuf.append(ClicheStore.get(this, editLang, i))
        editSpeed = ClicheStore.getSpeed(this, editLang, i)
        symbols = false
        shift = false
        showKeys()
    }

    private fun saveEdit() {
        ClicheStore.set(this, editLang, editSlot, editBuf.toString().trim())
        ClicheStore.setSpeed(this, editLang, editSlot, editSpeed)
        editSlot = -1
        showPanel()
    }

    private fun pasteIntoEdit() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val t = clip.getItemAt(0).coerceToText(this)?.toString()
            if (!t.isNullOrEmpty()) {
                editBuf.append(t)
                refreshEdit()
            }
        }
    }

    // ---------------------------------------------------------- الإعدادات

    private fun buildSettings(): View {
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(4), dp(4), dp(4), dp(4))

        fun title(t: String): TextView = TextView(this).apply {
            text = t
            setTextColor(cText)
            textSize = 14f
            gravity = Gravity.END
            setPadding(dp(6), dp(8), dp(6), dp(2))
        }

        fun stepper(name: String, valueText: String, onMinus: () -> Unit, onPlus: () -> Unit) {
            list.addView(title(name))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val minus = label("−", cFn, 20f)
            val value = label(valueText, cBg, 15f)
            val plus = label("+", cFn, 20f)
            minus.setOnClickListener { onMinus() }
            plus.setOnClickListener { onPlus() }
            for (v in listOf(minus, value, plus)) {
                v.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f).apply {
                    setMargins(dp(3), dp(2), dp(3), dp(2))
                }
                row.addView(v)
            }
            list.addView(row, LinearLayout.LayoutParams(MATCH, dp(40)))
        }

        fun swatches(name: String, key: String, colors: List<String>, current: Int) {
            list.addView(title(name))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER
            for (hex in colors) {
                val c = Color.parseColor(hex)
                val sw = View(this)
                sw.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(dp(if (c == current) 3 else 1), if (c == current) Color.parseColor("#2E9E5B") else Color.GRAY)
                }
                sw.setOnClickListener {
                    ClicheStore.setInt(this, key, c)
                    rebuildView()
                }
                row.addView(sw, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    setMargins(dp(5), dp(2), dp(5), dp(2))
                })
            }
            list.addView(row, LinearLayout.LayoutParams(MATCH, dp(42)))
        }

        stepper("ارتفاع الكيبورد", "$contentDp",
            { ClicheStore.setInt(this, "h", (contentDp - 10).coerceIn(140, 340)); rebuildView() },
            { ClicheStore.setInt(this, "h", (contentDp + 10).coerceIn(140, 340)); rebuildView() })

        stepper("حجم الكتابة", "${keySp.toInt()}",
            { ClicheStore.setInt(this, "ts", (keySp.toInt() - 2).coerceIn(12, 32)); rebuildView() },
            { ClicheStore.setInt(this, "ts", (keySp.toInt() + 2).coerceIn(12, 32)); rebuildView() })

        swatches("لون الخلفية", "bg", BG_COLORS, cBg)
        swatches("لون الأزرار", "key", KEY_COLORS, cKey)
        swatches("لون الكتابة", "tx", TEXT_COLORS, cText)

        list.addView(title("نوع الخط"))
        val fontRow = LinearLayout(this)
        fontRow.orientation = LinearLayout.HORIZONTAL
        val curFont = ClicheStore.getInt(this, "font", 0)
        FONT_NAMES.forEachIndexed { i, n ->
            val b = label(n, if (i == curFont) cGreen else cFn, 13f)
            b.typeface = typefaceFor(i)
            b.setOnClickListener {
                ClicheStore.setInt(this, "font", i)
                rebuildView()
            }
            fontRow.addView(b, LinearLayout.LayoutParams(0, MATCH, 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        list.addView(fontRow, LinearLayout.LayoutParams(MATCH, dp(40)))

        val reset = label("إعادة الضبط", cRed, 14f)
        reset.setOnClickListener {
            for (k in listOf("bg", "key", "tx", "font", "ts", "h")) {
                getSharedPreferences("ui_settings", Context.MODE_PRIVATE).edit().remove(k).apply()
            }
            rebuildView()
        }
        list.addView(reset, LinearLayout.LayoutParams(MATCH, dp(40)).apply {
            setMargins(dp(3), dp(8), dp(3), dp(8))
        })

        val scroll = ScrollView(this)
        scroll.addView(list)
        settingsScroll = scroll
        scroll.post { scroll.scrollTo(0, settingsScrollY) }
        return scroll
    }

    // ------------------------------------------------------------ الكتابة

    private fun typeText(s: String) {
        if (editSlot >= 0) {
            editBuf.append(s)
            refreshEdit()
        } else {
            currentInputConnection?.commitText(s, 1)
        }
    }

    private fun backspace() {
        if (editSlot >= 0) {
            val n = editBuf.length
            if (n > 0) {
                val cut = if (n >= 2 &&
                    Character.isLowSurrogate(editBuf[n - 1]) &&
                    Character.isHighSurrogate(editBuf[n - 2])
                ) 2 else 1
                editBuf.setLength(n - cut)
            }
            refreshEdit()
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun enter() {
        if (editSlot >= 0) {
            editBuf.append("\n")
            refreshEdit()
        } else {
            pressEnter()
        }
    }

    private fun pressEnter() {
        val ic = currentInputConnection ?: return
        val ei: EditorInfo? = currentInputEditorInfo
        val opts = ei?.imeOptions ?: 0
        val action = opts and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnterAction &&
            action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    // ------------------------------------------- الكتابة التلقائية (بدأ)

    private fun startRun() {
        queue = (0 until ClicheStore.COUNT).filter { ClicheStore.get(this, lang, it).isNotBlank() }
        if (queue.isEmpty()) {
            Toast.makeText(this, "ما ضفت أي كليشة بعد", Toast.LENGTH_SHORT).show()
            return
        }
        if (currentInputConnection == null) {
            Toast.makeText(this, "افتح مربع الكتابة أول", Toast.LENGTH_SHORT).show()
            return
        }
        runLang = lang
        running = true
        typing = false
        waitingSend = false
        pos = 0
        symbols = false
        shift = false
        showKeys()          // تختفي القوائم ويرجع الكيبورد العادي
        typeCurrent()
    }

    private fun stopRun(finished: Boolean) {
        running = false
        typing = false
        waitingSend = false
        handler.removeCallbacksAndMessages(null)
        Toast.makeText(
            this,
            if (finished) "خلصت كل الكلايش ✅" else "انوقف",
            Toast.LENGTH_SHORT
        ).show()
        showContent()
    }

    private fun splitChars(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val n = Character.charCount(text.codePointAt(i))
            out.add(text.substring(i, i + n))
            i += n
        }
        return out
    }

    // يكتب الكليشة حرف حرف حسب السرعة المحددة لها
    private fun typeCurrent() {
        if (!running) return
        val idx = queue[pos]
        curChars = splitChars(ClicheStore.get(this, runLang, idx))
        curSpeed = ClicheStore.getSpeed(this, runLang, idx).toLong()
        typeIdx = 0
        typing = true
        waitingSend = false
        refreshChrome()
        handler.removeCallbacks(typer)
        handler.post(typer)
    }

    private val typer = object : Runnable {
        override fun run() {
            if (!running || !typing) return
            val ic = currentInputConnection
            if (ic == null) {
                // الكيبورد مخفي، نعيد المحاولة بعد شوي
                handler.postDelayed(this, 500)
                return
            }
            if (typeIdx < curChars.size) {
                ic.commitText(curChars[typeIdx], 1)
                typeIdx++
                handler.postDelayed(this, curSpeed)
            } else {
                finishTyping()
            }
        }
    }

    private fun finishTyping() {
        typing = false
        waitingSend = true
        sawText = false
        refreshChrome()
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, 400)
    }

    // نراقب مربع الكتابة: إذا كان فيه نص ثم صار فارغ، معناها انرسلت الكليشة
    private val poll = object : Runnable {
        override fun run() {
            if (!running || !waitingSend) return
            val ic = currentInputConnection
            if (ic != null) {
                val before = ic.getTextBeforeCursor(1, 0)
                val after = ic.getTextAfterCursor(1, 0)
                val empty = before.isNullOrEmpty() && after.isNullOrEmpty()
                if (!empty) {
                    sawText = true
                } else if (sawText) {
                    onSent()
                    return
                }
            }
            handler.postDelayed(this, 400)
        }
    }

    private fun onSent() {
        waitingSend = false
        pos++
        if (pos >= queue.size) {
            stopRun(true)
            return
        }
        refreshChrome()
        handler.postDelayed({ typeCurrent() }, 350)
    }
}
