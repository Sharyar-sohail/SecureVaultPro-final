package com.securevault.pro.presentation.screens.wallet

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.securevault.pro.domain.model.CardTypes
import com.securevault.pro.presentation.components.GhostButton
import com.securevault.pro.presentation.components.GlassCard
import com.securevault.pro.presentation.components.GlassScaffold
import com.securevault.pro.presentation.components.GradientButton
import com.securevault.pro.presentation.components.Pill
import com.securevault.pro.presentation.components.SectionHeader
import com.securevault.pro.presentation.components.ThemedIcon
import com.securevault.pro.presentation.components.VaultTextField
import com.securevault.pro.presentation.screens.scanner.CaptureTarget
import com.securevault.pro.presentation.screens.scanner.newCaptureTarget
import com.securevault.pro.presentation.theme.VaultColor
import com.securevault.pro.presentation.theme.VaultShapes
import com.securevault.pro.presentation.components.Glyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CardEditorScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: CardEditorViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCapture by remember { mutableStateOf<CaptureTarget?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val target = pendingCapture
        pendingCapture = null
        if (target == null) return@rememberLauncherForActivityResult
        if (success) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { target.file.readBytes() }.getOrNull()
                }
                runCatching { withContext(Dispatchers.IO) { target.file.delete() } }
                if (bytes != null && bytes.isNotEmpty()) {
                    viewModel.attachCameraBytes(bytes)
                }
            }
        } else {
            runCatching { target.file.delete() }
        }
    }

    val launchCamera: () -> Unit = {
        runCatching {
            val target = newCaptureTarget(context)
            pendingCapture = target
            cameraLauncher.launch(target.uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
    }

    val takePhoto: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachImages(uris)
    }

    val openAttachment: (CardAttachmentItem) -> Unit = { item ->
        scope.launch {
            val file = viewModel.attachmentFile(item.id) ?: return@launch
            runCatching {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                context.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, item.mimeType)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }
        }
    }

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    GlassScaffold(
        title = if (state.isNew) "New card" else "Edit card",
        subtitle = "Number, CVV and PIN sealed at rest",
        onBack = onBack
    ) { padding ->
        if (state.loading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = VaultColor.accent)
            }
            return@GlassScaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val start = remember(state.gradientStart) { colorOf(state.gradientStart, 0xFF1E273E) }
            val end = remember(state.gradientEnd) { colorOf(state.gradientEnd, 0xFF141B2D) }
            val ink = VaultColor.onGradient(listOf(start, end))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .shadow(
                        elevation = 16.dp,
                        shape = VaultShapes.card,
                        ambientColor = Color.Black.copy(alpha = 0.35f),
                        spotColor = start.copy(alpha = 0.45f)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.20f), VaultShapes.card)
                    .clip(VaultShapes.card)
                    .background(Brush.linearGradient(listOf(start, end)))
            ) {
                // Specular top reflection line
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.45f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = state.bankName.uppercase().ifBlank { state.nickname.uppercase().ifBlank { "YOUR CARD" } },
                            style = MaterialTheme.typography.labelMedium,
                            color = ink.copy(alpha = 0.85f),
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = state.type,
                            style = MaterialTheme.typography.labelSmall,
                            color = ink.copy(alpha = 0.7f),
                            letterSpacing = 1.sp
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ThemedIcon(
                        glyph = Glyph.creditCard,
                        contentDescription = null,
                        tint = VaultColor.warning,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "••••  ••••  ••••  ${state.last4.ifBlank { "••••" }}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp
                        ),
                        color = ink
                    )
                    Spacer(Modifier.weight(1f))
                    Row {
                        Text(
                            text = state.holderName.uppercase().ifBlank { "CARD HOLDER" },
                            style = MaterialTheme.typography.labelSmall,
                            color = ink.copy(alpha = 0.75f),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = state.expiryLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = ink.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            if (state.sealed) {
                Text(
                    text = "Some stored values are sealed on another device and cannot be displayed. Enter new values to replace them.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VaultColor.warning,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            SectionHeader(title = "Section & type")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CardTypes) { type ->
                    val label = when (type) {
                        "ID" -> "ID / License"
                        "VEHICLE" -> "Vehicle"
                        "BANKING" -> "Banking"
                        else -> type.lowercase().replaceFirstChar { it.uppercase() }
                    }
                    Pill(
                        label = label,
                        selected = state.type == type,
                        onClick = { viewModel.setType(type) }
                    )
                }
            }

            val isId = state.type == "ID"
            val isVehicle = state.type == "VEHICLE"
            val isBanking = state.type == "BANKING"
            val isPayment = state.type == "CREDIT" || state.type == "DEBIT"

            SectionHeader(title = "Details")
            VaultTextField(
                value = state.nickname,
                onValueChange = viewModel::setNickname,
                label = when {
                    isId -> "Document title (CNIC, Passport, License)"
                    isVehicle -> "Vehicle name / model"
                    isBanking -> "Account / card label"
                    else -> "Nickname"
                },
                placeholder = when {
                    isId -> "e.g. National ID / Driving License"
                    isVehicle -> "e.g. Honda Civic 2022"
                    isBanking -> "e.g. Meezan Salary Account"
                    else -> "Everyday spending"
                },
                leadingIcon = Glyph.badge,
                imeAction = ImeAction.Next
            )
            VaultTextField(
                value = state.bankName,
                onValueChange = viewModel::setBank,
                label = when {
                    isId -> "Issuing authority / country"
                    isVehicle -> "Chassis / engine / policy no."
                    isBanking -> "Bank & branch"
                    else -> "Bank or issuer"
                },
                leadingIcon = if (isVehicle) Glyph.directionsCar else Glyph.accountBalance,
                imeAction = ImeAction.Next
            )
            VaultTextField(
                value = state.holderName,
                onValueChange = viewModel::setHolder,
                label = when {
                    isId -> "Full name on ID"
                    isVehicle -> "Registered owner"
                    isBanking -> "Account title"
                    else -> "Cardholder name"
                },
                leadingIcon = Glyph.person,
                imeAction = ImeAction.Next
            )
            VaultTextField(
                value = state.number,
                onValueChange = viewModel::setNumber,
                label = when {
                    isId -> "ID / License number"
                    isVehicle -> "Registration / plate number"
                    isBanking -> "Account number / IBAN"
                    else -> "Card number"
                },
                placeholder = when {
                    isId -> "e.g. 35202-1234567-1"
                    isVehicle -> "e.g. LEA-22-4567"
                    isBanking -> "Account or IBAN"
                    else -> "16 digits"
                },
                keyboardType = if (isPayment) KeyboardType.Number else KeyboardType.Text,
                leadingIcon = if (isId) Glyph.badge else if (isVehicle) Glyph.directionsCar else Glyph.creditCard,
                supportingText = "Encrypted at rest with your hardware-backed vault key",
                imeAction = ImeAction.Next
            )
            if (!isId && !isVehicle) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VaultTextField(
                        value = state.cvv,
                        onValueChange = viewModel::setCvv,
                        label = if (isBanking) "Branch / SWIFT" else "CVV",
                        isPassword = !isBanking,
                        keyboardType = if (isBanking) KeyboardType.Text else KeyboardType.NumberPassword,
                        modifier = Modifier.weight(1f),
                        imeAction = ImeAction.Next
                    )
                    VaultTextField(
                        value = state.pin,
                        onValueChange = viewModel::setPin,
                        label = "PIN",
                        isPassword = true,
                        keyboardType = KeyboardType.NumberPassword,
                        modifier = Modifier.weight(1f),
                        imeAction = ImeAction.Next
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultTextField(
                    value = state.monthText,
                    onValueChange = viewModel::setMonth,
                    label = if (isId || isVehicle) "Expiry month" else "Expiry month",
                    placeholder = "MM",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                    imeAction = ImeAction.Next
                )
                VaultTextField(
                    value = state.yearText,
                    onValueChange = viewModel::setYear,
                    label = if (isId || isVehicle) "Expiry year" else "Expiry year",
                    placeholder = "YY",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                    imeAction = ImeAction.Next
                )
            }

            SectionHeader(title = "Card colour")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CardEditorViewModel.CardGradientPresets) { preset ->
                    val selected = preset.first == state.gradientStart && preset.second == state.gradientEnd
                    val swatch = listOf(
                        colorOf(preset.first, 0xFF1E273E),
                        colorOf(preset.second, 0xFF141B2D)
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 66.dp, height = 42.dp)
                            .clip(VaultShapes.input)
                            .background(Brush.linearGradient(swatch))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) VaultColor.accent else VaultColor.hairline,
                                shape = VaultShapes.input
                            )
                            .clickable { viewModel.setGradient(preset.first, preset.second) }
                    ) {
                        if (selected) {
                            ThemedIcon(
                                glyph = Glyph.palette,
                                contentDescription = null,
                                tint = VaultColor.onGradient(swatch),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(16.dp)
                            )
                        }
                    }
                }
            }

            SectionHeader(title = "Card copy & photos")
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = VaultColor.accent,
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "Attach front/back photos of your banking card, ID card, driving license, or vehicle documents. Stored encrypted inside your vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColor.textBody,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(
                        text = "Take photo",
                        icon = Glyph.cameraAlt,
                        accent = VaultColor.accent,
                        modifier = Modifier.weight(1f),
                        enabled = !state.attaching && !state.decoy,
                        onClick = takePhoto
                    )
                    GhostButton(
                        text = "Gallery",
                        icon = Glyph.photoLibrary,
                        accent = VaultColor.credit,
                        modifier = Modifier.weight(1f),
                        enabled = !state.attaching && !state.decoy,
                        onClick = {
                            galleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }
                if (state.attaching) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VaultColor.accent
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Encrypting photo...",
                            style = MaterialTheme.typography.labelSmall,
                            color = VaultColor.textBody
                        )
                    }
                }
                if (state.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.attachments, key = { it.id }) { attachment ->
                            Box(
                                modifier = Modifier
                                    .size(width = 112.dp, height = 84.dp)
                                    .clip(VaultShapes.input)
                                    .background(VaultColor.elevated)
                                    .border(1.dp, VaultColor.hairline, VaultShapes.input)
                                    .clickable { openAttachment(attachment) }
                            ) {
                                if (attachment.preview != null) {
                                    Image(
                                        bitmap = attachment.preview.asImageBitmap(),
                                        contentDescription = attachment.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    ThemedIcon(
                                        glyph = Glyph.image,
                                        contentDescription = attachment.name,
                                        tint = VaultColor.accent,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(28.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .clickable { viewModel.removeAttachment(attachment.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    ThemedIcon(
                                        glyph = Glyph.close,
                                        contentDescription = "Remove photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SectionHeader(title = "Notes")
            VaultTextField(
                value = state.notes,
                onValueChange = viewModel::setNotes,
                label = "Card notes",
                placeholder = "Rewards, limits, cancellation line…",
                leadingIcon = Glyph.description,
                singleLine = false,
                minLines = 3,
                imeAction = ImeAction.Default
            )

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = VaultColor.warning,
                borderColor = VaultColor.warning.copy(alpha = 0.2f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemedIcon(
                        glyph = Glyph.lock,
                        contentDescription = null,
                        tint = VaultColor.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Card number, CVV, PIN and notes are individually sealed with AES-256-GCM. Only a masked ending is shown in lists.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VaultColor.textBody,
                        lineHeight = 16.sp
                    )
                }
            }

            if (state.error != null) {
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColor.debit,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            GradientButton(
                text = if (state.isNew) "Save card" else "Update card",
                icon = Glyph.creditCard,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.canSave,
                loading = state.saving,
                onClick = viewModel::save
            )
        }
    }
}

private fun colorOf(value: String, fallback: Long): Color {
    return try {
        Color(android.graphics.Color.parseColor(value))
    } catch (_: Throwable) {
        Color(fallback)
    }
}
