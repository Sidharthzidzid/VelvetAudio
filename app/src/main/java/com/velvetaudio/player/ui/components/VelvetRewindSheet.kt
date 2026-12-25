package com.velvetaudio.player.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.velvetaudio.player.domain.model.InsightsSummary
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.player.RewindStoryAudioState
import com.velvetaudio.player.ui.theme.ArtworkPalette
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream

private const val REWIND_SLIDE_COUNT = 6
private const val REWIND_SLIDE_DURATION_MS = 8_000L

@Composable
fun VelvetRewindStoryDialog(
    insights: InsightsSummary,
    hiddenGems: List<Track> = emptyList(),
    audioState: RewindStoryAudioState = RewindStoryAudioState(),
    onOpen: () -> Unit = {},
    onClose: () -> Unit = {},
    onSlideChanged: (Int) -> Unit = {},
    onHoldPausedChanged: (Boolean) -> Unit = {},
    onToggleMute: () -> Unit = {},
    onDismiss: () -> Unit,
    onSaveTopMix: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalArtworkPalette.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { REWIND_SLIDE_COUNT })

    var isHoldPaused by remember { mutableStateOf(false) }
    var slideProgress by remember { mutableFloatStateOf(0f) }
    var restartTick by remember { mutableIntStateOf(0) }
    var lastReportedPage by remember { mutableIntStateOf(-1) }
    var pagerWidthPx by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onOpen()
        onDispose {
            onClose()
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (lastReportedPage != pagerState.currentPage) {
            lastReportedPage = pagerState.currentPage
            slideProgress = 0f
            onSlideChanged(pagerState.currentPage)
        }
    }

    LaunchedEffect(pagerState.currentPage, isHoldPaused, restartTick) {
        if (isHoldPaused) return@LaunchedEffect
        val stepMs = 40L
        val increment = stepMs.toFloat() / REWIND_SLIDE_DURATION_MS.toFloat()
        while (slideProgress < 1f) {
            delay(stepMs)
            slideProgress = (slideProgress + increment).coerceAtMost(1f)
        }
        if (pagerState.currentPage < REWIND_SLIDE_COUNT - 1) {
            pagerState.animateScrollToPage(pagerState.currentPage + 1)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0A0A12), Color(0xFF151020), Color(0xFF060609))
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Instagram-style segmented story progress bar at top
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    repeat(REWIND_SLIDE_COUNT) { idx ->
                        val fraction = when {
                            idx < pagerState.currentPage -> 1f
                            idx == pagerState.currentPage -> slideProgress.coerceIn(0f, 1f)
                            else -> 0f
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(palette.primaryAccent)
                            )
                        }
                    }
                }

                // Story header with title, hold-paused indicator, mute toggle, and close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = palette.primaryAccent
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                "Velvet Rewind",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = when (pagerState.currentPage) {
                                    0 -> "Story · Listening Pulse"
                                    1 -> "Story · #1 Track Spotlight"
                                    2 -> "Story · Heavy Rotation"
                                    3 -> "Story · Top Artists"
                                    4 -> "Story · Hidden Gems"
                                    else -> "Story · Library DNA"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                        AnimatedVisibility(visible = isHoldPaused, enter = fadeIn(), exit = fadeOut()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "PAUSED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleMute) {
                            Icon(
                                imageVector = if (audioState.isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (audioState.isMuted) "Unmute Story Audio" else "Mute Story Audio",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }

                // Story viewport supporting Instagram tap left/right, hold-to-pause, and swipe
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .onSizeChanged { pagerWidthPx = it.width }
                        .pointerInput(pagerState.currentPage, pagerWidthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startX = down.position.x
                                val deadline = System.currentTimeMillis() + 170L
                                var heldLong = false
                                var aborted = false

                                while (true) {
                                    val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
                                    val event = if (!heldLong) {
                                        withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                                    } else {
                                        awaitPointerEvent(PointerEventPass.Initial)
                                    }
                                    if (event == null) {
                                        heldLong = true
                                        isHoldPaused = true
                                        onHoldPausedChanged(true)
                                        continue
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    val dragDist = (change.position - down.position).getDistance()
                                    if (dragDist > 28f) {
                                        aborted = true
                                        break
                                    }
                                    if (!change.pressed) {
                                        if (!heldLong && !aborted) {
                                            val width = pagerWidthPx.coerceAtLeast(1)
                                            val isLeftTap = startX < width * 0.28f
                                            scope.launch {
                                                if (isLeftTap) {
                                                    if (pagerState.currentPage > 0) {
                                                        pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                                    } else {
                                                        slideProgress = 0f
                                                        restartTick++
                                                    }
                                                } else {
                                                    if (pagerState.currentPage < REWIND_SLIDE_COUNT - 1) {
                                                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                                    } else {
                                                        onDismiss()
                                                    }
                                                }
                                            }
                                        }
                                        break
                                    }
                                }
                                if (heldLong) {
                                    isHoldPaused = false
                                    onHoldPausedChanged(false)
                                }
                            }
                        }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val cardGradient = when (page) {
                            0 -> listOf(palette.primaryAccent.copy(alpha = 0.34f), Color(0xFF11111C))
                            1 -> listOf(Color(0xFFEC4899).copy(alpha = 0.34f), Color(0xFF140D1B))
                            2 -> listOf(Color(0xFFF59E0B).copy(alpha = 0.28f), Color(0xFF12101B))
                            3 -> listOf(Color(0xFF38BDF8).copy(alpha = 0.30f), Color(0xFF101320))
                            4 -> listOf(Color(0xFFA855F7).copy(alpha = 0.30f), Color(0xFF130E1D))
                            else -> listOf(Color(0xFF34D399).copy(alpha = 0.28f), Color(0xFF0E1618))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(28.dp))
                                .background(Brush.linearGradient(cardGradient))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when (page) {
                                0 -> RewindSummarySlide(insights, palette.primaryAccent)
                                1 -> RewindTopTrackSlide(insights, audioState, palette.primaryAccent)
                                2 -> RewindHeavyRotationSlide(insights, palette.primaryAccent)
                                3 -> RewindArtistsGenresSlide(insights, palette.primaryAccent)
                                4 -> RewindHiddenGemsSlide(hiddenGems, palette.primaryAccent)
                                else -> RewindFidelitySlide(insights, palette.primaryAccent)
                            }
                        }
                    }
                }

                // Live Story Soundtrack Bar showing currently playing background track + Best Part indicator
                audioState.track?.let { playingTrack ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkThumbnail(
                                artworkUrl = playingTrack.artworkUrl,
                                contentDescription = playingTrack.title,
                                modifier = Modifier.size(38.dp),
                                cornerRadius = 10.dp,
                                decodeSizePx = 128
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playingTrack.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(playingTrack.artist)
                                        audioState.highlightLabel?.let { lbl ->
                                            append(" · ")
                                            append(lbl)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (audioState.isBestPartHighlight) {
                                        palette.primaryAccent
                                    } else {
                                        Color.White.copy(alpha = 0.68f)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (audioState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.primaryAccent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (audioState.isMuted) {
                                        Color.White.copy(alpha = 0.35f)
                                    } else {
                                        palette.primaryAccent
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (insights.topTracks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                onSaveTopMix()
                                Toast.makeText(context, "Saved Velvet Rewind Top Mix to Playlists", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.LibraryAdd, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Top Mix", color = Color.White)
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                exportRewindCard(context, pagerState.currentPage, insights, hiddenGems, palette)
                                    .onFailure {
                                        Toast.makeText(context, "Could not export Rewind card", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Card", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun RewindSummarySlide(insights: InsightsSummary, accent: Color) {
    val mins = (insights.totalListeningMs / 60_000L).toInt()
    val hours = mins / 60
    val remMins = mins % 60
    val formatted = if (hours > 0) "${hours}h ${remMins}m" else "${remMins}m"
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YOUR LISTENING PULSE", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(18.dp))
        Text(formatted, fontSize = 54.sp, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "${insights.totalSessions} sessions · ${insights.activeStreakDays} day streak",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = "Tap right for next · Hold to pause",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.56f)
        )
    }
}

@Composable
private fun RewindTopTrackSlide(
    insights: InsightsSummary,
    audioState: RewindStoryAudioState,
    accent: Color
) {
    val topTrack = insights.topTracks.firstOrNull()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("#1 TRACK OBSESSION", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(18.dp))
        if (topTrack != null) {
            ArtworkThumbnail(
                artworkUrl = topTrack.artworkUrl,
                contentDescription = topTrack.title,
                modifier = Modifier.size(164.dp),
                cornerRadius = 24.dp,
                decodeSizePx = 512
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = topTrack.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = topTrack.artist,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                textAlign = TextAlign.Center
            )
            val topPlayCount = insights.topTrackPlayCounts[topTrack.id] ?: 0
            if (topPlayCount > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "$topPlayCount plays on repeat",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
            if (audioState.track?.id == topTrack.id && audioState.highlightLabel != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.22f))
                        .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = audioState.highlightLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            Text("Play a track to unlock your #1 spotlight", color = Color.White.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun RewindHeavyRotationSlide(insights: InsightsSummary, accent: Color) {
    val heavy = insights.topTracks.take(4)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("HEAVY ROTATION", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Tracks living in your loop right now",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.65f)
        )
        Spacer(modifier = Modifier.height(18.dp))
        if (heavy.isEmpty()) {
            Text("Listen to a few tracks to build Heavy Rotation", color = Color.White.copy(alpha = 0.7f))
        } else {
            heavy.forEachIndexed { idx, track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = accent,
                        modifier = Modifier.width(26.dp)
                    )
                    ArtworkThumbnail(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.size(44.dp),
                        cornerRadius = 10.dp,
                        decodeSizePx = 128
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val itemPlays = insights.topTrackPlayCounts[track.id] ?: 0
                    if (itemPlays > 0) {
                        Text(
                            text = "${itemPlays}x",
                            style = MaterialTheme.typography.labelLarge,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RewindArtistsGenresSlide(insights: InsightsSummary, accent: Color) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("TOP ARTISTS & SOUND", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(18.dp))
        insights.topArtists.take(4).forEachIndexed { idx, stat ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${idx + 1}. ${stat.artist}",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${stat.playCount}x",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (insights.topGenres.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                "Top Genre: ${insights.topGenres.first().genre}",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun RewindHiddenGemsSlide(hiddenGems: List<Track>, accent: Color) {
    val gems = hiddenGems.take(4)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("HIDDEN GEMS FOR YOU", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Shaped from your listening habits",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.65f)
        )
        Spacer(modifier = Modifier.height(18.dp))
        if (gems.isEmpty()) {
            Text(
                "Keep playing or saving songs to unlock personalized Hidden Gems",
                color = Color.White.copy(alpha = 0.72f)
            )
        } else {
            gems.forEach { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkThumbnail(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.size(44.dp),
                        cornerRadius = 10.dp,
                        decodeSizePx = 128
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RewindFidelitySlide(insights: InsightsSummary, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("VELVETAUDIO LIBRARY DNA", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(24.dp))
        Text("${insights.likedCount}", fontSize = 48.sp, fontWeight = FontWeight.Black, color = Color.White)
        Text("Liked Tracks", style = MaterialTheme.typography.titleMedium, color = accent)
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "${insights.downloadedCount} offline downloads · ${insights.localCount} hi-res local files",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.82f),
            textAlign = TextAlign.Center
        )
    }
}

private suspend fun exportRewindCard(
    context: Context,
    page: Int,
    insights: InsightsSummary,
    hiddenGems: List<Track>,
    palette: ArtworkPalette
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(palette.primaryAccent.toArgb(), android.graphics.Color.rgb(18, 16, 28), android.graphics.Color.rgb(8, 8, 14)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(145, 14, 14, 24)
        }
        canvas.drawRoundRect(RectF(72f, 96f, w - 72f, h - 96f), 56f, 56f, cardPaint)

        val mins = (insights.totalListeningMs / 60_000L).toInt()
        val bodyText = when (page) {
            0 -> "Listening Pulse\n\n${mins / 60}h ${mins % 60}m tuned in\n${insights.totalSessions} sessions · ${insights.activeStreakDays}d streak"
            1 -> insights.topTracks.firstOrNull()?.let { "#1 Obsession\n\n${it.title}\nby ${it.artist}" } ?: "Velvet Rewind"
            2 -> "Heavy Rotation\n\n" + insights.topTracks.take(4).mapIndexed { i, t -> "${i + 1}. ${t.title} — ${t.artist}" }.joinToString("\n")
            3 -> "Top Artists\n\n" + insights.topArtists.take(4).mapIndexed { i, a -> "${i + 1}. ${a.artist} (${a.playCount} plays)" }.joinToString("\n")
            4 -> "Hidden Gems For You\n\n" + hiddenGems.take(4).joinToString("\n") { "• ${it.title} — ${it.artist}" }
            else -> "Library DNA\n\n${insights.likedCount} Liked · ${insights.downloadedCount} Offline\n${insights.localCount} Local Hi-Res Files"
        }

        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primaryAccent.toArgb()
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("VELVETAUDIO REWIND", 136f, 220f, headerPaint)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val layout = StaticLayout.Builder.obtain(bodyText, 0, bodyText.length, textPaint, w - 272)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(16f, 1.08f)
            .build()
        canvas.save()
        canvas.translate(136f, 340f)
        layout.draw(canvas)
        canvas.restore()

        val dir = File(context.cacheDir, "lyric_cards").apply { mkdirs() }
        val out = File(dir, "velvet_rewind_${System.currentTimeMillis()}.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "My VelvetAudio Rewind")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Velvet Rewind").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
