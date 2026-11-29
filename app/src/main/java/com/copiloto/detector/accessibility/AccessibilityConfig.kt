package com.copiloto.detector.accessibility

import android.view.accessibility.AccessibilityEvent

object AccessibilityConfig {
    const val DEFAULT_UBER_DRIVER_PACKAGE = "com.ubercab.driver"

    // Known Uber Driver package identifiers; extensible via settings
    val KNOWN_UBER_PACKAGES = setOf(
        "com.ubercab.driver"
    )

    const val MAX_TREE_DEPTH = 14
    const val MAX_NODES_EXAMINED = 160
    const val MIN_PROCESSING_INTERVAL_MS = 100L

    val MONITORED_EVENT_TYPES = setOf(
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
        AccessibilityEvent.TYPE_VIEW_SCROLLED,
        AccessibilityEvent.TYPE_WINDOWS_CHANGED
    )

    fun matchesMonitoredPackage(eventPackage: String?, configuredTargetPackage: String): Boolean {
        if (eventPackage.isNullOrBlank()) return false
        val trimmedTarget = configuredTargetPackage.trim()
        return eventPackage == trimmedTarget ||
            (trimmedTarget == DEFAULT_UBER_DRIVER_PACKAGE && eventPackage in KNOWN_UBER_PACKAGES)
    }

    fun eventTypeToName(eventType: Int): String {
        return when (eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "WINDOW_STATE_CHANGED"
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "WINDOW_CONTENT_CHANGED"
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "VIEW_TEXT_CHANGED"
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> "VIEW_SCROLLED"
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> "WINDOWS_CHANGED"
            else -> "EVENT_TYPE_$eventType"
        }
    }
}
