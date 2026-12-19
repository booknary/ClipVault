package io.clipvault.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportExportScreen(
    activeCount: Int,
    listCount: Int,
    onImportJson: (Uri) -> Unit,
    onImportSqlite: (Uri) -> Unit,
    onImportEncrypted: (Uri, String) -> Unit,
    onExportJson: (Uri) -> Unit,
    onExportEncrypted: (Uri, String) -> Unit,
    onExportMarkdown: (Uri) -> Unit,
    onBack: () -> Unit
) {
    var pendingDecryptUri by remember { mutableStateOf<Uri?>(null) }
    var pendingEncryptUri by remember { mutableStateOf<Uri?>(null) }

    val dateTag = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date()) }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportJson) }

    val sqliteImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportSqlite) }

    val encryptedImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) pendingDecryptUri = uri }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(onExportJson) }

    val encryptedExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) pendingEncryptUri = uri }

    val mdExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri -> uri?.let(onExportMarkdown) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("数据迁移与加密备份") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "当前本地数据：$listCount 个清单 · $activeCount 条有效剪藏",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "所有导入均内置 SHA-256 自动去重，重复导入不会产生重复记录；超长文本（如 80 万字以上）自动启用分块安全读写。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text("导入数据", style = MaterialTheme.typography.titleMedium)

            ActionCard(
                icon = Icons.Filled.FileDownload,
                title = "一键导入 ClipVault 迁移包 (.json)",
                subtitle = "选择 ClipVault 导出的 JSON 迁移包或备份文件，完整导入分类清单与历史记录，并自动为常见敏感分类开启私密保护。",
                buttonText = "选择 .json 迁移包",
                primary = true,
                onClick = { jsonImportLauncher.launch(arrayOf("application/json", "*/*")) }
            )

            ActionCard(
                icon = Icons.Filled.Storage,
                title = "直接导入原版 Clipper2.sqlite3",
                subtitle = "无需电脑中转：手机本地直接安全解析原版 Clipper+ SQLite 数据库，自动合并 clippings_v4 找回丢失项并分块读取超大文本。",
                buttonText = "选择 Clipper2.sqlite3",
                primary = false,
                onClick = { sqliteImportLauncher.launch(arrayOf("*/*")) }
            )

            ActionCard(
                icon = Icons.Filled.EnhancedEncryption,
                title = "恢复 AES-256 加密备份 (.clipvault)",
                subtitle = "输入你设定的备份密码，从加密备份文件无损还原所有清单与内容。",
                buttonText = "选择 .clipvault 文件",
                primary = false,
                onClick = { encryptedImportLauncher.launch(arrayOf("*/*")) }
            )

            Spacer(Modifier.height(4.dp))
            Text("导出与归档", style = MaterialTheme.typography.titleMedium)

            ActionCard(
                icon = Icons.Filled.EnhancedEncryption,
                title = "导出 AES-256-GCM 加密备份 (.clipvault)",
                subtitle = "使用 PBKDF2 + AES-256-GCM 强加密并 GZIP 压缩，适合安全保存到网盘、NAS 或换机迁移。",
                buttonText = "加密导出",
                primary = true,
                onClick = { encryptedExportLauncher.launch("ClipVault_Backup_$dateTag.clipvault") }
            )

            ActionCard(
                icon = Icons.Filled.FileUpload,
                title = "导出明文 JSON 备份 (.json)",
                subtitle = "标准 UTF-8 结构化数据，便于跨平台查看或脚本处理（注意保管敏感清单内容）。",
                buttonText = "导出 JSON",
                primary = false,
                onClick = { jsonExportLauncher.launch("ClipVault_Export_$dateTag.json") }
            )

            ActionCard(
                icon = Icons.Filled.Description,
                title = "导出 Markdown 人类可读归档 (.md)",
                subtitle = "按清单分组生成可直接在 Obsidian / Notion / 编辑器中阅读的完整文字档案。",
                buttonText = "导出 Markdown",
                primary = false,
                onClick = { mdExportLauncher.launch("ClipVault_Archive_$dateTag.md") }
            )
        }
    }

    pendingDecryptUri?.let { uri ->
        PasswordPromptDialog(
            title = "输入备份密码以解密",
            confirmText = "解密并导入",
            onDismiss = { pendingDecryptUri = null },
            onConfirm = { pwd ->
                onImportEncrypted(uri, pwd)
                pendingDecryptUri = null
            }
        )
    }

    pendingEncryptUri?.let { uri ->
        PasswordPromptDialog(
            title = "设定 AES-256 备份密码",
            confirmText = "立即加密导出",
            requireConfirmInput = true,
            onDismiss = { pendingEncryptUri = null },
            onConfirm = { pwd ->
                onExportEncrypted(uri, pwd)
                pendingEncryptUri = null
            }
        )
    }
}

@Composable
private fun ActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonText: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            if (primary) {
                Button(onClick = onClick) { Text(buttonText) }
            } else {
                OutlinedButton(onClick = onClick) { Text(buttonText) }
            }
        }
    }
}

@Composable
private fun PasswordPromptDialog(
    title: String,
    confirmText: String,
    requireConfirmInput: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pwd by remember { mutableStateOf("") }
    var pwd2 by remember { mutableStateOf("") }
    val valid = pwd.length >= 4 && (!requireConfirmInput || pwd == pwd2)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text("密码（至少 4 位）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (requireConfirmInput) {
                    OutlinedTextField(
                        value = pwd2,
                        onValueChange = { pwd2 = it },
                        label = { Text("再次确认密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = pwd2.isNotEmpty() && pwd != pwd2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = { onConfirm(pwd) }) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
