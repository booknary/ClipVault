package io.clipvault.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.clipvault.app.data.db.ListWithCount
import io.clipvault.app.data.importexport.ClipTextUtils
import io.clipvault.app.data.repo.FullClipDetail
import io.clipvault.app.ui.components.formatCharCount
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipEditorScreen(
    clipId: Long?,
    initialListId: Long,
    lists: List<ListWithCount>,
    loadClip: suspend (Long) -> FullClipDetail?,
    loadChunk: suspend (Long, Int) -> String?,
    expandTemplate: (String) -> String,
    onSave: (Long?, Long, String?, String, Boolean, Boolean, String) -> Unit,
    onCopyText: (String, Boolean) -> Unit,
    onShareText: (String?, String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember(clipId) { mutableStateOf(clipId != null) }
    var loadedDetail by remember(clipId) { mutableStateOf<FullClipDetail?>(null) }

    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var selectedListId by remember { mutableStateOf(initialListId) }
    var isPinned by remember { mutableStateOf(false) }
    var isFavorite by remember { mutableStateOf(false) }
    var tagsCsv by remember { mutableStateOf("") }

    var isHugeChunkedMode by remember { mutableStateOf(false) }
    var currentChunkIndex by remember { mutableIntStateOf(0) }
    var totalChunks by remember { mutableIntStateOf(1) }
    var currentChunkText by remember { mutableStateOf("") }

    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    fun pushContentEdit(newContent: String) {
        if (newContent != content) {
            if (undoStack.size > 40) undoStack.removeAt(0)
            undoStack.add(content)
            redoStack.clear()
            content = newContent
        }
    }

    LaunchedEffect(clipId) {
        if (clipId != null) {
            isLoading = true
            val detail = loadClip(clipId)
            loadedDetail = detail
            if (detail != null) {
                title = detail.entity.title.orEmpty()
                selectedListId = detail.entity.listId
                isPinned = detail.entity.isPinned
                isFavorite = detail.entity.isFavorite
                tagsCsv = detail.entity.tagsCsv
                if (detail.entity.isChunked) {
                    isHugeChunkedMode = true
                    totalChunks = detail.chunkCount.coerceAtLeast(1)
                    currentChunkIndex = 0
                    currentChunkText = loadChunk(clipId, 0).orEmpty()
                } else {
                    isHugeChunkedMode = false
                    content = detail.fullContent
                }
            }
            isLoading = false
        }
    }

    val currentList = lists.firstOrNull { it.id == selectedListId }
    var listMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            // Spacious TopAppBar with max 2 right actions so title NEVER gets crushed or overlapped!
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            clipId == null -> "新建剪藏"
                            isHugeChunkedMode -> "超长文档"
                            else -> "编辑剪藏"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val textToShare = if (isHugeChunkedMode) {
                                loadedDetail?.fullContent.orEmpty()
                            } else {
                                content
                            }
                            onShareText(title.ifBlank { null }, textToShare)
                        }
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "分享")
                    }
                    FilledTonalButton(
                        enabled = isHugeChunkedMode || content.isNotBlank() || title.isNotBlank(),
                        onClick = {
                            val finalContent = if (isHugeChunkedMode) {
                                loadedDetail?.fullContent.orEmpty()
                            } else {
                                content
                            }
                            onSave(
                                clipId,
                                selectedListId,
                                title.ifBlank { null },
                                finalContent,
                                isPinned,
                                isFavorite,
                                tagsCsv
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text("保存", maxLines = 1, softWrap = false)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Dedicated secondary action bar (Pin / Favorite / Undo / Redo / Copy) - clean & overlap-free!
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    FilterChip(
                        selected = isPinned,
                        onClick = { isPinned = !isPinned },
                        leadingIcon = {
                            Icon(
                                if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                null,
                                Modifier.size(16.dp)
                            )
                        },
                        label = { Text("置顶", maxLines = 1, softWrap = false) }
                    )
                }
                item {
                    FilterChip(
                        selected = isFavorite,
                        onClick = { isFavorite = !isFavorite },
                        leadingIcon = {
                            Icon(
                                if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                null,
                                tint = if (isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("收藏", maxLines = 1, softWrap = false) }
                    )
                }
                if (!isHugeChunkedMode) {
                    item {
                        AssistChip(
                            enabled = undoStack.isNotEmpty(),
                            onClick = {
                                val prev = undoStack.removeAt(undoStack.lastIndex)
                                redoStack.add(content)
                                content = prev
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(16.dp)) },
                            label = { Text("撤销", maxLines = 1, softWrap = false) }
                        )
                    }
                    item {
                        AssistChip(
                            enabled = redoStack.isNotEmpty(),
                            onClick = {
                                val next = redoStack.removeAt(redoStack.lastIndex)
                                undoStack.add(content)
                                content = next
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, null, Modifier.size(16.dp)) },
                            label = { Text("重做", maxLines = 1, softWrap = false) }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { onCopyText(content, currentList?.isLocked == true) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp)) },
                            label = { Text("复制全文", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Target List Selector
                ExposedDropdownMenuBox(
                    expanded = listMenuExpanded,
                    onExpandedChange = { listMenuExpanded = !listMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = currentList?.let {
                            if (it.isLocked) "🔒 ${it.name}" else it.name
                        } ?: "Clipboard",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("所属分类清单") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        shape = RoundedCornerShape(14.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = listMenuExpanded,
                        onDismissRequest = { listMenuExpanded = false }
                    ) {
                        lists.forEach { list ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (list.isLocked) "🔒 ${list.name} (${list.itemCount})" else "${list.name} (${list.itemCount})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    selectedListId = list.id
                                    listMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Title input
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("自定义标题（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                // Tags input
                OutlinedTextField(
                    value = tagsCsv,
                    onValueChange = { tagsCsv = it },
                    label = { Text("标签（逗号分隔，可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                if (isHugeChunkedMode) {
                    val totalChars = loadedDetail?.entity?.charCount ?: 0
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "超大长文分段保护模式（共 ${formatCharCount(totalChars)}，分 $totalChunks 段）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "为保证 120Hz 流畅且规避系统剪贴板 1 MB 限制，已启用分段阅读。你可一键分享为完整 .txt 文件，或分段复制。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        onShareText(title.ifBlank { null }, loadedDetail?.fullContent.orEmpty())
                                    }
                                ) {
                                    Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("分享 .txt", maxLines = 1, softWrap = false)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        onCopyText(currentChunkText, currentList?.isLocked == true)
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("复制本段", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilledTonalButton(
                            enabled = currentChunkIndex > 0,
                            onClick = {
                                val target = (currentChunkIndex - 1).coerceAtLeast(0)
                                scope.launch {
                                    currentChunkIndex = target
                                    currentChunkText = clipId?.let { loadChunk(it, target) }.orEmpty()
                                }
                            }
                        ) {
                            Icon(Icons.Filled.ChevronLeft, null)
                            Text("上一段", maxLines = 1, softWrap = false)
                        }

                        Text(
                            text = "${currentChunkIndex + 1} / $totalChunks",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            softWrap = false
                        )

                        FilledTonalButton(
                            enabled = currentChunkIndex < totalChunks - 1,
                            onClick = {
                                val target = (currentChunkIndex + 1).coerceAtMost(totalChunks - 1)
                                scope.launch {
                                    currentChunkIndex = target
                                    currentChunkText = clipId?.let { loadChunk(it, target) }.orEmpty()
                                }
                            }
                        ) {
                            Text("下一段", maxLines = 1, softWrap = false)
                            Icon(Icons.Filled.ChevronRight, null)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = currentChunkText,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    // Text utility & template chips
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = { pushContentEdit(content + expandTemplate("{{date}}")) },
                                label = { Text("+ 日期", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { pushContentEdit(content + expandTemplate("{{datetime}}")) },
                                label = { Text("+ 日期时间", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { pushContentEdit(content.trim()) },
                                label = { Text("去首尾空白", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    val cleaned = content.lines().filter { it.isNotBlank() }.joinToString("\n")
                                    pushContentEdit(cleaned)
                                },
                                label = { Text("去空行", maxLines = 1, softWrap = false) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    val deduped = content.lines().distinct().joinToString("\n")
                                    pushContentEdit(deduped)
                                },
                                label = { Text("按行去重", maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = content,
                        onValueChange = { pushContentEdit(it) },
                        label = { Text("剪藏正文") },
                        minLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (ClipTextUtils.detectContentType(content).name == "CODE") {
                                FontFamily.Monospace
                            } else {
                                FontFamily.Default
                            }
                        )
                    )

                    val df = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                    val lines = ClipTextUtils.countLines(content)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${content.length} 字符 · $lines 行",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        loadedDetail?.entity?.let { e ->
                            Text(
                                text = "创建 ${df.format(Date(e.createdAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
