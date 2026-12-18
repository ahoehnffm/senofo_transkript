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
    private lateinit var ui: Ui

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); s = Settings(this); cloud = Cloud(s, StatsDb(this)); ui = Ui(this, s.colorIdle)
        box = ui.page(); build()
    }

    private fun build() {
        box.removeAllViews()
        box.addView(ui.title("Konto", "Optional. Mit Konto wird die Statistik (nur Zahlen, keine Texte) über Desktop und Handy zusammengeführt."))
        info = TextView(this).apply { setPadding(0, ui.dp(10), 0, 0); setTextColor(ui.text); textSize = 14f }
        if (cloud.loggedIn) {
            box.addView(ui.card(ui.label("Angemeldet als ${s.email}"),
                ui.button("Jetzt synchronisieren", true) { run { val (u, d) = cloud.sync(); "Synchronisiert ($u hochgeladen, $d geprüft)." } },
                ui.button("Abmelden") { cloud.signOut(); build() }, info))
        } else {
            var em = ""; var pw = ""
            fun ok() = if (em.trim().isEmpty() || pw.isEmpty()) { info.text = "Bitte E-Mail und Passwort eintragen."; false } else true
            box.addView(ui.card(ui.edit("E-Mail") { em = it }, ui.edit("Passwort", "", true) { pw = it },
                ui.button("Anmelden", true) { if (ok()) run { cloud.signIn(em.trim(), pw); cloud.sync(); "Angemeldet und synchronisiert." } },
                ui.button("Registrieren") { if (ok()) run { if (cloud.signUp(em.trim(), pw)) { cloud.sync(); "Konto angelegt und angemeldet." } else "Konto angelegt. Bitte die E-Mail bestätigen, dann anmelden." } },
                ui.button("Passwort vergessen") { if (em.isBlank()) info.text = "Bitte E-Mail eintragen." else run { cloud.reset(em.trim()); "Mail zum Zurücksetzen gesendet." } }, info))
        }
    }

    private fun run(work: () -> String) {
        info.text = "Einen Moment …"
        Thread {
            val r = try { "✓ " + work() } catch (e: CloudError) { "✗ " + e.message } catch (e: Exception) { "✗ Fehler: ${e.javaClass.simpleName}" }
            runOnUiThread { build(); info.text = r }
        }.start()
    }
}
