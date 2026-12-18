package de.senofo.transkript

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.*

/** Konto: Anmelden / Registrieren / Passwort vergessen / Abmelden / Sync (dasselbe Supabase-Konto wie die Desktop-App). */
class AccountActivity : Activity() {
    private lateinit var s: Settings
    private lateinit var cloud: Cloud
    private lateinit var box: LinearLayout
    private lateinit var info: TextView
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#4F46E5")); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); s = Settings(this); cloud = Cloud(s, StatsDb(this))
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(24)) }
        setContentView(ScrollView(this).apply { addView(box) }); build()
    }

    private fun build() {
        box.removeAllViews()
        box.addView(TextView(this).apply { text = "Konto"; textSize = 26f; setTextColor(Color.parseColor("#4F46E5")) })
        box.addView(TextView(this).apply { text = "Optional. Mit Konto wird die Statistik (nur Zahlen, keine Texte) über alle Geräte zusammengeführt – Desktop und Handy."; setTextColor(Color.DKGRAY); setPadding(0, dp(6), 0, dp(10)) })
        info = TextView(this).apply { setPadding(0, dp(8), 0, 0) }
        if (cloud.loggedIn) {
            box.addView(TextView(this).apply { text = "Angemeldet als ${s.email}"; textSize = 16f })
            box.addView(btn("Jetzt synchronisieren") { run { val (u, d) = cloud.sync(); "Synchronisiert ($u hochgeladen, $d geprüft)." } })
            box.addView(btn("Abmelden") { cloud.signOut(); build() })
        } else {
            val email = EditText(this).apply { hint = "E-Mail"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; setSingleLine() }
            val pw = EditText(this).apply { hint = "Passwort"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine() }
            box.addView(email); box.addView(pw)
            fun e() = email.text.toString().trim()
            box.addView(btn("Anmelden") { if (e().isEmpty() || pw.text.isEmpty()) info.text = "Bitte E-Mail und Passwort eintragen." else
                run { cloud.signIn(e(), pw.text.toString()); cloud.sync(); "Angemeldet und synchronisiert." } })
            box.addView(btn("Registrieren") { if (e().isEmpty() || pw.text.isEmpty()) info.text = "Bitte E-Mail und Passwort eintragen." else
                run { if (cloud.signUp(e(), pw.text.toString())) { cloud.sync(); "Konto angelegt und angemeldet." } else "Konto angelegt. Bitte die E-Mail bestätigen, dann anmelden." } })
            box.addView(btn("Passwort vergessen") { if (e().isEmpty()) info.text = "Bitte E-Mail eintragen." else run { cloud.reset(e()); "Mail zum Zurücksetzen gesendet." } })
        }
        box.addView(info)
    }

    private fun run(work: () -> String) {
        info.text = "Einen Moment …"
        Thread {
            val r = try { "✓ " + work() } catch (e: CloudError) { "✗ " + e.message } catch (e: Exception) { "✗ Fehler: ${e.javaClass.simpleName}" }
            runOnUiThread { build(); info.text = r }
        }.start()
    }
}
