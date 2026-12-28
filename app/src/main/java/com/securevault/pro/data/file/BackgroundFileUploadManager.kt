package com.securevault.pro.data.file

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.securevault.pro.data.remote.google.AutoSyncManager
import com.securevault.pro.data.remote.google.CloudSyncManager
import com.securevault.pro.data.repository.VaultRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class BackgroundUploadState(
    val active: Boolean = false,
    val title: String = "",
    val detail: String = "",
    val percent: Int = 0,
    val cloud: Boolean = false,
    val failed: Boolean = false,
    val completedTicks: Int = 0
)

/**
 * Application-scoped upload queue so multi-file imports keep encrypting and syncing in the
 * background even when the user presses Back or leaves the Files screen.
 */
@Singleton
class BackgroundFileUploadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: VaultRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val autoSyncManager: AutoSyncManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private val queue = ArrayDeque<Uri>()
    private var totalInBatch = 0
    private var processedInBatch = 0
    private var workerJob: Job? = null

    private val _state = MutableStateFlow(BackgroundUploadState())
    val state: StateFlow<BackgroundUploadState> = _state.asStateFlow()

    fun enqueue(uris: List<Uri>) {
        if (uris.isEmpty()) return
        synchronized(queueLock) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                queue.addLast(uri)
                totalInBatch += 1
            }
            if (workerJob?.isActive == true) return
            workerJob = scope.launch { processQueue() }
        }
    }

    fun cancel() {
        synchronized(queueLock) {
            queue.clear()
            totalInBatch = 0
            processedInBatch = 0
            workerJob?.cancel()
            workerJob = null
        }
        _state.update { it.copy(active = false, title = "", detail = "", percent = 0, cloud = false, failed = false) }
    }

    private suspend fun processQueue() {
        var anyCloudMirrored = false
        var failedCount = 0
        var lastError: String? = null

        while (true) {
            val next = synchronized(queueLock) {
                if (queue.isEmpty()) {
                    workerJob = null
                    null
                } else {
                    val uri = queue.removeFirst()
                    processedInBatch += 1
                    Triple(uri, processedInBatch, totalInBatch.coerceAtLeast(processedInBatch))
                }
            } ?: break
            val (nextUri, index, total) = next

            val name = queryDisplayName(nextUri, "vault_file_$index")
            val declared = queryDocumentSize(nextUri)
            val mime = context.contentResolver.getType(nextUri)
                ?: MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"

            val prefix = if (total > 1) "File $index of $total · " else ""
            _state.update { current ->
                current.copy(
                    active = true,
                    title = if (total > 1) "Encrypting $index of $total files" else "Reading file",
                    detail = "$prefix$name",
                    percent = ((index - 1).toFloat() / total * 100f).toInt().coerceIn(2, 95),
                    cloud = false,
                    failed = false
                )
            }

            try {
                val staged = stageToCacheFile(nextUri, name, declared) { fraction ->
                    val fileProg = (fraction * 0.45f)
                    val overall = (((index - 1) + fileProg) / total * 100f).toInt().coerceIn(2, 96)
                    _state.update { current ->
                        current.copy(
                            title = if (total > 1) "Reading $index of $total" else "Reading file",
                            detail = "$prefix$name",
                            percent = overall
                        )
                    }
                }
                val entry = try {
                    val saved = repository.fileVault.saveStreamWithProgress(
                        source = staged,
                        displayName = name,
                        mimeType = mime,
                        category = repository.fileVault.guessCategory(name)
                    ) { fraction ->
                        val fileProg = 0.45f + (fraction * 0.55f)
                        val overall = (((index - 1) + fileProg) / total * 100f).toInt().coerceIn(2, 98)
                        _state.update { current ->
                            current.copy(
                                title = if (total > 1) "Encrypting $index of $total" else "Encrypting file",
                                detail = "$prefix$name",
                                percent = overall
                            )
                        }
                    }
                    saved.exceptionOrNull()?.let { throw it }
                    saved.getOrThrow()
                } finally {
                    staged.delete()
                }
                repository.refreshFileCount()
                if (entry.size <= FileVaultRepository.CLOUD_MIRROR_MAX_BYTES) {
                    anyCloudMirrored = true
                }
                _state.update { it.copy(completedTicks = it.completedTicks + 1) }
            } catch (t: Throwable) {
                failedCount += 1
                lastError = t.message
            }
        }

        val totalDone = synchronized(queueLock) {
            val done = processedInBatch
            totalInBatch = 0
            processedInBatch = 0
            done
        }

        if (failedCount > 0 && failedCount == totalDone) {
            _state.update {
                it.copy(
                    active = true,
                    title = "Upload could not finish",
                    detail = lastError ?: "One or more files could not be encrypted.",
                    percent = 100,
                    failed = true
                )
            }
            delay(2_200)
            _state.update { it.copy(active = false, failed = false) }
            return
        }

        val drive = cloudSyncManager.canAccessDrive() && anyCloudMirrored
        if (drive) {
            _state.update {
                it.copy(
                    active = true,
                    title = "Syncing to Google Drive…",
                    detail = "Background cloud backup in progress",
                    percent = 95,
                    cloud = true,
                    failed = false
                )
            }
            autoSyncManager.markDirty()
            delay(1_200)
        } else {
            _state.update {
                it.copy(
                    active = true,
                    title = if (totalDone > 1) "All $totalDone files sealed" else "Stored securely on this device",
                    detail = if (failedCount > 0) "$failedCount skipped · remaining encrypted" else "Encrypted with AES-256-GCM",
                    percent = 100,
                    cloud = false,
                    failed = false
                )
            }
            delay(1_400)
        }
        _state.update { it.copy(active = false, title = "", detail = "", percent = 0, cloud = false, failed = false) }
    }

    private fun stageToCacheFile(
        uri: Uri,
        displayName: String,
        declaredBytes: Long,
        onProgress: (Float) -> Unit
    ): File {
        val dir = File(context.cacheDir, "vault_upload_stage").apply { mkdirs() }
        val safeTail = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(48)
        val target = File(dir, "${UUID.randomUUID()}_$safeTail")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open $displayName")
        input.use { src ->
            target.outputStream().use { out ->
                val buf = ByteArray(128 * 1024)
                var copied = 0L
                while (true) {
                    val read = src.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    copied += read
                    if (declaredBytes > 0L) {
                        onProgress((copied.toFloat() / declaredBytes.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
        }
        return target
    }

    private fun queryDisplayName(uri: Uri, fallback: String): String {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun queryDocumentSize(uri: Uri): Long {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) {
                    return cursor.getLong(idx)
                }
            }
        }
        return 0L
    }
}
