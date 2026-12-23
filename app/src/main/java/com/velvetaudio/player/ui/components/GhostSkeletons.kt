package com.velvetaudio.player.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Animated obsidian-glass shimmer brush used by Ghost Skeleton loading placeholders.
 */
@Composable
fun rememberGhostShimmerBrush(
    reduceAnimation: Boolean = false,
    tint: Color = Color.White
): Brush {
    if (reduceAnimation) {
        return Brush.linearGradient(
            colors = listOf(
                tint.copy(alpha = if (tint == Color.White) 0.08f else 0.16f),
                tint.copy(alpha = if (tint == Color.White) 0.11f else 0.24f)
            )
        )
    }
    val transition = rememberInfiniteTransition(label = "ghostShimmer")
    val shift by transition.animateFloat(
        initialValue = -400f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ghostShimmerOffset"
    )
    val baseAlpha = if (tint == Color.White) 0.06f else 0.14f
    val peakAlpha = if (tint == Color.White) 0.15f else 0.34f
    return Brush.linearGradient(
        colors = listOf(
            tint.copy(alpha = baseAlpha),
            tint.copy(alpha = peakAlpha),
            tint.copy(alpha = baseAlpha)
        ),
        start = Offset(shift, shift * 0.25f),
        end = Offset(shift + 420f, shift * 0.25f + 160f)
    )
}

@Composable
fun GhostShimmerBlock(
    brush: Brush,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(cornerRadius))
    )
}

@Composable
fun HomeGhostSkeleton(
    modifier: Modifier = Modifier,
    reduceAnimation: Boolean = false
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation)
    val isLandscape = isLandscapeScreen()
    val compactLandscape = isCompactLandscapeScreen()
    val cardW = if (compactLandscape) 220.dp else 248.dp
    val cardH = if (compactLandscape) 196.dp else 296.dp

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        GhostShimmerBlock(
            brush = brush,
            cornerRadius = 10.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .width(156.dp)
                .height(22.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false
        ) {
            items(3) {
                GhostShimmerBlock(
                    brush = brush,
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .width(cardW)
                        .height(cardH)
                )
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val cols = if (isLandscape) 3 else 2
            repeat(2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(cols) {
                        GhostShimmerBlock(
                            brush = brush,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                        )
                    }
                }
            }
        }

        TrackListGhostSkeleton(count = 4, reduceAnimation = reduceAnimation)
    }
}

@Composable
fun ExploreGhostSkeleton(
    modifier: Modifier = Modifier,
    reduceAnimation: Boolean = false
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            userScrollEnabled = false
        ) {
            items(4) {
                GhostShimmerBlock(
                    brush = brush,
                    cornerRadius = 18.dp,
                    modifier = Modifier
                        .width(142.dp)
                        .height(96.dp)
                )
            }
        }
        GhostShimmerBlock(
            brush = brush,
            cornerRadius = 10.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .width(140.dp)
                .height(22.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false
        ) {
            items(4) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostShimmerBlock(
                        brush = brush,
                        cornerRadius = 18.dp,
                        modifier = Modifier.size(152.dp)
                    )
                    GhostShimmerBlock(
                        brush = brush,
                        cornerRadius = 8.dp,
                        modifier = Modifier
                            .width(120.dp)
                            .height(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TrackListGhostSkeleton(
    count: Int = 6,
    modifier: Modifier = Modifier,
    reduceAnimation: Boolean = false
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) { idx ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GhostShimmerBlock(
                    brush = brush,
                    cornerRadius = 11.dp,
                    modifier = Modifier.size(50.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GhostShimmerBlock(
                        brush = brush,
                        cornerRadius = 7.dp,
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.72f else 0.56f)
                            .height(15.dp)
                    )
                    GhostShimmerBlock(
                        brush = brush,
                        cornerRadius = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.44f else 0.36f)
                            .height(12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                GhostShimmerBlock(
                    brush = brush,
                    cornerRadius = 12.dp,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun CollectionGhostSkeleton(
    fullScreenCover: Boolean,
    modifier: Modifier = Modifier,
    reduceAnimation: Boolean = false
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation)
    val compactLandscape = isCompactLandscapeScreen()
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (fullScreenCover) {
            GhostShimmerBlock(
                brush = brush,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compactLandscape) 200.dp else 300.dp)
            )
        } else {
            GhostShimmerBlock(
                brush = brush,
                cornerRadius = 22.dp,
                modifier = Modifier.size(if (compactLandscape) 150.dp else 200.dp)
            )
        }
        GhostShimmerBlock(
            brush = brush,
            cornerRadius = 10.dp,
            modifier = Modifier
                .width(210.dp)
                .height(24.dp)
        )
        GhostShimmerBlock(
            brush = brush,
            cornerRadius = 8.dp,
            modifier = Modifier
                .width(140.dp)
                .height(14.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeHorizontalPadding()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GhostShimmerBlock(
                brush = brush,
                cornerRadius = 22.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            )
            GhostShimmerBlock(
                brush = brush,
                cornerRadius = 22.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            )
        }
        TrackListGhostSkeleton(
            count = 5,
            reduceAnimation = reduceAnimation,
            modifier = Modifier.safeHorizontalPadding()
        )
    }
}

@Composable
fun LyricsGhostSkeleton(
    compactPadding: Boolean = false,
    modifier: Modifier = Modifier,
    reduceAnimation: Boolean = false
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation)
    val widths = listOf(0.84f, 0.68f, 0.92f, 0.56f, 0.78f, 0.88f, 0.62f, 0.74f)
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                top = if (compactPadding) 16.dp else 32.dp,
                bottom = if (compactPadding) 58.dp else 72.dp,
                start = 6.dp,
                end = 16.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (compactPadding) 16.dp else 22.dp)
    ) {
        widths.take(if (compactPadding) 5 else 8).forEachIndexed { idx, frac ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostShimmerBlock(
                    brush = brush,
                    cornerRadius = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .height(if (idx == 2) 26.dp else 22.dp)
                )
                if (idx % 2 == 0) {
                    GhostShimmerBlock(
                        brush = brush,
                        cornerRadius = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth((frac - 0.18f).coerceAtLeast(0.32f))
                            .height(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CircularPillGhostDot(
    reduceAnimation: Boolean = false,
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    val brush = rememberGhostShimmerBrush(reduceAnimation = reduceAnimation, tint = tint)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(brush)
    )
}
