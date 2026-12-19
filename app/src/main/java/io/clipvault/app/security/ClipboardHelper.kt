package io.clipvault.app.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.os.TransactionTooLargeException
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed class CopyResult {
    data class Copied(val sensitive: Boolean, val autoClearSeconds: Int) : CopyResult()
    data class Oversized(val charCount: Int, val utf8Bytes: Int) : CopyResult()
    data class Failed(val reason: String) : CopyResult()
}

/**
 * Safe Android 17 Clipboard Helper:
 * - Protects against Android Binder ~1 MB TransactionTooLargeException on oversized clips.
 * - Marks sensitive Vault copies with ClipDescription.EXTRA_IS_SENSITIVE (Android 13-17 masked preview).
 * - Supports optional auto-clear timer after copying sensitive vault entries.
 * - Supports exporting oversized clips as temporary .txt files via FileProvider for sharing.
 */
class ClipboardHelper(private val context: Context) {

    companion object {
        // Safely below Android's 1 MB Binder parcel limit
        const val SAFE_CLIPBOARD_MAX_BYTES = 450_000
        const val PREVIEW_COPY_CHARS = 50_000
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var autoClearJob: Job? = null

    @Volatile
    var lastInternalCopyHash: String? = null
        private set

    @Volatile
    var lastInternalCopyTimeMs: Long = 0L
        private set

    /**
     * In-memory fast guard synced with DataStore's `lastSeenClipboardHash`.
     * Prevents rapid duplicate `onWindowFocusChanged` callbacks or deleted clipboard items
     * from being automatically re-inserted while the system clipboard has not changed.
     */
    @Volatile
    var lastProcessedClipboardHash: String? = null

    fun markClipboardHashProcessed(hash: String) {
        lastProcessedClipboardHash = hash
    }

    fun isSameAsProcessed(hash: String, persistedHash: String): Boolean {
        if (hash.isEmpty()) return true
        return hash == lastProcessedClipboardHash || hash == persistedHash
    }

    fun readCurrentText(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val clip = try {
            cm.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return null
        if (clip.itemCount <= 0) return null
        val sb = StringBuilder()
        for (i in 0 until clip.itemCount) {
            val coerced = clip.getItemAt(i).coerceToText(context)?.toString()
            if (!coerced.isNullOrEmpty()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(coerced)
            }
        }
        return sb.toString().takeIf { it.isNotBlank() }
    }

    fun copyText(
        text: String,
        label: String = "ClipVault",
        sensitive: Boolean = false,
        autoClearSeconds: Int = 0
    ): CopyResult {
        val bytes = text.toByteArray(Charsets.UTF_8).size
        if (bytes > SAFE_CLIPBOARD_MAX_BYTES) {
            return CopyResult.Oversized(charCount = text.length, utf8Bytes = bytes)
        }

        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return CopyResult.Failed("系统剪贴板服务不可用")

        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }

        return try {
            val hash = io.clipvault.app.data.importexport.ClipTextUtils.textOnlyHash(text)
            lastInternalCopyHash = hash
            lastInternalCopyTimeMs = System.currentTimeMillis()
            lastProcessedClipboardHash = hash
            cm.setPrimaryClip(clip)
            scheduleAutoClearIfNeeded(sensitive, autoClearSeconds, text)
            CopyResult.Copied(sensitive = sensitive, autoClearSeconds = if (sensitive) autoClearSeconds else 0)
        } catch (_: TransactionTooLargeException) {
            CopyResult.Oversized(charCount = text.length, utf8Bytes = bytes)
        } catch (e: RuntimeException) {
            if (e.cause is TransactionTooLargeException) {
                CopyResult.Oversized(charCount = text.length, utf8Bytes = bytes)
            } else {
                CopyResult.Failed(e.message ?: "复制失败")
            }
        }
    }

    fun wasJustCopiedBySelf(text: String): Boolean {
        val elapsed = System.currentTimeMillis() - lastInternalCopyTimeMs
        if (elapsed > 3_500L) return false
        val hash = io.clipvault.app.data.importexport.ClipTextUtils.sha256Hex(null, text)
        return hash == lastInternalCopyHash
    }

    private fun scheduleAutoClearIfNeeded(sensitive: Boolean, seconds: Int, copiedText: String) {
        autoClearJob?.cancel()
        if (!sensitive || seconds <= 0) return
        autoClearJob = scope.launch {
            delay(seconds * 1000L)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@launch
            val current = readCurrentText()
            if (current == null || current == copiedText) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cm.clearPrimaryClip()
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
        }
    }

    fun buildShareTextOrFileIntent(title: String?, content: String): Intent {
        val bytes = content.toByteArray(Charsets.UTF_8).size
        return if (bytes <= SAFE_CLIPBOARD_MAX_BYTES) {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, content)
            }
        } else {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = (title ?: "clipvault_text")
                .replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5_-]"), "_")
                .take(40)
                .ifBlank { "clipvault_text" }
            val txtFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.txt")
            txtFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", txtFile)
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
