package de.senofo.transkript

import android.app.*
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.*
import android.content.pm.PackageInstaller
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class UpdateInfo(val code: Long, val name: String, val url: String)

val UPDATE_INTERVALS = linkedMapOf("never" to "nie", "daily" to "täglich", "weekly" to "wöchentlich", "monthly" to "monatlich")

/** Update-Prüfung gegen das öffentliche Release "android-latest". Es wird nur die Versionsnummer abgefragt, es werden keine Daten gesendet. */
object Updater {
    private const val API = "https://api.github.com/repos/ahoehnffm/senofo_transkript/releases/tags/android-latest"

    fun current(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun versionName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""

    private fun get(url: String): HttpURLConnection {
        val h = URL(url).openConnection() as HttpURLConnection
        h.connectTimeout = 15000; h.readTimeout = 30000
        h.setRequestProperty("Accept", "application/vnd.github+json"); h.setRequestProperty("User-Agent", "senofo-android")
        return h
    }

    /** Neueste veröffentlichte Version (oder Fehler als Exception). */
    fun fetch(): UpdateInfo {
        val h = get(API)
        try {
            if (h.responseCode >= 400) throw ProviderError("GitHub antwortet ${h.responseCode}")
            val j = JSONObject(h.inputStream.bufferedReader().readText())
            val code = Regex("versionCode=(\\d+)").find(j.optString("body"))?.groupValues?.get(1)?.toLong() ?: throw ProviderError("Release ohne Versionsnummer")
            val a = j.getJSONArray("assets"); if (a.length() == 0) throw ProviderError("Release ohne APK")
            return UpdateInfo(code, j.optString("name"), a.getJSONObject(0).getString("browser_download_url"))
        } catch (e: java.io.IOException) { throw ProviderError("Kein Netz (${e.javaClass.simpleName})") } finally { h.disconnect() }
    }

    /** Gibt die neue Version zurück oder null, wenn aktuell. */
    fun check(c: Context, s: Settings): UpdateInfo? {
        val i = fetch(); s.updLast = System.currentTimeMillis()
        return if (i.code > current(c)) { s.updAvailable = i.code; s.updUrl = i.url; i } else { s.updAvailable = 0; null }
    }

    fun intervalMs(k: String) = when (k) { "daily" -> 86400000L; "weekly" -> 7 * 86400000L; "monthly" -> 30 * 86400000L; else -> 0L }

    fun schedule(c: Context, s: Settings) { try { scheduleUnsafe(c, s) } catch (e: Throwable) { RunLog.add("Update-Planung fehlgeschlagen: ${e.javaClass.simpleName}") } }
    private fun scheduleUnsafe(c: Context, s: Settings) {
        val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val ms = intervalMs(s.updInterval)
        if (ms == 0L) { js.cancel(77); return }
        js.schedule(JobInfo.Builder(77, ComponentName(c, UpdateJob::class.java)).setPeriodic(ms)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
    }

    fun dueNow(s: Settings): Boolean { val ms = intervalMs(s.updInterval); return ms > 0 && System.currentTimeMillis() - s.updLast > ms }

    fun download(c: Context, url: String, progress: (Int) -> Unit): File {
        val dir = File(c.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "update.apk"); val h = get(url)
        try {
            h.setRequestProperty("Accept", "application/octet-stream")
            val total = h.contentLengthLong.coerceAtLeast(1); var done = 0L
            h.inputStream.use { i -> f.outputStream().use { o -> val b = ByteArray(32768); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); done += n; progress((done * 100 / total).toInt()) } } }
        } catch (e: java.io.IOException) { throw ProviderError("Download fehlgeschlagen (${e.javaClass.simpleName})") } finally { h.disconnect() }
        return f
    }

    fun canInstall(c: Context) = c.packageManager.canRequestPackageInstalls()
    fun openInstallSettings(c: Context) = c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun install(c: Context, f: File) {
        val pi = c.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        pi.openSession(id).use { ses ->
            f.inputStream().use { i -> ses.openWrite("app", 0, f.length()).use { o -> i.copyTo(o); ses.fsync(o) } }
            val p = PendingIntent.getBroadcast(c, id, Intent(c, InstallReceiver::class.java).setPackage(c.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            ses.commit(p.intentSender)
        }
    }

    fun notifyNew(c: Context, i: UpdateInfo) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("update", "Updates", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(2, Notification.Builder(c, "update").setSmallIcon(R.drawable.ic_launcher).setContentTitle("Neue Version von Senofo Transkript")
            .setContentText("App öffnen → Updates → Jetzt installieren").setContentIntent(pi).setAutoCancel(true).build())
    }
}

class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Thread {
            try { val s = Settings(this); Updater.check(this, s)?.let { Updater.notifyNew(this, it) } } catch (_: Exception) {}
            jobFinished(p, false)
        }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = false
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> @Suppress("DEPRECATION") (i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> android.widget.Toast.makeText(c, "Installation fehlgeschlagen: ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
