package io.clipvault.app.capture

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import io.clipvault.app.ClipVaultApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Opt-in Accessibility helper service (disabled by default until explicitly enabled by user in Android Settings).
 * Does NOT request `canRetrieveWindowContent`; only listens for copy button clicks or copy toast hints
 * and invokes transparent `QuickCaptureActivity` (debounced) when enabled.
 */
class ClipVaultAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastTriggerMs = 0L

    private val copyHints = listOf("复制", "已复制", "拷贝", "copy", "copied")

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.packageName?.toString() == packageName) return

        val joined = buildString {
            event.text?.forEach { append(it).append(' ') }
            event.contentDescription?.let { append(it) }
        }.lowercase()

        if (joined.isBlank()) return
        val looksLikeCopy = copyHints.any { joined.contains(it) }
        if (!looksLikeCopy) return

        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 1_800L) return
        lastTriggerMs = now

        scope.launch {
            val app = application as? ClipVaultApp ?: return@launch
            val prefs = app.container.preferences.settingsFlow.first()
            if (!prefs.accessibilityAutoCapture) return@launch
            if (Settings.canDrawOverlays(this@ClipVaultAccessibilityService)) {
                startActivity(QuickCaptureActivity.buildIntent(this@ClipVaultAccessibilityService, showOverlay = false))
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val target = ComponentName(context, ClipVaultAccessibilityService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(target, ignoreCase = true) }
        }
    }
}
