package de.senofo.transkript

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AS
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private lateinit var s: Settings
    private lateinit var status: TextView
    private val runView by lazy { TextView(this).apply { textSize = 10f; setTextIsSelectable(true) } }
    private val diag by lazy { TextView(this).apply { textSize = 11f; setTextIsSelectable(true) } }
    private val ACC = Color.parseColor("#4F46E5")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String) = TextView(this).apply { text = t; textSize = 13f; setTextColor(Color.GRAY); setPadding(0, dp(14), 0, dp(2)) }
    private fun button(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(ACC); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
    }
    private fun spinner(items: List<String>, cur: String, on: (String) -> Unit) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(items.indexOf(cur).coerceAtLeast(0))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { on(items[pos]) }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }
    private fun slider(min: Int, max: Int, cur: Int, on: (Int) -> Unit) = SeekBar(this).apply {
        this.max = max - min; progress = cur - min
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, p: Int, u: Boolean) { if (u) on(p + min) }
            override fun onStartTrackingTouch(b: SeekBar?) {}
            override fun onStopTrackingTouch(b: SeekBar?) {}
        })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        s = Settings(this)
        CrashLog.install(this); RunLog.init(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(24)) }
        root.addView(TextView(this).apply { text = "Senofo Transkript"; textSize = 26f; setTextColor(ACC) })
        root.addView(TextView(this).apply { text = "Icon gedrückt halten = aufnehmen, loslassen = einfügen."; setTextColor(Color.DKGRAY) })
        status = TextView(this).apply { setPadding(0, dp(12), 0, 0) }
        root.addView(status)
        if (s.showDiag) { root.addView(diag); root.addView(runView) }
        if (s.showDiag) CrashLog.read(this)?.let { c ->
            root.addView(TextView(this).apply { text = "Letzter Absturz:\n" + c.take(900); textSize = 10f; setTextColor(Color.RED); setTextIsSelectable(true) })
            root.addView(button("Absturzmeldung löschen") { CrashLog.clear(this); recreate() })
        }

        root.addView(label("Berechtigungen"))
        root.addView(button("1. Mikrofon & Benachrichtigungen erlauben") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1) })
        root.addView(button("2. Über anderen Apps einblenden") {
            startActivity(Intent(AS.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) })
        root.addView(button("3. Bedienungshilfe aktivieren (zum Einfügen)") {
            startActivity(Intent(AS.ACTION_ACCESSIBILITY_SETTINGS)) })
        root.addView(button("Icon starten / beenden") { toggle() })
        root.addView(button("Statistik") { startActivity(Intent(this, StatsActivity::class.java)) })
        root.addView(button(if (s.uid.isEmpty()) "Konto (Anmelden / Registrieren)" else "Konto: ${s.email}") { startActivity(Intent(this, AccountActivity::class.java)) })

        root.addView(label("Icon-Größe"))
        root.addView(slider(32, 120, s.iconSizeDp) { s.iconSizeDp = it })
        root.addView(label("Transparenz des Icons (rechts = sichtbarer)"))
        root.addView(slider(20, 100, s.iconAlpha) { s.iconAlpha = it })

        root.addView(label("Spracherkennung"))
        root.addView(spinner(ASR_PROVIDERS, s.asr) { s.asr = it })
        root.addView(label("Textpolitur (KI)"))
        root.addView(spinner(POLISH_PROVIDERS, s.polish) { s.polish = it })
        root.addView(label("Tonfall"))
        root.addView(spinner(TONES.keys.toList(), s.tone) { s.tone = it })
        root.addView(label("Sprache (de, en, … leer = automatisch)"))
        root.addView(EditText(this).apply { setText(s.language); setSingleLine()
            addTextChangedListener(watch { s.language = it.trim() }) })
        root.addView(label("Wörterbuch (Schreibweisen, durch Komma getrennt)"))
        root.addView(EditText(this).apply { setText(s.dictionary); addTextChangedListener(watch { s.dictionary = it }) })
        root.addView(CheckBox(this).apply { text = "Diagnose anzeigen (Protokoll, Abstürze)"; isChecked = s.showDiag; setOnCheckedChangeListener { _, c -> s.showDiag = c; recreate() } })
        root.addView(CheckBox(this).apply { text = "Vibration"; isChecked = s.vibrate; setOnCheckedChangeListener { _, c -> s.vibrate = c } })

        root.addView(label("API-Keys (verschlüsselt gespeichert)"))
        for (p in KEY_PROVIDERS) root.addView(EditText(this).apply {
            hint = if (s.key(p).isNotEmpty()) "$p: gespeichert (zum Ändern neu eingeben)" else "$p API-Key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine()
            addTextChangedListener(watch { if (it.isNotBlank()) s.setKey(p, it) })
        })
        root.addView(label("Sicherung (Einstellungen + Keys, mit Passwort verschlüsselt)"))
        root.addView(button("Sicherung exportieren") { askPass { pw -> pendingPw = pw
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "senofo-sicherung.snf"), 11) } })
        root.addView(button("Sicherung importieren") { askPass { pw -> pendingPw = pw
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 12) } })
        root.addView(label("Verbindung testen (Ergebnis erscheint hier)"))
        val res = TextView(this).apply { setTextIsSelectable(true) }
        for (p in KEY_PROVIDERS) root.addView(button("$p testen") {
            res.text = "teste $p …"
            Thread { val r = Providers.test(s, p); runOnUiThread { res.text = r } }.start() })
        root.addView(res)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun watch(f: (String) -> Unit) = object : android.text.TextWatcher {
        override fun afterTextChanged(e: android.text.Editable?) { f(e.toString()) }
        override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
    }

    private var pendingPw = ""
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

    private fun toggle() {
        if (OverlayService.running) { OverlayService.stop(this); refresh(); return }
        when {
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> toast("Erst Schritt 1.")
            !AS.canDrawOverlays(this) -> toast("Erst Schritt 2.")
            else -> { OverlayService.start(this); window.decorView.postDelayed({ refresh() }, 400) }
        }
    }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    override fun onResume() { super.onResume(); refresh(); runView.text = RunLog.read(this).let { if (it.isEmpty()) "" else "Ablaufprotokoll:\n$it" }; diag.text = if (InsertService.trace.isEmpty()) "" else "Letzte Einfüge-Diagnose: " + InsertService.trace }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { refresh() }

    private fun refresh() {
        fun m(ok: Boolean) = if (ok) "✓" else "✗"
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        status.text = "${m(mic)} Mikrofon   ${m(AS.canDrawOverlays(this))} Überlagerung   " +
            "${m(InsertService.instance != null)} Bedienungshilfe   ${m(OverlayService.running)} Icon aktiv"
    }
}
