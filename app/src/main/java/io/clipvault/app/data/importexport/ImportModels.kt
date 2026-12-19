package io.clipvault.app.data.importexport

import io.clipvault.app.data.db.ContentType
import java.security.MessageDigest

data class MigrationListDto(
    val legacyId: Long,
    val name: String,
    val position: Int,
    val isClipboard: Boolean,
    val isLocked: Boolean,
    val iconKey: String = "folder",
    val colorArgb: Long = 0L,
    val updatedAt: Long? = null
)

data class MigrationClipDto(
    val legacyId: Long = 0L,
    val listLegacyId: Long,
    val title: String? = null,
    val content: String,
    val isPinned: Boolean = false,
    val isFavorite: Boolean = false,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val contentType: String? = null,
    val tagsCsv: String = "",
    val recoveredFromV4: Boolean = false
)

data class MigrationBundle(
    val lists: List<MigrationListDto>,
    val clips: List<MigrationClipDto>,
    val recoveredFromV4Count: Int = 0
)

data class ImportSummary(
    val sourceLabel: String,
    val listsCreated: Int,
    val listsMatched: Int,
    val clipsImported: Int,
    val duplicatesSkipped: Int,
    val recoveredFromV4Count: Int = 0,
    val chunkedLargeClipsCount: Int = 0
)

object ClipTextUtils {
    const val CHUNK_THRESHOLD_CHARS = 60_000
    const val CHUNK_SIZE_CHARS = 60_000
    const val PREVIEW_MAX_CHARS = 360

    val DEFAULT_SENSITIVE_LIST_NAMES = setOf(
        "密码", "卡号", "地址", "password", "passwords", "bank", "secret", "vault"
    )

    private val URL_REGEX = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")
    private val COLOR_REGEX = Regex("^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
    private val PHONE_REGEX = Regex("^\\+?[0-9][0-9\\s-]{6,18}[0-9]$")
    private val CODE_REGEX = Regex(
        "^\\s*(import |export |function |class |def |SELECT |CREATE |curl |adb |git |const |let |var |package |fun )",
        setOf(RegexOption.MULTILINE)
    )

    fun isSensitiveListName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed in DEFAULT_SENSITIVE_LIST_NAMES || trimmed.lowercase() in DEFAULT_SENSITIVE_LIST_NAMES
    }

    fun detectContentType(text: String): ContentType {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ContentType.TEXT
        // Skip heavy regex on massive clips
        if (trimmed.length > 4096) {
            return if (trimmed.contains("```")) ContentType.CODE else ContentType.TEXT
        }
        return when {
            URL_REGEX.matches(trimmed) -> ContentType.URL
            EMAIL_REGEX.matches(trimmed) -> ContentType.EMAIL
            COLOR_REGEX.matches(trimmed) -> ContentType.COLOR
            !trimmed.contains('\n') && PHONE_REGEX.matches(trimmed) -> ContentType.PHONE
            trimmed.contains("```") || CODE_REGEX.containsMatchIn(trimmed) -> ContentType.CODE
            else -> ContentType.TEXT
        }
    }

    fun buildPreview(content: String): String {
        if (content.length <= PREVIEW_MAX_CHARS) return content
        return content.substring(0, PREVIEW_MAX_CHARS)
    }

    fun countLines(content: String): Int {
        if (content.isEmpty()) return 0
        var count = 1
        for (ch in content) {
            if (ch == '\n') count++
        }
        return count
    }

    fun sha256Hex(title: String?, content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        if (!title.isNullOrEmpty()) {
            digest.update(title.toByteArray(Charsets.UTF_8))
        }
        digest.update(0.toByte())
        digest.update(content.toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun textOnlyHash(content: String): String = sha256Hex(null, content)

    fun normalizeTimestampMs(raw: Long?): Long? {
        if (raw == null || raw <= 0L) return null
        return if (raw < 100_000_000_000L) raw * 1000L else raw
    }

    fun splitChunks(content: String): List<String> {
        if (content.length <= CHUNK_THRESHOLD_CHARS) return emptyList()
        val result = ArrayList<String>((content.length / CHUNK_SIZE_CHARS) + 1)
        var offset = 0
        while (offset < content.length) {
            val end = minOf(offset + CHUNK_SIZE_CHARS, content.length)
            result.add(content.substring(offset, end))
            offset = end
        }
        return result
    }
}
