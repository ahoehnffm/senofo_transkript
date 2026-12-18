package de.senofo.transkript

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

/** Kleines UI-Baukasten (Material-3-Optik ohne Fremdbibliothek): Karten, Abschnitte, Schalter, Farbwähler; hell/dunkel nach System. */
class Ui(val a: Activity, var accent: Int) {
    val dark = (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val bg = if (dark) 0xFF111318.toInt() else 0xFFF4F5FA.toInt()
    val cardBg = if (dark) 0xFF1D2028.toInt() else Color.WHITE
    val text = if (dark) 0xFFE8EAF0.toInt() else 0xFF14161C.toInt()
    val sub = if (dark) 0xFF9AA0AE.toInt() else 0xFF5F6675.toInt()
    val line = if (dark) 0xFF2B2F3A.toInt() else 0xFFE4E6EE.toInt()
    fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
    fun rounded(c: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }

    fun page(): LinearLayout {
        a.window.statusBarColor = bg; a.window.navigationBarColor = bg
        @Suppress("DEPRECATION") if (!dark) a.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(28), dp(16), dp(28)) }
        a.setContentView(ScrollView(a).apply { setBackgroundColor(bg); isFillViewport = true; addView(col) })
        return col
    }
    fun title(t: String, subtitle: String = "") = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(4), 0, dp(4), dp(8))
        addView(TextView(a).apply { setText(t); textSize = 28f; setTextColor(text); typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) })
        if (subtitle.isNotEmpty()) addView(TextView(a).apply { setText(subtitle); textSize = 14f; setTextColor(sub) })
    }
    fun section(t: String) = TextView(a).apply { setText(t.uppercase()); textSize = 12f; letterSpacing = 0.1f; setTextColor(accent); setPadding(dp(8), dp(18), 0, dp(6))
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }
    fun card(vararg v: View) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; background = rounded(cardBg, 20, line); setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2); v.forEach { addView(it) } }
    fun label(t: String) = TextView(a).apply { setText(t); textSize = 15f; setTextColor(text); setPadding(0, dp(8), 0, dp(2)) }
    fun hint(t: String) = TextView(a).apply { setText(t); textSize = 13f; setTextColor(sub); setPadding(0, dp(2), 0, dp(4)) }
    fun button(t: String, primary: Boolean = false, f: () -> Unit) = Button(a).apply {
        setText(t); isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (primary) Color.WHITE else accent); background = if (primary) rounded(accent, 14) else rounded(Color.TRANSPARENT, 14, accent)
        setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) } }
    fun switchRow(t: String, checked: Boolean, f: (Boolean) -> Unit) = Switch(a).apply {
        setText(t); textSize = 15f; setTextColor(text); isChecked = checked; setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _, c -> f(c) } }
    fun slider(t: String, min: Int, max: Int, cur: Int, unit: String, f: (Int) -> Unit): View {
        val v = TextView(a).apply { setText("$t: $cur$unit"); textSize = 15f; setTextColor(text); setPadding(0, dp(8), 0, 0) }
        val sb = SeekBar(a).apply { this.max = max - min; progress = cur - min
            progressTintList = android.content.res.ColorStateList.valueOf(accent); thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, p: Int, u: Boolean) { v.text = "$t: ${p + min}$unit"; if (u) f(p + min) }
                override fun onStartTrackingTouch(b: SeekBar?) {}; override fun onStopTrackingTouch(b: SeekBar?) {} }) }
        return LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(v); addView(sb) }
    }
    fun spinner(items: List<String>, cur: String, f: (String) -> Unit) = Spinner(a).apply {
        adapter = object : ArrayAdapter<String>(a, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(p: Int, c: View?, g: android.view.ViewGroup): View = (super.getView(p, c, g) as TextView).apply { setTextColor(text) }
            override fun getDropDownView(p: Int, c: View?, g: android.view.ViewGroup): View = (super.getDropDownView(p, c, g) as TextView).apply { setTextColor(text); setBackgroundColor(cardBg); setPadding(dp(16), dp(12), dp(16), dp(12)) } }
        setSelection(items.indexOf(cur).coerceAtLeast(0))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { f(items[pos]) }
            override fun onNothingSelected(p: AdapterView<*>?) {} } }
    fun edit(hintText: String, value: String = "", password: Boolean = false, f: (String) -> Unit) = EditText(a).apply {
        hint = hintText; setText(value); setSingleLine(); setTextColor(text); setHintTextColor(sub); textSize = 15f
        background = rounded(if (dark) 0xFF262A34.toInt() else 0xFFF1F2F8.toInt(), 12); setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = InputType.TYPE_CLASS_TEXT or (if (password) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { f(e.toString()) }
            override fun beforeTextChanged(x: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(x: CharSequence?, b: Int, c: Int, d: Int) {} }) }

    companion object { val PALETTE = listOf(0xFF4F46E5, 0xFF2563EB, 0xFF0891B2, 0xFF059669, 0xFF65A30D, 0xFFD97706, 0xFFEA580C, 0xFFE11D48, 0xFFDB2777, 0xFF9333EA, 0xFF475569, 0xFF111827).map { it.toInt() } }

    /** Farbwähler: Palette + eigener Hex-Wert. */
    fun colorRow(t: String, cur: Int, f: (Int) -> Unit): View {
        val wrap = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(label(t))
        val row = LinearLayout(a)
        var selected = cur
        val dots = ArrayList<Pair<View, Int>>()
        fun paint() { dots.forEach { (v, c) -> v.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); if (c == selected) setStroke(dp(3), text) else setStroke(dp(1), line) } } }
        val all = (PALETTE + (if (cur !in PALETTE) listOf(cur) else emptyList()))
        all.forEach { c -> val v = View(a).apply { layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
            setOnClickListener { selected = c; paint(); f(c) } }; dots.add(v to c); row.addView(v) }
        val more = TextView(a).apply { setText("#"); gravity = Gravity.CENTER; setTextColor(text); textSize = 16f; layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            background = rounded(Color.TRANSPARENT, 17, line)
            setOnClickListener {
                val et = EditText(a).apply { hint = "#RRGGBB"; setSingleLine() }
                android.app.AlertDialog.Builder(a).setTitle("Eigene Farbe (Hex)").setView(et).setPositiveButton("OK") { _, _ ->
                    try { val c = Color.parseColor(et.text.toString().trim().let { if (it.startsWith("#")) it else "#$it" }) or 0xFF000000.toInt(); selected = c; f(c); a.recreate() }
                    catch (_: Exception) { Toast.makeText(a, "Ungültige Farbe", Toast.LENGTH_SHORT).show() } }.setNegativeButton("Abbrechen", null).show() } }
        row.addView(more); paint()
        wrap.addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; setPadding(0, dp(6), 0, dp(4)); addView(row) })
        return wrap
    }
}
