package de.senofo.transkript

import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Export/Import von Einstellungen + Keys, mit Passwort verschlüsselt (AES-256-GCM, PBKDF2). */
object Backup {
    private fun key(pw: String, salt: ByteArray) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, 120000, 256)).encoded, "AES")

    fun export(s: Settings, pw: String): ByteArray {
        val o = JSONObject()
        val prefs = JSONObject()
        for ((k, v) in s.p.all) prefs.put(k, JSONObject().put("t", v?.javaClass?.simpleName).put("v", v))
        o.put("prefs", prefs)
        val keys = JSONObject(); KEY_PROVIDERS.forEach { keys.put(it, s.key(it)) }
        o.put("keys", keys)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv))
        return "SNF1".toByteArray() + salt + iv + c.doFinal(o.toString().toByteArray())
    }

    fun import(s: Settings, pw: String, data: ByteArray) {
        if (data.size < 33 || String(data, 0, 4) != "SNF1") throw IllegalArgumentException("Keine Senofo-Sicherung")
        val salt = data.copyOfRange(4, 20); val iv = data.copyOfRange(20, 32)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv))
        val o = JSONObject(String(c.doFinal(data, 32, data.size - 32)))
        val prefs = o.getJSONObject("prefs"); val e = s.p.edit()
        for (k in prefs.keys()) { val x = prefs.getJSONObject(k); when (x.getString("t")) {
            "Integer" -> e.putInt(k, x.getInt("v")); "Boolean" -> e.putBoolean(k, x.getBoolean("v"))
            "String" -> e.putString(k, x.getString("v")); "Long" -> e.putLong(k, x.getLong("v")) } }
        e.apply()
        val keys = o.getJSONObject("keys"); for (k in keys.keys()) if (keys.getString(k).isNotEmpty()) s.setKey(k, keys.getString(k))
    }
}
