package com.securevault.pro.presentation.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.securevault.pro.presentation.theme.VaultPaletteController
import com.securevault.pro.presentation.theme.VaultPalettes

private enum class ThemePlateShape {
    HEXAGON,
    CIRCLE,
    CHAMFER_OCTAGON,
    SQUIRCLE,
    SHARP_FRAME,
    DIAMOND_CREST,
    DOUBLE_RING,
    HARD_STAMP,
    PILL_LAYER,
    SOFT_CLAY
}

private enum class ThemeGlyphFlavor {
    DEFAULT,
    TECH_BIOMETRIC,
    CLASSIC_VAULT,
    EDITORIAL_MINIMAL
}

private data class ThemeIconIdentity(
    val shape: ThemePlateShape,
    val flavor: ThemeGlyphFlavor,
    val cornerReticles: Boolean = false,
    val offsetShadow: Boolean = false,
    val metallicTrim: Boolean = false,
    val frostedRing: Boolean = false,
    val solidFill: Boolean = true
)

private val themeIdentities: Map<String, ThemeIconIdentity> = mapOf(
    "eclipse_dark" to ThemeIconIdentity(ThemePlateShape.HEXAGON, ThemeGlyphFlavor.TECH_BIOMETRIC, cornerReticles = true, solidFill = false),
    "alabaster_light" to ThemeIconIdentity(ThemePlateShape.CIRCLE, ThemeGlyphFlavor.EDITORIAL_MINIMAL, frostedRing = true, solidFill = true),
    "hyperion" to ThemeIconIdentity(ThemePlateShape.CHAMFER_OCTAGON, ThemeGlyphFlavor.TECH_BIOMETRIC, cornerReticles = true, frostedRing = true, solidFill = false),
    "aurora" to ThemeIconIdentity(ThemePlateShape.DOUBLE_RING, ThemeGlyphFlavor.EDITORIAL_MINIMAL, frostedRing = true, solidFill = true),
    "solstice" to ThemeIconIdentity(ThemePlateShape.HARD_STAMP, ThemeGlyphFlavor.CLASSIC_VAULT, offsetShadow = true, solidFill = true),
    "oneui" to ThemeIconIdentity(ThemePlateShape.SQUIRCLE, ThemeGlyphFlavor.EDITORIAL_MINIMAL, solidFill = true),
    "aqua" to ThemeIconIdentity(ThemePlateShape.PILL_LAYER, ThemeGlyphFlavor.CLASSIC_VAULT, frostedRing = true, solidFill = false),
    "lime" to ThemeIconIdentity(ThemePlateShape.SHARP_FRAME, ThemeGlyphFlavor.TECH_BIOMETRIC, offsetShadow = true, solidFill = true),
    "dark" to ThemeIconIdentity(ThemePlateShape.CHAMFER_OCTAGON, ThemeGlyphFlavor.CLASSIC_VAULT, metallicTrim = true, solidFill = false),
    "noir" to ThemeIconIdentity(ThemePlateShape.DIAMOND_CREST, ThemeGlyphFlavor.CLASSIC_VAULT, metallicTrim = true, solidFill = false),
    "mint" to ThemeIconIdentity(ThemePlateShape.SOFT_CLAY, ThemeGlyphFlavor.EDITORIAL_MINIMAL, frostedRing = true, solidFill = true),
    "sunset" to ThemeIconIdentity(ThemePlateShape.DOUBLE_RING, ThemeGlyphFlavor.CLASSIC_VAULT, solidFill = true),
    "arctic" to ThemeIconIdentity(ThemePlateShape.CIRCLE, ThemeGlyphFlavor.TECH_BIOMETRIC, frostedRing = true, solidFill = false),
    "voltra" to ThemeIconIdentity(ThemePlateShape.SHARP_FRAME, ThemeGlyphFlavor.TECH_BIOMETRIC, cornerReticles = true, solidFill = false),
    "neon_cyan" to ThemeIconIdentity(ThemePlateShape.HEXAGON, ThemeGlyphFlavor.CLASSIC_VAULT, cornerReticles = true, solidFill = false),
    "royal" to ThemeIconIdentity(ThemePlateShape.DIAMOND_CREST, ThemeGlyphFlavor.CLASSIC_VAULT, metallicTrim = true, solidFill = true),
    "neon_magenta" to ThemeIconIdentity(ThemePlateShape.HARD_STAMP, ThemeGlyphFlavor.TECH_BIOMETRIC, cornerReticles = true, solidFill = false),
    "sakura" to ThemeIconIdentity(ThemePlateShape.SOFT_CLAY, ThemeGlyphFlavor.CLASSIC_VAULT, solidFill = true),
    "neon_plasma" to ThemeIconIdentity(ThemePlateShape.PILL_LAYER, ThemeGlyphFlavor.TECH_BIOMETRIC, cornerReticles = true, solidFill = false)
)

private fun glyphForModule(module: VaultModule, flavor: ThemeGlyphFlavor): Glyph = when (flavor) {
    ThemeGlyphFlavor.TECH_BIOMETRIC -> when (module) {
        VaultModule.PASSWORDS -> Glyph.fingerprint
        VaultModule.TWO_FA -> Glyph.pin
        VaultModule.CARDS -> Glyph.contactless
        VaultModule.CRYPTO -> Glyph.memory
        VaultModule.NOTES -> Glyph.edit
        VaultModule.CONTACTS -> Glyph.badge
        VaultModule.FILES -> Glyph.folderOpen
        VaultModule.SCAN -> Glyph.qrCodeScanner
        VaultModule.BACKUP -> Glyph.fileDownload
        VaultModule.HEALTH -> Glyph.healthAndSafety
        VaultModule.SYNC -> Glyph.bolt
        VaultModule.TOOLS -> Glyph.autoFixHigh
        VaultModule.STEGO -> Glyph.visibilityOff
        VaultModule.HOME -> Glyph.home
    }
    ThemeGlyphFlavor.EDITORIAL_MINIMAL -> when (module) {
        VaultModule.PASSWORDS -> Glyph.lock
        VaultModule.TWO_FA -> Glyph.timer
        VaultModule.CARDS -> Glyph.accountBalance
        VaultModule.CRYPTO -> Glyph.currencyBitcoin
        VaultModule.NOTES -> Glyph.description
        VaultModule.CONTACTS -> Glyph.person
        VaultModule.FILES -> Glyph.insertDriveFile
        VaultModule.SCAN -> Glyph.documentScanner
        VaultModule.BACKUP -> Glyph.cloudDownload
        VaultModule.HEALTH -> Glyph.checkCircle
        VaultModule.SYNC -> Glyph.cloudDone
        VaultModule.TOOLS -> Glyph.settings
        VaultModule.STEGO -> Glyph.photoLibrary
        VaultModule.HOME -> Glyph.home
    }
    ThemeGlyphFlavor.CLASSIC_VAULT,
    ThemeGlyphFlavor.DEFAULT -> when (module) {
        VaultModule.PASSWORDS -> Glyph.key
        VaultModule.TWO_FA -> Glyph.shield
        VaultModule.CARDS -> Glyph.creditCard
        VaultModule.CRYPTO -> Glyph.currencyBitcoin
        VaultModule.NOTES -> Glyph.notes
        VaultModule.CONTACTS -> Glyph.contacts
        VaultModule.FILES -> Glyph.folder
        VaultModule.SCAN -> Glyph.qrCode
        VaultModule.BACKUP -> Glyph.cloudUpload
        VaultModule.HEALTH -> Glyph.security
        VaultModule.SYNC -> Glyph.sync
        VaultModule.TOOLS -> Glyph.bolt
        VaultModule.STEGO -> Glyph.image
        VaultModule.HOME -> Glyph.home
    }
}

/**
 * Draws a theme-unique module icon: each of the 19 themes has its own plate silhouette,
 * surface/frame/reticle treatment, and glyph family so no two themes look identical.
 */
@Composable
fun BrandModuleIcon(
    module: VaultModule,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    themeId: String? = null,
    contentDescription: String? = module.label
) {
    val activeId = themeId ?: VaultPaletteController.current.id
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Crossfade(targetState = activeId to module, label = "brandIconSet") { (id, mod) ->
            val identity = themeIdentities[id] ?: ThemeIconIdentity(
                ThemePlateShape.SQUIRCLE,
                ThemeGlyphFlavor.DEFAULT
            )
            val palette = VaultPalettes.find(id)
            val accent = BrandIconCatalog.accent(id, mod)
            val glyph = glyphForModule(mod, identity.flavor)
            val glyphTint = if (identity.solidFill) Color.White else accent

            Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    val strokePx = (w * 0.065f).coerceAtLeast(1.2f)
                    val fillBrush = if (identity.solidFill) {
                        Brush.linearGradient(
                            listOf(accent, accent.copy(alpha = 0.78f)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(
                                accent.copy(alpha = 0.22f),
                                palette.abyssSurface.copy(alpha = 0.92f)
                            ),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    }

                    if (identity.offsetShadow) {
                        val off = w * 0.08f
                        drawRoundRect(
                            color = palette.textPrimary.copy(alpha = 0.82f),
                            topLeft = Offset(off, off),
                            size = Size(w - off, h - off),
                            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f)
                        )
                    }

                    when (identity.shape) {
                        ThemePlateShape.HEXAGON -> {
                            val p = polygonPath(w, h, sides = 6, rotationRad = -Math.PI / 2.0)
                            drawPath(p, fillBrush)
                            drawPath(p, accent.copy(alpha = 0.85f), style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.CIRCLE -> {
                            val r = (w.coerceAtMost(h) / 2f) - strokePx * 0.5f
                            drawCircle(fillBrush, radius = r)
                            drawCircle(accent.copy(alpha = 0.75f), radius = r, style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.CHAMFER_OCTAGON -> {
                            val cut = w * 0.22f
                            val p = Path().apply {
                                moveTo(cut, 0f); lineTo(w - cut, 0f)
                                lineTo(w, cut); lineTo(w, h - cut)
                                lineTo(w - cut, h); lineTo(cut, h)
                                lineTo(0f, h - cut); lineTo(0f, cut)
                                close()
                            }
                            drawPath(p, fillBrush)
                            drawPath(p, accent, style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.DIAMOND_CREST -> {
                            val p = Path().apply {
                                moveTo(w * 0.5f, 0f)
                                lineTo(w, h * 0.35f)
                                lineTo(w * 0.84f, h * 0.92f)
                                lineTo(w * 0.5f, h)
                                lineTo(w * 0.16f, h * 0.92f)
                                lineTo(0f, h * 0.35f)
                                close()
                            }
                            drawPath(p, fillBrush)
                            val rimColor = if (identity.metallicTrim) palette.amber else accent
                            drawPath(p, rimColor.copy(alpha = 0.9f), style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.DOUBLE_RING -> {
                            val rOuter = (w.coerceAtMost(h) / 2f) - strokePx * 0.5f
                            val rInner = rOuter * 0.80f
                            drawCircle(fillBrush, radius = rOuter)
                            drawCircle(accent.copy(alpha = 0.65f), radius = rOuter, style = Stroke(width = strokePx * 0.8f))
                            drawCircle(Color.White.copy(alpha = 0.35f), radius = rInner, style = Stroke(width = strokePx * 0.6f))
                        }
                        ThemePlateShape.SHARP_FRAME -> {
                            val r = CornerRadius(w * 0.08f, w * 0.08f)
                            drawRoundRect(fillBrush, cornerRadius = r)
                            drawRoundRect(accent, cornerRadius = r, style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.HARD_STAMP -> {
                            val pad = w * 0.04f
                            val r = CornerRadius(w * 0.14f, w * 0.14f)
                            drawRoundRect(fillBrush, topLeft = Offset(pad, pad), size = Size(w - pad * 2, h - pad * 2), cornerRadius = r)
                            drawRoundRect(palette.textPrimary, topLeft = Offset(pad, pad), size = Size(w - pad * 2, h - pad * 2), cornerRadius = r, style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.PILL_LAYER -> {
                            val r = CornerRadius(w * 0.36f, w * 0.36f)
                            drawRoundRect(fillBrush, cornerRadius = r)
                            drawRoundRect(accent.copy(alpha = 0.8f), cornerRadius = r, style = Stroke(width = strokePx))
                        }
                        ThemePlateShape.SOFT_CLAY -> {
                            val r = CornerRadius(w * 0.32f, w * 0.32f)
                            drawRoundRect(fillBrush, cornerRadius = r)
                            drawRoundRect(Color.White.copy(alpha = 0.45f), topLeft = Offset(strokePx, strokePx), size = Size(w - strokePx * 2, h - strokePx * 2), cornerRadius = r, style = Stroke(width = strokePx * 0.7f))
                        }
                        ThemePlateShape.SQUIRCLE -> {
                            val r = CornerRadius(w * 0.28f, w * 0.28f)
                            drawRoundRect(fillBrush, cornerRadius = r)
                        }
                    }

                    if (identity.frostedRing) {
                        val inset = w * 0.10f
                        drawArc(
                            color = Color.White.copy(alpha = 0.45f),
                            startAngle = 200f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = Size(w - inset * 2, h - inset * 2),
                            style = Stroke(width = strokePx * 0.65f, cap = StrokeCap.Round)
                        )
                    }

                    if (identity.cornerReticles) {
                        val len = w * 0.18f
                        val ret = strokePx * 0.85f
                        drawLine(accent, Offset(0f, len), Offset.Zero, ret, StrokeCap.Square)
                        drawLine(accent, Offset.Zero, Offset(len, 0f), ret, StrokeCap.Square)
                        drawLine(accent, Offset(w - len, h), Offset(w, h), ret, StrokeCap.Square)
                        drawLine(accent, Offset(w, h - len), Offset(w, h), ret, StrokeCap.Square)
                    }
                }

                VaultGlyph(
                    glyph = glyph,
                    size = size * 0.54f,
                    tint = glyphTint,
                    contentDescription = contentDescription,
                    animate = false
                )
            }
        }
    }
}

private fun polygonPath(w: Float, h: Float, sides: Int, rotationRad: Double): Path {
    val cx = w / 2f
    val cy = h / 2f
    val r = (w.coerceAtMost(h) / 2f) * 0.94f
    val step = (2.0 * Math.PI) / sides
    return Path().apply {
        for (i in 0 until sides) {
            val angle = rotationRad + i * step
            val x = cx + (r * kotlin.math.cos(angle)).toFloat()
            val y = cy + (r * kotlin.math.sin(angle)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
