package com.velvetaudio.player.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.StateFlow

enum class BottomNavTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Listen", Icons.Rounded.Home),
    EXPLORE("explore", "Explore", Icons.Rounded.Explore),
    INSIGHTS("insights", "Insights", Icons.Rounded.AutoGraph),
    LIBRARY("library", "Library", Icons.Rounded.LibraryMusic),
    SEARCH("search", "Search", Icons.Rounded.Search)
}

@Composable
fun KineticGlassDock(
    playerState: PlayerUiState,
    positionMsFlow: StateFlow<Long>,
    durationMsFlow: StateFlow<Long>,
    currentRoute: String?,
    hazeState: HazeState,
    isCompact: Boolean,
    reduceAnimation: Boolean = false,
    snowEnabled: Boolean = false,
    onOpenNowPlaying: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSelectTab: (BottomNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val rawT by animateFloatAsState(
        targetValue = if (isCompact) 1f else 0f,
        animationSpec = if (reduceAnimation) {
            tween(durationMillis = 0)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
        },
        label = "kineticDockFlow"
    )
    val t = rawT.coerceIn(0f, 1f)
    val track = playerState.currentTrack
    val hasTrack = track != null
    val palette = LocalArtworkPalette.current
    val miniArtTransition = LocalMiniArtTransitionEnabled.current
    val isLandscape = isLandscapeScreen()
    val compactLandscape = isCompactLandscapeScreen()

    val expandedHeight = when {
        hasTrack && compactLandscape -> 114.dp
        hasTrack -> 128.dp
        compactLandscape -> 56.dp
        else -> 64.dp
    }
    val dockHeight = lerp(expandedHeight, if (compactLandscape) 48.dp else 52.dp, t)
    val density = LocalDensity.current
    val snowPileState = rememberDockSnowpileState(snowEnabled && !reduceAnimation)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp, vertical = if (compactLandscape) 4.dp else 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .then(if (isLandscape) Modifier.widthIn(max = 580.dp) else Modifier)
                .fillMaxWidth()
                .height(dockHeight)
                .pointerInput(snowEnabled, reduceAnimation, t) {
                    if (!snowEnabled || reduceAnimation) return@pointerInput
                    val insetPx = with(density) { (66.dp * t).toPx() }
                    val brushStepPx = with(density) { 10.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var lastBrushX = down.position.x
                        snowPileState.shatterAt(lastBrushX - insetPx, isBrushMove = false)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val curX = change.position.x
                            if (kotlin.math.abs(curX - lastBrushX) >= brushStepPx) {
                                lastBrushX = curX
                                snowPileState.shatterAt(curX - insetPx, isBrushMove = true)
                            }
                        }
                    }
                }
        ) {
        // Expanded Navigation Bar — tucks down & fades cleanly without resizing its drawBackdrop box to zero
        if (t < 0.56f) {
            val navProgress = (1f - t / 0.54f).coerceIn(0f, 1f)
            VelvetBottomNavPill(
                currentRoute = currentRoute,
                hazeState = hazeState,
                reduceAnimation = reduceAnimation,
                compactHeight = compactLandscape,
                onSelectTab = onSelectTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        alpha = navProgress
                        scaleX = 0.88f + 0.12f * navProgress
                        scaleY = 0.78f + 0.22f * navProgress
                        translationY = (1f - navProgress) * 14f
                    }
            )
        }

        // Single continuous Morphing Mini-Player Pill — glides down & narrows cleanly between side orbs
        if (track != null) {
            MorphingMiniPlayerPill(
                track = track,
                playerState = playerState,
                positionMsFlow = positionMsFlow,
                durationMsFlow = durationMsFlow,
                hazeState = hazeState,
                compactProgress = t,
                compactLandscape = compactLandscape,
                miniArtTransition = miniArtTransition,
                onOpenNowPlaying = onOpenNowPlaying,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = (66.dp * t).coerceAtLeast(0.dp))
            )
        }

        // Compact Left Home & Right Search Orbs (plus center nav shortcuts when idle)
        if (t > 0.36f) {
            val orbProgress = ((t - 0.36f) / 0.64f).coerceIn(0f, 1f)

            if (!hasTrack) {
                LiquidGlassSurface(
                    hazeState = hazeState,
                    shape = CircleShape,
                    clearGlass = true,
                    tintAlpha = 0.08f,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 66.dp)
                        .height(52.dp)
                        .graphicsLayer {
                            alpha = orbProgress
                            scaleX = 0.86f + 0.14f * orbProgress
                            scaleY = 0.86f + 0.14f * orbProgress
                        }
                        .clickable { onSelectTab(BottomNavTab.LIBRARY) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomNavTab.entries
                            .filter { it != BottomNavTab.HOME && it != BottomNavTab.SEARCH }
                            .forEach { tab ->
                                val selected = currentRoute == tab.route
                                IconButton(onClick = { onSelectTab(tab) }) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) palette.primaryAccent else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                    }
                }
            }

            LiquidGlassSurface(
                hazeState = hazeState,
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = if (currentRoute == BottomNavTab.HOME.route) 0.14f else 0.08f,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 4.dp)
                    .size(52.dp)
                    .graphicsLayer {
                        alpha = orbProgress
                        scaleX = 0.65f + 0.35f * orbProgress
                        scaleY = 0.65f + 0.35f * orbProgress
                        translationX = (1f - orbProgress) * 20f
                    }
                    .clickable { onSelectTab(BottomNavTab.HOME) }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = "Listen",
                        tint = Color.White.copy(alpha = if (currentRoute == BottomNavTab.HOME.route) 1f else 0.85f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            LiquidGlassSurface(
                hazeState = hazeState,
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = if (currentRoute == BottomNavTab.SEARCH.route) 0.14f else 0.08f,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp)
                    .size(52.dp)
                    .graphicsLayer {
                        alpha = orbProgress
                        scaleX = 0.65f + 0.35f * orbProgress
                        scaleY = 0.65f + 0.35f * orbProgress
                        translationX = -(1f - orbProgress) * 20f
                    }
                    .clickable { onSelectTab(BottomNavTab.SEARCH) }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = if (currentRoute == BottomNavTab.SEARCH.route) palette.primaryAccent else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        val snowBaselineOffsetPx = with(density) {
            if (!hasTrack && t < 0.5f) {
                (6.dp * (1f - t * 2f)).roundToPx()
            } else {
                0
            }
        }
        DockSnowpileOverlay(
            state = snowPileState,
            snowEnabled = snowEnabled && !reduceAnimation,
            reduceAnimation = reduceAnimation,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, snowBaselineOffsetPx) }
                .fillMaxWidth()
                .padding(horizontal = (66.dp * t).coerceAtLeast(0.dp))
                .height(1.5.dp)
        )
        }
    }
}

@Composable
private fun MorphingMiniPlayerPill(
    track: Track,
    playerState: PlayerUiState,
    positionMsFlow: StateFlow<Long>,
    durationMsFlow: StateFlow<Long>,
    hazeState: HazeState,
    compactProgress: Float,
    compactLandscape: Boolean,
    miniArtTransition: Boolean,
    onOpenNowPlaying: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val pillHeight = lerp(if (compactLandscape) 52.dp else 60.dp, if (compactLandscape) 48.dp else 52.dp, compactProgress)
    val artSize = lerp(if (compactLandscape) 38.dp else 44.dp, 34.dp, compactProgress)
    val artRadius = lerp(11.dp, 8.dp, compactProgress)
    val titleSize = (14f - compactProgress).sp
    val subtitleSize = (12f - compactProgress).sp
    val spacerWidth = lerp(12.dp, 10.dp, compactProgress)
    val nextCollapseProgress = (compactProgress / 0.65f).coerceIn(0f, 1f)
    val nextWidth = lerp(42.dp, 0.dp, nextCollapseProgress)
    val nextAlpha = (1f - compactProgress * 2.1f).coerceIn(0f, 1f)

    LiquidGlassSurface(
        hazeState = hazeState,
        shape = CircleShape,
        clearGlass = true,
        tintAlpha = 0.08f + 0.01f * compactProgress,
        modifier = modifier
            .fillMaxWidth()
            .height(pillHeight)
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -18f) onOpenNowPlaying()
                }
            }
            .clickable(onClick = onOpenNowPlaying)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = lerp(6.dp, 4.dp, compactProgress)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Crossfade(
                    targetState = track.artworkUrl,
                    animationSpec = tween(durationMillis = if (miniArtTransition) 380 else 0),
                    label = "miniArtFade"
                ) { artUrl ->
                    ArtworkThumbnail(
                        artworkUrl = artUrl,
                        contentDescription = track.title,
                        cornerRadius = artRadius,
                        decodeSizePx = 144,
                        modifier = Modifier.size(artSize)
                    )
                }
                Spacer(modifier = Modifier.width(spacerWidth))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = titleSize),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = playerState.automixActiveLabel ?: track.artist,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = subtitleSize),
                        color = if (playerState.automixActiveLabel != null) {
                            palette.primaryAccent
                        } else {
                            Color.White.copy(alpha = 0.80f - 0.08f * compactProgress)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(lerp(42.dp, 38.dp, compactProgress))
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(lerp(27.dp, 23.dp, compactProgress))
                    )
                }
                if (nextWidth > 1.dp) {
                    Box(
                        modifier = Modifier
                            .width(nextWidth)
                            .height(42.dp)
                            .graphicsLayer { alpha = nextAlpha },
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(42.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next Track",
                                tint = Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                }
            }
            MiniPlayerProgressStrip(
                positionMsFlow = positionMsFlow,
                durationMsFlow = durationMsFlow,
                accent = palette.primaryAccent,
                horizontalPadding = lerp(24.dp, 18.dp, compactProgress)
            )
        }
    }
}

/**
 * Draw-only Canvas progress strip: zero Compose layout passes inside the glass surface.
 */
@Composable
private fun MiniPlayerProgressStrip(
    positionMsFlow: StateFlow<Long>,
    durationMsFlow: StateFlow<Long>,
    accent: Color,
    horizontalPadding: Dp
) {
    val pos by positionMsFlow.collectAsState()
    val dur by durationMsFlow.collectAsState()
    val progress = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 2.dp)
            .height(2.dp)
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            cornerRadius = corner
        )
        if (progress > 0f) {
            drawRoundRect(
                color = accent,
                size = Size(width = size.width * progress, height = size.height),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun VelvetBottomNavPill(
    currentRoute: String?,
    hazeState: HazeState,
    reduceAnimation: Boolean = false,
    compactHeight: Boolean = false,
    onSelectTab: (BottomNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val tabs = BottomNavTab.entries
    val activeIdx = tabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    LiquidGlassSurface(
        hazeState = hazeState,
        shape = CircleShape,
        clearGlass = true,
        tintAlpha = 0.08f,
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = if (compactHeight) 3.dp else 5.dp)
                .pointerInput(currentRoute, activeIdx) {
                    var startFrac = activeIdx.toFloat()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            startFrac = activeIdx.toFloat()
                            dragFraction = startFrac
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val stepPx = (size.width / tabs.size.toFloat()).coerceAtLeast(1f)
                            val cur = (dragFraction ?: startFrac) + (dragAmount / stepPx)
                            dragFraction = cur.coerceIn(0f, tabs.lastIndex.toFloat())
                        },
                        onDragEnd = {
                            val target = (dragFraction ?: activeIdx.toFloat())
                                .roundToInt()
                                .coerceIn(0, tabs.lastIndex)
                            dragFraction = null
                            onSelectTab(tabs[target])
                        },
                        onDragCancel = { dragFraction = null }
                    )
                }
        ) {
            val slotWidth = maxWidth / tabs.size
            val targetIdx = dragFraction ?: activeIdx.toFloat()
            val sliderOffset by animateDpAsState(
                targetValue = slotWidth * targetIdx.coerceIn(0f, tabs.lastIndex.toFloat()),
                animationSpec = if (reduceAnimation || dragFraction != null) {
                    tween(durationMillis = 0)
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "bottomDockSliderX"
            )

            Box(
                modifier = Modifier
                    .offset(x = sliderOffset)
                    .width(slotWidth)
                    .height(if (compactHeight) 42.dp else 48.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.12f)
                            )
                        )
                    )
                    .border(0.75.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val selected = if (dragFraction != null) {
                        dragFraction?.roundToInt() == idx
                    } else {
                        currentRoute == tab.route
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectTab(tab) }
                            .padding(vertical = if (compactHeight) 4.dp else 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) palette.primaryAccent else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(if (compactHeight) 19.dp else 21.dp)
                            )
                            Spacer(modifier = Modifier.height(if (compactHeight) 1.dp else 2.dp))
                            Text(
                                text = tab.label,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) palette.primaryAccent else Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }
    }
}
