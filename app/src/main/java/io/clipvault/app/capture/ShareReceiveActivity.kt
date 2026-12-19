package io.clipvault.app.capture

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import io.clipvault.app.ClipVaultApp
import io.clipvault.app.data.prefs.UserSettings
import io.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.launch

/**
 * Handles both system Share Sheet (ACTION_SEND) and Android Text Selection Toolbar (ACTION_PROCESS_TEXT).
 */
class ShareReceiveActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val incomingText = when (intent?.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }?.trim()

        if (incomingText.isNullOrEmpty()) {
            Toast.makeText(this, "未检测到可保存的文本", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val initialSubject = intent?.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val container = (application as ClipVaultApp).container

        setContent {
            val settings by container.preferences.settingsFlow.collectAsState(initial = UserSettings())
            val lists by container.repository.listsFlow.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            ClipVaultTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentPreset = settings.accentPreset
            ) {
                var title by remember { mutableStateOf(initialSubject) }
                var text by remember { mutableStateOf(incomingText) }
                var selectedListId by remember(lists) {
                    mutableStateOf(lists.firstOrNull { it.isClipboard }?.id ?: lists.firstOrNull()?.id ?: 1L)
                }

                Dialog(onDismissRequest = { finish() }) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("存入 ClipVault", style = MaterialTheme.typography.titleLarge)

                            LazyRow(
                                contentPadding = PaddingValues(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(lists, key = { it.id }) { list ->
                                    FilterChip(
                                        selected = selectedListId == list.id,
                                        onClick = { selectedListId = list.id },
                                        label = {
                                            Text(if (list.isLocked) "🔒 ${list.name}" else list.name)
                                        }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("标题（可选）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = text,
                                onValueChange = { text = it },
                                label = { Text("内容") },
                                minLines = 3,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { finish() }) { Text("取消") }
                                Button(
                                    enabled = text.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            container.repository.captureText(
                                                rawText = text,
                                                targetListId = selectedListId,
                                                title = title.ifBlank { null },
                                                sourceApp = if (intent?.action == Intent.ACTION_PROCESS_TEXT) "ProcessText" else "Share"
                                            )
                                            val targetName = lists.firstOrNull { it.id == selectedListId }?.name ?: "Clipboard"
                                            Toast.makeText(
                                                this@ShareReceiveActivity,
                                                "已存入「$targetName」",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            finish()
                                        }
                                    }
                                ) {
                                    Text("保存")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
