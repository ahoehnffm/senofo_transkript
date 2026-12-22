package de.senofo.transkript

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

val TONES = linkedMapOf(
    "neutral" to "Neutral und sachlich, natürlicher Satzbau.",
    "formell" to "Formell und höflich, Sie-Form wenn passend, geschäftlicher Ton.",
    "freundlich" to "Freundlich, warm und zugewandt, aber nicht übertrieben.",
    "knapp" to "Möglichst knapp und präzise, nur das Wesentliche.",
    "locker" to "Locker und umgangssprachlich, wie unter Kollegen.",
    "marketing" to "Werblich, lebendig und überzeugend, aber ohne neue Fakten."
)
val ASR_PROVIDERS = listOf("elevenlabs", "mistral")
val POLISH_PROVIDERS = listOf("none", "mistral", "claude")
val KEY_PROVIDERS = listOf("elevenlabs", "mistral", "claude")
/** Standard-Modell je Funktion ("asr" / "pol") und Anbieter. */
val DEFAULT_MODELS = mapOf("asr_elevenlabs" to "scribe_v2", "asr_mistral" to "voxtral-mini-latest",
    "pol_mistral" to "mistral-small-latest", "pol_claude" to "claude-haiku-5-5")

/** Einstellungen (SharedPreferences) + API-Keys (verschlüsselt, Android Keystore). */
class Settings(val ctx: Context) {
    companion object { val LOCK = Any() }
    val p: SharedPreferences = ctx.getSharedPreferences("senofo", Context.MODE_PRIVATE)
    private val keys: SharedPreferences = try {
        val mk = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(ctx, "senofo_keys", mk,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    } catch (e: Exception) { ctx.getSharedPreferences("senofo_keys_fallback", Context.MODE_PRIVATE) }

    var iconSizeDp: Int get() = p.getInt("size", 56); set(v) = p.edit().putInt("size", v).apply()
    var iconAlpha: Int get() = p.getInt("alpha", 85); set(v) = p.edit().putInt("alpha", v).apply() // 20..100 %
    var posX: Int get() = p.getInt("x", 20); set(v) = p.edit().putInt("x", v).apply()
    var posY: Int get() = p.getInt("y", 400); set(v) = p.edit().putInt("y", v).apply()
    var asr: String get() = p.getString("asr", "elevenlabs")!!; set(v) = p.edit().putString("asr", v).apply()
    var polish: String get() = p.getString("polish", "mistral")!!; set(v) = p.edit().putString("polish", v).apply()
    fun model(kind: String, provider: String): String {
        val k = "${kind}_$provider"
        return p.getString("m_$k", "")!!.trim().ifEmpty { DEFAULT_MODELS[k] ?: "" }
    }
    fun setModel(kind: String, provider: String, v: String) = p.edit().putString("m_${kind}_$provider", v.trim()).apply()
    var tone: String get() = p.getString("tone", "neutral")!!; set(v) = p.edit().putString("tone", v).apply()
    var language: String get() = p.getString("lang", "de")!!; set(v) = p.edit().putString("lang", v).apply()
    var dictionary: String get() = p.getString("dict", "")!!; set(v) = p.edit().putString("dict", v).apply()
    // ---- Wörterbuch-Sync: Meta je Wort (t, deleted, dirty); Abgleich mit dem Text erst beim Sync (nicht je Tastendruck) ----
    fun dictList(): List<String> = dictionary.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    fun dictMeta(): org.json.JSONObject = try { org.json.JSONObject(p.getString("dict_meta", "{}")!!) } catch (_: Exception) { org.json.JSONObject() }
    fun saveDictMeta(o: org.json.JSONObject) { p.edit().putString("dict_meta", o.toString()).apply() }
    var dictUid: String get() = p.getString("dict_uid", "")!!; set(v) = p.edit().putString("dict_uid", v).apply()
    /** Änderungen am Text gegenüber dem Meta als dirty/Tombstone vormerken (t = jetzt, bzw. 0 beim ersten Sync). */
    fun reconcileDict(first: Boolean) = synchronized(LOCK) {
        val meta = dictMeta(); val now = System.currentTimeMillis(); val cur = dictList().toSet()
        for (w in cur) { val m = meta.optJSONObject(w)
            if (m == null) meta.put(w, org.json.JSONObject().put("t", if (first) 0L else now).put("deleted", false).put("dirty", true))
            else if (m.optBoolean("deleted")) meta.put(w, org.json.JSONObject().put("t", now).put("deleted", false).put("dirty", true)) }
        for (w in meta.keys().asSequence().toList()) { val m = meta.getJSONObject(w)
            if (w !in cur && !m.optBoolean("deleted")) meta.put(w, org.json.JSONObject().put("t", now).put("deleted", true).put("dirty", true)) }
        saveDictMeta(meta)
    }
    fun dictDirty(): Boolean { reconcileDict(false); val o = dictMeta(); return o.keys().asSequence().any { o.getJSONObject(it).optBoolean("dirty") } }
    var showDiag: Boolean get() = p.getBoolean("diag", false); set(v) = p.edit().putBoolean("diag", v).apply()
    var uid: String get() = p.getString("uid", "")!!; set(v) = p.edit().putString("uid", v).apply()
    var email: String get() = p.getString("email", "")!!; set(v) = p.edit().putString("email", v).apply()
    var colorIdle: Int get() = p.getInt("c_idle", 0xFF4F46E5.toInt()); set(v) = p.edit().putInt("c_idle", v).apply()
    var colorRec: Int get() = p.getInt("c_rec", 0xFFE11D48.toInt()); set(v) = p.edit().putInt("c_rec", v).apply()
    var colorBusy: Int get() = p.getInt("c_busy", 0xFFF59E0B.toInt()); set(v) = p.edit().putInt("c_busy", v).apply()
    var colorDone: Int get() = p.getInt("c_done", 0xFF16A34A.toInt()); set(v) = p.edit().putInt("c_done", v).apply()
    // ---- Tonfälle (Standard + eigene), mit Sync-Metadaten (t = ms der letzten Änderung, deleted, dirty) ----
    fun customTones(): LinkedHashMap<String, String> {
        val m = LinkedHashMap<String, String>()
        try { val o = org.json.JSONObject(p.getString("custom_tones", "{}")!!); for (k in o.keys()) m[k] = o.getString(k) } catch (_: Exception) {}
        return m
    }
    private fun saveCustom(m: Map<String, String>) { p.edit().putString("custom_tones", org.json.JSONObject(m).toString()).apply() }
    fun toneMeta(): org.json.JSONObject = try { org.json.JSONObject(p.getString("tone_meta", "{}")!!) } catch (_: Exception) { org.json.JSONObject() }
    fun saveToneMeta(o: org.json.JSONObject) { p.edit().putString("tone_meta", o.toString()).apply() }
    var tonesUid: String get() = p.getString("tones_uid", "")!!; set(v) = p.edit().putString("tones_uid", v).apply()
    fun tonesDirty(): Boolean = toneMeta().let { o -> o.keys().asSequence().any { o.getJSONObject(it).optBoolean("dirty") } }
    private fun mark(name: String, deleted: Boolean) = synchronized(LOCK) {
        val o = toneMeta(); o.put(name, org.json.JSONObject().put("t", System.currentTimeMillis()).put("deleted", deleted).put("dirty", true)); saveToneMeta(o) }

    fun allTones(): List<String> = TONES.keys.toList() + customTones().keys
    fun isCustom(t: String) = customTones().containsKey(t)
    fun addCustomTone(name: String, prompt: String) = synchronized(LOCK) { val m = customTones(); m[name] = prompt; saveCustom(m); mark(name, false) }
    fun deleteCustomTone(name: String) = synchronized(LOCK) { val m = customTones(); m.remove(name); saveCustom(m); mark(name, true); if (tone == name) tone = "neutral" }
    /** Prompt je Tonfall: eigener Tonfall, geänderter Standard-Tonfall oder Standard. */
    fun tonePrompt(t: String): String = customTones()[t] ?: p.getString("tp_$t", null)?.takeIf { it.isNotBlank() } ?: TONES[t] ?: TONES.getValue("neutral")
    fun setTonePrompt(t: String, v: String) = synchronized(LOCK) {
        if (isCustom(t)) { if (v.isNotBlank() && v != tonePrompt(t)) addCustomTone(t, v); return }
        val nv = if (v.isBlank()) TONES[t] ?: v else v
        if (nv == tonePrompt(t)) return
        if (nv == TONES[t]) { p.edit().remove("tp_$t").apply(); mark(t, true) } else { p.edit().putString("tp_$t", nv).apply(); mark(t, false) }
    }
    /** Ohne Markierung (für den Sync): Prompt setzen, null = entfernen/zurück auf Standard. */
    fun rawSetTone(t: String, prompt: String?) {
        if (t in TONES) { if (prompt == null || prompt == TONES[t]) p.edit().remove("tp_$t").apply() else p.edit().putString("tp_$t", prompt).apply() }
        else { val m = customTones(); if (prompt == null) m.remove(t) else m[t] = prompt; saveCustom(m) }
    }
    var updInterval: String get() = p.getString("upd_int", "weekly")!!; set(v) = p.edit().putString("upd_int", v).apply()
    var updLast: Long get() = p.getLong("upd_last", 0); set(v) = p.edit().putLong("upd_last", v).apply()
    var updAvailable: Long get() = p.getLong("upd_av", 0); set(v) = p.edit().putLong("upd_av", v).apply()
    var updUrl: String get() = p.getString("upd_url", "")!!; set(v) = p.edit().putString("upd_url", v).apply()
    var vibrate: Boolean get() = p.getBoolean("vib", true); set(v) = p.edit().putBoolean("vib", v).apply()

    fun key(provider: String): String = (keys.getString(provider, "") ?: "").filter { it.code in 33..126 }
    fun setKey(provider: String, v: String) = keys.edit().putString(provider, v.filter { it.code in 33..126 }).apply()
}
