package io.clipvault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ContentType(val label: String) {
    TEXT("文本"),
    URL("链接"),
    EMAIL("邮箱"),
    PHONE("电话"),
    CODE("代码"),
    COLOR("色值");

    companion object {
        fun fromRaw(raw: String?): ContentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

@Entity(
    tableName = "clip_lists",
    indices = [Index(value = ["position"])]
)
data class ClipListEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val position: Int = 0,
    @ColumnInfo(name = "is_clipboard")
    val isClipboard: Boolean = false,
    @ColumnInfo(name = "icon_key")
    val iconKey: String = "folder",
    @ColumnInfo(name = "color_argb")
    val colorArgb: Long = 0L,
    @ColumnInfo(name = "is_locked")
    val isLocked: Boolean = false,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "clip_items",
    foreignKeys = [
        ForeignKey(
            entity = ClipListEntity::class,
            parentColumns = ["id"],
            childColumns = ["list_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["list_id"]),
        Index(value = ["deleted_at"]),
        Index(value = ["updated_at"]),
        Index(value = ["content_hash"]),
        Index(value = ["is_pinned"])
    ]
)
data class ClipItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "list_id")
    val listId: Long,
    val title: String? = null,
    /** First 360 chars for instant list rendering without loading huge text blobs. */
    val preview: String,
    /** Full content when <= CHUNK_THRESHOLD chars; empty when isChunked == true. */
    @ColumnInfo(name = "inline_content")
    val inlineContent: String,
    @ColumnInfo(name = "is_chunked")
    val isChunked: Boolean = false,
    @ColumnInfo(name = "char_count")
    val charCount: Int = 0,
    @ColumnInfo(name = "line_count")
    val lineCount: Int = 1,
    @ColumnInfo(name = "utf8_bytes")
    val utf8Bytes: Int = 0,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean = false,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
    val position: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long? = null,
    @ColumnInfo(name = "content_type")
    val contentType: String = ContentType.TEXT.name,
    @ColumnInfo(name = "source_app")
    val sourceApp: String? = null,
    @ColumnInfo(name = "tags_csv")
    val tagsCsv: String = "",
    @ColumnInfo(name = "content_hash")
    val contentHash: String = ""
)

@Entity(
    tableName = "clip_chunks",
    foreignKeys = [
        ForeignKey(
            entity = ClipItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["clip_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["clip_id", "chunk_index"], unique = true)]
)
data class ClipChunkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "clip_id")
    val clipId: Long,
    @ColumnInfo(name = "chunk_index")
    val chunkIndex: Int,
    @ColumnInfo(name = "chunk_text")
    val chunkText: String
)

/**
 * Lightweight projection for LazyColumn rendering.
 * Never pulls full inlineContent/chunks into CursorWindow so 120Hz scrolling stays silky even with 800k-char clips.
 */
data class ClipSummary(
    val id: Long,
    @ColumnInfo(name = "list_id")
    val listId: Long,
    @ColumnInfo(name = "list_name")
    val listName: String,
    @ColumnInfo(name = "list_is_locked")
    val listIsLocked: Boolean,
    val title: String?,
    val preview: String,
    @ColumnInfo(name = "is_chunked")
    val isChunked: Boolean,
    @ColumnInfo(name = "char_count")
    val charCount: Int,
    @ColumnInfo(name = "line_count")
    val lineCount: Int,
    @ColumnInfo(name = "utf8_bytes")
    val utf8Bytes: Int,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean,
    val position: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long?,
    @ColumnInfo(name = "content_type")
    val contentType: String,
    @ColumnInfo(name = "tags_csv")
    val tagsCsv: String
) {
    val parsedContentType: ContentType get() = ContentType.fromRaw(contentType)
    val isOversizedForClipboard: Boolean get() = utf8Bytes > 450_000
}

data class ListWithCount(
    val id: Long,
    val name: String,
    val position: Int,
    @ColumnInfo(name = "is_clipboard")
    val isClipboard: Boolean,
    @ColumnInfo(name = "icon_key")
    val iconKey: String,
    @ColumnInfo(name = "color_argb")
    val colorArgb: Long,
    @ColumnInfo(name = "is_locked")
    val isLocked: Boolean,
    @ColumnInfo(name = "item_count")
    val itemCount: Int
)
