package de.senofo.transkript

import android.content.Context
import java.io.File

/** Schreibt Abstürze in eine Datei, die die App beim nächsten Start anzeigt. */
object CrashLog {
    private var f: File? = null
    fun install(c: Context) {
        f = File(c.filesDir, "crash.txt")
        val old = Thread.getDefaultUncaughtExceptionHandler()
        if (old is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(old))
    }
    fun write(e: Throwable) { try { f?.writeText(e.stackTraceToString().take(3000)) } catch (_: Throwable) {} }
    fun read(c: Context): String? = try { File(c.filesDir, "crash.txt").takeIf { it.exists() }?.readText() } catch (_: Throwable) { null }
    fun clear(c: Context) { try { File(c.filesDir, "crash.txt").delete() } catch (_: Throwable) {} }
    private class Handler(val old: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) { write(e); old?.uncaughtException(t, e) }
    }
}
