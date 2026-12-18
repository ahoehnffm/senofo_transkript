package de.senofo.transkript

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.*

class BarsView(c: Context) : View(c) {
    var data: List<Pair<String, Int>> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        val mx = maxOf(data.maxOfOrNull { it.second } ?: 1, 1); val n = maxOf(data.size, 1)
        val w = width.toFloat() / n; val h = height - 70f; val d = resources.displayMetrics.density
        p.textAlign = Paint.Align.CENTER; p.textSize = 10 * d
        data.forEachIndexed { i, (lab, v) ->
            val bh = if (v > 0) maxOf(4f, h * v / mx) else 4f
            p.color = if (v > 0) 0xFF4F46E5.toInt() else 0x33808080
            cv.drawRoundRect(i * w + w * .18f, 30 + h - bh, i * w + w * .82f, 30 + h, 8f, 8f, p)
            p.color = Color.DKGRAY
            cv.save(); cv.rotate(-60f, i * w + w / 2, height - 24f); cv.drawText(lab, i * w + w / 2, height - 20f, p); cv.restore()
            if (v > 0) cv.drawText(v.toString(), i * w + w / 2, 26 + h - bh, p)
        }
    }
}

/** Statistik: Wörter heute / Woche / Monat / gesamt + Balkendiagramm. Mit Konto: alle Geräte. */
class StatsActivity : Activity() {
    private lateinit var s: Settings; private lateinit var db: StatsDb
    private lateinit var cards: LinearLayout; private lateinit var bars: BarsView; private lateinit var info: TextView
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private var period = "day"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); s = Settings(this); db = StatsDb(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(16)) }
        root.addView(TextView(this).apply { text = "Statistik"; textSize = 26f; setTextColor(Color.parseColor("#4F46E5")) })
        info = TextView(this).apply { setTextColor(Color.GRAY); setPadding(0, dp(4), 0, dp(8)) }; root.addView(info)
        cards = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; root.addView(cards)
        val row = LinearLayout(this).apply { setPadding(0, dp(12), 0, dp(4)) }
        for ((k, t) in listOf("day" to "Tage", "week" to "Wochen", "month" to "Monate")) row.addView(Button(this).apply { text = t; isAllCaps = false
            setOnClickListener { period = k; show() }; layoutParams = LinearLayout.LayoutParams(0, ViewGroup_WRAP, 1f) })
        root.addView(row)
        bars = BarsView(this); root.addView(bars, LinearLayout.LayoutParams(-1, dp(260)))
        setContentView(ScrollView(this).apply { addView(root) })
    }
    private val ViewGroup_WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onResume() {
        super.onResume(); show()
        if (s.uid.isNotEmpty()) Thread { try { Cloud(s, db).sync(); runOnUiThread { show() } } catch (_: Exception) {} }.start()
    }

    private fun show() {
        val uid = s.uid.ifEmpty { null }
        val t = db.totals(uid); cards.removeAllViews()
        for ((k, name) in listOf("day" to "Heute", "week" to "Diese Woche", "month" to "Dieser Monat", "all" to "Gesamt")) {
            val x = t.getValue(k)
            cards.addView(TextView(this).apply { text = "$name\n${"%,d".format(Locale_DE, x.words)} Wörter · ${x.count} Diktate · ${x.minutes} min"; textSize = 16f
                setPadding(dp(12), dp(8), dp(12), dp(8)); setBackgroundColor(Color.parseColor("#F1F0FF")); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) } })
        }
        bars.data = db.series(period, mapOf("day" to 14, "week" to 12, "month" to 12).getValue(period), uid); bars.invalidate()
        info.text = (if (uid != null) "Alle Geräte · " else "Dieses Gerät · ") + mapOf("day" to "letzte 14 Tage", "week" to "letzte 12 Wochen", "month" to "letzte 12 Monate").getValue(period)
    }
    private val Locale_DE = java.util.Locale.GERMANY
}
