package io.clipvault.app.data.importexport

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MarkdownExporter {
    fun export(
        output: OutputStream,
        lists: List<MigrationListDto>,
        clipsByList: Map<Long, List<MigrationClipDto>>
    ) {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8)).use { w ->
            w.write("# ClipVault 剪藏归档\n\n")
            w.write("- 导出时间：${df.format(Date())}\n")
            w.write("- 清单总数：${lists.size}\n")
            w.write("- 条目总数：${clipsByList.values.sumOf { it.size }}\n\n")

            for (list in lists) {
                val items = clipsByList[list.legacyId].orEmpty()
                w.write("---\n\n")
                w.write("## ${list.name} (${items.size})\n\n")
                for (item in items) {
                    val heading = item.title?.takeIf { it.isNotBlank() }
                        ?: item.content.lineSequence().firstOrNull()?.take(48)?.ifBlank { "未命名条目" }
                        ?: "未命名条目"
                    val pinMark = if (item.isPinned) "📌 " else ""
                    w.write("### $pinMark$heading\n\n")
                    w.write("- 时间：${df.format(Date(item.updatedAt))} | 字数：${item.content.length}\n\n")
                    w.write("```text\n")
                    w.write(item.content.replace("```", "` ` `"))
                    if (!item.content.endsWith('\n')) w.write("\n")
                    w.write("```\n\n")
                }
            }
            w.flush()
        }
    }
}
