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
        fun insert(text: String): Boolean = instance?.doInsert(text) ?: false
    }
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { if (instance === this) instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun doInsert(text: String): Boolean {
        val node = findInput() ?: return false
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val old = try { cm.primaryClip } catch (_: Exception) { null }
        cm.setPrimaryClip(ClipData.newPlainText("senofo", text))
        var ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (!ok) ok = setText(node, text)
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
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
        for (w in windows) {
            if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            w.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
        }
        return null
    }
}
