package de.senofo.transkript

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.*
import android.os.*
import android.view.*
import android.widget.Toast

/** Schwebendes Icon: halten = aufnehmen, loslassen = transkribieren + einfügen. */
class OverlayService : Service() {
    companion object {
        @Volatile var running = false
        fun start(c: Context) { c.startForegroundService(Intent(c, OverlayService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, OverlayService::class.java)) }
    }
    enum class St { IDLE, REC, BUSY, DONE, ERR }

    private lateinit var wm: WindowManager
    private lateinit var s: Settings
    private lateinit var view: IconView
    private lateinit var lp: WindowManager.LayoutParams
    private val ui = Handler(Looper.getMainLooper())
    private var rec = Recorder()
    private var st = St.IDLE
    private var runId = 0
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "size" || k == "alpha" || k!!.startsWith("c_")) ui.post { applyLook() }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this); RunLog.init(this)
        s = Settings(this); wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val ch = "senofo"
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(ch, "Senofo Transkript", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, ch).setContentTitle("Senofo Transkript aktiv")
            .setContentText("Icon gedrückt halten zum Diktieren").setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(pi).setOngoing(true).build()
        startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        running = true
        addView()
        s.p.registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onDestroy() {
        running = false
        s.p.unregisterOnSharedPreferenceChangeListener(prefListener)
        if (st == St.REC) rec.stop()
        try { wm.removeView(view) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun addView() {
        view = IconView(this)
        lp = WindowManager.LayoutParams(px(s.iconSizeDp), px(s.iconSizeDp),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START; lp.x = s.posX; lp.y = s.posY
        view.alpha = s.iconAlpha / 100f
        view.loadColors(s)
        view.setOnTouchListener(touch)
        wm.addView(view, lp)
    }

    private fun applyLook() {
        lp.width = px(s.iconSizeDp); lp.height = px(s.iconSizeDp)
        view.alpha = s.iconAlpha / 100f; view.loadColors(s)
        try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
    }

    // Touch: <250 ms Bewegung = Verschieben, sonst Aufnahme bis Loslassen. Kurzer Tipp = App öffnen.
    private val touch = object : View.OnTouchListener {
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false; var recStarted = false
        var downT = 0L
        val startRec = Runnable { if (!moved) { recStarted = true; safe { startRecording() } } }
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false; recStarted = false
                    downT = SystemClock.uptimeMillis()
                    RunLog.add("Druck, Zustand $st")
                    if (st == St.IDLE || st == St.DONE || st == St.ERR) ui.postDelayed(startRec, 250)
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx; val my = e.rawY - dy
                    if (!recStarted && (Math.abs(mx) > px(8) || Math.abs(my) > px(8))) { moved = true; ui.removeCallbacks(startRec) }
                    if (moved) {
                        lp.x = sx + mx.toInt(); lp.y = sy + my.toInt()
                        try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(startRec)
                    if (moved) { s.posX = lp.x; s.posY = lp.y }
                    else if (recStarted) safe { stopRecording(e.action == MotionEvent.ACTION_CANCEL) }
                    else if (SystemClock.uptimeMillis() - downT < 250 && e.action == MotionEvent.ACTION_UP)
                        startActivity(Intent(this@OverlayService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            return true
        }
    }

    private fun setState(n: St) { st = n; view.state = n; view.invalidate() }
    private fun safe(f: () -> Unit) { try { f() } catch (e: Throwable) { CrashLog.write(e); try { setState(St.IDLE) } catch (_: Throwable) {} } }

    private fun toast(m: String) = ui.post { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Mikrofon-Berechtigung fehlt – in der App erteilen."); setState(St.ERR); return }
        if (InsertService.instance == null) toast("Hinweis: Bedienungshilfe nicht aktiv – Einfügen nicht möglich.")
        try { rec.stop() } catch (_: Throwable) {}
        rec = Recorder()
        val okStart = try { rec.start() } catch (e: Throwable) { RunLog.add("REC-Fehler ${e.javaClass.simpleName}"); false }
        RunLog.add("Aufnahme start: ${if (okStart) "ok" else "FEHLER"} (Zustand vorher $st)")
        if (!okStart) { toast("Aufnahme konnte nicht gestartet werden (Mikrofon belegt?)."); setState(St.ERR); ui.postDelayed({ if (st == St.ERR) setState(St.IDLE) }, 1500); return }
        buzz(30); setState(St.REC)
        ui.post(pulse)
    }
    private val pulse = object : Runnable { override fun run() {
        if (st == St.REC) { view.level = rec.level; view.invalidate(); ui.postDelayed(this, 60) } } }

    private fun stopRecording(cancel: Boolean) {
        val wav = try { rec.stop() } catch (e: Throwable) { null }; RunLog.add("Aufnahme ende: ${wav?.size ?: 0} Bytes"); try { buzz(15) } catch (_: Throwable) {}
        if (cancel || wav == null) { setState(St.IDLE); if (!cancel) toast("Zu kurz."); return }
        setState(St.BUSY)
        val my = ++runId
        ui.postDelayed({ if (st == St.BUSY && runId == my) { RunLog.add("Watchdog: BUSY zurückgesetzt"); setState(St.IDLE) } }, 90000)
        Thread {
            try {
                var text = Providers.transcribe(s, wav); RunLog.add("Erkennung: ${text.length} Zeichen")
                if (text.isEmpty()) { ui.post { setState(St.IDLE) }; toast("Nichts erkannt."); return@Thread }
                if (s.polish != "none") {
                    try { text = Providers.polish(s, text) } catch (e: ProviderError) { toast("Politur fehlgeschlagen (${e.message}) – Rohtext."); }
                }
                val t = text
                try {
                    val words = t.trim().split(Regex("\\s+")).size
                    val secs = (wav.size - 44) / 32000.0
                    StatsDb(this).also { db -> db.record(words, secs, s.asr, s.polish, s.tone, if (s.polish == "none") "raw" else "ai", s.uid)
                        if (s.uid.isNotEmpty()) try { Cloud(s, db).sync() } catch (_: Exception) {} }
                } catch (e: Throwable) { RunLog.add("Statistik-Fehler ${e.javaClass.simpleName}") }
                val ok = InsertService.insert(t); RunLog.add("Einfügen: ${if (ok) "ok" else "FEHLER"} | ${InsertService.trace}")
                ui.post {
                    if (!ok) {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("senofo", t))
                        toast("Einfügen fehlgeschlagen – Text liegt in der Zwischenablage. ${InsertService.trace}")
                    }
                    setState(if (ok) St.DONE else St.ERR)
                    ui.postDelayed({ if (st == St.DONE || st == St.ERR) setState(St.IDLE) }, 1200)
                }
            } catch (e: ProviderError) { RunLog.add("Anbieterfehler: ${e.message}"); toast(e.message ?: "Fehler"); ui.post { setState(St.ERR); ui.postDelayed({ setState(St.IDLE) }, 1500) } }
            catch (e: Throwable) { toast("Fehler: ${e.javaClass.simpleName} ${e.message?.take(80)}"); ui.post { setState(St.IDLE) } }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun buzz(ms: Long) {
        if (!s.vibrate) return
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {}
    }
}

class IconView(c: Context) : View(c) {
    var state = OverlayService.St.IDLE
    var level = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cIdle = 0xFF4F46E5.toInt(); private var cRec = 0xFFE11D48.toInt(); private var cBusy = 0xFFF59E0B.toInt(); private var cDone = 0xFF16A34A.toInt()
    fun loadColors(s: Settings) { cIdle = s.colorIdle; cRec = s.colorRec; cBusy = s.colorBusy; cDone = s.colorDone; invalidate() }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val c = w / 2
        val col = when (state) {
            OverlayService.St.REC -> cRec; OverlayService.St.BUSY -> cBusy
            OverlayService.St.DONE -> cDone; OverlayService.St.ERR -> 0xFF6B7280.toInt()
            else -> cIdle }
        if (state == OverlayService.St.REC) {
            p.style = Paint.Style.FILL; p.color = (col and 0xFFFFFF) or 0x55000000
            cv.drawCircle(c, c, c * (0.78f + 0.22f * level.coerceIn(0f, 1f)), p)
        }
        p.style = Paint.Style.FILL; p.color = col; cv.drawCircle(c, c, c * 0.78f, p)
        p.color = Color.WHITE
        val u = w / 96f
        cv.drawRoundRect(40 * u, 28 * u, 56 * u, 54 * u, 8 * u, 8 * u, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 4 * u; p.strokeCap = Paint.Cap.ROUND
        cv.drawArc(32 * u, 38 * u, 64 * u, 66 * u, 0f, 180f, false, p)
        cv.drawLine(48 * u, 66 * u, 48 * u, 72 * u, p)
    }
}
