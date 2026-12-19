package io.clipvault.app.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.clipvault.app.BuildConfig
import io.clipvault.app.data.prefs.AccentPreset
import io.clipvault.app.data.prefs.ThemeMode
import io.clipvault.app.data.prefs.UserSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    trashCount: Int,
    activeCount: Int,
    listCount: Int,
    onOpenImportExport: () -> Unit,
    onOpenTrash: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAccentPreset: (AccentPreset) -> Unit,
    onSetCompactCards: (Boolean) -> Unit,
    onSetSecureScreenOnVault: (Boolean) -> Unit,
    onSetVaultAutoLockSeconds: (Int) -> Unit,
    onSetSensitiveAutoClearSeconds: (Int) -> Unit
) {
    // No nested Scaffold -> zero double WindowInsets!
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "设置",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingsNavCard(
                icon = Icons.Filled.ImportExport,
                title = "数据迁移与加密备份",
                subtitle = "导入迁移包 / Clipper2.sqlite3 / AES-256 备份 / Markdown 导出",
                onClick = onOpenImportExport
            )

            SettingsNavCard(
                icon = Icons.Filled.DeleteOutline,
                title = "回收站 ($trashCount)",
                subtitle = "误删条目自动保留 30 天，随时一键还原",
                onClick = onOpenTrash
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("外观与排版", style = MaterialTheme.typography.titleMedium)

                    Text("主题模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemeMode.entries) { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsToggleRow(
                            title = "Material You 动态取色",
                            subtitle = "跟随系统壁纸自动生成色彩主题",
                            checked = settings.dynamicColor,
                            onCheckedChange = onSetDynamicColor
                        )
                    }

                    if (!settings.dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        Text("精选主题色", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AccentPreset.entries) { preset ->
                                FilterChip(
                                    selected = settings.accentPreset == preset,
                                    onClick = { onSetAccentPreset(preset) },
                                    label = { Text(preset.label, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    SettingsToggleRow(
                        title = "紧凑卡片密度",
                        subtitle = "单屏展示更多条目预览",
                        checked = settings.compactCards,
                        onCheckedChange = onSetCompactCards
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("隐私与私密清单安全", style = MaterialTheme.typography.titleMedium)
                    }

                    SettingsToggleRow(
                        title = "查看私密清单时禁止截屏/录屏",
                        subtitle = "开启 FLAG_SECURE，防止截屏或任务预览泄露敏感内容",
                        checked = settings.secureScreenOnVault,
                        onCheckedChange = onSetSecureScreenOnVault
                    )

                    Text("私密清单解锁后自动重新上锁", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val lockOptions = listOf(0 to "离屏立即锁定", 60 to "1 分钟", 300 to "5 分钟", 900 to "15 分钟")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lockOptions) { (sec, label) ->
                            FilterChip(
                                selected = settings.vaultAutoLockSeconds == sec,
                                onClick = { onSetVaultAutoLockSeconds(sec) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    Text("复制私密条目后自动清空系统剪贴板", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val clearOptions = listOf(0 to "不自动清空", 30 to "30 秒", 45 to "45 秒", 90 to "90 秒")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(clearOptions) { (sec, label) ->
                            FilterChip(
                                selected = settings.sensitiveAutoClearSeconds == sec,
                                onClick = { onSetSensitiveAutoClearSeconds(sec) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ClipVault v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "当前设备：Android API ${Build.VERSION.SDK_INT} · ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "存储统计：$listCount 个清单 · $activeCount 条剪藏 · 纯本地零联网权限",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsNavCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
