package io.clipvault.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.clipvault.app.data.db.ClipSummary
import io.clipvault.app.data.db.ContentType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClipCard(
    clip: ClipSummary,
    query: String,
    isMasked: Boolean,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    compact: Boolean,
    showListBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onSmartAction: ((ClipSummary) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val borderStroke = when {
        isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        clip.isPinned -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        else -> BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    val cleanPreview = remember(clip.preview) {
        clip.preview
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trimStart('\n', ' ', '\t')
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = borderStroke,
        tonalElevation = if (clip.isPinned) 2.dp else 0.5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = if (compact) 11.dp else 14.dp)
        ) {
            // Top metadata row: left badges strictly bounded in weight(1f) so timestamp NEVER overlaps!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "已选中",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    if (clip.isPinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = "置顶",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    if (clip.listIsLocked) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "私密清单",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    if (showListBadge) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = clip.listName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .widthIn(max = 110.dp)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    ContentTypeBadge(clip.parsedContentType, cleanPreview)

                    if (clip.isChunked) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "长文",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = formatRelativeTime(clip.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(Modifier.height(if (compact) 6.dp else 8.dp))

            // Title (if distinct from content)
            if (!clip.title.isNullOrBlank()) {
                Text(
                    text = if (isMasked) {
                        buildAnnotatedString { append("••••••（私密条目）") }
                    } else {
                        highlightText(
                            clip.title.trim(),
                            query,
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
            }

            // Content Preview
            val previewDisplay = if (isMasked) {
                "已开启私密保护 · 点击使用指纹或锁屏密码解锁查看"
            } else {
                cleanPreview.ifBlank { "(空白内容)" }
            }
            val isCode = !isMasked && clip.parsedContentType == ContentType.CODE
            Text(
                text = if (isMasked) {
                    buildAnnotatedString { append(previewDisplay) }
                } else {
                    highlightText(
                        previewDisplay,
                        query,
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer
                    )
                },
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = if (isCode) FontFamily.Monospace else FontFamily.Default
                ),
                color = if (isMasked) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                },
                maxLines = if (compact) 2 else 4,
                overflow = TextOverflow.Ellipsis
            )

            // Bottom action bar: stats strictly weight(1f) so action icons NEVER overlap!
            if (!inSelectionMode) {
                Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatCharCount(clip.charCount)} · ${clip.lineCount} 行",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(Modifier.width(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!isMasked && onSmartAction != null && clip.parsedContentType in setOf(
                                ContentType.URL,
                                ContentType.PHONE,
                                ContentType.EMAIL
                            )
                        ) {
                            IconButton(
                                onClick = { onSmartAction(clip) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = when (clip.parsedContentType) {
                                        ContentType.URL -> Icons.Filled.Link
                                        ContentType.PHONE -> Icons.Filled.Phone
                                        else -> Icons.Outlined.Email
                                    },
                                    contentDescription = "快捷打开",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (clip.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "收藏",
                                tint = if (clip.isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "复制",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "更多操作",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("编辑 / 查看全文") },
                                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = { menuExpanded = false; onEdit() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (clip.isPinned) "取消置顶" else "置顶") },
                                    leadingIcon = {
                                        Icon(if (clip.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, null)
                                    },
                                    onClick = { menuExpanded = false; onTogglePin() }
                                )
                                DropdownMenuItem(
                                    text = { Text("移动到其他清单") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
                                    onClick = { menuExpanded = false; onMove() }
                                )
                                DropdownMenuItem(
                                    text = { Text("创建副本") },
                                    leadingIcon = { Icon(Icons.Filled.FileCopy, null) },
                                    onClick = { menuExpanded = false; onDuplicate() }
                                )
                                DropdownMenuItem(
                                    text = { Text("分享") },
                                    leadingIcon = { Icon(Icons.Filled.Share, null) },
                                    onClick = { menuExpanded = false; onShare() }
                                )
                                DropdownMenuItem(
                                    text = { Text("移入回收站", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = { menuExpanded = false; onDelete() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentTypeBadge(type: ContentType, preview: String) {
    if (type == ContentType.TEXT) return
    val bg = MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (type) {
                ContentType.COLOR -> {
                    val parsed = parseHexColorOrNull(preview.trim())
                    if (parsed != null) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(parsed)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                }
                ContentType.CODE -> {
                    Icon(Icons.Outlined.Code, null, modifier = Modifier.size(12.dp), tint = fg)
                    Spacer(Modifier.width(3.dp))
                }
                ContentType.URL -> {
                    Icon(Icons.Filled.Link, null, modifier = Modifier.size(12.dp), tint = fg)
                    Spacer(Modifier.width(3.dp))
                }
                ContentType.PHONE -> {
                    Icon(Icons.Filled.Phone, null, modifier = Modifier.size(12.dp), tint = fg)
                    Spacer(Modifier.width(3.dp))
                }
                ContentType.EMAIL -> {
                    Icon(Icons.Outlined.Email, null, modifier = Modifier.size(12.dp), tint = fg)
                    Spacer(Modifier.width(3.dp))
                }
                else -> Unit
            }
            Text(
                text = type.label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun parseHexColorOrNull(hex: String): Color? {
    return try {
        val clean = hex.removePrefix("#")
        val argb = when (clean.length) {
            3 -> {
                val r = clean[0].toString().repeat(2)
                val g = clean[1].toString().repeat(2)
                val b = clean[2].toString().repeat(2)
                ("FF$r$g$b").toLong(16)
            }
            6 -> ("FF$clean").toLong(16)
            8 -> clean.toLong(16)
            else -> return null
        }
        Color(argb)
    } catch (_: Exception) {
        null
    }
}

fun highlightText(
    source: String,
    query: String,
    highlightBg: Color,
    highlightFg: Color
) = buildAnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) {
        append(source)
        return@buildAnnotatedString
    }
    var start = 0
    val lowerSource = source.lowercase()
    val lowerQ = q.lowercase()
    while (start < source.length) {
        val idx = lowerSource.indexOf(lowerQ, start)
        if (idx < 0) {
            append(source.substring(start))
            break
        }
        if (idx > start) append(source.substring(start, idx))
        withStyle(SpanStyle(background = highlightBg, color = highlightFg, fontWeight = FontWeight.SemiBold)) {
            append(source.substring(idx, idx + q.length))
        }
        start = idx + q.length
    }
}

fun formatCharCount(chars: Int): String = when {
    chars >= 10_000 -> String.format(Locale.getDefault(), "%.1f万字", chars / 10_000.0)
    else -> "${chars}字"
}

fun formatRelativeTime(timestampMs: Long): String {
    val diff = System.currentTimeMillis() - timestampMs
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L}分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L}小时前"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L}天前"
        else -> SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(timestampMs))
    }
}
