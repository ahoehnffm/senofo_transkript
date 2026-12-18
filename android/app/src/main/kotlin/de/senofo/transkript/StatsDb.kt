package de.senofo.transkript

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.*

class Event(val id: String, val ts: Long, val words: Int, val seconds: Double, val asr: String?, val polish: String?, val tone: String?, val mode: String?, val device: String?)
class Total(val words: Int, val count: Int, val minutes: Double)

/** Lokale Statistik (SQLite): nur Kennzahlen, nie Texte oder Audio. Spiegelt die Desktop-App. */
class StatsDb(ctx: Context) : SQLiteOpenHelper(ctx, "stats.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("""CREATE TABLE events(id TEXT PRIMARY KEY, ts INTEGER NOT NULL, words INTEGER NOT NULL, seconds REAL NOT NULL,
            asr TEXT, polish TEXT, tone TEXT, mode TEXT, device TEXT, synced INTEGER NOT NULL DEFAULT 0, uid TEXT)""")
        d.execSQL("CREATE INDEX ev_ts ON events(ts)")
    }
    override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {}

    private fun who(uid: String?) = if (uid.isNullOrEmpty()) "uid IS NULL" to arrayOf<String>() else "uid=?" to arrayOf(uid)

    @Synchronized fun record(words: Int, seconds: Double, asr: String, polish: String, tone: String, mode: String, uid: String?) {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("ts", System.currentTimeMillis() / 1000); put("words", words); put("seconds", seconds)
            put("asr", asr); put("polish", polish); put("tone", tone); put("mode", mode)
            put("device", "android-" + android.os.Build.MODEL); put("uid", uid?.ifEmpty { null }) }
        writableDatabase.insert("events", null, v)
    }

    private fun startOf(period: String, c: Calendar = Calendar.getInstance()): Long {
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (period == "week") c.add(Calendar.DAY_OF_YEAR, -((c.get(Calendar.DAY_OF_WEEK) + 5) % 7))
        if (period == "month") c.set(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis / 1000
    }

    @Synchronized fun totals(uid: String?): Map<String, Total> {
        val (w, wa) = who(uid); val out = LinkedHashMap<String, Total>()
        for (k in listOf("day", "week", "month", "all")) {
            val since = if (k == "all") 0L else startOf(k)
            readableDatabase.rawQuery("SELECT COALESCE(SUM(words),0),COUNT(*),COALESCE(SUM(seconds),0) FROM events WHERE $w AND ts>=?", wa + since.toString()).use {
                it.moveToFirst(); out[k] = Total(it.getInt(0), it.getInt(1), Math.round(it.getDouble(2) / 6.0) / 10.0) }
        }
        return out
    }

    @Synchronized fun series(period: String, n: Int, uid: String?): List<Pair<String, Int>> {
        val (w, wa) = who(uid); val res = ArrayList<Pair<String, Int>>()
        for (i in n - 1 downTo 0) {
            val c = Calendar.getInstance()
            when (period) { "day" -> c.add(Calendar.DAY_OF_YEAR, -i); "week" -> c.add(Calendar.WEEK_OF_YEAR, -i); else -> c.add(Calendar.MONTH, -i) }
            val s = startOf(period, c.clone() as Calendar)
            val e = Calendar.getInstance().apply { timeInMillis = s * 1000
                when (period) { "day" -> add(Calendar.DAY_OF_YEAR, 1); "week" -> add(Calendar.WEEK_OF_YEAR, 1); else -> add(Calendar.MONTH, 1) } }.timeInMillis / 1000
            val lab = Calendar.getInstance().apply { timeInMillis = s * 1000 }.let {
                when (period) { "day" -> "%02d.%02d.".format(it.get(Calendar.DAY_OF_MONTH), it.get(Calendar.MONTH) + 1)
                    "week" -> "KW" + it.get(Calendar.WEEK_OF_YEAR); else -> "%02d/%02d".format(it.get(Calendar.MONTH) + 1, it.get(Calendar.YEAR) % 100) } }
            readableDatabase.rawQuery("SELECT COALESCE(SUM(words),0) FROM events WHERE $w AND ts>=? AND ts<?", wa + s.toString() + e.toString()).use {
                it.moveToFirst(); res.add(lab to it.getInt(0)) }
        }
        return res
    }

    @Synchronized fun unsynced(uid: String, limit: Int): List<Event> {
        val l = ArrayList<Event>()
        readableDatabase.rawQuery("SELECT id,ts,words,seconds,asr,polish,tone,mode,device FROM events WHERE synced=0 AND uid=? ORDER BY ts LIMIT ?", arrayOf(uid, limit.toString())).use {
            while (it.moveToNext()) l.add(Event(it.getString(0), it.getLong(1), it.getInt(2), it.getDouble(3), it.getString(4), it.getString(5), it.getString(6), it.getString(7), it.getString(8))) }
        return l
    }
    @Synchronized fun markSynced(ids: List<String>) { ids.forEach { writableDatabase.execSQL("UPDATE events SET synced=1 WHERE id=?", arrayOf(it)) } }
    @Synchronized fun claimAnonymous(uid: String) { writableDatabase.execSQL("UPDATE events SET uid=?, synced=0 WHERE uid IS NULL", arrayOf(uid)) }
    @Synchronized fun importRemote(rows: List<Event>, uid: String) {
        val d = writableDatabase; d.beginTransaction()
        try { for (r in rows) d.execSQL("INSERT OR IGNORE INTO events(id,ts,words,seconds,asr,polish,tone,mode,device,synced,uid) VALUES(?,?,?,?,?,?,?,?,?,1,?)",
            arrayOf<Any?>(r.id, r.ts, r.words, r.seconds, r.asr, r.polish, r.tone, r.mode, r.device, uid)); d.setTransactionSuccessful() } finally { d.endTransaction() }
    }
}
