package io.clipvault.app.data.importexport

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File

/**
 * Direct lossless importer for legacy Clipper+ (fi.rojekti.clipper) `Clipper2.sqlite3`.
 *
 * Key safety feature:
 * Reads any oversized `contents` column (> 80,000 chars) in SQLite
 * `SUBSTR(contents, offset, 80000)` chunks so Android's 2 MB CursorWindow NEVER throws
 * `SQLiteBlobTooBigException`.
 * Also merges `clippings` with `clippings_v4` to recover rows dropped due to NULL timestamps
 * and preserve `last_modified` timestamps.
 */
object ClipperSqliteImporter {

    private const val SQLITE_SUBSTR_CHUNK = 80_000

    fun parseFromUri(context: Context, uri: Uri): MigrationBundle {
        val tempFile = File(context.cacheDir, "clipper_import_${System.currentTimeMillis()}.sqlite3")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalArgumentException("无法打开所选数据库文件")

            if (tempFile.length() < 100) {
                throw IllegalArgumentException("文件过小，不是有效的 SQLite 数据库")
            }

            // Validate SQLite magic header
            val magic = ByteArray(16)
            tempFile.inputStream().use { it.read(magic) }
            val headerStr = String(magic, Charsets.US_ASCII)
            if (!headerStr.startsWith("SQLite format 3")) {
                throw IllegalArgumentException("文件头校验失败，请选择原版 Clipper2.sqlite3 文件")
            }

            return parseSqliteFile(tempFile)
        } finally {
            tempFile.delete()
            File(tempFile.absolutePath + "-wal").delete()
            File(tempFile.absolutePath + "-shm").delete()
            File(tempFile.absolutePath + "-journal").delete()
        }
    }

    fun parseSqliteFile(dbFile: File): MigrationBundle {
        val db = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            val tables = mutableSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) {
                    tables.add(c.getString(0))
                }
            }
            if ("lists" !in tables) {
                throw IllegalArgumentException("数据库中未找到 Clipper+ 的 lists 表")
            }

            val listModifiedMap = mutableMapOf<Long, Long>()
            if ("lists_v4" in tables) {
                db.rawQuery("SELECT _id, last_modified FROM lists_v4", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val lm = if (c.isNull(1)) null else ClipTextUtils.normalizeTimestampMs(c.getLong(1))
                        if (lm != null) listModifiedMap[id] = lm
                    }
                }
            }

            val lists = mutableListOf<MigrationListDto>()
            val validListIds = mutableSetOf<Long>()
            db.rawQuery("SELECT _id, name, position, clipboard FROM lists ORDER BY position ASC, _id ASC", null).use { c ->
                var idx = 0
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = (c.getString(1) ?: "List $id").trim().ifEmpty { "List $id" }
                    val pos = if (c.isNull(2)) idx else c.getInt(2)
                    val isClipboard = !c.isNull(3) && c.getInt(3) != 0
                    validListIds.add(id)
                    lists.add(
                        MigrationListDto(
                            legacyId = id,
                            name = name,
                            position = pos,
                            isClipboard = isClipboard,
                            isLocked = ClipTextUtils.isSensitiveListName(name),
                            updatedAt = listModifiedMap[id]
                        )
                    )
                    idx++
                }
            }

            // Read legacy v4 table safely (using SUBSTR chunking for oversized rows)
            data class RawClip(
                val id: Long,
                val listId: Long,
                val title: String?,
                val contents: String,
                val pinned: Boolean,
                val position: Int,
                val timestampMs: Long?,
                val lastModifiedMs: Long?
            )

            fun readTableSafely(tableName: String, hasLastModified: Boolean): List<RawClip> {
                if (tableName !in tables) return emptyList()
                val lmCol = if (hasLastModified) ", last_modified" else ""
                val sql = """
                    SELECT _id, list_id,
                           CASE WHEN LENGTH(title) <= $SQLITE_SUBSTR_CHUNK THEN title ELSE NULL END AS title_safe,
                           LENGTH(title) AS title_len,
                           CASE WHEN LENGTH(contents) <= $SQLITE_SUBSTR_CHUNK THEN contents ELSE NULL END AS content_safe,
                           LENGTH(contents) AS content_len,
                           pinned, position, timestamp$lmCol
                    FROM "$tableName"
                    ORDER BY _id ASC
                """.trimIndent()

                val rows = mutableListOf<RawClip>()
                db.rawQuery(sql, null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val listId = if (c.isNull(1)) 1L else c.getLong(1)
                        val titleLen = if (c.isNull(3)) 0 else c.getInt(3)
                        val title = if (titleLen <= SQLITE_SUBSTR_CHUNK) {
                            if (c.isNull(2)) null else c.getString(2)
                        } else {
                            readColumnInChunks(db, tableName, "title", id, titleLen)
                        }

                        val contentLen = if (c.isNull(5)) 0 else c.getInt(5)
                        val content = if (contentLen <= SQLITE_SUBSTR_CHUNK) {
                            if (c.isNull(4)) "" else c.getString(4)
                        } else {
                            readColumnInChunks(db, tableName, "contents", id, contentLen)
                        }

                        val pinned = !c.isNull(6) && c.getInt(6) != 0
                        val position = if (c.isNull(7)) 0 else c.getInt(7)
                        val ts = if (c.isNull(8)) null else ClipTextUtils.normalizeTimestampMs(c.getLong(8))
                        val lm = if (hasLastModified && !c.isNull(9)) {
                            ClipTextUtils.normalizeTimestampMs(c.getLong(9))
                        } else {
                            null
                        }

                        rows.add(RawClip(id, listId, title, content, pinned, position, ts, lm))
                    }
                }
                return rows
            }

            val v4Rows = readTableSafely("clippings_v4", hasLastModified = true)
            val mainRows = readTableSafely("clippings", hasLastModified = false)

            fun keyOf(r: RawClip): String =
                "${r.listId}|${ClipTextUtils.sha256Hex(r.title, r.contents)}"

            val v4ByKey = HashMap<String, MutableList<RawClip>>()
            for (r in v4Rows) {
                v4ByKey.getOrPut(keyOf(r)) { mutableListOf() }.add(r)
            }

            val matchedV4Ids = HashSet<Long>()
            val merged = mutableListOf<MigrationClipDto>()
            val now = System.currentTimeMillis()

            for (r in mainRows) {
                val candidates = v4ByKey[keyOf(r)]
                val matchedV4 = candidates?.firstOrNull { it.id !in matchedV4Ids } ?: candidates?.firstOrNull()
                if (matchedV4 != null) matchedV4Ids.add(matchedV4.id)

                val createdAt = r.timestampMs ?: matchedV4?.timestampMs ?: now
                val updatedAt = maxOf(createdAt, matchedV4?.lastModifiedMs ?: createdAt)
                val customTitle = r.title?.takeIf { it.isNotBlank() && it != r.contents }

                merged.add(
                    MigrationClipDto(
                        legacyId = r.id,
                        listLegacyId = if (r.listId in validListIds) r.listId else 1L,
                        title = customTitle,
                        content = r.contents,
                        isPinned = r.pinned,
                        isFavorite = false,
                        position = r.position,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        contentType = ClipTextUtils.detectContentType(r.contents).name,
                        recoveredFromV4 = false
                    )
                )
            }

            var recoveredCount = 0
            for (r in v4Rows) {
                if (r.id in matchedV4Ids) continue
                if (r.contents.isEmpty() && r.title.isNullOrBlank()) continue
                val fallbackTs = r.timestampMs ?: r.lastModifiedMs ?: now
                val updatedAt = maxOf(fallbackTs, r.lastModifiedMs ?: fallbackTs)
                val customTitle = r.title?.takeIf { it.isNotBlank() && it != r.contents }

                merged.add(
                    MigrationClipDto(
                        legacyId = 100_000L + r.id,
                        listLegacyId = if (r.listId in validListIds) r.listId else 1L,
                        title = customTitle,
                        content = r.contents,
                        isPinned = r.pinned,
                        isFavorite = false,
                        position = r.position,
                        createdAt = fallbackTs,
                        updatedAt = updatedAt,
                        contentType = ClipTextUtils.detectContentType(r.contents).name,
                        recoveredFromV4 = true
                    )
                )
                recoveredCount++
            }

            return MigrationBundle(
                lists = lists,
                clips = merged,
                recoveredFromV4Count = recoveredCount
            )
        } finally {
            db.close()
        }
    }

    private fun readColumnInChunks(
        db: SQLiteDatabase,
        table: String,
        column: String,
        rowId: Long,
        totalLen: Int
    ): String {
        val sb = StringBuilder(totalLen)
        var start = 1 // SQLite SUBSTR is 1-based!
        while (start <= totalLen) {
            db.rawQuery(
                """SELECT SUBSTR("$column", ?, ?) FROM "$table" WHERE _id = ?""",
                arrayOf(start.toString(), SQLITE_SUBSTR_CHUNK.toString(), rowId.toString())
            ).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    sb.append(c.getString(0))
                }
            }
            start += SQLITE_SUBSTR_CHUNK
        }
        return sb.toString()
    }
}
