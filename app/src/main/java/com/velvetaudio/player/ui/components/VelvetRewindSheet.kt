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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import com.velvetaudio.player.ui.theme.ArtworkPalette
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun VelvetRewindStoryDialog(
    insights: InsightsSummary,
    onDismiss: () -> Unit,
    onSaveTopMix: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalArtworkPalette.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 4 })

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.primaryAccent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Velvet Rewind", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                // Story progress segments
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(4) { idx ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx <= pagerState.currentPage) palette.primaryAccent
                                    else Color.White.copy(alpha = 0.2f)
                                )
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                ) { page ->
                    val cardGradient = when (page) {
                        0 -> listOf(palette.primaryAccent.copy(alpha = 0.34f), Color(0xFF11111C))
                        1 -> listOf(Color(0xFFEC4899).copy(alpha = 0.30f), Color(0xFF11111C))
                        2 -> listOf(Color(0xFF38BDF8).copy(alpha = 0.30f), Color(0xFF11111C))
                        else -> listOf(Color(0xFF34D399).copy(alpha = 0.28f), Color(0xFF11111C))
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
                            1 -> RewindTopTrackSlide(insights, palette.primaryAccent)
                            2 -> RewindArtistsGenresSlide(insights, palette.primaryAccent)
                            else -> RewindFidelitySlide(insights, palette.primaryAccent)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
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
                                exportRewindCard(context, pagerState.currentPage, insights, palette)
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
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Swipe to explore your Velvet Rewind →",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.56f)
        )
    }
}

@Composable
private fun RewindTopTrackSlide(insights: InsightsSummary, accent: Color) {
    val topTrack = insights.topTracks.firstOrNull()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("#1 TRACK OBSESSION", style = MaterialTheme.typography.labelLarge, color = accent, letterSpacing = 1.6.sp)
        Spacer(modifier = Modifier.height(20.dp))
        if (topTrack != null) {
            ArtworkThumbnail(
                artworkUrl = topTrack.artworkUrl,
                contentDescription = topTrack.title,
                modifier = Modifier.size(164.dp),
                cornerRadius = 24.dp,
                decodeSizePx = 512
            )
            Spacer(modifier = Modifier.height(20.dp))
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
        } else {
            Text("Play a track to unlock your #1 spotlight", color = Color.White.copy(alpha = 0.7f))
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
            Text("Top Genre: ${insights.topGenres.first().genre}", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f))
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
            2 -> "Top Artists\n\n" + insights.topArtists.take(4).mapIndexed { i, a -> "${i + 1}. ${a.artist} (${a.playCount} plays)" }.joinToString("\n")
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
            textSize = 58f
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
