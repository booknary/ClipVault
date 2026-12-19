package io.clipvault.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.clipvault.app.capture.ClipVaultAccessibilityService
import io.clipvault.app.capture.QuickCaptureActivity
import io.clipvault.app.data.prefs.UserSettings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaptureCenterScreen(
    settings: UserSettings,
    onTogglePersistentNotification: (Boolean) -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onToggleAdbLogcatWatcher: (Boolean) -> Unit,
    onToggleAccessibilityCapture: (Boolean) -> Unit,
    onToggleAutoCaptureOnAppOpen: (Boolean) -> Unit,
    onCopyCommand: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }

    val hasOverlayPerm = remember(refreshTick) { Settings.canDrawOverlays(context) }
    val hasNotificationPerm = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val hasReadLogsPerm = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
    }
    val isAccessibilityEnabled = remember(refreshTick) {
        ClipVaultAccessibilityService.isEnabled(context)
    }

    val pkg = context.packageName
    val adbCommands = buildString {
        appendLine("adb shell pm grant $pkg android.permission.READ_LOGS")
        appendLine("adb shell appops set $pkg SYSTEM_ALERT_WINDOW allow")
        appendLine("adb shell appops set $pkg READ_CLIPBOARD allow")
        append("adb shell am force-stop $pkg")
    }

    // No nested Scaffold -> zero double WindowInsets!
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "剪贴板捕获",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            actions = {
                IconButton(onClick = { refreshTick++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新权限状态")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Android 17 多通道捕获体系",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Android 10–17 默认禁止后台静默读取剪贴板。ClipVault 提供「零权限快捷通道」与「可选后台自动增强」，按需自由开启。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(QuickCaptureActivity.buildIntent(context, showOverlay = true))
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("立即体验悬浮速查面板", maxLines = 1, softWrap = false)
                    }
                }
            }

            CaptureSwitchCard(
                icon = Icons.Filled.DashboardCustomize,
                title = "打开 App 时自动读取剪贴板",
                subtitle = "检测到系统剪贴板有新内容时自动保存并去重；已删除条目不会反复回加。",
                checked = settings.autoCaptureOnAppOpen,
                onCheckedChange = onToggleAutoCaptureOnAppOpen
            )

            InfoStatusCard(
                icon = Icons.Filled.TextFields,
                title = "快捷磁贴 + 划词菜单 + 系统分享",
                subtitle = "• 下拉控制中心编辑磁贴，添加「剪藏速查」，随时一键抓取并呼出悬浮面板。\n• 任意 App 选中文字点击「存入 ClipVault」直存。\n• 任意 App 点击「分享 -> 存入 ClipVault」。",
                statusReady = true,
                statusText = "已就绪"
            )

            CaptureSwitchCard(
                icon = Icons.Filled.NotificationsActive,
                title = "常驻通知栏快捷入口",
                subtitle = "在通知栏保留「抓取剪贴板」与「速查历史」两个一键按钮，随时调用。",
                checked = settings.persistentNotification,
                onCheckedChange = { want ->
                    if (want && !hasNotificationPerm) {
                        onRequestNotificationPermission()
                    }
                    onTogglePersistentNotification(want)
                }
            )

            CaptureSwitchCard(
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                title = "侧边悬浮速查球",
                subtitle = if (hasOverlayPerm) {
                    "悬浮窗权限已授权。开启后屏幕边缘显示可拖拽半透明小球，轻点即可跨应用抓取与检索。"
                } else {
                    "需授予「显示在其他应用上层」权限后开启。"
                },
                checked = settings.floatingBubble && hasOverlayPerm,
                onCheckedChange = { want ->
                    if (want && !hasOverlayPerm) {
                        openOverlaySettings(context)
                    } else {
                        onToggleFloatingBubble(want)
                    }
                },
                actionText = if (!hasOverlayPerm) "前往授权悬浮窗" else null,
                onAction = { openOverlaySettings(context) }
            )

            CaptureSwitchCard(
                icon = Icons.Filled.AccessibilityNew,
                title = "无障碍复制感知助手（可选）",
                subtitle = if (isAccessibilityEnabled) {
                    "无障碍服务已激活。检测到复制按钮点击或提示时自动辅助捕获。"
                } else {
                    "默认关闭。开启后可在其他应用点“复制”时智能辅助捕获（不读取窗口内容，零联网）。"
                },
                checked = settings.accessibilityAutoCapture && isAccessibilityEnabled,
                onCheckedChange = { want ->
                    if (want && !isAccessibilityEnabled) {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } else {
                        onToggleAccessibilityCapture(want)
                    }
                },
                actionText = if (!isAccessibilityEnabled) "打开系统无障碍设置" else null,
                onAction = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "ADB 后台全自动监听增强",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.adbLogcatWatcher && hasReadLogsPerm,
                            enabled = hasReadLogsPerm,
                            onCheckedChange = onToggleAdbLogcatWatcher
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "无需 Root，通过电脑 ADB 或手机无线调试一次性执行下方命令后，ClipVault 可监听系统剪贴板写入日志并自动后台记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PermissionPill("READ_LOGS", hasReadLogsPerm)
                        PermissionPill("悬浮窗", hasOverlayPerm)
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = adbCommands,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = { onCopyCommand(adbCommands) }) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("复制 ADB 命令", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { refreshTick++ }) {
                            Text("重新检测权限", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )
    context.startActivity(intent)
}

@Composable
private fun PermissionPill(label: String, granted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (granted) "$label 已授权" else "$label 未授权",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CaptureSwitchCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(checked = checked, onCheckedChange = onCheckedChange)
            }
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onAction) { Text(actionText, maxLines = 1, softWrap = false) }
            }
        }
    }
}

@Composable
private fun InfoStatusCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusReady: Boolean,
    statusText: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (statusReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
