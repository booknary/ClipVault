package io.clipvault.app.data.importexport

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter

object ClipVaultJsonCodec {

    fun parse(inputStream: InputStream): MigrationBundle {
        val lists = mutableListOf<MigrationListDto>()
        val clips = mutableListOf<MigrationClipDto>()
        var recoveredCount = 0

        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "lists" -> readListsArray(reader, lists)
                            "clips" -> readClipsArray(reader, clips)
                            "stats" -> {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "recoveredFromV4Count" -> recoveredCount = reader.nextInt()
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                else -> throw IllegalArgumentException("不支持的 JSON 格式：顶层必须为对象")
            }
        }

        if (recoveredCount == 0) {
            recoveredCount = clips.count { it.recoveredFromV4 }
        }

        return MigrationBundle(
            lists = lists,
            clips = clips,
            recoveredFromV4Count = recoveredCount
        )
    }

    private fun readListsArray(reader: JsonReader, out: MutableList<MigrationListDto>) {
        reader.beginArray()
        var autoIdx = 0
        while (reader.hasNext()) {
            var legacyId = (autoIdx + 1).toLong()
            var name = "List ${autoIdx + 1}"
            var position = autoIdx
            var isClipboard = false
            var isLocked: Boolean? = null
            var iconKey = "folder"
            var colorArgb = 0L
            var updatedAt: Long? = null

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "legacyId", "id", "_id" -> legacyId = readNullableLong(reader) ?: legacyId
                    "name" -> name = readNullableString(reader) ?: name
                    "position" -> position = readNullableInt(reader) ?: position
                    "isClipboard", "clipboard" -> isClipboard = readNullableBoolean(reader) ?: false
                    "isLocked" -> isLocked = readNullableBoolean(reader)
                    "iconKey" -> iconKey = readNullableString(reader) ?: "folder"
                    "colorArgb" -> colorArgb = readNullableLong(reader) ?: 0L
                    "updatedAt" -> updatedAt = readNullableLong(reader)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            out.add(
                MigrationListDto(
                    legacyId = legacyId,
                    name = name.trim().ifEmpty { "未命名清单" },
                    position = position,
                    isClipboard = isClipboard,
                    isLocked = isLocked ?: ClipTextUtils.isSensitiveListName(name),
                    iconKey = iconKey,
                    colorArgb = colorArgb,
                    updatedAt = updatedAt
                )
            )
            autoIdx++
        }
        reader.endArray()
    }

    private fun readClipsArray(reader: JsonReader, out: MutableList<MigrationClipDto>) {
        reader.beginArray()
        while (reader.hasNext()) {
            var legacyId = 0L
            var listLegacyId = 1L
            var title: String? = null
            var content = ""
            var isPinned = false
            var isFavorite = false
            var position = 0
            var createdAt = System.currentTimeMillis()
            var updatedAt: Long? = null
            var contentType: String? = null
            var tagsCsv = ""
            var recoveredFromV4 = false

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "legacyId", "id", "_id" -> legacyId = readNullableLong(reader) ?: 0L
                    "listLegacyId", "listId", "list_id" -> listLegacyId = readNullableLong(reader) ?: 1L
                    "title" -> title = readNullableString(reader)
                    "content", "contents", "text" -> content = readNullableString(reader) ?: ""
                    "isPinned", "pinned" -> isPinned = readNullableBoolean(reader) ?: false
                    "isFavorite" -> isFavorite = readNullableBoolean(reader) ?: false
                    "position" -> position = readNullableInt(reader) ?: 0
                    "createdAt", "timestamp" -> {
                        val raw = readNullableLong(reader)
                        createdAt = ClipTextUtils.normalizeTimestampMs(raw) ?: createdAt
                    }
                    "updatedAt", "lastModified", "last_modified" -> {
                        updatedAt = ClipTextUtils.normalizeTimestampMs(readNullableLong(reader))
                    }
                    "contentType" -> contentType = readNullableString(reader)
                    "tagsCsv" -> tagsCsv = readNullableString(reader) ?: ""
                    "recoveredFromV4" -> recoveredFromV4 = readNullableBoolean(reader) ?: false
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (content.isNotEmpty() || !title.isNullOrBlank()) {
                val effectiveTitle = title?.takeIf { it.isNotBlank() && it != content }
                out.add(
                    MigrationClipDto(
                        legacyId = legacyId,
                        listLegacyId = listLegacyId,
                        title = effectiveTitle,
                        content = content,
                        isPinned = isPinned,
                        isFavorite = isFavorite,
                        position = position,
                        createdAt = createdAt,
                        updatedAt = maxOf(createdAt, updatedAt ?: createdAt),
                        contentType = contentType,
                        tagsCsv = tagsCsv,
                        recoveredFromV4 = recoveredFromV4
                    )
                )
            }
        }
        reader.endArray()
    }

    fun writeBlocking(
        outputStream: OutputStream,
        lists: List<MigrationListDto>,
        clipsSequence: Sequence<MigrationClipDto>
    ): Int {
        var writtenCount = 0
        JsonWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { writer ->
            writer.setIndent("  ")
            writer.beginObject()
            writer.name("schemaVersion").value(1)
            writer.name("format").value("clipvault-migration")
            writer.name("sourceApp").value("io.clipvault.app")
            writer.name("exportedAt").value(System.currentTimeMillis())

            writer.name("lists").beginArray()
            for (list in lists) {
                writer.beginObject()
                writer.name("legacyId").value(list.legacyId)
                writer.name("name").value(list.name)
                writer.name("position").value(list.position)
                writer.name("isClipboard").value(list.isClipboard)
                writer.name("isLocked").value(list.isLocked)
                writer.name("iconKey").value(list.iconKey)
                writer.name("colorArgb").value(list.colorArgb)
                if (list.updatedAt != null) writer.name("updatedAt").value(list.updatedAt)
                writer.endObject()
            }
            writer.endArray()

            writer.name("clips").beginArray()
            for (clip in clipsSequence) {
                writer.beginObject()
                writer.name("legacyId").value(clip.legacyId)
                writer.name("listLegacyId").value(clip.listLegacyId)
                if (clip.title != null) writer.name("title").value(clip.title)
                writer.name("content").value(clip.content)
                writer.name("isPinned").value(clip.isPinned)
                writer.name("isFavorite").value(clip.isFavorite)
                writer.name("position").value(clip.position)
                writer.name("createdAt").value(clip.createdAt)
                writer.name("updatedAt").value(clip.updatedAt)
                if (clip.contentType != null) writer.name("contentType").value(clip.contentType)
                if (clip.tagsCsv.isNotEmpty()) writer.name("tagsCsv").value(clip.tagsCsv)
                writer.endObject()
                writtenCount++
            }
            writer.endArray()
            writer.endObject()
        }
        return writtenCount
    }

    private fun readNullableString(reader: JsonReader): String? {
        return if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            null
        } else {
            reader.nextString()
        }
    }

    private fun readNullableLong(reader: JsonReader): Long? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.STRING -> reader.nextString().toLongOrNull()
            else -> reader.nextLong()
        }
    }

    private fun readNullableInt(reader: JsonReader): Int? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.STRING -> reader.nextString().toIntOrNull()
            else -> reader.nextInt()
        }
    }

    private fun readNullableBoolean(reader: JsonReader): Boolean? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.NUMBER -> reader.nextInt() != 0
            JsonToken.STRING -> reader.nextString().equals("true", ignoreCase = true)
            else -> reader.nextBoolean()
        }
    }
}
