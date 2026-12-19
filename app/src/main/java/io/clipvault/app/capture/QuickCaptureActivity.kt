package io.clipvault.app.capture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.clipvault.app.ClipVaultApp
import io.clipvault.app.MainActivity
import io.clipvault.app.data.repo.CaptureOutcome
import io.clipvault.app.security.CopyResult
import io.clipvault.app.ui.components.formatRelativeTime
import io.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Translucent Android 17-compliant Quick Capture & Instant History Sheet.
 * Because Android 10-17 only allows reading system clipboard when a window has focus,
 * this activity reads clipboard inside `onWindowFocusChanged(true)`:
 *  - `showOverlay = false`: captures silently, shows a brief Toast, and finishes immediately.
 *  - `showOverlay = true`: captures latest clipboard AND shows an instant search & tap-to-copy sheet over current app.
 */
class QuickCaptureActivity : FragmentActivity() {

    private var hasCapturedThisSession = false
    private var showOverlay: Boolean = true
    private var lastCaptureBanner by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        showOverlay = when (intent?.action) {
            ACTION_QUICK_CAPTURE -> false
            ACTION_QUICK_OVERLAY -> true
            else -> intent?.getBooleanExtra(EXTRA_SHOW_OVERLAY, true) ?: true
        }

        val container = (application as ClipVaultApp).container
        if (!showOverlay) {
            // Minimal transparent surface while waiting for window focus
            setContent { Box(Modifier.fillMaxSize()) }
            return
        }

        setContent {
            val settings by container.preferences.settingsFlow.collectAsState(
                initial = io.clipvault.app.data.prefs.UserSettings()
            )
            ClipVaultTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentPreset = settings.accentPreset
            ) {
                QuickOverlaySheet(
                    banner = lastCaptureBanner,
                    onManualCapture = {
                        triggerClipboardCapture(
                            finishAfter = false,
                            showToastIfEmpty = true,
                            forceCapture = true
                        )
                    },
                    onOpenFullApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                        )
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !hasCapturedThisSession) {
            hasCapturedThisSession = true
            triggerClipboardCapture(
                finishAfter = !showOverlay,
                showToastIfEmpty = !showOverlay,
                forceCapture = false
            )
        }
    }

    private fun triggerClipboardCapture(
        finishAfter: Boolean,
        showToastIfEmpty: Boolean,
        forceCapture: Boolean
    ) {
        val container = (application as ClipVaultApp).container
        lifecycleScope.launch {
            val text = container.clipboardHelper.readCurrentText()
            if (text.isNullOrBlank()) {
                if (showToastIfEmpty) {
                    Toast.makeText(this@QuickCaptureActivity, "剪贴板为空或暂无新内容", Toast.LENGTH_SHORT).show()
                }
                if (finishAfter) finish()
                return@launch
            }
            val clipHash = io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(text)
            val persistedHash = container.preferences.settingsFlow.first().lastSeenClipboardHash
            if (!forceCapture && (
                    container.clipboardHelper.wasJustCopiedBySelf(text) ||
                        container.clipboardHelper.isSameAsProcessed(clipHash, persistedHash)
                    )
            ) {
                container.clipboardHelper.markClipboardHashProcessed(clipHash)
                if (finishAfter) finish()
                return@launch
            }
            container.clipboardHelper.markClipboardHashProcessed(clipHash)
            container.preferences.setLastSeenClipboardHash(clipHash)

            val res = container.repository.captureText(rawText = text, sourceApp = "QuickCapture")
            val msg = when (res.outcome) {
                CaptureOutcome.SAVED_NEW -> "已自动抓取：${res.preview.replace('\n', ' ').take(28)}"
                CaptureOutcome.MOVED_EXISTING_TO_TOP -> "已在剪藏库中，已置为最新"
                CaptureOutcome.EMPTY_IGNORED -> null
            }
            if (msg != null) {
                lastCaptureBanner = msg
                if (finishAfter) {
                    Toast.makeText(this@QuickCaptureActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
            if (finishAfter) finish()
        }
    }

    @Composable
    private fun QuickOverlaySheet(
        banner: String?,
        onManualCapture: () -> Unit,
        onOpenFullApp: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val container = (application as ClipVaultApp).container
        val scope = rememberCoroutineScope()
        var query by remember { mutableStateOf("") }
        val clips by remember(query) {
            container.repository.observeQuickOverlayClips(query)
        }.collectAsState(initial = emptyList())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.76f)
                    .imePadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "剪藏速查",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onOpenFullApp) {
                            Icon(Icons.Filled.OpenInFull, contentDescription = "打开主应用")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭")
                        }
                    }

                    if (!banner.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            placeholder = { Text("速查普通清单（私密清单已隐藏）...") },
                            leadingIcon = { Icon(Icons.Filled.Search, null) }
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = onManualCapture) {
                            Icon(Icons.Filled.ContentPasteGo, null, Modifier.size(18.dp))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(clips, key = { it.id }) { clip ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            val text = container.repository.loadClipText(clip.id)
                                            if (text != null) {
                                                when (container.clipboardHelper.copyText(text, clip.title ?: "ClipVault")) {
                                                    is CopyResult.Copied -> {
                                                        container.preferences.setLastSeenClipboardHash(
                                                            io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(text)
                                                        )
                                                        Toast.makeText(this@QuickCaptureActivity, "已复制，可直接粘贴", Toast.LENGTH_SHORT).show()
                                                        finish()
                                                    }
                                                    is CopyResult.Oversized -> {
                                                        Toast.makeText(this@QuickCaptureActivity, "超长文本超过系统剪贴板限制，请打开主应用分享", Toast.LENGTH_LONG).show()
                                                    }
                                                    is CopyResult.Failed -> {
                                                        Toast.makeText(this@QuickCaptureActivity, "复制失败", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = clip.listName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = formatRelativeTime(clip.updatedAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!clip.title.isNullOrBlank()) {
                                            Text(
                                                text = clip.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = clip.preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = "复制",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_QUICK_CAPTURE = "io.clipvault.app.ACTION_QUICK_CAPTURE"
        const val ACTION_QUICK_OVERLAY = "io.clipvault.app.ACTION_QUICK_OVERLAY"
        const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"

        fun buildIntent(context: Context, showOverlay: Boolean): Intent {
            return Intent(context, QuickCaptureActivity::class.java).apply {
                action = if (showOverlay) ACTION_QUICK_OVERLAY else ACTION_QUICK_CAPTURE
                putExtra(EXTRA_SHOW_OVERLAY, showOverlay)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            }
        }
    }
}
