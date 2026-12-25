package com.velvetaudio.player.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.domain.model.InsightsSummary
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.components.TrackRowItem
import com.velvetaudio.player.ui.components.safeHorizontalPadding
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import java.util.Locale

@Composable
fun InsightsScreen(
    insights: InsightsSummary,
    hiddenGems: List<Track> = emptyList(),
    currentTrackId: String?,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    onOpenRewind: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val totalMinutes = (insights.totalListeningMs / 60_000L).toInt()
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    val listeningTimeText = if (hours > 0) "${hours}h ${mins}m" else "${mins}m"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 190.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Listening Insights",
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White
                )
                Text(
                    text = "Your personal VelvetAudio sound profile",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }

        item {
            Surface(
                onClick = onOpenRewind,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = palette.primaryAccent.copy(alpha = 0.18f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Velvet Rewind · Story Recap",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Swipe & share story cards or save your Top 20 Mix",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Open Velvet Rewind",
                        tint = palette.primaryAccent
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InsightMetricCard(
                    label = "Total Time",
                    value = listeningTimeText,
                    accent = palette.primaryAccent,
                    modifier = Modifier.weight(1f)
                )
                InsightMetricCard(
                    label = "Day Streak",
                    value = "${insights.activeStreakDays}d",
                    accent = palette.secondaryGlow,
                    modifier = Modifier.weight(1f)
                )
                InsightMetricCard(
                    label = "Sessions",
                    value = "${insights.totalSessions}",
                    accent = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.07f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    LibraryStatMini("Liked", insights.likedCount)
                    LibraryStatMini("Offline Saved", insights.downloadedCount)
                    LibraryStatMini("Local Hi-Res", insights.localCount)
                }
            }
        }

        if (insights.topArtists.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        text = "Top Artists",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.06f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val maxMs = insights.topArtists.maxOf { it.totalMs }.coerceAtLeast(1L)
                            insights.topArtists.forEachIndexed { idx, artistStat ->
                                val ratio = (artistStat.totalMs.toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f)
                                val minsArtist = (artistStat.totalMs / 60_000L).coerceAtLeast(1L)
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${artistStat.artist}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%dm · %d plays", minsArtist, artistStat.playCount),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.09f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(ratio)
                                                .height(6.dp)
                                                .clip(CircleShape)
                                                .background(if (idx == 0) palette.primaryAccent else palette.secondaryGlow)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (insights.topGenres.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        text = "Top Genres",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.06f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val maxScore = insights.topGenres.maxOf { it.score }.coerceAtLeast(1)
                            insights.topGenres.forEachIndexed { idx, genreStat ->
                                val ratio = (genreStat.score.toFloat() / maxScore.toFloat()).coerceIn(0.10f, 1f)
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = genreStat.genre,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${genreStat.artistCount} artist${if (genreStat.artistCount == 1) "" else "s"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.62f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.09f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(ratio)
                                                .height(6.dp)
                                                .clip(CircleShape)
                                                .background(if (idx == 0) palette.primaryAccent else palette.secondaryGlow)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (hiddenGems.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        text = "Hidden Gems",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = "Auto-curated around your listening habits",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.primaryAccent.copy(alpha = 0.85f)
                    )
                }
            }
            itemsIndexed(hiddenGems.take(10), key = { idx, t -> "gem_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    isPlayingCurrent = track.id == currentTrackId,
                    onClick = { onPlayQueue(hiddenGems, idx) },
                    onMoreClick = { onTrackMoreClick(track) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }

        if (insights.topTracks.isNotEmpty()) {
            item {
                Text(
                    text = "Heavy Rotation",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            itemsIndexed(insights.topTracks, key = { idx, t -> "top_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    isPlayingCurrent = track.id == currentTrackId,
                    onClick = { onPlayQueue(insights.topTracks, idx) },
                    onMoreClick = { onTrackMoreClick(track) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        } else {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.06f)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Start Listening to Unlock Insights",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Play tracks across YouTube Music or local files and your stats, top artists, and streaks will appear here automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightMetricCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = 0.16f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = value,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = accent
            )
        }
    }
}

@Composable
private fun LibraryStatMini(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.65f)
        )
    }
}
