package io.clipvault.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.clipvault.app.data.db.ListWithCount

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsManagerScreen(
    lists: List<ListWithCount>,
    onOpenList: (Long) -> Unit,
    onCreateList: (String, String, Long, Boolean) -> Unit,
    onUpdateList: (Long, String, String, Long, Boolean) -> Unit,
    onSwapOrder: (ListWithCount, ListWithCount) -> Unit,
    onDeleteList: (Long) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingList by remember { mutableStateOf<ListWithCount?>(null) }
    var deletingList by remember { mutableStateOf<ListWithCount?>(null) }
    var reorderMode by remember { mutableStateOf(false) }

    // No nested Scaffold -> zero double WindowInsets fighting with outer NavigationBar!
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Text(
                        text = "分类清单 (${lists.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    TextButton(onClick = { reorderMode = !reorderMode }) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (reorderMode) "完成" else "排序", maxLines = 1, softWrap = false)
                    }
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(lists, key = { _, item -> item.id }) { index, item ->
                    var menuExpanded by remember(item.id) { mutableStateOf(false) }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !reorderMode) { onOpenList(item.id) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    item.isClipboard -> MaterialTheme.colorScheme.primaryContainer
                                    item.isLocked -> MaterialTheme.colorScheme.tertiaryContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        item.isClipboard -> Icons.Filled.ContentPaste
                                        item.isLocked -> Icons.Filled.Lock
                                        else -> Icons.Filled.Folder
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        item.isClipboard -> MaterialTheme.colorScheme.onPrimaryContainer
                                        item.isLocked -> MaterialTheme.colorScheme.onTertiaryContainer
                                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append("${item.itemCount} 条")
                                        if (item.isClipboard) append(" · 默认剪贴板")
                                        if (item.isLocked) append(" · 私密锁定")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!item.isClipboard) {
                                Spacer(Modifier.width(6.dp))
                                if (reorderMode) {
                                    IconButton(
                                        enabled = index > 1,
                                        onClick = { onSwapOrder(item, lists[index - 1]) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Filled.ArrowUpward, "上移", Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        enabled = index < lists.lastIndex,
                                        onClick = { onSwapOrder(item, lists[index + 1]) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Filled.ArrowDownward, "下移", Modifier.size(20.dp))
                                    }
                                } else {
                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.MoreVert,
                                                contentDescription = "清单选项",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("重命名 / 设置") },
                                                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    editingList = item
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (item.isLocked) "关闭私密锁定" else "开启私密锁定") },
                                                leadingIcon = {
                                                    Icon(
                                                        if (item.isLocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                                        null
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    onUpdateList(
                                                        item.id,
                                                        item.name,
                                                        if (!item.isLocked) "lock" else "folder",
                                                        item.colorArgb,
                                                        !item.isLocked
                                                    )
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("删除清单", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Filled.DeleteOutline,
                                                        null,
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    deletingList = item
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = "新建清单")
        }
    }

    if (showCreateDialog) {
        ListEditDialog(
            title = "新建分类清单",
            initialName = "",
            initialLocked = false,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, locked ->
                onCreateList(name, if (locked) "lock" else "folder", 0L, locked)
                showCreateDialog = false
            }
        )
    }

    editingList?.let { target ->
        ListEditDialog(
            title = "编辑清单「${target.name}」",
            initialName = target.name,
            initialLocked = target.isLocked,
            onDismiss = { editingList = null },
            onConfirm = { name, locked ->
                onUpdateList(target.id, name, if (locked) "lock" else "folder", target.colorArgb, locked)
                editingList = null
            }
        )
    }

    deletingList?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingList = null },
            title = { Text("确认删除清单「${target.name}」？") },
            text = {
                Text("删除清单将会同时永久删除该清单下的 ${target.itemCount} 条记录，建议先导出备份或移动条目后再删除。")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteList(target.id)
                    deletingList = null
                }) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = { deletingList = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ListEditDialog(
    title: String,
    initialName: String,
    initialLocked: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var isLocked by remember { mutableStateOf(initialLocked) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("清单名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("私密清单保护", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "查看需指纹/锁屏验证，复制时系统弹窗自动打码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = isLocked, onCheckedChange = { isLocked = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), isLocked) }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
