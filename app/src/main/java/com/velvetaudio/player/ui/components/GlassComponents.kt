package com.velvetaudio.player.ui.components

import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.DiscoveryItem
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.components.backdrop.Backdrop
import com.velvetaudio.player.ui.components.backdrop.drawBackdrop
import com.velvetaudio.player.ui.components.backdrop.effects.blur
import com.velvetaudio.player.ui.components.backdrop.effects.colorControls
import com.velvetaudio.player.ui.components.backdrop.effects.lens
import com.velvetaudio.player.ui.components.backdrop.highlight.Highlight
import com.velvetaudio.player.ui.components.backdrop.isRenderEffectSupported
import com.velvetaudio.player.ui.components.backdrop.shadow.Shadow
import com.velvetaudio.player.ui.theme.ArtworkPalette
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.CupertinoMaterials
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

val LocalHazeState = compositionLocalOf<HazeState?> { null }
val LocalAppBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalLiquidGlassEnabled = compositionLocalOf { true }
val LocalLowPowerGlass = compositionLocalOf { false }
val LocalPlayNextOnSwipe = compositionLocalOf { false }
val LocalOnPlayNextTrack = compositionLocalOf<((Track) -> Unit)?> { null }
val LocalReduceBlur = compositionLocalOf { false }
val LocalSquareVideoThumbs = compositionLocalOf { true }
val LocalMiniArtTransitionEnabled = compositionLocalOf { true }
val LocalProgressiveBlurEnabled = compositionLocalOf { true }

/**
 * Top edge progressive frosted gradient strip over the status bar & top chrome:
 * strongly blurs scrolled content at y=0 and fades smoothly out via DstIn mask.
 */
@Composable
fun TopProgressiveBlurBar(
    hazeState: HazeState?,
    modifier: Modifier = Modifier
) {
    if (!LocalProgressiveBlurEnabled.current || LocalReduceBlur.current || hazeState == null) return
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val totalHeight = statusTop + 52.dp
    val fadeBrush = remember {
        Brush.verticalGradient(
            colorStops = Array(12) { idx ->
                val t = idx / 11f
                val alpha = if (t < 0.45f) 1f else (1f - ((t - 0.45f) / 0.55f)).coerceIn(0f, 1f)
                t to Color.Black.copy(alpha = alpha)
            }
        )
    }
    val baseStyle = CupertinoMaterials.ultraThin(containerColor = Color(0xFF0A0A0F))
    val style = remember(baseStyle) {
        baseStyle.then {
            blurRadius(18.dp)
            noiseFactor(0f)
            backgroundColor(Color(0xFF07070C).copy(alpha = 0.22f))
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(fadeBrush, blendMode = BlendMode.DstIn)
            }
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = style,
                performanceMode = HazePerformanceMode.Performance
            )
    )
}

private const val LIQUID_VIBRANCY = 1f
private const val LIQUID_BLUR_DP = 8f
private const val LIQUID_FROST_BLUR_DP = 16f
private const val LIQUID_LENS_MAX_DP = 48f
private const val LIQUID_LENS_HEIGHT = 0.5f
private const val LIQUID_LENS_AMOUNT = 0.5f
private const val LIQUID_SCALE = 0.33f
private const val LIQUID_FROST_SCALE = 0.25f

/**
 * Optical light-bending Liquid Glass surface powered by Kyant0's Apache-2.0 `Backdrop` engine
 * (`colorControls` + `blur` + API 33+ `lens` dispersion/refraction at 0.33x scale) with automatic
 * `hazeBlur` fallback on older OS builds.
 */
@Composable
fun LiquidGlassSurface(
    hazeState: HazeState? = LocalHazeState.current,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = CircleShape,
    clearGlass: Boolean = true,
    tintAlpha: Float = 0.36f,
    content: @Composable () -> Unit
) {
    val glassEnabled = LocalLiquidGlassEnabled.current && !LocalReduceBlur.current
    val lowPowerGlass = LocalLowPowerGlass.current
    val appBackdrop = LocalAppBackdrop.current
    val density = LocalDensity.current

    if (glassEnabled && appBackdrop != null && isRenderEffectSupported()) {
        val scale = if (lowPowerGlass) LIQUID_FROST_SCALE else LIQUID_SCALE
        val blurDp = if (lowPowerGlass) LIQUID_FROST_BLUR_DP else LIQUID_BLUR_DP
        val blurPx = with(density) { blurDp.dp.toPx() } * scale
        val lensHeightPx = with(density) { (LIQUID_LENS_HEIGHT * LIQUID_LENS_MAX_DP).dp.toPx() } * scale
        val lensAmountPx = with(density) { (LIQUID_LENS_AMOUNT * LIQUID_LENS_MAX_DP).dp.toPx() } * scale
        val resolvedTint = if (clearGlass) {
            Color(0xFF121118).copy(alpha = tintAlpha.coerceIn(0.24f, 0.48f))
        } else {
            Color(0xFF16141F).copy(alpha = (tintAlpha + 0.14f).coerceIn(0.35f, 0.62f))
        }

        Box(
            modifier = modifier.drawBackdrop(
                backdrop = appBackdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1f + 0.5f * LIQUID_VIBRANCY)
                    blur(blurPx)
                    if (!lowPowerGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        lens(
                            refractionHeight = lensHeightPx,
                            refractionAmount = lensAmountPx,
                            depthEffect = true,
                            chromaticAberration = true
                        )
                    }
                },
                highlight = { Highlight.Default },
                shadow = { Shadow.Default },
                onDrawSurface = {
                    drawRect(color = resolvedTint, size = size)
                },
                backdropScale = scale
            )
        ) {
            content()
        }
        return
    }

    val baseStyle = CupertinoMaterials.ultraThin(containerColor = Color(0xFF0E0D14))
    val glassStyle = remember(baseStyle, tintAlpha) {
        baseStyle.then {
            blurRadius(16.dp)
            noiseFactor(0f)
            backgroundColor(Color.Black.copy(alpha = 0.28f))
        }
    }
    val glassModifier = if (glassEnabled && hazeState != null) {
        Modifier
            .clip(shape)
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = glassStyle,
                performanceMode = HazePerformanceMode.Performance
            )
            .background(Color(0xFF121118).copy(alpha = 0.34f))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape)
    } else {
        Modifier
            .clip(shape)
            .background(Color(0xFF16141E).copy(alpha = 0.88f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape)
    }

    Surface(
        modifier = modifier.then(glassModifier),
        shape = shape,
        color = Color.Transparent,
        content = content
    )
}

/**
 * High-speed translucent specular card for scrollable content living INSIDE `hazeSource`.
 * Avoids cyclic Haze snapshots while preserving Liquid Glass edge highlights.
 */
@Composable
fun FrostedCardSurface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(18.dp),
    tintAlpha: Float = 0.08f,
    content: @Composable () -> Unit
) {
    val specularBorder = BorderStroke(
        width = 0.75.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.16f)
            )
        )
    )
    val solidOverlayColor = if (LocalReduceBlur.current) {
        Color(0xFF1A1822).copy(alpha = (tintAlpha + 0.72f).coerceIn(0.65f, 0.94f))
    } else {
        Color.White.copy(alpha = tintAlpha)
    }
    Surface(
        modifier = modifier,
        shape = shape,
        color = solidOverlayColor,
        border = specularBorder,
        content = content
    )
}

@Composable
fun LiquidGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalHazeState.current,
    tint: Color = Color.White,
    size: Dp = 42.dp
) {
    LiquidGlassSurface(
        hazeState = hazeState,
        shape = CircleShape,
        clearGlass = true,
        tintAlpha = 0.10f,
        modifier = modifier
            .size(size)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(size * 0.50f)
            )
        }
    }
}

@Composable
fun AnimatedArtworkBackdrop(
    palette: ArtworkPalette,
    modifier: Modifier = Modifier,
    intensity: Float = 0.55f,
    animateMotion: Boolean = false
) {
    val primaryColor = if (animateMotion) {
        animateColorAsState(
            targetValue = palette.primaryAccent,
            animationSpec = tween(durationMillis = 350),
            label = "backdropPrimary"
        ).value
    } else {
        palette.primaryAccent
    }
    val secondaryColor = if (animateMotion) {
        animateColorAsState(
            targetValue = palette.secondaryGlow,
            animationSpec = tween(durationMillis = 350),
            label = "backdropSecondary"
        ).value
    } else {
        palette.secondaryGlow
    }

    val phase = if (animateMotion) {
        val infinite = rememberInfiniteTransition(label = "velvetMesh")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "meshPhase"
        ).value
    } else {
        0.55f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = Color(0xFF030305))

        val w = size.width
        val h = size.height

        val blob1Center = Offset(
            x = w * (0.26f + 0.18f * cos(phase)),
            y = h * (0.16f + 0.08f * sin(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.24f * intensity),
                    Color.Transparent
                ),
                center = blob1Center,
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = blob1Center
        )

        val blob2Center = Offset(
            x = w * (0.78f - 0.16f * sin(phase * 0.8f)),
            y = h * (0.48f + 0.12f * cos(phase * 0.8f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryColor.copy(alpha = 0.20f * intensity),
                    Color.Transparent
                ),
                center = blob2Center,
                radius = w * 0.78f
            ),
            radius = w * 0.78f,
            center = blob2Center
        )
    }
}

@Composable
fun ArtworkThumbnail(
    artworkUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    isCircular: Boolean = false,
    decodeSizePx: Int = 240
) {
    val shape = if (isCircular) CircleShape else RoundedCornerShape(cornerRadius)
    val context = LocalContext.current
    val model = remember(artworkUrl, decodeSizePx) {
        artworkUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(decodeSizePx)
                .precision(Precision.INEXACT)
                .build()
        }
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1A1722)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.28f),
            modifier = Modifier.size(28.dp)
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun SpinningVinylTurntable(
    artworkUrl: String?,
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "vinylSpin")
    val spinDelta by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "discRotation"
    )
    val rotationAngle = if (isPlaying) spinDelta else 0f

    val armAngle by animateFloatAsState(
        targetValue = if (isPlaying) 23f else 4f,
        animationSpec = spring(stiffness = 120f),
        label = "tonearmAngle"
    )

    Box(
        modifier = modifier.aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // Spinning Vinyl Platter
        Box(
            modifier = Modifier
                .fillMaxSize(0.92f)
                .rotate(rotationAngle),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1E1D24), Color(0xFF0A090D), Color(0xFF16151B))
                    ),
                    radius = radius
                )
                // Fine concentric vinyl grooves
                val grooveCount = 14
                for (i in 1..grooveCount) {
                    val r = radius * (0.44f + (i.toFloat() / grooveCount) * 0.51f)
                    drawCircle(
                        color = Color.White.copy(alpha = if (i % 3 == 0) 0.08f else 0.035f),
                        radius = r,
                        style = Stroke(width = 1.2f)
                    )
                }
                // Diagonal specular vinyl sheen
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent,
                            accent.copy(alpha = 0.12f),
                            Color.Transparent
                        )
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true
                )
            }

            // Center Album Label
            ArtworkThumbnail(
                artworkUrl = artworkUrl,
                contentDescription = null,
                isCircular = true,
                modifier = Modifier.fillMaxSize(0.42f)
            )

            // Center Spindle Hole
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF08070B))
            )
        }

        // Tonearm Overlay (top-right pivot)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            val pivot = Offset(size.width * 0.88f, size.height * 0.12f)
            val rad = Math.toRadians((115f + armAngle).toDouble())
            val armLen = size.minDimension * 0.48f
            val tip = Offset(
                x = pivot.x + (cos(rad) * armLen).toFloat(),
                y = pivot.y + (sin(rad) * armLen).toFloat()
            )
            drawCircle(
                color = Color(0xFFD0CBD8),
                radius = 16f,
                center = pivot
            )
            drawLine(
                color = Color(0xFFE7E2EE),
                start = pivot,
                end = tip,
                strokeWidth = 7f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = accent,
                radius = 9f,
                center = tip
            )
        }
    }
}

@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = Color.White.copy(alpha = 0.16f)
    ) {
        Text(
            text = "E",
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun AnimatedPlayingBars(
    isPlaying: Boolean,
    color: Color,
    reduceAnimation: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (reduceAnimation || !isPlaying) {
        Row(
            modifier = modifier.height(12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            listOf(0.45f, 0.80f, 0.55f).forEach { frac ->
                Box(
                    modifier = Modifier
                        .width(2.2.dp)
                        .fillMaxSize(0f)
                        .height((12f * frac).dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = if (isPlaying) 0.92f else 0.45f))
                )
            }
        }
        return
    }
    val inf = rememberInfiniteTransition(label = "playingBars")
    val b1 by inf.animateFloat(
        initialValue = 0.30f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar1"
    )
    val b2 by inf.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar2"
    )
    val b3 by inf.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(480, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar3"
    )
    Row(
        modifier = modifier.height(12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(b1, b2, b3).forEach { level ->
            Box(
                modifier = Modifier
                    .width(2.2.dp)
                    .height((12f * level).dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun rememberPressBounceScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.90f,
    reduceAnimation: Boolean = false
): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceAnimation) pressedScale else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 520f
        ),
        label = "pressBounce"
    )
    return scale
}

@Composable
fun QualityBadgePill(
    badge: AudioQualityBadge,
    bitrateKbps: Int? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val isLossless = badge == AudioQualityBadge.HI_RES || badge == AudioQualityBadge.LOSSLESS
    val textColor = if (isLossless) palette.primaryAccent else Color.White.copy(alpha = 0.92f)

    val label = if (bitrateKbps != null && bitrateKbps > 0 && !isLossless && badge != AudioQualityBadge.VIDEO) {
        "${badge.label} · ${bitrateKbps}k"
    } else {
        badge.label
    }

    LiquidGlassSurface(
        shape = CircleShape,
        clearGlass = true,
        tintAlpha = if (isLossless) 0.28f else 0.24f,
        modifier = modifier.border(
            width = 0.65.dp,
            color = if (isLossless) palette.primaryAccent.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.18f),
            shape = CircleShape
        )
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun TrackRowItem(
    track: Track,
    isPlayingCurrent: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val swipeEnabled = LocalPlayNextOnSwipe.current
    val onPlayNextTrack = LocalOnPlayNextTrack.current
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(),
        label = "swipePlayNextOffset"
    )

    val swipeModifier = if (swipeEnabled && onPlayNextTrack != null) {
        Modifier
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount ->
                        if (dragAmount > 0f || dragOffsetPx > 0f) {
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, 140f)
                        }
                    },
                    onDragEnd = {
                        if (dragOffsetPx >= 86f) {
                            onPlayNextTrack(track)
                        }
                        dragOffsetPx = 0f
                    },
                    onDragCancel = { dragOffsetPx = 0f }
                )
            }
            .offset { IntOffset(animatedOffsetX.roundToInt(), 0) }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .then(swipeModifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isPlayingCurrent) palette.primaryAccent.copy(alpha = 0.14f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkThumbnail(
                artworkUrl = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier.size(52.dp),
                cornerRadius = 11.dp
            )
            if (isPlayingCurrent) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.Black.copy(alpha = 0.52f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Now Playing",
                        tint = palette.primaryAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isPlayingCurrent) palette.primaryAccent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.isExplicit) {
                    Spacer(modifier = Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (track.isOfflineAvailable) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Offline Available",
                        tint = palette.primaryAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = buildString {
                        append(track.artist)
                        if (track.durationMs > 0L) {
                            append(" • ")
                            append(formatDurationMs(track.durationMs))
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onMoreClick) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Track Options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun isLandscapeScreen(): Boolean {
    val cfg = LocalConfiguration.current
    return cfg.orientation == Configuration.ORIENTATION_LANDSCAPE || cfg.screenWidthDp > cfg.screenHeightDp
}

@Composable
fun isCompactLandscapeScreen(): Boolean {
    val cfg = LocalConfiguration.current
    return (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE || cfg.screenWidthDp > cfg.screenHeightDp) &&
        cfg.screenHeightDp < 540
}

@Composable
fun Modifier.safeHorizontalPadding(): Modifier =
    this.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

@Composable
fun HeroFeaturedCard(
    item: DiscoveryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()
    Box(
        modifier = modifier
            .width(if (compactLandscape) 220.dp else 248.dp)
            .height(if (compactLandscape) 196.dp else 296.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF15121C))
            .clickable(onClick = onClick)
    ) {
        ArtworkThumbnail(
            artworkUrl = item.artworkUrl,
            contentDescription = item.title,
            cornerRadius = 24.dp,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.25f),
                            Color.Black.copy(alpha = 0.88f)
                        )
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.type.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primaryAccent
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                shape = CircleShape,
                color = palette.primaryAccent,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DiscoveryCarouselCard(
    item: DiscoveryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isArtist = item.type == DiscoveryItemType.ARTIST
    val isWideVideo = item.type == DiscoveryItemType.VIDEO && !LocalSquareVideoThumbs.current
    Column(
        modifier = modifier
            .width(if (isWideVideo) 220.dp else 152.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        ArtworkThumbnail(
            artworkUrl = item.artworkUrl,
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (isWideVideo) 16f / 9f else 1f),
            cornerRadius = 18.dp,
            isCircular = isArtist
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isArtist) Arrangement.Center else Arrangement.Start
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (item.isExplicit) {
                Spacer(modifier = Modifier.width(4.dp))
                ExplicitBadge()
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = item.subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
