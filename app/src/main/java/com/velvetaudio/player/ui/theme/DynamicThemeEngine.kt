package com.velvetaudio.player.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class ArtworkPalette(
    val primaryAccent: Color = Color(0xFFE8A87C),
    val secondaryGlow: Color = Color(0xFFD9468F),
    val deepTop: Color = Color(0xFF140D18),
    val deepBottom: Color = Color(0xFF040407),
    val surfaceTint: Color = Color(0xFF15101A)
)

class DynamicThemeEngine(private val context: Context) {

    private val _palette = MutableStateFlow(ArtworkPalette())
    val palette: StateFlow<ArtworkPalette> = _palette.asStateFlow()

    private var lastUrl: String? = null

    suspend fun updateFromArtwork(artworkUrl: String?, enabled: Boolean) {
        if (!enabled || artworkUrl.isNullOrBlank()) {
            lastUrl = null
            _palette.value = ArtworkPalette()
            return
        }
        if (artworkUrl == lastUrl) return

        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(160)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                val bitmap = result.image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bitmap).maximumColorCount(16).generate()

                val vibrant = palette.vibrantSwatch?.rgb
                    ?: palette.lightVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: 0xFFE8A87C.toInt()

                val secondary = palette.lightVibrantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: 0xFFD9468F.toInt()

                val darkTop = palette.darkVibrantSwatch?.rgb
                    ?: palette.darkMutedSwatch?.rgb
                    ?: 0xFF140D18.toInt()

                val darkMuted = palette.darkMutedSwatch?.rgb ?: 0xFF100C14.toInt()

                ArtworkPalette(
                    primaryAccent = brightenForDarkUi(Color(vibrant)),
                    secondaryGlow = brightenForDarkUi(Color(secondary)),
                    deepTop = darkenForBackdrop(Color(darkTop), 0.24f),
                    deepBottom = Color(0xFF040407),
                    surfaceTint = darkenForBackdrop(Color(darkMuted), 0.22f)
                )
            }.getOrNull()
        }

        if (extracted != null) {
            lastUrl = artworkUrl
            _palette.value = extracted
        }
    }

    private fun brightenForDarkUi(color: Color): Color {
        val r = (color.red * 0.85f + 0.15f).coerceIn(0.28f, 1f)
        val g = (color.green * 0.85f + 0.14f).coerceIn(0.20f, 1f)
        val b = (color.blue * 0.85f + 0.15f).coerceIn(0.24f, 1f)
        return Color(r, g, b, 1f)
    }

    private fun darkenForBackdrop(color: Color, factor: Float): Color {
        return Color(
            red = (color.red * factor).coerceIn(0.02f, 0.24f),
            green = (color.green * factor).coerceIn(0.02f, 0.24f),
            blue = (color.blue * factor).coerceIn(0.03f, 0.28f),
            alpha = 1f
        )
    }
}
