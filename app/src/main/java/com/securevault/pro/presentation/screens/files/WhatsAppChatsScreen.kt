package com.securevault.pro.presentation.screens.files

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.securevault.pro.data.file.VaultFile
import com.securevault.pro.data.imports.SharedInbox
import com.securevault.pro.data.imports.StoredWhatsAppChat
import com.securevault.pro.data.imports.WhatsAppChatReader
import com.securevault.pro.data.imports.WhatsAppChatUnit
import com.securevault.pro.data.imports.WhatsAppPackages
import com.securevault.pro.data.imports.WhatsAppStreamingImporter
import com.securevault.pro.data.imports.WhatsAppTranscript
import com.securevault.pro.data.repository.VaultRepository
import com.securevault.pro.domain.model.NoteAttachment
import com.securevault.pro.presentation.components.ChatGlyphBoard
import com.securevault.pro.presentation.components.FileUploadOverlay
import com.securevault.pro.presentation.components.GhostButton
import com.securevault.pro.presentation.components.GlassCard
import com.securevault.pro.presentation.components.GlassIconButton
import com.securevault.pro.presentation.components.GlassScaffold
import com.securevault.pro.presentation.components.ThemedIcon
import com.securevault.pro.presentation.components.ThemedIconTile
import com.securevault.pro.presentation.components.WhatsAppChatView
import com.securevault.pro.presentation.components.formatShortDate
import com.securevault.pro.presentation.components.queryDisplayName

import com.securevault.pro.presentation.theme.VaultColor
import com.securevault.pro.presentation.theme.VaultShapes
import com.securevault.pro.presentation.components.Glyph
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One conversation as the screen draws it: the bubbles it has loaded and whether more precede. */
data class OpenedWhatsAppChat(
    val chat: StoredWhatsAppChat,
    val messages: List<WhatsAppTranscript.ChatMessage>,
    val attachments: List<NoteAttachment>,
    val hasOlder: Boolean
)

data class WhatsAppChatsState(
    val open: OpenedWhatsAppChat? = null,
    val loading: Boolean = false,
    val loadingOlder: Boolean = false,
    val importing: Boolean = false,
    val importStage: String? = null,
    val importPercent: Int = 0,
    val error: String? = null,
    val notice: String? = null
)

/**
 * The read side of the conversation tables.
 *
 * A chat is opened from the rows, not from a note: the first page is the newest
 * [WhatsAppChatReader.PAGE_BUBBLES] bubbles, so a three hundred thousand message export opens in
 * the same time a small one does, and older pages arrive only when the owner asks for them.
 */
@HiltViewModel
class WhatsAppChatsViewModel @Inject constructor(
    private val reader: WhatsAppChatReader,
    private val repository: VaultRepository,
    private val streamingImporter: WhatsAppStreamingImporter,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val chats: StateFlow<List<StoredWhatsAppChat>> = reader.observeChats()
        // A database that is still migrating must not take the screen down; the list is the only
        // thing lost, and reopening the screen reads it again.
        .catch { emit(emptyList()) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(WhatsAppChatsState())
    val state: StateFlow<WhatsAppChatsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            SharedInbox.reload(context)
            SharedInbox.pending.collect { queued ->
                if (queued.isNotEmpty()) {
                    drainInbox(queued)
                }
            }
        }
    }

    private suspend fun drainInbox(queued: List<SharedInbox.Pending>) {
        withContext(Dispatchers.IO) {
            for (item in queued) {
                runCatching {
                    val streamProvider: () -> java.io.InputStream = {
                        val path = item.staged
                        if (path != null && java.io.File(path).exists()) {
                            java.io.FileInputStream(java.io.File(path))
                        } else if (item.uri != null) {
                            context.contentResolver.openInputStream(Uri.parse(item.uri))
                                ?: throw IllegalStateException("Cannot open shared stream")
                        } else {
                            throw IllegalStateException("No readable source")
                        }
                    }
                    val isArchive = item.name.lowercase().endsWith(".zip")
                    val title = WhatsAppTranscript.titleFrom(if (isArchive) item.name.removeSuffix(".zip") else item.name)
                    val request = WhatsAppStreamingImporter.Request(
                        chatId = WhatsAppChatUnit.idFor(title, item.name),
                        title = title,
                        sourceName = item.name
                    )
                    if (isArchive) {
                        streamingImporter.importArchive(request, streamProvider)
                    } else {
                        streamingImporter.importTranscript(request, streamProvider)
                    }.getOrThrow()
                    SharedInbox.clear(context, item.id)
                    repository.notifyMutation()
                }
            }
        }
    }

    fun open(chatId: String) {
        if (chatId.isBlank() || chatId == "{chatId}") return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val chat = reader.chat(chatId)
                        ?: reader.chats().firstOrNull { it.chatId.equals(chatId, ignoreCase = true) }
                        ?: reader.chats().firstOrNull().takeIf { reader.chats().size == 1 }
                        ?: return@withContext null
                    val actualCount = reader.actualMessageCount(chat.chatId)
                    val offset = (actualCount - WhatsAppChatReader.PAGE_BUBBLES).coerceAtLeast(0)
                    val bubbles = reader.bubbles(chat.chatId, WhatsAppChatReader.PAGE_BUBBLES, offset)
                    val attachments = filesForChat(chat.chatId)
                    OpenedWhatsAppChat(
                        chat = if (actualCount != chat.messageCount) chat.copy(messageCount = actualCount) else chat,
                        messages = bubbles.map { it.asMessage() },
                        attachments = attachments,
                        hasOlder = offset > 0
                    )
                }
            }.fold(
                onSuccess = { opened ->
                    _state.value = _state.value.copy(open = opened, loading = false, error = null)
                },
                onFailure = { failure ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = failure.message ?: "That conversation could not be opened."
                    )
                }
            )
        }
    }

    fun importWhatsApp(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(importing = true, importStage = "Reading export...", importPercent = 5, error = null) }
            runCatching {
                val name = queryDisplayName(context, uri, "whatsapp_export")
                val isArchive = name.lowercase().endsWith(".zip")
                val title = WhatsAppTranscript.titleFrom(if (isArchive) name.removeSuffix(".zip") else name)
                val request = WhatsAppStreamingImporter.Request(
                    chatId = WhatsAppChatUnit.idFor(title, name),
                    title = title,
                    sourceName = name
                )
                withContext(Dispatchers.IO) {
                    val streamProvider = {
                        context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open file.")
                    }
                    if (isArchive) {
                        streamingImporter.importArchive(
                            request = request,
                            source = streamProvider,
                            onProgress = { stage, percent ->
                                _state.update { it.copy(importStage = stage, importPercent = percent) }
                            }
                        )
                    } else {
                        streamingImporter.importTranscript(
                            request = request,
                            source = streamProvider,
                            onProgress = { stage, percent ->
                                _state.update { it.copy(importStage = stage, importPercent = percent) }
                            }
                        )
                    }.getOrThrow()
                }
            }.fold(
                onSuccess = { outcome ->
                    repository.notifyMutation()
                    _state.update {
                        it.copy(
                            importing = false,
                            importStage = null,
                            notice = "Imported ${outcome.messages} messages"
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            importing = false,
                            importStage = null,
                            error = err.message ?: "Failed to import WhatsApp chat"
                        )
                    }
                }
            )
        }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun loadOlder() {
        val current = _state.value.open ?: return
        if (_state.value.loadingOlder || !current.hasOlder) return
        viewModelScope.launch {
            _state.update { it.copy(loadingOlder = true) }
            val result = withContext(Dispatchers.IO) {
                val actualCount = runCatching { reader.actualMessageCount(current.chat.chatId) }
                    .getOrDefault(current.chat.messageCount)
                val offset = (current.messages.size).let { loaded ->
                    (actualCount - loaded - WhatsAppChatReader.PAGE_BUBBLES).coerceAtLeast(0)
                }
                val page = runCatching {
                    reader.bubbles(current.chat.chatId, WhatsAppChatReader.PAGE_BUBBLES, offset)
                }.getOrDefault(emptyList())
                offset to page.map { it.asMessage() }
            }
            val (offset, olderMessages) = result
            _state.update { state ->
                val open = state.open ?: return@update state
                state.copy(
                    loadingOlder = false,
                    open = open.copy(
                        messages = olderMessages + open.messages,
                        hasOlder = offset > 0
                    )
                )
            }
        }
    }

    fun close() {
        _state.value = WhatsAppChatsState()
    }

    suspend fun attachmentFile(id: String): File? = repository.fileVault.exportStreamToCache(id)

    private suspend fun filesForChat(chatId: String): List<NoteAttachment> =
        repository.fileVault.listFiles()
            .filter { it.noteId == chatId }
            .map { file -> file.toAttachment() }
}

private fun VaultFile.toAttachment() = NoteAttachment(
    id = id,
    name = name,
    mimeType = mimeType,
    size = size
)

/** WhatsApp's green, taken from the theme so every palette can restyle the cards. */
private val ChatGreen: Color get() = VaultColor.whatsAppBrand

@Composable
fun WhatsAppChatsScreen(
    initialChatId: String? = null,
    onBack: () -> Unit,
    viewModel: WhatsAppChatsViewModel = hiltViewModel(),
    filesViewModel: FilesViewModel = hiltViewModel()
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filesState by filesViewModel.state.collectAsStateWithLifecycle()
    val whatsAppHub by filesViewModel.whatsAppState.collectAsStateWithLifecycle()
    val pendingShares by filesViewModel.pendingShares.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var chatImportOpen by remember { mutableStateOf(false) }
    var whatsAppResult by remember { mutableStateOf<WhatsAppLaunch?>(null) }

    val targetId = initialChatId?.takeIf { it.isNotBlank() && it != "{chatId}" }
    androidx.compose.runtime.LaunchedEffect(targetId) {
        if (targetId != null) viewModel.open(targetId)
    }

    val chatPicker = rememberLauncherForActivityResult(DownloadsPicker()) { uri ->
        if (uri != null) {
            uri.keepReadable(context)
            viewModel.importWhatsApp(uri)
        }
    }
    val manyFilesPicker = rememberLauncherForActivityResult(DownloadsManyPicker()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { it.keepReadable(context) }
            filesViewModel.importWhatsAppPicks(uris)
        }
    }
    val whatsAppTreeGrant = rememberLauncherForActivityResult(WhatsAppTreeGrant()) { uri ->
        if (uri != null) filesViewModel.attachWhatsAppFolder(uri)
        else filesViewModel.refreshWhatsAppHub()
    }
    DisposableEffect(lifecycleOwner, chatImportOpen) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && chatImportOpen) {
                filesViewModel.refreshWhatsAppHub()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val whatsApps = remember(context) {
        WhatsAppPackages.launchable.filter { (id, _) -> isWhatsAppInstalled(context, id) }
    }
    val openImportHub: () -> Unit = {
        filesViewModel.refreshWhatsAppHub()
        chatImportOpen = true
    }

    /** A bubble's photo opens through the system viewer, decrypted to cache for that one look. */
    val openAttachment: (NoteAttachment) -> Unit = { attachment ->
        scope.launch {
            val file = viewModel.attachmentFile(attachment.id) ?: return@launch
            runCatching {
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                context.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW)
                        .setDataAndType(uri, attachment.mimeType)
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }
        }
    }

    val saveAttachmentToPhone: (NoteAttachment) -> Unit = { attachment ->
        scope.launch {
            val file = viewModel.attachmentFile(attachment.id)
            if (file == null || !file.exists()) {
                android.widget.Toast.makeText(context, "Unable to decrypt media file", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            try {
                val fileName = attachment.name.substringAfterLast('/')
                val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val target = java.io.File(downloadsDir, fileName)
                file.copyTo(target, overwrite = true)
                android.widget.Toast.makeText(context, "Saved $fileName to Downloads", android.widget.Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, "Save failed: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val opened = state.open
    GlassScaffold(
        title = opened?.chat?.title?.takeIf { it.isNotBlank() } ?: "WhatsApp conversations",
        subtitle = opened?.let { "${it.chat.messageCount} messages · encrypted at rest" }
            ?: "${chats.size} conversation${if (chats.size == 1) "" else "s"} in this vault",
        onBack = {
            if (opened != null) viewModel.close() else onBack()
        },
        actions = {
            if (opened == null) {
                GlassIconButton(
                    icon = Glyph.add,
                    contentDescription = "Import WhatsApp chat",
                    onClick = openImportHub,
                    tint = ChatGreen
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.loading -> Centered { CircularProgressIndicator(color = ChatGreen) }

                state.error != null && opened == null -> Centered {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ThemedIcon(
                            glyph = Glyph.errorOutline,
                            contentDescription = null,
                            tint = VaultColor.debit,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = state.error.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = VaultColor.textBody
                        )
                        Spacer(Modifier.height(14.dp))
                        GhostButton(
                            text = "Back to the list",
                            icon = Glyph.chevronRight,
                            onClick = viewModel::close
                        )
                    }
                }

                opened != null -> ChatBody(
                    opened = opened,
                    loadingOlder = state.loadingOlder,
                    onLoadOlder = viewModel::loadOlder,
                    onOpenAttachment = openAttachment,
                    onSaveAttachment = saveAttachmentToPhone,
                    resolveFile = { attachment -> viewModel.attachmentFile(attachment.id) },
                    modifier = Modifier.fillMaxSize()
                )

                chats.isEmpty() -> Centered {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ThemedIconTile(
                            icon = Glyph.chat,
                            contentDescription = null,
                            accent = ChatGreen,
                            size = 56.dp,
                            iconSize = 28.dp
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "No conversations stored yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColor.textStrong,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Import a WhatsApp export (.zip or .txt) and it lands here, " +
                                "one bubble per row, sealed on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColor.textFaint
                        )
                        Spacer(Modifier.height(16.dp))
                        GhostButton(
                            text = "Import WhatsApp chat",
                            icon = Glyph.uploadFile,
                            accent = ChatGreen,
                            onClick = openImportHub
                        )
                    }
                }

                else -> Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        GhostButton(
                            text = "Import WhatsApp chat",
                            icon = Glyph.add,
                            accent = ChatGreen,
                            onClick = openImportHub
                        )
                    }
                    ChatList(chats = chats, onOpen = viewModel::open, modifier = Modifier.weight(1f))
                }
            }

            FileUploadOverlay(
                visible = state.importing || filesState.upload.active,
                title = if (state.importing) "Importing WhatsApp conversation" else filesState.upload.title,
                detail = if (state.importing) (state.importStage ?: "Processing...") else filesState.upload.detail,
                percent = if (state.importing) state.importPercent else filesState.upload.percent,
                cloud = if (state.importing) false else filesState.upload.cloud,
                failed = if (state.importing) false else filesState.upload.failed,
                onStop = if (filesState.upload.active && !filesState.upload.failed) filesViewModel::cancelRunningOperation else null
            )

            WhatsAppImportDialog(
                visible = chatImportOpen,
                pending = pendingShares,
                launch = whatsAppResult,
                hub = whatsAppHub,
                installed = whatsApps,
                onOpenChat = { packageId ->
                    whatsAppResult = openWhatsAppChat(context, packageId, "")
                },
                onGrantFolder = {
                    chatImportOpen = false
                    whatsAppTreeGrant.launch(null)
                },
                onRescan = filesViewModel::refreshWhatsAppHub,
                onForgetFolder = filesViewModel::forgetWhatsAppFolder,
                onImport = { mode, selector ->
                    chatImportOpen = false
                    filesViewModel.importFromWhatsAppHub(mode, selector)
                },
                onPickFile = {
                    chatImportOpen = false
                    chatPicker.launch(arrayOf("*/*"))
                },
                onPickMany = {
                    chatImportOpen = false
                    manyFilesPicker.launch(arrayOf("*/*"))
                },
                onImportShared = {
                    chatImportOpen = false
                    filesViewModel.importPendingShares()
                },
                onDiscardShared = filesViewModel::dismissPendingShares,
                onDiscardOne = filesViewModel::dismissPendingShare,
                onDismiss = {
                    chatImportOpen = false
                    whatsAppResult = null
                }
            )
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ChatList(
    chats: List<StoredWhatsAppChat>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(chats, key = { it.chatId }) { chat ->
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(chat.chatId) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemedIconTile(
                        icon = ChatGlyphBoard.glyphFor(chat.chatId),
                        contentDescription = null,
                        accent = ChatGreen,
                        size = 42.dp,
                        iconSize = 21.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = chat.title.ifBlank { chat.contactName },
                            style = MaterialTheme.typography.titleSmall,
                            color = VaultColor.textStrong,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${chat.messageCount} messages")
                                if (chat.mediaCount > 0) append(" · ${chat.mediaCount} files")
                                if (chat.updatedAt > 0) append(" · ${formatShortDate(chat.updatedAt)}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = VaultColor.textFaint,
                            lineHeight = 15.sp
                        )
                    }
                    ThemedIcon(
                        glyph = Glyph.chevronRight,
                        contentDescription = null,
                        tint = VaultColor.textFaint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBody(
    opened: OpenedWhatsAppChat,
    loadingOlder: Boolean,
    onLoadOlder: () -> Unit,
    onOpenAttachment: (NoteAttachment) -> Unit,
    onSaveAttachment: (NoteAttachment) -> Unit,
    resolveFile: suspend (NoteAttachment) -> File?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (opened.hasOlder) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VaultColor.elevated.copy(alpha = 0.55f))
                    .clickable(enabled = !loadingOlder, onClick = onLoadOlder)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (loadingOlder) {
                    CircularProgressIndicator(
                        color = ChatGreen,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (loadingOlder) "Loading earlier messages…" else "Load earlier messages",
                    style = MaterialTheme.typography.labelMedium,
                    color = VaultColor.textBody
                )
            }
        }
        WhatsAppChatView(
            messages = opened.messages,
            attachments = opened.attachments,
            onOpenAttachment = onOpenAttachment,
            onSaveAttachment = onSaveAttachment,
            resolveFile = resolveFile,
            modifier = Modifier
                .weight(1f)
                .clip(VaultShapes.card)
        )
    }
}
