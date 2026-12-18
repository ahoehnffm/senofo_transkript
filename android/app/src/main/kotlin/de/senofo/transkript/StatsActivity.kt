package de.senofo.transkript

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.*

class BarsView(c: Context, private val accent: Int, private val fg: Int, private val grid: Int) : View(c) {
    var data: List<Pair<String, Int>> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val mx = maxOf(data.maxOfOrNull { it.second } ?: 1, 1); val n = maxOf(data.size, 1)
        val top = 24 * d; val bottom = 34 * d; val h = height - top - bottom; val w = width.toFloat() / n
        p.strokeWidth = 1f; p.color = grid
        for (i in 0..3) cv.drawLine(0f, top + h * i / 3, width.toFloat(), top + h * i / 3, p)
        p.textAlign = Paint.Align.CENTER; p.textSize = 10 * d
        data.forEachIndexed { i, (lab, v) ->
            val bh = if (v > 0) maxOf(6 * d, h * v / mx) else 3 * d
            val l = i * w + w * .2f; val r = i * w + w * .8f; val t = top + h - bh
            p.color = if (v > 0) accent else grid
            if (v > 0) p.shader = LinearGradient(0f, t, 0f, top + h, accent, (accent and 0x00FFFFFF) or 0x88000000.toInt(), Shader.TileMode.CLAMP)
            cv.drawRoundRect(l, t, r, top + h, 8 * d, 8 * d, p); p.shader = null
            p.color = fg
            if (v > 0) cv.drawText(v.toString(), i * w + w / 2, t - 6 * d, p)
            cv.save(); cv.rotate(-45f, i * w + w / 2, height - 16 * d); p.textAlign = Paint.Align.RIGHT
            cv.drawText(lab, i * w + w / 2 + 8 * d, height - 12 * d, p); cv.restore(); p.textAlign = Paint.Align.CENTER
        }
    }
}

/** Statistik: Wörter heute / Woche / Monat / gesamt + Balkendiagramm. Mit Konto: alle Geräte. */
class StatsActivity : Activity() {
    private lateinit var s: Settings; private lateinit var db: StatsDb; private lateinit var ui: Ui
    private lateinit var grid: LinearLayout; private lateinit var bars: BarsView; private lateinit var info: TextView
    private val tabs = HashMap<String, Button>()
    private var period = "day"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); s = Settings(this); db = StatsDb(this); ui = Ui(this, s.colorIdle)
        val r = ui.page()
        r.addView(ui.title("Statistik"))
        info = TextView(this).apply { setTextColor(ui.sub); textSize = 13f; setPadding(ui.dp(4), 0, 0, ui.dp(8)) }; r.addView(info)
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; r.addView(grid)
        val row = LinearLayout(this).apply { setPadding(0, ui.dp(16), 0, ui.dp(8)) }
        for ((k, t) in listOf("day" to "Tage", "week" to "Wochen", "month" to "Monate")) {
            val bt = Button(this).apply { text = t; isAllCaps = false; stateListAnimator = null; setOnClickListener { period = k; show() }
                layoutParams = LinearLayout.LayoutParams(0, ui.dp(42), 1f).apply { marginEnd = ui.dp(6) } }
            tabs[k] = bt; row.addView(bt) }
        r.addView(row)
        bars = BarsView(this, ui.accent, ui.sub, ui.line)
        r.addView(ui.card(bars.also { it.layoutParams = LinearLayout.LayoutParams(-1, ui.dp(260)) }))
    }

    override fun onResume() {
        super.onResume(); show()
        if (s.uid.isNotEmpty()) Thread { try { Cloud(s, db).sync(); runOnUiThread { show() } } catch (_: Exception) {} }.start()
    }

    private fun tile(name: String, t: Total): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = ui.rounded(ui.cardBg, 18, ui.line); setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) }
        addView(TextView(context).apply { text = name; textSize = 12f; setTextColor(ui.sub) })
        addView(TextView(context).apply { text = "%,d".format(java.util.Locale.GERMANY, t.words); textSize = 26f; setTextColor(ui.accent); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        addView(TextView(context).apply { text = "Wörter · ${t.count} Diktate · ${t.minutes} min"; textSize = 11f; setTextColor(ui.sub) })
    }

    private fun show() {
        val uid = s.uid.ifEmpty { null }; val t = db.totals(uid); grid.removeAllViews()
        for (pair in listOf(listOf("day" to "Heute", "week" to "Diese Woche"), listOf("month" to "Dieser Monat", "all" to "Gesamt")))
            grid.addView(LinearLayout(this).apply { pair.forEach { (k, n) -> addView(tile(n, t.getValue(k))) } })
        for ((k, bt) in tabs) { val on = k == period
            bt.setTextColor(if (on) Color.WHITE else ui.accent); bt.background = if (on) ui.rounded(ui.accent, 12) else ui.rounded(Color.TRANSPARENT, 12, ui.accent) }
        bars.data = db.series(period, mapOf("day" to 14, "week" to 12, "month" to 12).getValue(period), uid); bars.invalidate()
        info.text = (if (uid != null) "Alle Geräte · " else "Dieses Gerät · ") + mapOf("day" to "letzte 14 Tage", "week" to "letzte 12 Wochen", "month" to "letzte 12 Monate").getValue(period)
    }
}
