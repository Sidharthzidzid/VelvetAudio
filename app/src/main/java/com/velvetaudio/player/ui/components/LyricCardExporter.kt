package com.velvetaudio.player.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.theme.ArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object LyricCardExporter {

    suspend fun exportAndShare(
        context: Context,
        track: Track,
        lyricLines: List<String>,
        palette: ArtworkPalette
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val artworkBitmap = loadArtworkBitmap(context, track.artworkUrl)
            val cardBitmap = renderCardBitmap(
                track = track,
                lyricLines = lyricLines.take(4),
                artwork = artworkBitmap,
                palette = palette
            )

            val dir = File(context.cacheDir, "lyric_cards").apply { mkdirs() }
            val outFile = File(dir, "velvet_lyric_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { stream ->
                cardBitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
                stream.flush()
            }
            cardBitmap.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "\"${lyricLines.joinToString(" / ")}\" — ${track.title} by ${track.artist}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share Lyric Card").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            uri
        }
    }

    private suspend fun loadArtworkBitmap(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val loader = SingletonImageLoader.get(context)
            val req = ImageRequest.Builder(context)
                .data(url)
                .size(512)
                .allowHardware(false)
                .build()
            loader.execute(req).image?.toBitmap()
        }.getOrNull()
    }

    private fun renderCardBitmap(
        track: Track,
        lyricLines: List<String>,
        artwork: Bitmap?,
        palette: ArtworkPalette
    ): Bitmap {
        val width = 1080
        val height = 1350
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Rich background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    palette.deepTop.toArgb(),
                    palette.primaryAccent.copy(alpha = 0.72f).toArgb(),
                    palette.secondaryGlow.copy(alpha = 0.55f).toArgb(),
                    palette.deepBottom.toArgb()
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 2. Frosted dark glass card container
        val cardRect = RectF(76f, 120f, width - 76f, height - 120f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(185, 16, 12, 22)
        }
        canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = android.graphics.Color.argb(65, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 48f, 48f, borderPaint)

        // 3. Header: Artwork + Track metadata
        val artRect = RectF(132f, 178f, 292f, 338f)
        if (artwork != null) {
            canvas.save()
            val clipPath = Path().apply { addRoundRect(artRect, 28f, 28f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(artwork, null, artRect, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        } else {
            val fallbackArt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.primaryAccent.toArgb()
            }
            canvas.drawRoundRect(artRect, 28f, 28f, fallbackArt)
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(190, 255, 255, 255)
            textSize = 31f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        val metaWidth = (width - 132f - 324f).toInt().coerceAtLeast(300)
        val titleLayout = StaticLayout.Builder
            .obtain(track.title, 0, track.title.length, titlePaint, metaWidth)
            .setMaxLines(2)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(324f, 198f)
        titleLayout.draw(canvas)
        canvas.restore()

        val artistLayout = StaticLayout.Builder
            .obtain(track.artist, 0, track.artist.length, artistPaint, metaWidth)
            .setMaxLines(1)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(324f, 282f)
        artistLayout.draw(canvas)
        canvas.restore()

        // 4. Quote Body
        val quoteBody = lyricLines.joinToString("\n")
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 58f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val quoteWidth = (width - 264)
        val quoteLayout = StaticLayout.Builder
            .obtain(quoteBody, 0, quoteBody.length, lyricPaint, quoteWidth)
            .setLineSpacing(14f, 1.0f)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()

        val availableTop = 410f
        val availableBottom = height - 240f
        val quoteY = availableTop + ((availableBottom - availableTop - quoteLayout.height) / 2f).coerceAtLeast(0f)

        canvas.save()
        canvas.translate(132f, quoteY)
        quoteLayout.draw(canvas)
        canvas.restore()

        // 5. Accent bar + VelvetAudio Footer
        val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primaryAccent.toArgb()
        }
        canvas.drawRoundRect(RectF(132f, height - 208f, 212f, height - 200f), 4f, 4f, accentBarPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(175, 255, 255, 255)
            textSize = 26f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("VELVETAUDIO · LYRIC CARD", 132f, height - 160f, footerPaint)

        return bitmap
    }
}
