package de.senofo.transkript

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/** Kleines Ablaufprotokoll (letzte 40 Zeilen), in der Haupt-App sichtbar zur Fehlersuche. */
object RunLog {
    private var f: File? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.GERMANY)
    fun init(c: Context) { if (f == null) f = File(c.filesDir, "runlog.txt") }
    @Synchronized fun add(m: String) {
        try {
            val file = f ?: return
            val old = if (file.exists()) file.readLines() else emptyList()
            file.writeText((old + "${fmt.format(Date())} $m").takeLast(40).joinToString("\n"))
        } catch (_: Throwable) {}
    }
    fun read(c: Context): String = try { File(c.filesDir, "runlog.txt").takeIf { it.exists() }?.readText() ?: "" } catch (_: Throwable) { "" }
}
