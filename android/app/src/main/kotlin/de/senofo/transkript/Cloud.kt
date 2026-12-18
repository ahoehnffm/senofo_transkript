package de.senofo.transkript

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class CloudError(m: String) : Exception(m)

/** Konto (Supabase Auth, E-Mail/Passwort) + Statistik-Sync. Nur Zähler, keine Inhalte. Wie die Desktop-App. */
class Cloud(private val s: Settings, private val db: StatsDb) {
    private val base = "https://wnulalmkpvrusromhesv.supabase.co"
    private val apikey = "sb_publishable_ahpZQ--jp7k5h2W50JIgrw_LfasN7VB"   // öffentlicher Publishable-Key, kein Geheimnis
    companion object { @Volatile var token: String? = null; @Volatile var exp = 0L }

    val loggedIn get() = s.uid.isNotEmpty()

    private fun msg(body: String): String {
        val m = try { JSONObject(body).let { it.optString("msg").ifEmpty { it.optString("error_description").ifEmpty { it.optString("message").ifEmpty { it.optString("error", body) } } } } } catch (_: Exception) { body }
        val l = m.lowercase()
        return when {
            "invalid login" in l -> "E-Mail oder Passwort falsch."
            "not confirmed" in l -> "E-Mail noch nicht bestätigt – bitte Link in der Mail klicken."
            "already" in l && "regist" in l -> "Diese E-Mail ist schon registriert."
            "password" in l && "6" in l -> "Passwort zu kurz (mind. 6 Zeichen)."
            else -> m.take(160) }
    }

    private fun req(method: String, path: String, body: String? = null, auth: Boolean = true, extra: Map<String, String> = emptyMap()): String {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("apikey", apikey); c.setRequestProperty("Content-Type", "application/json")
            if (auth && token != null) c.setRequestProperty("Authorization", "Bearer $token")
            extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code >= 400) throw CloudError(msg(text))
            return text
        } catch (e: java.io.IOException) { throw CloudError("Kein Netz (${e.javaClass.simpleName})") } finally { c.disconnect() }
    }

    private fun session(j: JSONObject) {
        token = j.getString("access_token"); exp = System.currentTimeMillis() + (j.optInt("expires_in", 3600) - 60) * 1000L
        s.setKey("supabase_refresh", j.getString("refresh_token"))
        val u = j.getJSONObject("user"); s.uid = u.getString("id"); s.email = u.optString("email", s.email)
    }

    fun signUp(email: String, pw: String): Boolean {
        val j = JSONObject(req("POST", "/auth/v1/signup", JSONObject().put("email", email).put("password", pw).toString(), false))
        if (j.optString("access_token").isNotEmpty()) { session(j); db.claimAnonymous(s.uid); return true }
        return false
    }
    fun signIn(email: String, pw: String) {
        session(JSONObject(req("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", pw).toString(), false)))
        db.claimAnonymous(s.uid)
    }
    fun reset(email: String) { req("POST", "/auth/v1/recover", JSONObject().put("email", email).toString(), false) }
    fun signOut() {
        try { if (token != null) req("POST", "/auth/v1/logout") } catch (_: CloudError) {}
        s.setKey("supabase_refresh", ""); token = null; s.uid = ""; s.email = ""
    }

    private fun ensure() {
        if (token != null && System.currentTimeMillis() < exp) return
        val rt = s.key("supabase_refresh"); if (rt.isEmpty()) throw CloudError("Nicht angemeldet.")
        session(JSONObject(req("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", rt).toString(), false)))
    }

    /** Lädt ausstehende Einträge hoch und holt die der anderen Geräte. Gibt (hoch, runter) zurück. */
    fun sync(): Pair<Int, Int> {
        ensure(); val uid = s.uid; var up = 0
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        while (true) {
            val rows = db.unsynced(uid, 200); if (rows.isEmpty()) break
            val arr = JSONArray(); rows.forEach { r -> arr.put(JSONObject().put("id", r.id).put("ts", iso.format(Date(r.ts * 1000))).put("words", r.words)
                .put("seconds", r.seconds).put("asr", r.asr).put("polish", r.polish).put("tone", r.tone).put("mode", r.mode).put("device", r.device)) }
            req("POST", "/rest/v1/senofo_usage_events?on_conflict=id", arr.toString(), true, mapOf("Prefer" to "resolution=ignore-duplicates,return=minimal"))
            db.markSynced(rows.map { it.id }); up += rows.size
        }
        var down = 0; var start = 0
        while (true) {
            val a = JSONArray(req("GET", "/rest/v1/senofo_usage_events?select=id,ts,words,seconds,asr,polish,tone,mode,device&order=ts.asc", null, true, mapOf("Range" to "$start-${start + 999}")))
            val l = (0 until a.length()).map { val x = a.getJSONObject(it)
                Event(x.getString("id"), java.time.OffsetDateTime.parse(x.getString("ts")).toEpochSecond(), x.getInt("words"), x.getDouble("seconds"),
                    x.optString("asr"), x.optString("polish"), x.optString("tone"), x.optString("mode"), x.optString("device")) }
            db.importRemote(l, uid); down += l.size
            if (a.length() < 1000) break
            start += 1000
        }
        syncTones(); try { syncDict() } catch (_: Exception) {}
        return up to down
    }

    /** Tonfall-Sync (Tabelle senofo_tones): Pull, Last-write-wins über updated_at, dirty hochladen. Tombstones bleiben. */
    fun syncTones() {
        ensure(); val uid = s.uid
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        synchronized(Settings.LOCK) {
            var meta = s.toneMeta()
            if (s.tonesUid != uid) { meta = JSONObject(); s.tonesUid = uid }
            for (n in s.customTones().keys + TONES.keys.filter { s.tonePrompt(it) != TONES[it] })
                if (!meta.has(n)) meta.put(n, JSONObject().put("t", 0).put("deleted", false).put("dirty", true))
            s.saveToneMeta(meta)
        }
        val rows = JSONArray(req("GET", "/rest/v1/senofo_tones?select=name,prompt,deleted,updated_at"))
        val push = JSONArray(); val sent = HashMap<String, Long>()
        synchronized(Settings.LOCK) {
            val meta = s.toneMeta()
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i); val n = r.getString("name")
                val t = java.time.OffsetDateTime.parse(r.getString("updated_at")).toInstant().toEpochMilli()
                val m = meta.optJSONObject(n); if (m != null && m.optLong("t") >= t) continue
                val del = r.getBoolean("deleted")
                s.rawSetTone(n, if (del) null else r.getString("prompt"))
                meta.put(n, JSONObject().put("t", t).put("deleted", del).put("dirty", false))
            }
            if (s.tone !in s.allTones()) s.tone = "neutral"
            for (n in meta.keys()) { val m = meta.getJSONObject(n); if (m.optBoolean("dirty")) {
                val del = m.optBoolean("deleted"); sent[n] = m.optLong("t")
                push.put(JSONObject().put("name", n).put("prompt", if (del) "" else s.tonePrompt(n)).put("deleted", del).put("updated_at", iso.format(Date(m.optLong("t"))))) } }
            s.saveToneMeta(meta)
        }
        if (push.length() > 0) {
            req("POST", "/rest/v1/senofo_tones?on_conflict=user_id,name", push.toString(), true, mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
            synchronized(Settings.LOCK) {
                val meta = s.toneMeta()
                for ((n, t) in sent) meta.optJSONObject(n)?.let { if (it.optLong("t") == t) it.put("dirty", false) }
                s.saveToneMeta(meta)
            }
        }
    }

    /** Wörterbuch-Sync (Tabelle senofo_dict): ein Wort je Zeile, Last-write-wins, Tombstones bleiben. */
    fun syncDict() {
        ensure(); val uid = s.uid
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        synchronized(Settings.LOCK) {
            val first = s.dictUid != uid
            if (first) { s.saveDictMeta(JSONObject()); s.dictUid = uid }
            s.reconcileDict(first)
        }
        val rows = JSONArray(req("GET", "/rest/v1/senofo_dict?select=word,deleted,updated_at&limit=5000"))
        val push = JSONArray(); val sent = HashMap<String, Long>()
        synchronized(Settings.LOCK) {
            val meta = s.dictMeta(); val list = s.dictList().toMutableList()
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i); val w = r.getString("word")
                val t = java.time.OffsetDateTime.parse(r.getString("updated_at")).toInstant().toEpochMilli()
                val m = meta.optJSONObject(w); if (m != null && m.optLong("t") >= t) continue
                val del = r.getBoolean("deleted")
                if (del) list.remove(w) else if (w !in list) list.add(w)
                meta.put(w, JSONObject().put("t", t).put("deleted", del).put("dirty", false))
            }
            s.dictionary = list.joinToString(", ")
            for (w in meta.keys()) { val m = meta.getJSONObject(w); if (m.optBoolean("dirty")) {
                sent[w] = m.optLong("t")
                push.put(JSONObject().put("word", w).put("deleted", m.optBoolean("deleted")).put("updated_at", iso.format(Date(m.optLong("t"))))) } }
            s.saveDictMeta(meta)
        }
        if (push.length() > 0) {
            req("POST", "/rest/v1/senofo_dict?on_conflict=user_id,word", push.toString(), true, mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
            synchronized(Settings.LOCK) {
                val meta = s.dictMeta()
                for ((w, t) in sent) meta.optJSONObject(w)?.let { if (it.optLong("t") == t) it.put("dirty", false) }
                s.saveDictMeta(meta)
            }
        }
    }
}
