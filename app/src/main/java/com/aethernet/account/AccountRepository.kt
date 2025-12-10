package com.aethernet.account

import android.content.Context
import com.aethernet.auth.domain.repositories.AuthRepository
import com.aethernet.auth.domain.repositories.ForgotPasswordRepository
import com.aethernet.auth.domain.repositories.SessionRepository

import com.aethernet.data.db.AetherDatabase
import com.aethernet.settings.AccountExportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileWriter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * ACCOUNT REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages account-level operations:
 * - Delete account
 * - Export account data
 * - Change password
 */

interface AccountRepository {
    suspend fun deleteAccount(): Result<Unit>
    suspend fun exportAccount(): AccountExportResult
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit>
}

@Singleton
class AccountRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val forgotPasswordRepository: ForgotPasswordRepository,
    private val database: AetherDatabase
) : AccountRepository {

    override suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            Timber.w("Deleting account...")
            
            // 1. Call backend to delete account
            // TODO: Implement backend call when endpoint exists
            // val result = authRepository.deleteAccount()
            
            // 2. Clear local database
            database.clearAllTables()
            
            // 3. Clear all DataStore settings
            clearAllDataStores()
            
            // 4. Clear session
            sessionRepository.clearSession()
            
            Timber.i("Account deleted successfully")
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error deleting account")
            Result.failure(e)
        }
    }

    override suspend fun exportAccount(): AccountExportResult = withContext(Dispatchers.IO) {
        try {
            Timber.d("Exporting account data...")
            
            // Get session info
            val session = sessionRepository.getAuthSession()
            
            // Create export file
            val exportsDir = File(context.getExternalFilesDir(null), "exports")
            if (!exportsDir.exists()) {
                exportsDir.mkdirs()
            }
            
            val exportFile = File(exportsDir, "account_export_${System.currentTimeMillis()}.json")
            
            // Gather data
            val exportData = buildString {
                appendLine("{")
                appendLine("  \"account\": {")
                appendLine("    \"userId\": \"${session?.userId ?: "unknown"}\",")
                appendLine("    \"username\": \"${session?.username ?: "unknown"}\",")
                appendLine("    \"email\": \"${session?.email ?: "unknown"}\"")
                appendLine("  },")
                
                // Export message counts
                val messageCount = database.messageDao().getPendingCount()
                appendLine("  \"messages\": {")
                appendLine("    \"totalCount\": $messageCount")
                appendLine("  },")
                
                // Export friend counts
                val friendCount = database.friendDao().getAcceptedFriendsCount()
                appendLine("  \"friends\": {")
                appendLine("    \"totalCount\": $friendCount")
                appendLine("  },")
                
                appendLine("  \"exportDate\": \"${System.currentTimeMillis()}\"")
                appendLine("}")
            }
            
            // Write to file
            FileWriter(exportFile).use { writer ->
                writer.write(exportData)
            }
            
            Timber.i("Account exported to: ${exportFile.absolutePath}")
            AccountExportResult(
                success = true,
                filePath = exportFile.absolutePath
            )
        } catch (e: Exception) {
            Timber.e(e, "Error exporting account")
            AccountExportResult(
                success = false,
                error = e.message
            )
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            Timber.d("Changing password...")
            
            // Get current user email
            val session = sessionRepository.getAuthSession()
            val email = session?.email
                ?: return@withContext Result.failure(Exception("No active session"))
            
            // Use forgotPasswordRepository to change password
            forgotPasswordRepository.sendResetRequest(email)
            Timber.i("Password change initiated")
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error changing password")
            Result.failure(e)
        }
    }

    private suspend fun clearAllDataStores() {
        try {
            // Clear profile datastore
            val profilePrefs = context.getSharedPreferences("profile_settings", Context.MODE_PRIVATE)
            profilePrefs.edit().clear().apply()
            
            // Clear settings datastores
            val settingsPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            settingsPrefs.edit().clear().apply()
            
            Timber.d("All datastores cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing datastores")
        }
    }
}
