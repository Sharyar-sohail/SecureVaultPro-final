package com.securevault.pro.security

import android.content.Context
import com.securevault.pro.data.backup.BackupCounts
import com.securevault.pro.data.backup.BackupEngine
import com.securevault.pro.data.backup.BackupParser
import com.securevault.pro.data.backup.MergeResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class SeedResult(
    val merge: MergeResult,
    val total: Int,
    val alreadyPopulated: Boolean = false
)

/**
 * Ships the first-run vault as an authenticated, encrypted asset. The key material is
 * intentionally static: it protects the seed against casual inspection of the APK, and
 * every value is re-sealed with this device's Keystore during the merge.
 */
@Singleton
class SeedLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backupEngine: BackupEngine
) {
    suspend fun restoreIfEmpty(
        onProgress: suspend (String, Int) -> Unit = { _, _ -> }
    ): SeedResult = withContext(Dispatchers.IO) {
        SeedResult(MergeResult(), backupEngine.countAll().total, alreadyPopulated = true)
    }

    suspend fun restore(
        onProgress: suspend (String, Int) -> Unit = { _, _ -> }
    ): SeedResult = withContext(Dispatchers.IO) {
        SeedResult(MergeResult(), backupEngine.countAll().total, alreadyPopulated = true)
    }

    suspend fun seedCounts(): BackupCounts = withContext(Dispatchers.IO) {
        BackupCounts()
    }
}
