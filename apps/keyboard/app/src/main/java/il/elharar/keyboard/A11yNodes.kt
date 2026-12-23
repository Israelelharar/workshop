package il.elharar.keyboard

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

/** One thing drawn on a canvas view that a screen reader can read and press. [rect] is in view coordinates. */
class A11yItem(
    val text: String, val rect: Rect, val clickable: Boolean = true, val longLabel: String? = null,
    /** On / off / not a switch. */
    val on: Boolean? = null, val heading: Boolean = false, val enabled: Boolean = true,
)

/** No virtual button. */
private const val NONE = -2

/**
 * Makes the parts of a hand-drawn view (strip, panels, emoji) visible to TalkBack as virtual buttons.
 * Everything here runs only while a screen reader is on.
 */
abstract class A11yNodes(private val host: View) : AccessibilityNodeProvider() {
    abstract fun items(): List<A11yItem>
    abstract fun press(index: Int, long: Boolean)
    /** Scroll one page; false when already at the end. */
    open fun scroll(forward: Boolean): Boolean = false
    open fun canScroll(forward: Boolean): Boolean = false
    /** Bring an item that is scrolled away into view. */
    open fun reveal(index: Int) {}

    private val am by lazy { host.context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
    private var focused = NONE
    private var hovered = NONE
    private val loc = IntArray(2)

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        val list = items()
        if (id == HOST_VIEW_ID) {
            @Suppress("DEPRECATION") val n = AccessibilityNodeInfo.obtain(host)
            host.onInitializeAccessibilityNodeInfo(n)
            for (i in list.indices) n.addChild(host, i)
            val f = canScroll(true); val b = canScroll(false)
            n.isScrollable = f || b
            if (f) n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            if (b) n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            return n
        }
        val it = list.getOrNull(id) ?: return null
        @Suppress("DEPRECATION") val n = AccessibilityNodeInfo.obtain(host, id)
        n.packageName = host.context.packageName
        n.className = if (it.clickable) "android.widget.Button" else "android.widget.TextView"
        n.setParent(host)
        n.text = it.text; n.contentDescription = it.text
        @Suppress("DEPRECATION") n.setBoundsInParent(it.rect)
        host.getLocationOnScreen(loc)
        n.setBoundsInScreen(Rect(it.rect).apply { offset(loc[0], loc[1]) })
        n.isVisibleToUser = host.isShown && Rect(0, 0, host.width, host.height).intersect(it.rect)
        n.isEnabled = it.enabled
        n.isFocusable = true
        if (it.on != null) {
            n.isSelected = it.on
            if (Build.VERSION.SDK_INT >= 30) n.stateDescription = if (it.on) "פעיל" else "כבוי"
        }
        if (it.heading && Build.VERSION.SDK_INT >= 28) n.isHeading = true
        if (it.clickable && it.enabled) { n.isClickable = true; n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK) }
        if (it.longLabel != null && it.enabled) {
            n.isLongClickable = true
            n.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, it.longLabel))
        }
        n.isAccessibilityFocused = focused == id
        n.addAction(if (focused == id) AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS else AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        return n
    }

    override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
        if (id == HOST_VIEW_ID) return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> scroll(true).also { if (it) changed() }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> scroll(false).also { if (it) changed() }
            else -> host.performAccessibilityAction(action, args)
        }
        if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) { // also for a button that is already gone
            if (focused != id) return false
            focused = NONE; send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
            return true
        }
        val it = items().getOrNull(id) ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                val old = focused; focused = id
                if (old != NONE) send(old, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                reveal(id); send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
            }
            AccessibilityNodeInfo.ACTION_CLICK -> { if (!it.clickable || !it.enabled) return false; send(id, AccessibilityEvent.TYPE_VIEW_CLICKED); press(id, false) }
            AccessibilityNodeInfo.ACTION_LONG_CLICK -> { if (it.longLabel == null || !it.enabled) return false; press(id, true) }
            else -> return false
        }
        return true
    }

    /** The view left the screen: nothing in it is focused when it comes back. */
    fun reset() { focused = NONE; hovered = NONE }

    /** The view shows different things now. */
    fun changed() {
        if (!am.isEnabled) return
        hovered = NONE
        if (focused >= items().size) focused = NONE
        host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    /** A finger exploring the screen: report what is under it. Call from dispatchHoverEvent. */
    fun hover(e: MotionEvent): Boolean {
        if (!am.isTouchExplorationEnabled) return false
        val now = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) NONE
            else items().indexOfLast { it.rect.contains(e.x.toInt(), e.y.toInt()) }
        if (now != hovered) {
            val old = hovered; hovered = now
            if (now != NONE) send(now, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            if (old != NONE) send(old, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        }
        return true
    }

    private fun send(id: Int, type: Int) {
        if (!am.isEnabled) return
        @Suppress("DEPRECATION") val ev = AccessibilityEvent.obtain(type)
        ev.setSource(host, id)
        ev.packageName = host.context.packageName
        ev.className = "android.widget.Button"
        items().getOrNull(id)?.let { ev.contentDescription = it.text }
        host.parent?.requestSendAccessibilityEvent(host, ev)
    }
}
