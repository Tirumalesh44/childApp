package com.example.childcontrol

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log

class WebBlockAccessibilityService : AccessibilityService() {

    private val blockedWords = listOf(
        "xxx",
        "pornhub",
        "xnxx",
        "xvideos",
        "redtube",
        "youporn",
        "spankbang",
        "ullu",
        "xhamster"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {

        if (event == null) return

        val packageName = event.packageName?.toString() ?: return

        // Only monitor Chrome
        if (packageName != "com.android.chrome") return

        // Only react to text changes (search typing)
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return
        }

        val texts = event.text ?: return

        for (t in texts) {

            val text = t.toString().lowercase().trim()

            // Ignore Chrome UI labels
            if (text.contains("incognito") ||
                text.contains("tab") ||
                text.contains("menu") ||
                text.contains("search") ||
                text.length < 4
            ) {
                continue
            }
            if (AppMonitorService.deviceLocked && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                AppMonitorService.deviceLocked = false
            }
            Log.d("ACCESS_TEXT", text)
            for (word in blockedWords) {
                Log.d("ACCESS_TEXT", text)

                if (text.contains(word) && !AppMonitorService.deviceLocked) {

                    Log.d("ACCESSIBILITY", "Blocked keyword detected: $word")

                    AppMonitorService.deviceLocked = true

                    val intent = Intent(Intent.ACTION_MAIN)
                    intent.addCategory(Intent.CATEGORY_HOME)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    startActivity(intent)

                    // Reset lock after cooldown
                    Handler(Looper.getMainLooper()).postDelayed({
                        AppMonitorService.deviceLocked = false
                        Log.d("ACCESSIBILITY", "Lock reset")
                    }, 6000)

                    return
                }
            }
        }
    }

    override fun onInterrupt() {}
}