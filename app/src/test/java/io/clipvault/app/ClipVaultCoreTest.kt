package io.clipvault.app

import io.clipvault.app.data.db.ContentType
import io.clipvault.app.data.importexport.ClipTextUtils
import io.clipvault.app.data.importexport.MarkdownExporter
import io.clipvault.app.data.importexport.MigrationClipDto
import io.clipvault.app.data.importexport.MigrationListDto
import io.clipvault.app.data.importexport.VaultCryptoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ClipVaultCoreTest {

    @Test
    fun chunking_handlesOversizedClipLosslessly() {
        val targetLength = 260_000
        val huge = buildString(targetLength) {
            val block = "Sample oversized clipboard record 0123456789ABCDEF\n"
            while (length + block.length <= targetLength) append(block)
            while (length < targetLength) append('X')
        }
        assertEquals(targetLength, huge.length)

        val chunks = ClipTextUtils.splitChunks(huge)
        assertTrue("Expected >= 5 chunks for 260k chars", chunks.size >= 5)
        chunks.forEach { part ->
            assertTrue("Each chunk must stay safely below CursorWindow limit", part.toByteArray(Charsets.UTF_8).size < 250_000)
        }
        assertEquals(huge, chunks.joinToString(""))
        assertEquals(ClipTextUtils.PREVIEW_MAX_CHARS, ClipTextUtils.buildPreview(huge).length)
    }

    @Test
    fun detectContentType_classifiesSmartTypes() {
        assertEquals(ContentType.URL, ClipTextUtils.detectContentType("https://developer.android.com/about/versions"))
        assertEquals(ContentType.EMAIL, ClipTextUtils.detectContentType("user.name@example.com"))
        assertEquals(ContentType.PHONE, ClipTextUtils.detectContentType("+86 138-0013-8000"))
        assertEquals(ContentType.COLOR, ClipTextUtils.detectContentType("#3F51B5"))
        assertEquals(ContentType.CODE, ClipTextUtils.detectContentType("adb shell pm grant io.clipvault.app android.permission.READ_LOGS"))
        assertEquals(ContentType.TEXT, ClipTextUtils.detectContentType("这是一段普通中文笔记内容"))
    }

    @Test
    fun sensitiveListDetection_flagsPrivateLists() {
        assertTrue(ClipTextUtils.isSensitiveListName("密码"))
        assertTrue(ClipTextUtils.isSensitiveListName("卡号"))
        assertTrue(ClipTextUtils.isSensitiveListName("地址"))
        assertFalse(ClipTextUtils.isSensitiveListName("随笔笔记"))
        assertFalse(ClipTextUtils.isSensitiveListName("Clipboard"))
    }

    @Test
    fun vaultCrypto_encryptDecryptRoundTripAndRejectsWrongPassword() {
        val sampleJson = """{"schemaVersion":1,"lists":[{"name":"Vault"}],"clips":[{"content":"sample secret payload 123"}]}"""
            .toByteArray(Charsets.UTF_8)
        val encrypted = ByteArrayOutputStream()
        VaultCryptoCodec.encryptJsonToStream(sampleJson, "StrongPass!2026", encrypted)

        val decrypted = VaultCryptoCodec.decryptStreamToJsonBytes(
            ByteArrayInputStream(encrypted.toByteArray()),
            "StrongPass!2026"
        )
        assertEquals(String(sampleJson, Charsets.UTF_8), String(decrypted, Charsets.UTF_8))

        try {
            VaultCryptoCodec.decryptStreamToJsonBytes(
                ByteArrayInputStream(encrypted.toByteArray()),
                "WrongPass"
            )
            fail("Expected decryption to fail with wrong password")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("解密失败"))
        }
    }

    @Test
    fun markdownExporter_writesReadableArchive() {
        val lists = listOf(MigrationListDto(legacyId = 1, name = "随笔笔记", position = 0, isClipboard = false, isLocked = false))
        val clips = mapOf(
            1L to listOf(
                MigrationClipDto(
                    legacyId = 10,
                    listLegacyId = 1,
                    title = "随笔",
                    content = "示例笔记正文内容",
                    isPinned = true
                )
            )
        )
        val out = ByteArrayOutputStream()
        MarkdownExporter.export(out, lists, clips)
        val md = out.toString(Charsets.UTF_8.name())
        assertTrue(md.contains("## 随笔笔记 (1)"))
        assertTrue(md.contains("📌 随笔"))
        assertTrue(md.contains("示例笔记正文内容"))
    }

    @Test
    fun textOnlyHash_isDeterministicAndDistinctFromDifferentText() {
        val h1 = ClipTextUtils.textOnlyHash("最新复制的剪贴板内容")
        val h2 = ClipTextUtils.textOnlyHash("最新复制的剪贴板内容")
        val h3 = ClipTextUtils.textOnlyHash("另一条剪贴板内容")
        assertEquals(h1, h2)
        assertFalse(h1 == h3)
    }
}
