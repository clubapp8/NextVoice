package com.nextvoice

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class SwipeService : AccessibilityService() {
    companion object { var instance: SwipeService? = null }

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    /** next=true -> swipe up (next video), false -> swipe down (previous). */
    fun swipe(next: Boolean) {
        val frac = getSharedPreferences("p", MODE_PRIVATE).getFloat("swipe", 0.5f)
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val a = m.heightPixels * (0.5f + frac / 2f)
        val b = m.heightPixels * (0.5f - frac / 2f)
        val p = Path()
        if (next) { p.moveTo(x, a); p.lineTo(x, b) } else { p.moveTo(x, b); p.lineTo(x, a) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 220))
            .build()
        dispatchGesture(g, null, null)
    }
}
