package io.clipvault.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedFilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.clipvault.app.data.db.ClipSummary
import io.clipvault.app.data.db.ContentType
import io.clipvault.app.data.db.ListWithCount
import io.clipvault.app.ui.FilterState
import io.clipvault.app.ui.components.ClipCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    lists: List<ListWithCount>,
    clips: List<ClipSummary>,
    filter: FilterState,
    selectedIds: Set<Long>,
    isVaultUnlocked: Boolean,
    compactCards: Boolean,
    activeCount: Int,
    onQueryChange: (String) -> Unit,
    onSelectList: (Long?) -> Unit,
    onToggleOnlyPinned: () -> Unit,
    onToggleOnlyFavorites: () -> Unit,
    onToggleContentType: (ContentType) -> Unit,
    onCaptureClipboard: () -> Unit,
    onNewClip: (Long) -> Unit,
    onOpenClip: (ClipSummary) -> Unit,
    onCopyClip: (ClipSummary) -> Unit,
    onTogglePin: (ClipSummary) -> Unit,
    onToggleFavorite: (ClipSummary) -> Unit,
    onDuplicateClip: (Long) -> Unit,
    onShareClip: (ClipSummary) -> Unit,
    onSmartAction: (ClipSummary) -> Unit,
    onDeleteClips: (List<Long>) -> Unit,
    onMoveClips: (List<Long>, Long) -> Unit,
    onMergeSelected: (Long, String, String?) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestUnlockVault: () -> Unit,
    onLockVaultNow: () -> Unit,
    onGoImport: () -> Unit
) {
    var moveTargetClipIds by remember { mutableStateOf<List<Long>?>(null) }
    var showMergeDialog by remember { mutableStateOf(false) }

    val selectedList = remember(lists, filter.selectedListId) {
        lists.firstOrNull { it.id == filter.selectedListId }
    }
    val inSelectionMode = selectedIds.isNotEmpty()
    val viewingLockedList = selectedList?.isLocked == true && !isVaultUnlocked

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Selection TopBar or Modern Pill Search Header (handles statusBars cleanly without double padding!)
            if (inSelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = "已选 ${selectedIds.size} 项",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = "取消选择")
                        }
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Filled.SelectAll, contentDescription = "全选")
                        }
                        if (selectedIds.size >= 2) {
                            IconButton(onClick = { showMergeDialog = true }) {
                                Icon(Icons.Filled.Merge, contentDescription = "合并选中")
                            }
                        }
                        IconButton(onClick = { moveTargetClipIds = selectedIds.toList() }) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "批量移动")
                        }
                        IconButton(onClick = { onDeleteClips(selectedIds.toList()) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "批量删除",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Custom Material 3 Pill Search Bar: zero label/placeholder clipping at any font scale!
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "搜索",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (filter.query.isEmpty()) {
                                    Text(
                                        text = "检索 $activeCount 条剪藏...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = filter.query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (filter.query.isNotEmpty()) {
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "清空",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (isVaultUnlocked) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        IconButton(
                            onClick = {
                                if (isVaultUnlocked) onLockVaultNow() else onRequestUnlockVault()
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = if (isVaultUnlocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                contentDescription = if (isVaultUnlocked) "立即锁定私密清单" else "解锁私密清单",
                                tint = if (isVaultUnlocked) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Horizontal Scrollable List Pills (single-line, zero wrapping overlap!)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "all_lists") {
                    FilterChip(
                        selected = filter.selectedListId == null,
                        onClick = { onSelectList(null) },
                        label = {
                            Text(
                                text = "全部 ($activeCount)",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
                items(lists, key = { it.id }) { list ->
                    FilterChip(
                        selected = filter.selectedListId == list.id,
                        onClick = { onSelectList(list.id) },
                        leadingIcon = if (list.isLocked) {
                            {
                                Icon(
                                    imageVector = if (isVaultUnlocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                text = "${list.name} ${list.itemCount}",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            // Quick Smart Filter Chips Row
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    ElevatedFilterChip(
                        selected = filter.onlyPinned,
                        onClick = onToggleOnlyPinned,
                        leadingIcon = { Icon(Icons.Filled.PushPin, null, Modifier.size(15.dp)) },
                        label = { Text("置顶", maxLines = 1, softWrap = false) }
                    )
                }
                item {
                    ElevatedFilterChip(
                        selected = filter.onlyFavorites,
                        onClick = onToggleOnlyFavorites,
                        leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(15.dp)) },
                        label = { Text("收藏", maxLines = 1, softWrap = false) }
                    )
                }
                items(listOf(ContentType.URL, ContentType.PHONE, ContentType.CODE, ContentType.EMAIL)) { type ->
                    ElevatedFilterChip(
                        selected = filter.contentType == type,
                        onClick = { onToggleContentType(type) },
                        label = { Text(type.label, maxLines = 1, softWrap = false) }
                    )
                }
            }

            // Vault Locked Banner when entering a locked list
            if (viewingLockedList) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "「${selectedList?.name}」已开启私密保护",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "包含 ${selectedList?.itemCount ?: 0} 条敏感记录，需验证生物识别或锁屏密码后方可查看与搜索。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onRequestUnlockVault) {
                            Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("立即解锁查看")
                        }
                    }
                }
            } else if (clips.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (activeCount == 0) "欢迎使用 ClipVault" else "没有找到匹配的条目",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (activeCount == 0) {
                                "你可以一键导入从 Clipper+ 提取的迁移包，或直接导入原版 Clipper2.sqlite3 数据库。"
                            } else {
                                "尝试切换分类清单或清空搜索关键词。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (activeCount == 0) {
                            Spacer(Modifier.height(18.dp))
                            Button(onClick = onGoImport) {
                                Text("前往导入 Clipper+ 数据")
                            }
                            Spacer(Modifier.height(10.dp))
                            FilledTonalButton(onClick = onCaptureClipboard) {
                                Icon(Icons.Filled.ContentPasteGo, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("抓取当前系统剪贴板")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 136.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(clips, key = { it.id }) { clip ->
                        val masked = clip.listIsLocked && !isVaultUnlocked
                        val selected = clip.id in selectedIds
                        ClipCard(
                            clip = clip,
                            query = filter.query,
                            isMasked = masked,
                            isSelected = selected,
                            inSelectionMode = inSelectionMode,
                            compact = compactCards,
                            showListBadge = filter.selectedListId == null,
                            onClick = {
                                if (inSelectionMode) {
                                    onToggleSelection(clip.id)
                                } else if (masked) {
                                    onRequestUnlockVault()
                                } else {
                                    onOpenClip(clip)
                                }
                            },
                            onLongClick = {
                                if (!masked) onToggleSelection(clip.id) else onRequestUnlockVault()
                            },
                            onCopy = {
                                if (masked) onRequestUnlockVault() else onCopyClip(clip)
                            },
                            onEdit = {
                                if (masked) onRequestUnlockVault() else onOpenClip(clip)
                            },
                            onTogglePin = { onTogglePin(clip) },
                            onToggleFavorite = { onToggleFavorite(clip) },
                            onMove = { moveTargetClipIds = listOf(clip.id) },
                            onDuplicate = { onDuplicateClip(clip.id) },
                            onShare = { if (masked) onRequestUnlockVault() else onShareClip(clip) },
                            onDelete = { onDeleteClips(listOf(clip.id)) },
                            onSmartAction = onSmartAction
                        )
                    }
                }
            }
        }

        // Dual FAB: Quick Paste Capture + New Clip
        AnimatedVisibility(
            visible = !inSelectionMode,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = onCaptureClipboard,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Filled.ContentPasteGo, contentDescription = "抓取当前剪贴板")
                }
                ExtendedFloatingActionButton(
                    onClick = {
                        val defaultTarget = filter.selectedListId
                            ?: lists.firstOrNull { it.isClipboard }?.id
                            ?: lists.firstOrNull()?.id
                            ?: 1L
                        onNewClip(defaultTarget)
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("新建") }
                )
            }
        }
    }

    // Move to List Dialog
    moveTargetClipIds?.let { idsToMove ->
        var chosenListId by remember(idsToMove) {
            mutableStateOf(lists.firstOrNull()?.id ?: 1L)
        }
        AlertDialog(
            onDismissRequest = { moveTargetClipIds = null },
            title = { Text("移动 ${idsToMove.size} 条记录到清单") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(lists, key = { it.id }) { list ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = chosenListId == list.id,
                                onClick = { chosenListId = list.id }
                            )
                            Text(
                                text = if (list.isLocked) "🔒 ${list.name} (${list.itemCount})" else "${list.name} (${list.itemCount})",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onMoveClips(idsToMove, chosenListId)
                    moveTargetClipIds = null
                }) { Text("确认移动") }
            },
            dismissButton = {
                TextButton(onClick = { moveTargetClipIds = null }) { Text("取消") }
            }
        )
    }

    // Batch Merge Dialog
    if (showMergeDialog) {
        var title by remember { mutableStateOf("") }
        var sepIndex by remember { mutableStateOf(0) }
        val separators = listOf(
            "换行 (\\n)" to "\n",
            "空行分段 (\\n\\n)" to "\n\n",
            "分割线 (---)" to "\n---\n",
            "空格" to " ",
            "逗号 (, )" to ", "
        )
        val targetListId = filter.selectedListId ?: lists.firstOrNull { it.isClipboard }?.id ?: 1L
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text("合并已选的 ${selectedIds.size} 条记录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("合并后的标题（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("选择分隔符：", style = MaterialTheme.typography.labelMedium)
                    separators.forEachIndexed { index, (label, _) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = sepIndex == index, onClick = { sepIndex = index })
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onMergeSelected(targetListId, separators[sepIndex].second, title.ifBlank { null })
                    showMergeDialog = false
                }) { Text("合并生成新条目") }
            },
            dismissButton = {
                TextButton(onClick = { showMergeDialog = false }) { Text("取消") }
            }
        )
    }
}
