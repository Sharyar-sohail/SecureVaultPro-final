package com.securevault.pro.presentation.screens.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.securevault.pro.data.file.VaultFile
import com.securevault.pro.data.repository.VaultRepository
import com.securevault.pro.domain.model.DigitalCard
import com.securevault.pro.security.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class WalletUiState(
    val cards: List<DigitalCard> = emptyList(),
    val attachmentsByCard: Map<String, List<VaultFile>> = emptyMap(),
    val decoy: Boolean = false
)

@HiltViewModel
class WalletViewModel @Inject constructor(
    private val repository: VaultRepository,
    sessionManager: SessionManager
) : ViewModel() {

    private val attachmentsFlow = MutableStateFlow<Map<String, List<VaultFile>>>(emptyMap())

    init {
        refreshAttachments()
    }

    fun refreshAttachments() {
        viewModelScope.launch {
            val grouped = withContext(Dispatchers.IO) {
                repository.fileVault.listFiles()
                    .filter { !it.noteId.isNullOrBlank() }
                    .groupBy { it.noteId!! }
            }
            attachmentsFlow.value = grouped
        }
    }

    val state = combine(
        repository.observeCards(),
        attachmentsFlow,
        MutableStateFlow(sessionManager.isDecoy())
    ) { cards, attachments, decoy ->
        WalletUiState(
            cards = cards.sortedByDescending { it.createdAt },
            attachmentsByCard = attachments,
            decoy = decoy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WalletUiState()
    )

    suspend fun attachmentFile(id: String): File? = repository.fileVault.exportStreamToCache(id)

    fun delete(id: String) {
        viewModelScope.launch { repository.deleteCard(id) }
    }
}
