package de.senofo.transkript

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Fügt Text ins fokussierte Eingabefeld ein (Accessibility). */
class InsertService : AccessibilityService() {
    companion object {
        @Volatile var instance: InsertService? = null
        var lastError = ""
        fun insert(text: String): Boolean {
            val i = instance ?: run { lastError = "Bedienungshilfe nicht aktiv"; return false }
            return try { i.doInsert(text) } catch (e: Exception) { lastError = e.javaClass.simpleName; false }
        }
    }
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { if (instance === this) instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun doInsert(text: String): Boolean {
        val node = findInput() ?: run { lastError = "kein Textfeld fokussiert"; return false }
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val old = try { cm.primaryClip } catch (_: Exception) { null }
        cm.setPrimaryClip(ClipData.newPlainText("senofo", text))
        var ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (!ok) ok = setText(node, text)
        if (!ok) lastError = "Feld nimmt keinen Text an"
        Handler(Looper.getMainLooper()).postDelayed({
            try { if (old != null) cm.setPrimaryClip(old) else if (Build_SDK_28) cm.clearPrimaryClip() } catch (_: Exception) {}
        }, 700)
        return ok
    }
    private val Build_SDK_28 get() = android.os.Build.VERSION.SDK_INT >= 28

    private fun setText(n: AccessibilityNodeInfo, text: String): Boolean {
        val cur = (if (n.isShowingHintText) "" else n.text?.toString()) ?: ""
        val rs = n.textSelectionStart
        val s = if (rs < 0) cur.length else rs.coerceAtMost(cur.length)
        val e = n.textSelectionEnd.coerceIn(s, cur.length)
        val res = cur.substring(0, s) + text + cur.substring(e)
        val a = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, res) }
        val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)
        if (ok) {
            val sel = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, s + text.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, s + text.length) }
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        }
        return ok
    }

    private fun findInput(): AccessibilityNodeInfo? {
        val roots = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        try { for (w in windows) if (w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) w.root?.let { roots.add(it) } } catch (_: Exception) {}
        for (r in roots) {
            r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
            r.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.let { if (it.isEditable) return it }
        }
        for (r in roots) search(r, 0)?.let { return it }
        return null
    }

    private fun search(n: AccessibilityNodeInfo?, d: Int): AccessibilityNodeInfo? {
        if (n == null || d > 25) return null
        if (n.isEditable && (n.isFocused || n.isAccessibilityFocused)) return n
        for (i in 0 until n.childCount) search(n.getChild(i), d + 1)?.let { return it }
        return null
    }
}
