package io.clipvault.app

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.clipvault.app.capture.ClipboardMonitorService
import io.clipvault.app.data.db.ClipSummary
import io.clipvault.app.data.db.ContentType
import io.clipvault.app.data.importexport.ImportSummary
import io.clipvault.app.ui.MainViewModel
import io.clipvault.app.ui.UiEvent
import io.clipvault.app.ui.components.formatCharCount
import io.clipvault.app.ui.screens.CaptureCenterScreen
import io.clipvault.app.ui.screens.ClipEditorScreen
import io.clipvault.app.ui.screens.HomeScreen
import io.clipvault.app.ui.screens.ImportExportScreen
import io.clipvault.app.ui.screens.ListsManagerScreen
import io.clipvault.app.ui.screens.SettingsScreen
import io.clipvault.app.ui.screens.TrashScreen
import io.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.launch

private object Routes {
    const val HOME = "home"
    const val LISTS = "lists"
    const val CAPTURE = "capture"
    const val SETTINGS = "settings"
    const val IMPORT_EXPORT = "import_export"
    const val TRASH = "trash"
    const val EDITOR = "editor?clipId={clipId}&listId={listId}"

    fun editor(clipId: Long? = null, listId: Long = 1L): String =
        "editor?clipId=${clipId ?: -1L}&listId=$listId"
}

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory((application as ClipVaultApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settings.collectAsState()
            val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val useDarkBars = when (settings.themeMode) {
                io.clipvault.app.data.prefs.ThemeMode.SYSTEM -> systemDark
                io.clipvault.app.data.prefs.ThemeMode.LIGHT -> false
                io.clipvault.app.data.prefs.ThemeMode.DARK,
                io.clipvault.app.data.prefs.ThemeMode.AMOLED -> true
            }

            LaunchedEffect(useDarkBars) {
                val style = if (useDarkBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            // Dynamically apply FLAG_SECURE when sensitive vault is unlocked and user enabled screenshot protection
            LaunchedEffect(isVaultUnlocked, settings.secureScreenOnVault) {
                if (isVaultUnlocked && settings.secureScreenOnVault) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Sync foreground monitor service state with user toggles
            LaunchedEffect(
                settings.persistentNotification,
                settings.floatingBubble,
                settings.adbLogcatWatcher
            ) {
                ClipboardMonitorService.syncState(
                    context = this@MainActivity,
                    persistentNotification = settings.persistentNotification,
                    floatingBubble = settings.floatingBubble,
                    adbLogcatWatcher = settings.adbLogcatWatcher
                )
            }

            ClipVaultTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentPreset = settings.accentPreset
            ) {
                ClipVaultRoot(activity = this, viewModel = viewModel)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            viewModel.vaultLock.checkSessionValid()
            if (viewModel.settings.value.autoCaptureOnAppOpen) {
                viewModel.captureCurrentClipboard(silentIfEmpty = true)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (viewModel.settings.value.vaultAutoLockSeconds == 0) {
            viewModel.vaultLock.lockNow()
        }
    }
}

@Composable
private fun ClipVaultRoot(
    activity: FragmentActivity,
    viewModel: MainViewModel
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val clips by viewModel.clips.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsState()
    val trashClips by viewModel.trashClips.collectAsState()
    val trashCount by viewModel.trashCount.collectAsState()
    val activeCount by viewModel.activeCount.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val busyMessage by viewModel.busyMessage.collectAsState()

    var oversizedPrompt by remember { mutableStateOf<UiEvent.OversizedCopyPrompt?>(null) }
    var importSummaryDialog by remember { mutableStateOf<ImportSummary?>(null) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Snackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = if (event.undoDeleteIds != null) "撤销" else null,
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed && event.undoDeleteIds != null) {
                        viewModel.restoreClips(event.undoDeleteIds)
                    }
                }
                is UiEvent.OversizedCopyPrompt -> {
                    oversizedPrompt = event
                }
                is UiEvent.ImportFinished -> {
                    importSummaryDialog = event.summary
                }
            }
        }
    }

    fun requestUnlockVault(onUnlocked: () -> Unit = {}) {
        viewModel.vaultLock.authenticate(
            activity = activity,
            unlockDurationSeconds = settings.vaultAutoLockSeconds.coerceAtLeast(30),
            onSuccess = onUnlocked,
            onError = { err ->
                scope.launch { snackbarHostState.showSnackbar(err) }
            }
        )
    }

    fun shareTextSafely(title: String?, content: String) {
        val intent = viewModel.clipboardHelper.buildShareTextOrFileIntent(title, content)
        activity.startActivity(Intent.createChooser(intent, "分享剪藏内容"))
    }

    fun performSmartAction(clip: ClipSummary) {
        scope.launch {
            val full = viewModel.loadClipText(clip.id)?.trim() ?: return@launch
            val intent = when (clip.parsedContentType) {
                ContentType.URL -> Intent(Intent.ACTION_VIEW, Uri.parse(full))
                ContentType.PHONE -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:$full"))
                ContentType.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$full"))
                else -> null
            }
            if (intent != null) {
                try {
                    activity.startActivity(intent)
                } catch (_: Exception) {
                    snackbarHostState.showSnackbar("未找到可打开此内容的应用")
                }
            }
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in setOf(Routes.HOME, Routes.LISTS, Routes.CAPTURE, Routes.SETTINGS)

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == Routes.HOME,
                            onClick = {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Filled.ContentPaste, null) },
                            label = { Text("剪藏") }
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.LISTS,
                            onClick = {
                                navController.navigate(Routes.LISTS) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Filled.Folder, null) },
                            label = { Text("分类") }
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.CAPTURE,
                            onClick = {
                                navController.navigate(Routes.CAPTURE) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Filled.Radar, null) },
                            label = { Text("捕获") }
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.SETTINGS,
                            onClick = {
                                navController.navigate(Routes.SETTINGS) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Filled.Settings, null) },
                            label = { Text("设置") }
                        )
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        lists = lists,
                        clips = clips,
                        filter = filter,
                        selectedIds = selectedIds,
                        isVaultUnlocked = isVaultUnlocked,
                        compactCards = settings.compactCards,
                        activeCount = activeCount,
                        onQueryChange = viewModel::updateQuery,
                        onSelectList = viewModel::selectList,
                        onToggleOnlyPinned = viewModel::toggleOnlyPinned,
                        onToggleOnlyFavorites = viewModel::toggleOnlyFavorites,
                        onToggleContentType = viewModel::setContentTypeFilter,
                        onCaptureClipboard = { viewModel.captureCurrentClipboard(silentIfEmpty = false) },
                        onNewClip = { targetListId ->
                            navController.navigate(Routes.editor(clipId = null, listId = targetListId))
                        },
                        onOpenClip = { clip ->
                            navController.navigate(Routes.editor(clipId = clip.id, listId = clip.listId))
                        },
                        onCopyClip = viewModel::copyClip,
                        onTogglePin = viewModel::togglePin,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onDuplicateClip = viewModel::duplicateClip,
                        onShareClip = { clip ->
                            scope.launch {
                                val text = viewModel.loadClipText(clip.id) ?: return@launch
                                shareTextSafely(clip.title, text)
                            }
                        },
                        onSmartAction = ::performSmartAction,
                        onDeleteClips = viewModel::softDeleteClips,
                        onMoveClips = viewModel::moveClips,
                        onMergeSelected = viewModel::mergeSelectedClips,
                        onToggleSelection = viewModel::toggleSelection,
                        onSelectAll = viewModel::selectAllVisible,
                        onClearSelection = viewModel::clearSelection,
                        onRequestUnlockVault = { requestUnlockVault() },
                        onLockVaultNow = { viewModel.vaultLock.lockNow() },
                        onGoImport = { navController.navigate(Routes.IMPORT_EXPORT) }
                    )
                }

                composable(Routes.LISTS) {
                    ListsManagerScreen(
                        lists = lists,
                        onOpenList = { listId ->
                            viewModel.selectList(listId)
                            navController.navigate(Routes.HOME) {
                                popUpTo(Routes.HOME) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onCreateList = viewModel::createList,
                        onUpdateList = viewModel::updateList,
                        onSwapOrder = viewModel::swapListOrder,
                        onDeleteList = viewModel::deleteList
                    )
                }

                composable(Routes.CAPTURE) {
                    CaptureCenterScreen(
                        settings = settings,
                        onTogglePersistentNotification = viewModel::setPersistentNotification,
                        onToggleFloatingBubble = viewModel::setFloatingBubble,
                        onToggleAdbLogcatWatcher = viewModel::setAdbLogcatWatcher,
                        onToggleAccessibilityCapture = viewModel::setAccessibilityAutoCapture,
                        onToggleAutoCaptureOnAppOpen = viewModel::setAutoCaptureOnAppOpen,
                        onCopyCommand = { cmd ->
                            viewModel.clipboardHelper.copyText(cmd, "ADB Commands")
                            scope.launch { snackbarHostState.showSnackbar("已复制 ADB 授权命令") }
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        trashCount = trashCount,
                        activeCount = activeCount,
                        listCount = lists.size,
                        onOpenImportExport = { navController.navigate(Routes.IMPORT_EXPORT) },
                        onOpenTrash = { navController.navigate(Routes.TRASH) },
                        onSetThemeMode = viewModel::setThemeMode,
                        onSetDynamicColor = viewModel::setDynamicColor,
                        onSetAccentPreset = viewModel::setAccentPreset,
                        onSetCompactCards = viewModel::setCompactCards,
                        onSetSecureScreenOnVault = viewModel::setSecureScreenOnVault,
                        onSetVaultAutoLockSeconds = viewModel::setVaultAutoLockSeconds,
                        onSetSensitiveAutoClearSeconds = viewModel::setSensitiveAutoClearSeconds
                    )
                }

                composable(Routes.IMPORT_EXPORT) {
                    ImportExportScreen(
                        activeCount = activeCount,
                        listCount = lists.size,
                        onImportJson = { uri -> viewModel.importMigrationJson(activity, uri) },
                        onImportSqlite = { uri -> viewModel.importLegacySqlite(activity, uri) },
                        onImportEncrypted = { uri, pwd -> viewModel.importEncryptedBackup(activity, uri, pwd) },
                        onExportJson = { uri -> viewModel.exportPlainJson(activity, uri) },
                        onExportEncrypted = { uri, pwd -> viewModel.exportEncryptedBackup(activity, uri, pwd) },
                        onExportMarkdown = { uri -> viewModel.exportMarkdown(activity, uri) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.TRASH) {
                    TrashScreen(
                        trashClips = trashClips,
                        onRestore = viewModel::restoreClips,
                        onRestoreAll = viewModel::restoreAllTrash,
                        onHardDelete = viewModel::hardDeleteClips,
                        onEmptyTrash = viewModel::emptyTrash,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Routes.EDITOR,
                    arguments = listOf(
                        navArgument("clipId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("listId") { type = NavType.LongType; defaultValue = 1L }
                    )
                ) { entry ->
                    val rawClipId = entry.arguments?.getLong("clipId") ?: -1L
                    val listId = entry.arguments?.getLong("listId") ?: 1L
                    ClipEditorScreen(
                        clipId = rawClipId.takeIf { it > 0L },
                        initialListId = listId,
                        lists = lists,
                        loadClip = viewModel::loadFullClip,
                        loadChunk = viewModel::loadClipChunk,
                        expandTemplate = viewModel::expandTemplate,
                        onSave = { id, targetList, title, content, pinned, fav, tags ->
                            viewModel.saveClip(id, targetList, title, content, pinned, fav, tags) {
                                navController.popBackStack()
                            }
                        },
                        onCopyText = { text, sensitive ->
                            viewModel.clipboardHelper.copyText(
                                text = text,
                                sensitive = sensitive,
                                autoClearSeconds = settings.sensitiveAutoClearSeconds
                            )
                            scope.launch { snackbarHostState.showSnackbar("已复制文本") }
                        },
                        onShareText = ::shareTextSafely,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        // Busy progress overlay during import/export
        if (isBusy) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 8.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(14.dp))
                            Text(busyMessage, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    // Oversized Clipboard Protection Dialog (exceeds Android Binder ~1 MB limit)
    oversizedPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { oversizedPrompt = null },
            title = { Text("超长文本剪贴板保护") },
            text = {
                val mb = String.format(java.util.Locale.getDefault(), "%.2f MB", prompt.utf8Bytes / (1024.0 * 1024.0))
                Text("该条目共 ${formatCharCount(prompt.charCount)}（约 $mb），超过 Android 系统剪贴板单次 1 MB 传输上限，直接复制会被系统拦截。\n\n请选择更安全的操作：")
            },
            confirmButton = {
                Button(onClick = {
                    val clipId = prompt.clipId
                    val title = prompt.title
                    oversizedPrompt = null
                    scope.launch {
                        val full = viewModel.loadClipText(clipId) ?: return@launch
                        shareTextSafely(title, full)
                    }
                }) { Text("导出/分享为 .txt") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val clipId = prompt.clipId
                    oversizedPrompt = null
                    viewModel.copyClipPrefix(clipId)
                }) { Text("仅复制前 5 万字") }
            }
        )
    }

    // Import Summary Dialog
    importSummaryDialog?.let { summary ->
        AlertDialog(
            onDismissRequest = { importSummaryDialog = null },
            title = { Text("导入完成（${summary.sourceLabel}）") },
            text = {
                Text(
                    buildString {
                        appendLine("• 新建清单：${summary.listsCreated} 个（匹配已有 ${summary.listsMatched} 个）")
                        appendLine("• 成功导入：${summary.clipsImported} 条记录")
                        if (summary.duplicatesSkipped > 0) {
                            appendLine("• 自动去重跳过：${summary.duplicatesSkipped} 条")
                        }
                        if (summary.recoveredFromV4Count > 0) {
                            appendLine("• 额外找回原版遗失记录：${summary.recoveredFromV4Count} 条")
                        }
                        if (summary.chunkedLargeClipsCount > 0) {
                            appendLine("• 超长文本自动分块保护：${summary.chunkedLargeClipsCount} 条")
                        }
                    }.trim()
                )
            },
            confirmButton = {
                Button(onClick = {
                    importSummaryDialog = null
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                }) { Text("前往查看剪藏") }
            }
        )
    }
}
