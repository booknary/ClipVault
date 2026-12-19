package io.clipvault.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {

    // --- Lists ---

    @Query(
        """
        SELECT l.id, l.name, l.position, l.is_clipboard, l.icon_key, l.color_argb, l.is_locked,
               COUNT(c.id) AS item_count
        FROM clip_lists l
        LEFT JOIN clip_items c ON c.list_id = l.id AND c.deleted_at IS NULL
        GROUP BY l.id
        ORDER BY l.is_clipboard DESC, l.position ASC, l.id ASC
        """
    )
    fun observeListsWithCount(): Flow<List<ListWithCount>>

    @Query("SELECT * FROM clip_lists ORDER BY is_clipboard DESC, position ASC, id ASC")
    suspend fun getAllLists(): List<ClipListEntity>

    @Query("SELECT * FROM clip_lists WHERE id = :id LIMIT 1")
    suspend fun getListById(id: Long): ClipListEntity?

    @Query("SELECT * FROM clip_lists WHERE is_clipboard = 1 LIMIT 1")
    suspend fun getClipboardList(): ClipListEntity?

    @Query("SELECT * FROM clip_lists WHERE name = :name LIMIT 1")
    suspend fun getListByName(name: String): ClipListEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM clip_lists")
    suspend fun getMaxListPosition(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertList(list: ClipListEntity): Long

    @Update
    suspend fun updateList(list: ClipListEntity)

    @Query("DELETE FROM clip_lists WHERE id = :id AND is_clipboard = 0")
    suspend fun deleteListById(id: Long)

    // --- Clip Summaries (fast list rendering, CursorWindow-safe) ---

    @Query(
        """
        SELECT c.id, c.list_id, l.name AS list_name, l.is_locked AS list_is_locked,
               c.title, c.preview, c.is_chunked, c.char_count, c.line_count, c.utf8_bytes,
               c.is_pinned, c.is_favorite, c.position, c.created_at, c.updated_at, c.deleted_at,
               c.content_type, c.tags_csv
        FROM clip_items c
        INNER JOIN clip_lists l ON l.id = c.list_id
        WHERE c.deleted_at IS NULL
          AND (:listId IS NULL OR c.list_id = :listId)
          AND (:onlyPinned = 0 OR c.is_pinned = 1)
          AND (:onlyFavorites = 0 OR c.is_favorite = 1)
          AND (:contentType IS NULL OR c.content_type = :contentType)
          AND (:includeLocked = 1 OR l.is_locked = 0)
        ORDER BY c.is_pinned DESC, c.updated_at DESC, c.id DESC
        """
    )
    fun observeClipSummaries(
        listId: Long?,
        onlyPinned: Boolean,
        onlyFavorites: Boolean,
        contentType: String?,
        includeLocked: Boolean
    ): Flow<List<ClipSummary>>

    @Query(
        """
        SELECT c.id, c.list_id, l.name AS list_name, l.is_locked AS list_is_locked,
               c.title, c.preview, c.is_chunked, c.char_count, c.line_count, c.utf8_bytes,
               c.is_pinned, c.is_favorite, c.position, c.created_at, c.updated_at, c.deleted_at,
               c.content_type, c.tags_csv
        FROM clip_items c
        INNER JOIN clip_lists l ON l.id = c.list_id
        WHERE c.deleted_at IS NULL
          AND (:listId IS NULL OR c.list_id = :listId)
          AND (:onlyPinned = 0 OR c.is_pinned = 1)
          AND (:onlyFavorites = 0 OR c.is_favorite = 1)
          AND (:contentType IS NULL OR c.content_type = :contentType)
          AND (:includeLocked = 1 OR l.is_locked = 0)
          AND (
              c.title LIKE '%' || :query || '%'
              OR c.preview LIKE '%' || :query || '%'
              OR c.tags_csv LIKE '%' || :query || '%'
              OR l.name LIKE '%' || :query || '%'
              OR (c.is_chunked = 0 AND c.inline_content LIKE '%' || :query || '%')
              OR (c.is_chunked = 1 AND EXISTS (
                  SELECT 1 FROM clip_chunks ch
                  WHERE ch.clip_id = c.id AND ch.chunk_text LIKE '%' || :query || '%'
              ))
          )
        ORDER BY c.is_pinned DESC, c.updated_at DESC, c.id DESC
        """
    )
    fun searchClipSummaries(
        query: String,
        listId: Long?,
        onlyPinned: Boolean,
        onlyFavorites: Boolean,
        contentType: String?,
        includeLocked: Boolean
    ): Flow<List<ClipSummary>>

    @Query(
        """
        SELECT c.id, c.list_id, l.name AS list_name, l.is_locked AS list_is_locked,
               c.title, c.preview, c.is_chunked, c.char_count, c.line_count, c.utf8_bytes,
               c.is_pinned, c.is_favorite, c.position, c.created_at, c.updated_at, c.deleted_at,
               c.content_type, c.tags_csv
        FROM clip_items c
        INNER JOIN clip_lists l ON l.id = c.list_id
        WHERE c.deleted_at IS NOT NULL
        ORDER BY c.deleted_at DESC
        """
    )
    fun observeTrashSummaries(): Flow<List<ClipSummary>>

    @Query("SELECT COUNT(*) FROM clip_items WHERE deleted_at IS NOT NULL")
    fun observeTrashCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM clip_items WHERE deleted_at IS NULL")
    fun observeActiveCount(): Flow<Int>

    @Query(
        """
        SELECT c.id, c.list_id, l.name AS list_name, l.is_locked AS list_is_locked,
               c.title, c.preview, c.is_chunked, c.char_count, c.line_count, c.utf8_bytes,
               c.is_pinned, c.is_favorite, c.position, c.created_at, c.updated_at, c.deleted_at,
               c.content_type, c.tags_csv
        FROM clip_items c
        INNER JOIN clip_lists l ON l.id = c.list_id
        WHERE c.deleted_at IS NULL AND l.is_locked = 0
          AND (:query = '' OR c.title LIKE '%' || :query || '%' OR c.preview LIKE '%' || :query || '%'
               OR (c.is_chunked = 0 AND c.inline_content LIKE '%' || :query || '%'))
        ORDER BY c.is_pinned DESC, c.updated_at DESC
        LIMIT :limit
        """
    )
    fun observeQuickOverlayClips(query: String, limit: Int = 80): Flow<List<ClipSummary>>

    // --- Single item & Chunks ---

    @Query("SELECT * FROM clip_items WHERE id = :id LIMIT 1")
    suspend fun getClipById(id: Long): ClipItemEntity?

    @Query("SELECT * FROM clip_items WHERE deleted_at IS NULL ORDER BY list_id ASC, position ASC, id ASC")
    suspend fun getAllActiveClipsMetadataOnly(): List<ClipItemEntity>

    @Query("SELECT id FROM clip_items WHERE deleted_at IS NULL ORDER BY list_id ASC, is_pinned DESC, updated_at DESC")
    suspend fun getAllActiveClipIds(): List<Long>

    @Query("SELECT * FROM clip_items WHERE list_id = :listId AND content_hash = :hash AND deleted_at IS NULL LIMIT 1")
    suspend fun findDuplicateInList(listId: Long, hash: String): ClipItemEntity?

    @Query("SELECT content_hash FROM clip_items WHERE list_id = :listId AND deleted_at IS NULL")
    suspend fun getHashesInList(listId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClip(item: ClipItemEntity): Long

    @Update
    suspend fun updateClip(item: ClipItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ClipChunkEntity>)

    @Query("DELETE FROM clip_chunks WHERE clip_id = :clipId")
    suspend fun deleteChunksForClip(clipId: Long)

    @Query("SELECT chunk_text FROM clip_chunks WHERE clip_id = :clipId ORDER BY chunk_index ASC")
    suspend fun getChunkTexts(clipId: Long): List<String>

    @Query("SELECT chunk_text FROM clip_chunks WHERE clip_id = :clipId AND chunk_index = :index LIMIT 1")
    suspend fun getChunkTextAt(clipId: Long, index: Int): String?

    @Query("SELECT COUNT(*) FROM clip_chunks WHERE clip_id = :clipId")
    suspend fun getChunkCount(clipId: Long): Int

    // --- Bulk & Trash mutations ---

    @Query("UPDATE clip_items SET is_pinned = :pinned, updated_at = :now WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, now: Long)

    @Query("UPDATE clip_items SET is_favorite = :favorite, updated_at = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long)

    @Query("UPDATE clip_items SET list_id = :targetListId, updated_at = :now WHERE id IN (:ids)")
    suspend fun moveClips(ids: List<Long>, targetListId: Long, now: Long)

    @Query("UPDATE clip_items SET deleted_at = :deletedAt WHERE id IN (:ids)")
    suspend fun softDeleteClips(ids: List<Long>, deletedAt: Long)

    @Query("UPDATE clip_items SET deleted_at = NULL, updated_at = :now WHERE id IN (:ids)")
    suspend fun restoreClips(ids: List<Long>, now: Long)

    @Query("UPDATE clip_items SET deleted_at = NULL, updated_at = :now WHERE deleted_at IS NOT NULL")
    suspend fun restoreAllTrash(now: Long)

    @Query("DELETE FROM clip_items WHERE id IN (:ids)")
    suspend fun hardDeleteClips(ids: List<Long>)

    @Query("DELETE FROM clip_items WHERE deleted_at IS NOT NULL")
    suspend fun emptyTrash()

    @Query("DELETE FROM clip_items WHERE deleted_at IS NOT NULL AND deleted_at < :cutoffMs")
    suspend fun purgeTrashOlderThan(cutoffMs: Long)
}
