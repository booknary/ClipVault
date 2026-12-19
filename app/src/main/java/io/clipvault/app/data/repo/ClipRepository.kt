package io.clipvault.app.data.repo

import androidx.room.withTransaction
import io.clipvault.app.data.db.ClipChunkEntity
import io.clipvault.app.data.db.ClipItemEntity
import io.clipvault.app.data.db.ClipListEntity
import io.clipvault.app.data.db.ClipSummary
import io.clipvault.app.data.db.ClipVaultDatabase
import io.clipvault.app.data.db.ContentType
import io.clipvault.app.data.db.ListWithCount
import io.clipvault.app.data.importexport.ClipTextUtils
import io.clipvault.app.data.importexport.ImportSummary
import io.clipvault.app.data.importexport.MigrationBundle
import io.clipvault.app.data.importexport.MigrationClipDto
import io.clipvault.app.data.importexport.MigrationListDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FullClipDetail(
    val entity: ClipItemEntity,
    val list: ClipListEntity?,
    val fullContent: String,
    val chunkCount: Int
)

enum class CaptureOutcome {
    SAVED_NEW,
    MOVED_EXISTING_TO_TOP,
    EMPTY_IGNORED
}

data class CaptureResult(
    val outcome: CaptureOutcome,
    val clipId: Long? = null,
    val preview: String = ""
)

class ClipRepository(private val db: ClipVaultDatabase) {

    private val dao = db.clipDao()

    val listsFlow: Flow<List<ListWithCount>> = dao.observeListsWithCount()
    val trashFlow: Flow<List<ClipSummary>> = dao.observeTrashSummaries()
    val trashCountFlow: Flow<Int> = dao.observeTrashCount()
    val activeCountFlow: Flow<Int> = dao.observeActiveCount()

    suspend fun ensureDefaultList(): ClipListEntity = withContext(Dispatchers.IO) {
        dao.getClipboardList()?.let { return@withContext it }
        val now = System.currentTimeMillis()
        val id = dao.insertList(
            ClipListEntity(
                name = "Clipboard",
                position = 0,
                isClipboard = true,
                iconKey = "clipboard",
                colorArgb = 0L,
                isLocked = false,
                createdAt = now,
                updatedAt = now
            )
        )
        dao.getListById(id)!!
    }

    fun observeClips(
        query: String,
        listId: Long?,
        onlyPinned: Boolean,
        onlyFavorites: Boolean,
        contentType: ContentType?,
        includeLocked: Boolean
    ): Flow<List<ClipSummary>> {
        val trimmed = query.trim()
        val typeRaw = contentType?.name
        return if (trimmed.isEmpty()) {
            dao.observeClipSummaries(listId, onlyPinned, onlyFavorites, typeRaw, includeLocked)
        } else {
            dao.searchClipSummaries(trimmed, listId, onlyPinned, onlyFavorites, typeRaw, includeLocked)
        }
    }

    fun observeQuickOverlayClips(query: String): Flow<List<ClipSummary>> =
        dao.observeQuickOverlayClips(query.trim(), limit = 100)

    suspend fun getAllLists(): List<ClipListEntity> = withContext(Dispatchers.IO) {
        ensureDefaultList()
        dao.getAllLists()
    }

    suspend fun getListById(id: Long): ClipListEntity? = withContext(Dispatchers.IO) {
        dao.getListById(id)
    }

    suspend fun createList(
        name: String,
        iconKey: String = "folder",
        colorArgb: Long = 0L,
        isLocked: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val nextPos = dao.getMaxListPosition() + 1
        val now = System.currentTimeMillis()
        dao.insertList(
            ClipListEntity(
                name = name.trim().ifEmpty { "新清单" },
                position = nextPos,
                isClipboard = false,
                iconKey = iconKey,
                colorArgb = colorArgb,
                isLocked = isLocked,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateList(list: ClipListEntity) = withContext(Dispatchers.IO) {
        dao.updateList(list.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun swapListOrder(first: ListWithCount, second: ListWithCount) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val a = dao.getListById(first.id) ?: return@withTransaction
            val b = dao.getListById(second.id) ?: return@withTransaction
            if (a.isClipboard || b.isClipboard) return@withTransaction
            dao.updateList(a.copy(position = b.position, updatedAt = System.currentTimeMillis()))
            dao.updateList(b.copy(position = a.position, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun deleteList(listId: Long) = withContext(Dispatchers.IO) {
        dao.deleteListById(listId)
    }

    suspend fun loadFullClip(clipId: Long): FullClipDetail? = withContext(Dispatchers.IO) {
        val entity = dao.getClipById(clipId) ?: return@withContext null
        val list = dao.getListById(entity.listId)
        val fullContent = if (entity.isChunked) {
            val chunks = dao.getChunkTexts(clipId)
            val sb = StringBuilder(entity.charCount.coerceAtLeast(1024))
            chunks.forEach { sb.append(it) }
            sb.toString()
        } else {
            entity.inlineContent
        }
        val chunkCount = if (entity.isChunked) dao.getChunkCount(clipId) else 1
        FullClipDetail(entity = entity, list = list, fullContent = fullContent, chunkCount = chunkCount)
    }

    suspend fun loadClipText(clipId: Long): String? = withContext(Dispatchers.IO) {
        val entity = dao.getClipById(clipId) ?: return@withContext null
        if (!entity.isChunked) return@withContext entity.inlineContent
        val chunks = dao.getChunkTexts(clipId)
        val sb = StringBuilder(entity.charCount.coerceAtLeast(1024))
        chunks.forEach { sb.append(it) }
        sb.toString()
    }

    suspend fun loadClipChunk(clipId: Long, chunkIndex: Int): String? = withContext(Dispatchers.IO) {
        val entity = dao.getClipById(clipId) ?: return@withContext null
        if (!entity.isChunked) return@withContext if (chunkIndex == 0) entity.inlineContent else null
        dao.getChunkTextAt(clipId, chunkIndex)
    }

    suspend fun saveClip(
        existingId: Long? = null,
        listId: Long,
        title: String?,
        content: String,
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        tagsCsv: String = "",
        sourceApp: String? = null,
        createdAtOverride: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalizedTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != content }
        val chunks = ClipTextUtils.splitChunks(content)
        val isChunked = chunks.isNotEmpty()
        val hash = ClipTextUtils.sha256Hex(normalizedTitle, content)
        val contentType = ClipTextUtils.detectContentType(content).name
        val preview = ClipTextUtils.buildPreview(content)
        val utf8Bytes = content.toByteArray(Charsets.UTF_8).size
        val lineCount = ClipTextUtils.countLines(content)

        db.withTransaction {
            val previous = existingId?.let { dao.getClipById(it) }
            val entity = ClipItemEntity(
                id = previous?.id ?: 0L,
                listId = listId,
                title = normalizedTitle,
                preview = preview,
                inlineContent = if (isChunked) "" else content,
                isChunked = isChunked,
                charCount = content.length,
                lineCount = lineCount,
                utf8Bytes = utf8Bytes,
                isPinned = isPinned,
                isFavorite = isFavorite,
                position = previous?.position ?: 0,
                createdAt = previous?.createdAt ?: createdAtOverride ?: now,
                updatedAt = now,
                deletedAt = null,
                contentType = contentType,
                sourceApp = sourceApp ?: previous?.sourceApp,
                tagsCsv = tagsCsv.trim(),
                contentHash = hash
            )

            val savedId = if (previous != null) {
                dao.updateClip(entity)
                dao.deleteChunksForClip(previous.id)
                previous.id
            } else {
                dao.insertClip(entity)
            }

            if (isChunked) {
                dao.insertChunks(
                    chunks.mapIndexed { idx, part ->
                        ClipChunkEntity(clipId = savedId, chunkIndex = idx, chunkText = part)
                    }
                )
            }
            savedId
        }
    }

    suspend fun captureText(
        rawText: String,
        targetListId: Long? = null,
        title: String? = null,
        sourceApp: String? = null
    ): CaptureResult = withContext(Dispatchers.IO) {
        if (rawText.isBlank()) return@withContext CaptureResult(CaptureOutcome.EMPTY_IGNORED)
        val targetList = targetListId?.let { dao.getListById(it) } ?: ensureDefaultList()
        val normalizedTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != rawText }
        val hash = ClipTextUtils.sha256Hex(normalizedTitle, rawText)
        val existing = dao.findDuplicateInList(targetList.id, hash)
        val now = System.currentTimeMillis()

        if (existing != null) {
            dao.updateClip(existing.copy(updatedAt = now))
            CaptureResult(
                outcome = CaptureOutcome.MOVED_EXISTING_TO_TOP,
                clipId = existing.id,
                preview = existing.preview
            )
        } else {
            val newId = saveClip(
                listId = targetList.id,
                title = normalizedTitle,
                content = rawText,
                sourceApp = sourceApp
            )
            CaptureResult(
                outcome = CaptureOutcome.SAVED_NEW,
                clipId = newId,
                preview = ClipTextUtils.buildPreview(rawText)
            )
        }
    }

    suspend fun togglePinned(id: Long, pinned: Boolean) = withContext(Dispatchers.IO) {
        dao.setPinned(id, pinned, System.currentTimeMillis())
    }

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        dao.setFavorite(id, favorite, System.currentTimeMillis())
    }

    suspend fun moveClips(ids: List<Long>, targetListId: Long) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        dao.moveClips(ids, targetListId, System.currentTimeMillis())
    }

    suspend fun duplicateClip(clipId: Long): Long? = withContext(Dispatchers.IO) {
        val full = loadFullClip(clipId) ?: return@withContext null
        val copyTitle = full.entity.title?.let { "$it (副本)" }
        saveClip(
            listId = full.entity.listId,
            title = copyTitle,
            content = full.fullContent,
            isPinned = false,
            isFavorite = full.entity.isFavorite,
            tagsCsv = full.entity.tagsCsv
        )
    }

    suspend fun mergeClips(
        ids: List<Long>,
        targetListId: Long,
        separator: String,
        title: String?
    ): Long? = withContext(Dispatchers.IO) {
        if (ids.size < 2) return@withContext null
        val parts = ids.mapNotNull { loadClipText(it) }
        if (parts.isEmpty()) return@withContext null
        val mergedContent = parts.joinToString(separator)
        saveClip(
            listId = targetListId,
            title = title?.takeIf { it.isNotBlank() } ?: "合并条目 (${parts.size} 条)",
            content = mergedContent
        )
    }

    suspend fun softDelete(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        dao.softDeleteClips(ids, System.currentTimeMillis())
    }

    suspend fun restore(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        dao.restoreClips(ids, System.currentTimeMillis())
    }

    suspend fun restoreAllTrash() = withContext(Dispatchers.IO) {
        dao.restoreAllTrash(System.currentTimeMillis())
    }

    suspend fun hardDelete(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        dao.hardDeleteClips(ids)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        dao.emptyTrash()
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        dao.purgeTrashOlderThan(cutoff)
    }

    fun expandDynamicTemplates(text: String): String {
        val now = Date()
        return text
            .replace("{{date}}", SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now))
            .replace("{{time}}", SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now))
            .replace("{{datetime}}", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(now))
            .replace("{{weekday}}", SimpleDateFormat("EEEE", Locale.getDefault()).format(now))
    }

    suspend fun importBundle(bundle: MigrationBundle, sourceLabel: String): ImportSummary =
        withContext(Dispatchers.IO) {
            ensureDefaultList()
            var listsCreated = 0
            var listsMatched = 0
            var clipsImported = 0
            var duplicatesSkipped = 0
            var chunkedLargeCount = 0

            db.withTransaction {
                val legacyToLocalListId = HashMap<Long, Long>()
                val defaultClipboard = ensureDefaultList()
                var maxPos = dao.getMaxListPosition()

                for (srcList in bundle.lists.sortedBy { it.position }) {
                    val existing = if (srcList.isClipboard) {
                        defaultClipboard
                    } else {
                        dao.getListByName(srcList.name)
                    }

                    if (existing != null) {
                        legacyToLocalListId[srcList.legacyId] = existing.id
                        // Upgrade lock suggestion if imported list is marked locked and existing had 0 items
                        if (srcList.isLocked && !existing.isLocked && !existing.isClipboard) {
                            dao.updateList(existing.copy(isLocked = true))
                        }
                        listsMatched++
                    } else {
                        maxPos = maxOf(maxPos + 1, srcList.position)
                        val now = System.currentTimeMillis()
                        val newId = dao.insertList(
                            ClipListEntity(
                                name = srcList.name,
                                position = maxPos,
                                isClipboard = false,
                                iconKey = srcList.iconKey.ifBlank {
                                    if (srcList.isLocked) "lock" else "folder"
                                },
                                colorArgb = srcList.colorArgb,
                                isLocked = srcList.isLocked,
                                createdAt = srcList.updatedAt ?: now,
                                updatedAt = srcList.updatedAt ?: now
                            )
                        )
                        legacyToLocalListId[srcList.legacyId] = newId
                        listsCreated++
                    }
                }

                // Cache existing hashes per list for fast O(1) deduplication
                val hashCacheByList = HashMap<Long, MutableSet<String>>()
                suspend fun hashesFor(localListId: Long): MutableSet<String> {
                    return hashCacheByList[localListId]
                        ?: dao.getHashesInList(localListId).toMutableSet().also {
                            hashCacheByList[localListId] = it
                        }
                }

                for (srcClip in bundle.clips) {
                    val localListId = legacyToLocalListId[srcClip.listLegacyId] ?: defaultClipboard.id
                    val normalizedTitle = srcClip.title?.trim()?.takeIf { it.isNotEmpty() && it != srcClip.content }
                    val hash = ClipTextUtils.sha256Hex(normalizedTitle, srcClip.content)
                    val existingHashes = hashesFor(localListId)
                    if (hash in existingHashes) {
                        duplicatesSkipped++
                        continue
                    }

                    val chunks = ClipTextUtils.splitChunks(srcClip.content)
                    val isChunked = chunks.isNotEmpty()
                    if (isChunked) chunkedLargeCount++

                    val contentType = srcClip.contentType
                        ?.let { ContentType.fromRaw(it).name }
                        ?: ClipTextUtils.detectContentType(srcClip.content).name

                    val entity = ClipItemEntity(
                        listId = localListId,
                        title = normalizedTitle,
                        preview = ClipTextUtils.buildPreview(srcClip.content),
                        inlineContent = if (isChunked) "" else srcClip.content,
                        isChunked = isChunked,
                        charCount = srcClip.content.length,
                        lineCount = ClipTextUtils.countLines(srcClip.content),
                        utf8Bytes = srcClip.content.toByteArray(Charsets.UTF_8).size,
                        isPinned = srcClip.isPinned,
                        isFavorite = srcClip.isFavorite,
                        position = srcClip.position,
                        createdAt = srcClip.createdAt,
                        updatedAt = maxOf(srcClip.createdAt, srcClip.updatedAt),
                        deletedAt = null,
                        contentType = contentType,
                        tagsCsv = srcClip.tagsCsv,
                        contentHash = hash
                    )

                    val savedId = dao.insertClip(entity)
                    if (isChunked) {
                        dao.insertChunks(
                            chunks.mapIndexed { idx, part ->
                                ClipChunkEntity(clipId = savedId, chunkIndex = idx, chunkText = part)
                            }
                        )
                    }
                    existingHashes.add(hash)
                    clipsImported++
                }
            }

            ImportSummary(
                sourceLabel = sourceLabel,
                listsCreated = listsCreated,
                listsMatched = listsMatched,
                clipsImported = clipsImported,
                duplicatesSkipped = duplicatesSkipped,
                recoveredFromV4Count = bundle.recoveredFromV4Count,
                chunkedLargeClipsCount = chunkedLargeCount
            )
        }

    suspend fun buildExportListsAndClipIds(): Pair<List<MigrationListDto>, List<Long>> =
        withContext(Dispatchers.IO) {
            val lists = dao.getAllLists().map { l ->
                MigrationListDto(
                    legacyId = l.id,
                    name = l.name,
                    position = l.position,
                    isClipboard = l.isClipboard,
                    isLocked = l.isLocked,
                    iconKey = l.iconKey,
                    colorArgb = l.colorArgb,
                    updatedAt = l.updatedAt
                )
            }
            val clipIds = dao.getAllActiveClipIds()
            lists to clipIds
        }

    suspend fun loadClipDtoForExport(clipId: Long): MigrationClipDto? = withContext(Dispatchers.IO) {
        val full = loadFullClip(clipId) ?: return@withContext null
        val e = full.entity
        MigrationClipDto(
            legacyId = e.id,
            listLegacyId = e.listId,
            title = e.title,
            content = full.fullContent,
            isPinned = e.isPinned,
            isFavorite = e.isFavorite,
            position = e.position,
            createdAt = e.createdAt,
            updatedAt = e.updatedAt,
            contentType = e.contentType,
            tagsCsv = e.tagsCsv
        )
    }
}
