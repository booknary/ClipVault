package io.clipvault.app

import android.app.Application
import io.clipvault.app.data.db.ClipVaultDatabase
import io.clipvault.app.data.prefs.UserPreferencesRepository
import io.clipvault.app.data.repo.ClipRepository
import io.clipvault.app.security.ClipboardHelper
import io.clipvault.app.security.VaultLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: ClipVaultDatabase = ClipVaultDatabase.build(application)
    val repository: ClipRepository = ClipRepository(database)
    val preferences: UserPreferencesRepository = UserPreferencesRepository(application)
    val vaultLockManager: VaultLockManager = VaultLockManager()
    val clipboardHelper: ClipboardHelper = ClipboardHelper(application)
}

class ClipVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureDefaultList()
            container.repository.purgeExpiredTrash(retentionDays = 30)
        }
    }
}
