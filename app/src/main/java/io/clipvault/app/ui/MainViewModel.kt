package io.clipvault.app.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.clipvault.app.AppContainer
import io.clipvault.app.data.db.ClipListEntity
import io.clipvault.app.data.db.ClipSummary
import io.clipvault.app.data.db.ContentType
import io.clipvault.app.data.db.ListWithCount
import io.clipvault.app.data.importexport.ClipVaultJsonCodec
import io.clipvault.app.data.importexport.ClipperSqliteImporter
import io.clipvault.app.data.importexport.ImportSummary
import io.clipvault.app.data.importexport.MarkdownExporter
import io.clipvault.app.data.importexport.MigrationClipDto
import io.clipvault.app.data.importexport.VaultCryptoCodec
import io.clipvault.app.data.prefs.AccentPreset
import io.clipvault.app.data.prefs.ThemeMode
import io.clipvault.app.data.prefs.UserSettings
import io.clipvault.app.data.repo.CaptureOutcome
import io.clipvault.app.data.repo.FullClipDetail
import io.clipvault.app.security.CopyResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

data class FilterState(
    val query: String = "",
    val selectedListId: Long? = null, // null = All lists
    val onlyPinned: Boolean = false,
    val onlyFavorites: Boolean = false,
    val contentType: ContentType? = null
)

sealed class UiEvent {
    data class Snackbar(val message: String, val undoDeleteIds: List<Long>? = null) : UiEvent()
    data class OversizedCopyPrompt(val clipId: Long, val title: String?, val charCount: Int, val utf8Bytes: Int) : UiEvent()
    data class ImportFinished(val summary: ImportSummary) : UiEvent()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val prefs = container.preferences
    val vaultLock = container.vaultLockManager
    val clipboardHelper = container.clipboardHelper

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        UserSettings()
    )

    val lists: StateFlow<List<ListWithCount>> = repo.listsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val trashClips: StateFlow<List<ClipSummary>> = repo.trashFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val trashCount: StateFlow<Int> = repo.trashCountFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        0
    )

    val activeCount: StateFlow<Int> = repo.activeCountFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        0
    )

    private val _filter = MutableStateFlow(FilterState())
    val filter: StateFlow<FilterState> = _filter.asStateFlow()

    val isVaultUnlocked: StateFlow<Boolean> = vaultLock.isUnlocked

    val clips: StateFlow<List<ClipSummary>> = combine(_filter, isVaultUnlocked) { f, unlocked ->
        f to unlocked
    }.flatMapLatest { (f, unlocked) ->
        // Always include locked list items when explicitly viewing a list (UI masks/gates it) or when unlocked.
        // In global "All" view while locked, still show masked indicator or exclude locked depending on query:
        // Showing locked items masked in list view, and hiding locked items from unauthenticated global search protects privacy!
        val includeLocked = unlocked || (f.selectedListId != null && f.query.isBlank())
        repo.observeClips(
            query = f.query,
            listId = f.selectedListId,
            onlyPinned = f.onlyPinned,
            onlyFavorites = f.onlyFavorites,
            contentType = f.contentType,
            includeLocked = includeLocked
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyMessage = MutableStateFlow("")
    val busyMessage: StateFlow<String> = _busyMessage.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    fun updateQuery(q: String) {
        _filter.value = _filter.value.copy(query = q)
    }

    fun selectList(listId: Long?) {
        _filter.value = _filter.value.copy(selectedListId = listId)
        clearSelection()
    }

    fun toggleOnlyPinned() {
        _filter.value = _filter.value.copy(onlyPinned = !_filter.value.onlyPinned)
    }

    fun toggleOnlyFavorites() {
        _filter.value = _filter.value.copy(onlyFavorites = !_filter.value.onlyFavorites)
    }

    fun setContentTypeFilter(type: ContentType?) {
        _filter.value = _filter.value.copy(
            contentType = if (_filter.value.contentType == type) null else type
        )
    }

    fun toggleSelection(clipId: Long) {
        val current = _selectedIds.value
        _selectedIds.value = if (clipId in current) current - clipId else current + clipId
    }

    fun selectAllVisible() {
        _selectedIds.value = clips.value.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun captureCurrentClipboard(silentIfEmpty: Boolean = false) {
        viewModelScope.launch {
            val text = clipboardHelper.readCurrentText()
            if (text.isNullOrBlank()) {
                if (!silentIfEmpty) {
                    _events.emit(UiEvent.Snackbar("当前系统剪贴板为空或不可读"))
                }
                return@launch
            }

            val clipHash = io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(text)
            val persistedHash = prefs.settingsFlow.first().lastSeenClipboardHash

            // Auto-capture (e.g., onWindowFocusChanged): skip if this exact clipboard snapshot was
            // already processed, copied from ClipVault, edited, moved, or deleted!
            if (silentIfEmpty) {
                if (clipboardHelper.wasJustCopiedBySelf(text) ||
                    clipboardHelper.isSameAsProcessed(clipHash, persistedHash)
                ) {
                    clipboardHelper.markClipboardHashProcessed(clipHash)
                    return@launch
                }
            }

            // Record hash immediately BEFORE saving so rapid focus callbacks cannot race
            clipboardHelper.markClipboardHashProcessed(clipHash)
            prefs.setLastSeenClipboardHash(clipHash)

            val targetListId = if (silentIfEmpty) {
                // Auto-capture always routes to default Clipboard list unless user manually taps capture in a non-locked list
                null
            } else {
                _filter.value.selectedListId?.takeIf { id ->
                    lists.value.firstOrNull { it.id == id }?.isLocked != true
                }
            }
            val result = repo.captureText(rawText = text, targetListId = targetListId, sourceApp = "Clipboard")
            when (result.outcome) {
                CaptureOutcome.SAVED_NEW -> {
                    _events.emit(UiEvent.Snackbar("已抓取并保存到剪藏"))
                }
                CaptureOutcome.MOVED_EXISTING_TO_TOP -> {
                    if (!silentIfEmpty) _events.emit(UiEvent.Snackbar("该内容已存在，已更新至最新"))
                }
                CaptureOutcome.EMPTY_IGNORED -> Unit
            }
        }
    }

    fun copyClip(summary: ClipSummary) {
        viewModelScope.launch {
            val fullText = repo.loadClipText(summary.id)
            if (fullText == null) {
                _events.emit(UiEvent.Snackbar("读取条目内容失败"))
                return@launch
            }
            val autoClear = settings.value.sensitiveAutoClearSeconds
            when (val res = clipboardHelper.copyText(
                text = fullText,
                label = summary.title ?: "ClipVault",
                sensitive = summary.listIsLocked,
                autoClearSeconds = autoClear
            )) {
                is CopyResult.Copied -> {
                    prefs.setLastSeenClipboardHash(
                        io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(fullText)
                    )
                    val msg = if (res.sensitive && res.autoClearSeconds > 0) {
                        "已敏感复制（系统弹窗已打码，${res.autoClearSeconds}秒后自动清空）"
                    } else if (res.sensitive) {
                        "已敏感复制（系统弹窗已打码）"
                    } else {
                        "已复制到剪贴板"
                    }
                    _events.emit(UiEvent.Snackbar(msg))
                }
                is CopyResult.Oversized -> {
                    _events.emit(
                        UiEvent.OversizedCopyPrompt(
                            clipId = summary.id,
                            title = summary.title,
                            charCount = res.charCount,
                            utf8Bytes = res.utf8Bytes
                        )
                    )
                }
                is CopyResult.Failed -> {
                    _events.emit(UiEvent.Snackbar("复制失败：${res.reason}"))
                }
            }
        }
    }

    fun copyClipPrefix(clipId: Long) {
        viewModelScope.launch {
            val text = repo.loadClipText(clipId) ?: return@launch
            val prefix = text.take(io.clipvault.app.security.ClipboardHelper.PREVIEW_COPY_CHARS)
            clipboardHelper.copyText(prefix, label = "ClipVault Preview")
            _events.emit(UiEvent.Snackbar("已复制前 ${prefix.length} 字"))
        }
    }

    suspend fun loadFullClip(clipId: Long): FullClipDetail? = repo.loadFullClip(clipId)

    suspend fun loadClipChunk(clipId: Long, index: Int): String? = repo.loadClipChunk(clipId, index)

    suspend fun loadClipText(clipId: Long): String? = repo.loadClipText(clipId)

    fun saveClip(
        existingId: Long?,
        listId: Long,
        title: String?,
        content: String,
        isPinned: Boolean,
        isFavorite: Boolean,
        tagsCsv: String,
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repo.saveClip(
                existingId = existingId,
                listId = listId,
                title = title,
                content = content,
                isPinned = isPinned,
                isFavorite = isFavorite,
                tagsCsv = tagsCsv
            )
            _events.emit(UiEvent.Snackbar(if (existingId == null) "已保存新条目" else "已保存修改"))
            onSaved(id)
        }
    }

    fun togglePin(summary: ClipSummary) {
        viewModelScope.launch {
            repo.togglePinned(summary.id, !summary.isPinned)
        }
    }

    fun toggleFavorite(summary: ClipSummary) {
        viewModelScope.launch {
            repo.toggleFavorite(summary.id, !summary.isFavorite)
        }
    }

    fun duplicateClip(clipId: Long) {
        viewModelScope.launch {
            repo.duplicateClip(clipId)
            _events.emit(UiEvent.Snackbar("已创建副本"))
        }
    }

    fun softDeleteClips(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            suppressCurrentClipboardIfMatches(ids)
            repo.softDelete(ids)
            clearSelection()
            _events.emit(UiEvent.Snackbar("已移入回收站 (${ids.size} 条)", undoDeleteIds = ids))
        }
    }

    fun restoreClips(ids: List<Long>) {
        viewModelScope.launch {
            repo.restore(ids)
            _events.emit(UiEvent.Snackbar("已恢复 ${ids.size} 条记录"))
        }
    }

    fun restoreAllTrash() {
        viewModelScope.launch {
            repo.restoreAllTrash()
            _events.emit(UiEvent.Snackbar("已恢复回收站全部条目"))
        }
    }

    fun hardDeleteClips(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            suppressCurrentClipboardIfMatches(ids)
            repo.hardDelete(ids)
            _events.emit(UiEvent.Snackbar("已永久删除 ${ids.size} 条记录"))
        }
    }

    private suspend fun suppressCurrentClipboardIfMatches(deletedIds: List<Long>) {
        val currentClip = clipboardHelper.readCurrentText() ?: return
        val currentHash = io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(currentClip)
        val matched = deletedIds.any { id ->
            val text = repo.loadClipText(id)
            text != null && io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(text) == currentHash
        }
        if (matched) {
            clipboardHelper.markClipboardHashProcessed(currentHash)
            prefs.setLastSeenClipboardHash(currentHash)
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repo.emptyTrash()
            _events.emit(UiEvent.Snackbar("回收站已清空"))
        }
    }

    fun moveClips(ids: List<Long>, targetListId: Long) {
        viewModelScope.launch {
            repo.moveClips(ids, targetListId)
            clearSelection()
            val targetName = lists.value.firstOrNull { it.id == targetListId }?.name ?: "目标清单"
            _events.emit(UiEvent.Snackbar("已移动 ${ids.size} 条至「$targetName」"))
        }
    }

    fun mergeSelectedClips(targetListId: Long, separator: String, title: String?) {
        val ids = _selectedIds.value.toList()
        if (ids.size < 2) return
        viewModelScope.launch {
            repo.mergeClips(ids, targetListId, separator, title)
            clearSelection()
            _events.emit(UiEvent.Snackbar("已合并 ${ids.size} 条为新条目"))
        }
    }

    // --- Lists management ---

    fun createList(name: String, iconKey: String, colorArgb: Long, isLocked: Boolean) {
        viewModelScope.launch {
            repo.createList(name, iconKey, colorArgb, isLocked)
            _events.emit(UiEvent.Snackbar("已新建清单「$name」"))
        }
    }

    fun updateList(listId: Long, name: String, iconKey: String, colorArgb: Long, isLocked: Boolean) {
        viewModelScope.launch {
            val existing = repo.getListById(listId) ?: return@launch
            repo.updateList(
                existing.copy(
                    name = if (existing.isClipboard) existing.name else name.trim().ifEmpty { existing.name },
                    iconKey = iconKey,
                    colorArgb = colorArgb,
                    isLocked = if (existing.isClipboard) false else isLocked
                )
            )
            _events.emit(UiEvent.Snackbar("清单设置已更新"))
        }
    }

    fun swapListOrder(a: ListWithCount, b: ListWithCount) {
        viewModelScope.launch { repo.swapListOrder(a, b) }
    }

    fun deleteList(listId: Long) {
        viewModelScope.launch {
            if (_filter.value.selectedListId == listId) {
                _filter.value = _filter.value.copy(selectedListId = null)
            }
            repo.deleteList(listId)
            _events.emit(UiEvent.Snackbar("清单已删除"))
        }
    }

    // --- Import / Export ---

    fun importMigrationJson(context: Context, uri: Uri) {
        runBusyTask("正在导入 JSON 迁移包...") {
            val bundle = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { ClipVaultJsonCodec.parse(it) }
                    ?: throw IllegalArgumentException("无法读取所选 JSON 文件")
            }
            val summary = repo.importBundle(bundle, "JSON 迁移包")
            _events.emit(UiEvent.ImportFinished(summary))
        }
    }

    fun importLegacySqlite(context: Context, uri: Uri) {
        runBusyTask("正在安全解析 Clipper2.sqlite3（含超长文本分块）...") {
            val bundle = withContext(Dispatchers.IO) {
                ClipperSqliteImporter.parseFromUri(context, uri)
            }
            val summary = repo.importBundle(bundle, "原版 Clipper2.sqlite3")
            _events.emit(UiEvent.ImportFinished(summary))
        }
    }

    fun importEncryptedBackup(context: Context, uri: Uri, password: String) {
        runBusyTask("正在解密并导入加密备份...") {
            val bundle = withContext(Dispatchers.IO) {
                val jsonBytes = context.contentResolver.openInputStream(uri)?.use {
                    VaultCryptoCodec.decryptStreamToJsonBytes(it, password)
                } ?: throw IllegalArgumentException("无法读取备份文件")
                ClipVaultJsonCodec.parse(ByteArrayInputStream(jsonBytes))
            }
            val summary = repo.importBundle(bundle, "加密备份 (.clipvault)")
            _events.emit(UiEvent.ImportFinished(summary))
        }
    }

    fun exportPlainJson(context: Context, uri: Uri) {
        runBusyTask("正在导出 JSON 备份...") {
            val count = withContext(Dispatchers.IO) {
                val (exportLists, clipIds) = repo.buildExportListsAndClipIds()
                val dtos = clipIds.mapNotNull { repo.loadClipDtoForExport(it) }
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    ClipVaultJsonCodec.writeBlocking(os, exportLists, dtos.asSequence())
                } ?: throw IllegalArgumentException("无法写入目标文件")
            }
            _events.emit(UiEvent.Snackbar("已导出 JSON 备份（共 $count 条）"))
        }
    }

    fun exportEncryptedBackup(context: Context, uri: Uri, password: String) {
        runBusyTask("正在使用 AES-256-GCM 加密导出...") {
            val count = withContext(Dispatchers.IO) {
                val (exportLists, clipIds) = repo.buildExportListsAndClipIds()
                val dtos = clipIds.mapNotNull { repo.loadClipDtoForExport(it) }
                val jsonBaos = ByteArrayOutputStream()
                val written = ClipVaultJsonCodec.writeBlocking(jsonBaos, exportLists, dtos.asSequence())
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    VaultCryptoCodec.encryptJsonToStream(jsonBaos.toByteArray(), password, os)
                } ?: throw IllegalArgumentException("无法写入加密备份文件")
                written
            }
            _events.emit(UiEvent.Snackbar("已生成 AES-256 加密备份（共 $count 条）"))
        }
    }

    fun exportMarkdown(context: Context, uri: Uri) {
        runBusyTask("正在导出 Markdown 归档...") {
            val count = withContext(Dispatchers.IO) {
                val (exportLists, clipIds) = repo.buildExportListsAndClipIds()
                val byList = HashMap<Long, MutableList<MigrationClipDto>>()
                var total = 0
                for (id in clipIds) {
                    val dto = repo.loadClipDtoForExport(id) ?: continue
                    byList.getOrPut(dto.listLegacyId) { mutableListOf() }.add(dto)
                    total++
                }
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    MarkdownExporter.export(os, exportLists, byList)
                } ?: throw IllegalArgumentException("无法写入 Markdown 文件")
                total
            }
            _events.emit(UiEvent.Snackbar("已导出 Markdown 归档（共 $count 条）"))
        }
    }

    // --- Settings mutators ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefs.setDynamicColor(enabled) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { prefs.setAccentPreset(preset) }
    fun setVaultAutoLockSeconds(sec: Int) = viewModelScope.launch { prefs.setVaultAutoLockSeconds(sec) }
    fun setSecureScreenOnVault(enabled: Boolean) = viewModelScope.launch { prefs.setSecureScreenOnVault(enabled) }
    fun setSensitiveAutoClearSeconds(sec: Int) = viewModelScope.launch { prefs.setSensitiveAutoClearSeconds(sec) }
    fun setPersistentNotification(enabled: Boolean) = viewModelScope.launch { prefs.setPersistentNotification(enabled) }
    fun setFloatingBubble(enabled: Boolean) = viewModelScope.launch { prefs.setFloatingBubble(enabled) }
    fun setAdbLogcatWatcher(enabled: Boolean) = viewModelScope.launch { prefs.setAdbLogcatWatcher(enabled) }
    fun setAccessibilityAutoCapture(enabled: Boolean) = viewModelScope.launch { prefs.setAccessibilityAutoCapture(enabled) }
    fun setCompactCards(enabled: Boolean) = viewModelScope.launch { prefs.setCompactCards(enabled) }
    fun setAutoCaptureOnAppOpen(enabled: Boolean) = viewModelScope.launch { prefs.setAutoCaptureOnAppOpen(enabled) }

    fun expandTemplate(text: String): String = repo.expandDynamicTemplates(text)

    private fun runBusyTask(label: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyMessage.value = label
            try {
                block()
            } catch (e: Exception) {
                _events.emit(UiEvent.Snackbar("操作失败：${e.message ?: e.javaClass.simpleName}"))
            } finally {
                _isBusy.value = false
                _busyMessage.value = ""
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(container) as T
                }
            }
    }
}
