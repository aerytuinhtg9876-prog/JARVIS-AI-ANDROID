package com.hisaab.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/** Accessibility integration scaffold. Automated sending is intentionally not activated yet. */
class HisaabWhatsAppService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // TODO: Implement a user-visible, consent-based WhatsApp send queue and timeout handling.
    }
    override fun onInterrupt() = Unit
}
