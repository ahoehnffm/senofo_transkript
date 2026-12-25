package de.senofo.transkript

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AS
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private lateinit var s: Settings
    private lateinit var ui: Ui
    private lateinit var status: TextView
    private lateinit var iconSwitch: Switch
    private lateinit var toneEdit: EditText
    private lateinit var toneBox: LinearLayout
    private lateinit var toneReset: TextView
    private lateinit var toneSave: Button
    private var toneShown = ""
    private fun toneDirty() = toneShown.isNotEmpty() && toneEdit.text.toString() != s.tonePrompt(toneShown)
    private fun updateToneSave() { toneSave.isEnabled = toneDirty(); toneSave.alpha = if (toneSave.isEnabled) 1f else 0.4f }
    private fun showTone(t: String) {
        if (t != toneShown && toneDirty()) toast("Nicht gespeicherte Prompt-Änderung verworfen.")
        else if (t == toneShown && toneDirty()) return
        toneShown = t; toneEdit.setText(s.tonePrompt(t))
        toneReset.visibility = if (s.isCustom(t)) android.view.View.GONE else android.view.View.VISIBLE
        updateToneSave()
    }
    private fun confirm(title: String, msg: String, ok: String, then: () -> Unit) {
        android.app.AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton(ok) { _, _ -> then() }.setNegativeButton("Abbrechen", null).show()
    }
    private fun saveTonePrompt() {
        val t = toneShown; val v = toneEdit.text.toString()
        if (v.isBlank()) { toast("Der Prompt darf nicht leer sein."); return }
        confirm("Prompt ändern?", "Du änderst den Prompt für \"$t\". Das verändert, wie die KI deine Texte formuliert.", "Änderung speichern") {
            s.setTonePrompt(t, v); toneEdit.setText(s.tonePrompt(t)); updateToneSave(); syncTonesBg(false); toast("Prompt gespeichert.") }
    }
    private fun resetTonePrompt() {
        val t = toneShown
        confirm("Auf Standard zurücksetzen?", "Dein angepasster Prompt für \"$t\" geht dabei verloren.", "Zurücksetzen") {
            s.setTonePrompt(t, ""); toneEdit.setText(s.tonePrompt(t)); updateToneSave(); syncTonesBg(false) }
    }
    private lateinit var toneDel: Button
    private lateinit var toneActions: LinearLayout
    private fun deleteTone() {
        if (!s.isCustom(s.tone)) { toast("Mitgelieferte Tonfälle lassen sich nur zurücksetzen (Prompt bearbeiten → ganz unten)."); return }
        android.app.AlertDialog.Builder(this).setTitle("Tonfall \"${s.tone}\" löschen?")
            .setPositiveButton("Löschen") { _, _ -> s.deleteCustomTone(s.tone); recreate() }.setNegativeButton("Abbrechen", null).show()
    }
    private fun askName(title: String, def: String, then: (String) -> Unit) {
        val et = EditText(this).apply { hint = "Name"; setText(def); setSingleLine() }
        android.app.AlertDialog.Builder(this).setTitle(title).setView(et).setPositiveButton("OK") { _, _ ->
            val n = et.text.toString().trim()
            if (n.isEmpty() || n in s.allTones()) toast("Name leer oder schon vergeben.") else then(n) }.setNegativeButton("Abbrechen", null).show()
    }
    private lateinit var toneToggle: Button
    private lateinit var updStatus: TextView
    private lateinit var updInstall: Button
    private fun showUpd(msg: String = "") {
        val av = s.updAvailable > Updater.current(this)
        updStatus.text = "Version ${Updater.versionName(this)} (Build ${Updater.current(this)})" + (if (av) "\nNeue Version verfügbar (Build ${s.updAvailable})." else "") + (if (msg.isNotEmpty()) "\n$msg" else "")
        updInstall.visibility = if (av) android.view.View.VISIBLE else android.view.View.GONE
    }
    private fun checkNow() {
        showUpd("Prüfe …")
        Thread { val m = try { if (Updater.check(this, s) != null) "" else "Du hast die neueste Version." } catch (e: ProviderError) { "Fehler: ${e.message}" } catch (e: Exception) { "Fehler: ${e.javaClass.simpleName}" }
            runOnUiThread { showUpd(m) } }.start()
    }
    private fun installUpdate() {
        if (!Updater.canInstall(this)) { toast("Bitte \"Aus dieser Quelle installieren\" erlauben, dann erneut drücken."); Updater.openInstallSettings(this); return }
        Thread { try { val f = Updater.download(this, s.updUrl) { p -> runOnUiThread { showUpd("Lade … $p %") } }; runOnUiThread { showUpd("Installiere …") }; Updater.install(this, f) }
            catch (e: ProviderError) { runOnUiThread { showUpd("Fehler: ${e.message}") } } catch (e: Exception) { runOnUiThread { showUpd("Fehler: ${e.javaClass.simpleName}") } } }.start()
    }
    private var pendingPw = ""
    private var guard = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        s = Settings(this); CrashLog.install(this); RunLog.init(this)
        ui = Ui(this, s.colorIdle)
        val r = ui.page()
        r.addView(ui.title("Senofo Transkript", "Icon gedrückt halten = aufnehmen, loslassen = einfügen."))
        val tabNames = listOf("Start", "Icon", "Anbieter", "Tonfall", "Konto", "System")
        val pg = Array(tabNames.size) { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
        val tabBtns = ArrayList<Button>()
        fun selectTab(i: Int) {
            s.p.edit().putInt("tab", i).apply()
            pg.forEachIndexed { k, p -> p.visibility = if (k == i) android.view.View.VISIBLE else android.view.View.GONE }
            tabBtns.forEachIndexed { k, b -> val on = k == i
                b.setTextColor(if (on) android.graphics.Color.WHITE else ui.ink); b.background = ui.rounded(if (on) ui.accent else ui.cardBg, 20, if (on) ui.accent else ui.line) }
        }
        r.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setPadding(0, ui.dp(4), 0, ui.dp(4))
            addView(LinearLayout(this@MainActivity).apply { tabNames.forEachIndexed { i, n ->
                val b = Button(this@MainActivity).apply { text = n; isAllCaps = false; textSize = 14f; stateListAnimator = null; setPadding(ui.dp(18), 0, ui.dp(18), 0)
                    layoutParams = LinearLayout.LayoutParams(-2, ui.dp(40)).apply { marginEnd = ui.dp(8) }; setOnClickListener { selectTab(i) } }
                tabBtns.add(b); addView(b) } }) })
        pg.forEach { r.addView(it) }

        // Tonfall-Prompt (eingeklappt)
        toneEdit = ui.edit("Prompt für diesen Tonfall", s.tonePrompt(s.tone)) { if (toneShown.isNotEmpty()) updateToneSave() }.apply { setSingleLine(false); minLines = 3; gravity = android.view.Gravity.TOP }
        toneSave = ui.button("Änderung speichern", true) { saveTonePrompt() }
        // Zurücksetzen bewusst als kleiner, abgesetzter Textlink (kein Button) mit Rückfrage
        toneReset = TextView(this).apply { text = "Auf Standard zurücksetzen"; textSize = 13f; setTextColor(ui.sub)
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG; setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(4))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(32); gravity = android.view.Gravity.END }
            setOnClickListener { resetTonePrompt() } }
        toneBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE
            addView(toneEdit); addView(toneSave); addView(toneReset) }
        showTone(s.tone)
        toneToggle = ui.button("Prompt bearbeiten ▾") {
            val open = toneBox.visibility != android.view.View.VISIBLE
            toneBox.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
            toneToggle.text = if (open) "Prompt ausblenden ▴" else "Prompt bearbeiten ▾" }
        toneDel = ui.button("Löschen") { deleteTone() }
        toneActions = LinearLayout(this).apply {
            fun cell(b: Button, last: Boolean = false) { b.layoutParams = LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply { topMargin = ui.dp(8); if (!last) marginEnd = ui.dp(6) }; b.textSize = 13f; addView(b) }
            cell(ui.button("+ Neu") { askName("Neuer Tonfall", "") { n -> s.addCustomTone(n, "Beschreibe hier den gewünschten Stil."); s.tone = n; recreate() } })
            cell(ui.button("Duplizieren") { askName("Kopie von \"${s.tone}\"", "") { n -> s.addCustomTone(n, s.tonePrompt(s.tone)); s.tone = n; recreate() } })
            cell(toneDel, true) }
        toneDel.alpha = if (s.isCustom(s.tone)) 1f else 0.4f
        // Status + Start (Tab Start)
        status = TextView(this).apply { textSize = 14f; setTextColor(ui.ink); setLineSpacing(0f, 1.3f) }
        iconSwitch = ui.switchRow("Schwebendes Icon aktiv", OverlayService.running) { on -> if (!guard) toggle(on) }
        pg[0].addView(ui.card(status, iconSwitch))

        pg[0].addView(ui.section("Einrichtung"))
        pg[0].addView(ui.card(
            ui.button("1 · Mikrofon & Benachrichtigungen erlauben") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1) },
            ui.button("2 · Über anderen Apps einblenden") { startActivity(Intent(AS.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) },
            ui.button("3 · Bedienungshilfe aktivieren (zum Einfügen)") { startActivity(Intent(AS.ACTION_ACCESSIBILITY_SETTINGS)) }))

        pg[1].addView(ui.section("Aussehen des Icons"))
        pg[1].addView(ui.card(
            ui.slider("Größe", 32, 120, s.iconSizeDp, " dp") { s.iconSizeDp = it },
            ui.slider("Sichtbarkeit", 20, 100, s.iconAlpha, " %") { s.iconAlpha = it },
            ui.colorRow("Farbe (bereit)", s.colorIdle) { s.colorIdle = it },
            ui.colorRow("Farbe bei Aufnahme", s.colorRec) { s.colorRec = it },
            ui.colorRow("Farbe bei Verarbeitung", s.colorBusy) { s.colorBusy = it },
            ui.colorRow("Farbe bei Erfolg", s.colorDone) { s.colorDone = it },
            ui.switchRow("Vibration", s.vibrate) { s.vibrate = it }))

        val asrModel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val polModel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pg[2].addView(ui.section("Erkennung & Politur"))
        pg[2].addView(ui.card(
            ui.label("Spracherkennung"), ui.spinner(ASR_PROVIDERS, s.asr) { s.asr = it; showModel(asrModel, "asr", it) }, asrModel,
            ui.label("Textpolitur (KI)"), ui.spinner(POLISH_PROVIDERS, s.polish) { s.polish = it; showModel(polModel, "pol", it) }, polModel,
            ui.label("Sprache (de, en … leer = automatisch)"), ui.edit("de", s.language) { s.language = it.trim() }))

        pg[3].addView(ui.section("Tonfall"))
        pg[3].addView(ui.card(
            ui.label("Tonfall"), ui.spinner(s.allTones(), s.tone) { s.tone = it; showTone(it); toneDel.alpha = if (s.isCustom(it)) 1f else 0.4f },
            toneActions, toneToggle, toneBox))
        pg[3].addView(ui.section("Wörterbuch"))
        pg[3].addView(ui.card(
            ui.label("Eigene Schreibweisen"), ui.hint("Schreibweisen, durch Komma getrennt (mit Konto auf allen Geräten gleich)"), ui.edit("z. B. Senofo, ElevenLabs", s.dictionary) { if (dictEdit?.hasFocus() == true) s.dictionary = it }.also { dictEdit = it }))

        pg[2].addView(ui.section("API-Keys"))
        val keyViews = KEY_PROVIDERS.map { p -> ui.edit(if (s.key(p).isNotEmpty()) "$p: gespeichert (neu eingeben zum Ändern)" else "$p API-Key", "", true) { if (it.isNotBlank()) s.setKey(p, it) } }
        val res = TextView(this).apply { textSize = 13f; setTextColor(ui.sub); setTextIsSelectable(true); setPadding(0, ui.dp(8), 0, 0) }
        val tests = KEY_PROVIDERS.map { p -> ui.button("$p testen") { res.text = "teste $p …"; Thread { val t = Providers.test(s, p); runOnUiThread { res.text = t } }.start() } }
        pg[2].addView(ui.card(*keyViews.toTypedArray(), ui.hint("Verschlüsselt auf dem Gerät gespeichert."), *tests.toTypedArray(), res))

        pg[5].addView(ui.section("Updates"))
        updStatus = TextView(this).apply { textSize = 14f; setTextColor(ui.ink); setPadding(0, ui.dp(4), 0, ui.dp(4)) }
        updInstall = ui.button("Jetzt installieren", true) { installUpdate() }
        pg[5].addView(ui.card(updStatus,
            ui.button("Nach Updates suchen") { checkNow() }, updInstall,
            ui.label("Automatisch prüfen"),
            ui.spinner(UPDATE_INTERVALS.values.toList(), UPDATE_INTERVALS.getValue(s.updInterval)) { v -> s.updInterval = UPDATE_INTERVALS.entries.first { it.value == v }.key; Updater.schedule(this, s) },
            ui.hint("Es wird nur die Versionsnummer abgefragt. Zum Installieren muss Android einmalig \"Aus dieser Quelle installieren\" für diese App erlauben.")))
        Updater.schedule(this, s)
        if (try { Updater.dueNow(s) } catch (_: Throwable) { false }) Thread { try { Updater.check(this, s) } catch (_: Exception) {}; runOnUiThread { showUpd() } }.start()

        pg[4].addView(ui.section("Konto & Statistik"))
        pg[4].addView(ui.card(
            ui.button(if (s.uid.isEmpty()) "Konto: anmelden / registrieren" else "Konto: ${s.email}") { startActivity(Intent(this, AccountActivity::class.java)) },
            ui.button("Statistik anzeigen", true) { startActivity(Intent(this, StatsActivity::class.java)) }))

        pg[5].addView(ui.section("Sicherung"))
        pg[5].addView(ui.card(ui.hint("Einstellungen + Keys in eine Datei, mit Passwort verschlüsselt."),
            ui.button("Sicherung exportieren") { askPass { pw -> pendingPw = pw
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "senofo-sicherung.snf"), 11) } },
            ui.button("Sicherung importieren") { askPass { pw -> pendingPw = pw
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 12) } }))

        pg[5].addView(ui.section("Diagnose"))
        val diagViews = ArrayList<android.view.View>()
        diagViews.add(ui.switchRow("Diagnose anzeigen (Protokoll, Abstürze)", s.showDiag) { s.showDiag = it; recreate() })
        if (s.showDiag) {
            CrashLog.read(this)?.let { c -> diagViews.add(TextView(this).apply { text = "Letzter Absturz:\n" + c.take(900); textSize = 10f; setTextColor(0xFFE11D48.toInt()); setTextIsSelectable(true) })
                diagViews.add(ui.button("Absturzmeldung löschen") { CrashLog.clear(this); recreate() }) }
            diagViews.add(TextView(this).apply { textSize = 10f; setTextColor(ui.sub); setTextIsSelectable(true)
                text = "Letzte Einfüge-Diagnose: ${InsertService.trace}\n\nAblaufprotokoll:\n${RunLog.read(this@MainActivity)}" })
        }
        pg[5].addView(ui.card(*diagViews.toTypedArray()))
        selectTab(s.p.getInt("tab", 0).coerceIn(0, tabNames.size - 1))
    }

    /** Modellfeld + Auswahlliste für den gewählten Anbieter. */
    private fun showModel(box: LinearLayout, kind: String, provider: String) {
        box.removeAllViews()
        if (provider == "none") return
        val et = ui.edit(DEFAULT_MODELS["${kind}_$provider"] ?: "", s.model(kind, provider)) { s.setModel(kind, provider, it) }
        box.addView(ui.label("Modell ($provider)")); box.addView(et)
        box.addView(ui.button("Modell auswählen") {
            toast("Lade Modelle …")
            Thread {
                val r = runCatching { Providers.models(s, kind, provider) }
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    val list = r.getOrNull()
                    if (list.isNullOrEmpty()) toast(r.exceptionOrNull()?.let { (it as? ProviderError)?.message ?: it.javaClass.simpleName } ?: "Keine Modelle gefunden.")
                    else android.app.AlertDialog.Builder(this).setTitle("Modell ($provider)")
                        .setItems(list.toTypedArray()) { _, i -> et.setText(list[i]) }.setNegativeButton("Abbrechen", null).show()
                }
            }.start()
        })
    }

    private fun askPass(then: (String) -> Unit) {
        val et = EditText(this).apply { hint = "Passwort"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        android.app.AlertDialog.Builder(this).setTitle("Passwort für die Sicherung").setView(et)
            .setPositiveButton("OK") { _, _ -> if (et.text.isNotEmpty()) then(et.text.toString()) }.setNegativeButton("Abbrechen", null).show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data ?: return
        if (res != RESULT_OK) return
        try {
            if (req == 11) { contentResolver.openOutputStream(uri)!!.use { it.write(Backup.export(s, pendingPw)) }; toast("Sicherung gespeichert.") }
            if (req == 12) { Backup.import(s, pendingPw, contentResolver.openInputStream(uri)!!.use { it.readBytes() }); toast("Wiederhergestellt."); recreate() }
        } catch (e: javax.crypto.AEADBadTagException) { toast("Falsches Passwort.") }
        catch (e: Exception) { toast("Fehler: ${e.message?.take(80)}") }
        pendingPw = ""
    }

    private fun toggle(on: Boolean) {
        if (!on) { OverlayService.stop(this); window.decorView.postDelayed({ refresh() }, 300); return }
        when {
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> { toast("Erst Schritt 1."); refresh() }
            !AS.canDrawOverlays(this) -> { toast("Erst Schritt 2."); refresh() }
            else -> { OverlayService.start(this); window.decorView.postDelayed({ refresh() }, 400) }
        }
    }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    override fun onResume() { super.onResume(); refresh(); reloadDict(); showUpd(); syncTonesBg(true) }
    override fun onPause() { super.onPause(); syncTonesBg(false) }
    private var dictEdit: EditText? = null
    private fun reloadDict() { dictEdit?.let { e -> if (!e.hasFocus() && e.text.toString() != s.dictionary) e.setText(s.dictionary) } }
    private var lastToneSync = 0L
    private fun syncTonesBg(pull: Boolean) {
        if (s.uid.isEmpty()) return
        if (!s.tonesDirty() && !s.dictDirty() && !(pull && System.currentTimeMillis() - lastToneSync > 60000)) return
        lastToneSync = System.currentTimeMillis()
        val ctx = applicationContext
        Thread { try { Cloud(Settings(ctx), StatsDb(ctx)).let { c -> try { c.syncTones() } finally { c.syncDict(); runOnUiThread { reloadDict() } } } } catch (_: Exception) {} }.start()
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { refresh() }

    private fun refresh() {
        fun m(ok: Boolean) = if (ok) "✓" else "✗"
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        status.text = "${m(mic)} Mikrofon\n${m(AS.canDrawOverlays(this))} Über anderen Apps einblenden\n${m(InsertService.instance != null)} Bedienungshilfe (Einfügen)"
        guard = true; iconSwitch.isChecked = OverlayService.running; guard = false
    }
}
