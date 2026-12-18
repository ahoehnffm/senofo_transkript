package de.senofo.transkript

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** Fügt Text ins fokussierte Eingabefeld ein (Accessibility). Läuft NICHT im Hauptthread aufrufen. */
class InsertService : AccessibilityService() {
    companion object {
        @Volatile var instance: InsertService? = null
        @Volatile var trace = ""
        val lastError get() = trace
        /** Mit Wiederholungen (Fokus kann kurz fehlen). Gibt true zurück, wenn eingefügt. */
        fun insert(text: String): Boolean {
            val i = instance ?: run { trace = "Bedienungshilfe nicht aktiv"; return false }
            for (n in 1..3) {
                val t = StringBuilder("Versuch $n: ")
                val ok = try { i.doInsert(text, t) } catch (e: Exception) { t.append("Ausnahme ${e.javaClass.simpleName}; "); false }
                trace = t.toString()
                if (ok) return true
                try { Thread.sleep(250) } catch (_: Exception) {}
            }
            return false
        }
    }
    override fun onServiceConnected() {
        instance = this; RunLog.init(this)
        RunLog.add("Bedienungshilfe verbunden (API ${android.os.Build.VERSION.SDK_INT}, IME-Modus ${if (android.os.Build.VERSION.SDK_INT >= 33) "möglich" else "nein"})")
    }

    /** Ab Android 13: Text direkt über die Eingabeverbindung der Tastatur einfügen (klappt auch in WebViews). */
    @Volatile private var imeObj: Any? = null
    @androidx.annotation.RequiresApi(33)
    override fun onCreateInputMethod(): InputMethod {
        val m = object : InputMethod(this) {}
        imeObj = m; return m
    }
    @android.annotation.SuppressLint("NewApi")
    private fun commitViaIme(text: String, t: StringBuilder): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33) return false
        val ic = (imeObj as? InputMethod)?.currentInputConnection
        if (ic == null) { t.append("IME-Verbindung=keine; "); return false }
        return try { ic.commitText(text, 1, null); t.append("IME commitText gesendet; "); true }
        catch (e: Exception) { t.append("IME-Fehler ${e.javaClass.simpleName}; "); false }
    }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { if (instance === this) instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun doInsert(text: String, t: StringBuilder): Boolean {
        if (commitViaIme(text, t)) { t.append("verifiziert(IME)"); return true }
        val node = findInput(t) ?: run { t.append("kein Textfeld gefunden; "); return false }
        t.append("Feld=${node.className?.toString()?.substringAfterLast('.')} ; ")
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        // 1) SET_TEXT (bestehender Text + Cursorposition), danach prüfen
        val before = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
        val expected = merged(node, before, text)
        val a = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, expected) }
        val set = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)
        t.append("SET_TEXT=${if (set) "ok" else "nein"}; ")
        if (set) {
            node.refresh()
            val now = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
            if (now.contains(text.take(20))) {
                val sel = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, selStart(node, before) + text.length)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, selStart(node, before) + text.length) }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
                t.append("verifiziert"); return true
            }
            t.append("Text unverändert; "); 
        }
        // 2) Zwischenablage + PASTE
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val old: ClipData? = null
        try { cm.setPrimaryClip(ClipData.newPlainText("senofo", text)) } catch (e: Exception) { t.append("Clip-Fehler; ") }
        val paste = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        t.append("PASTE=${if (paste) "ok" else "nein"}; ")
        if (paste) {
            Thread.sleep(300); node.refresh()
            val now = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
            val changed = now.contains(text.take(20))
            t.append(if (changed) "verifiziert" else "Text unverändert")
            if (old != null && changed) android.os.Handler(mainLooper).postDelayed({ try { cm.setPrimaryClip(old) } catch (_: Exception) {} }, 700)
            return changed
        }
        return false
    }

    private fun selStart(n: AccessibilityNodeInfo, cur: String): Int { val s = n.textSelectionStart; return if (s < 0) cur.length else s.coerceAtMost(cur.length) }
    private fun merged(n: AccessibilityNodeInfo, cur: String, text: String): String {
        val s = selStart(n, cur); val e = n.textSelectionEnd.coerceIn(s, cur.length)
        return cur.substring(0, s) + text + cur.substring(e)
    }

    private fun findInput(t: StringBuilder): AccessibilityNodeInfo? {
        val roots = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        var wn = 0
        try { for (w in windows) { wn++
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION || w.isFocused || w.isActive) w.root?.let { roots.add(it) } } } catch (_: Exception) {}
        t.append("Fenster=$wn Wurzeln=${roots.size}; ")
        for (r in roots) {
            r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { t.append("FOCUS_INPUT; "); return it }
        }
        for (r in roots) r.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.let { if (it.isEditable) { t.append("A11Y-Fokus; "); return it } }
        for (r in roots) search(r, 0, true)?.let { t.append("Baumsuche(fokussiert); "); return it }
        for (r in roots) search(r, 0, false)?.let { t.append("Baumsuche(erstes Feld); "); return it }
        return null
    }

    private fun search(n: AccessibilityNodeInfo?, d: Int, needFocus: Boolean): AccessibilityNodeInfo? {
        if (n == null || d > 30) return null
        if (n.isEditable && (!needFocus || n.isFocused || n.isAccessibilityFocused) && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) search(n.getChild(i), d + 1, needFocus)?.let { return it }
        return null
    }
}
