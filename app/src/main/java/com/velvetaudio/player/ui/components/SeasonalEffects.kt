package com.velvetaudio.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class SeasonalParticleStyle {
    SNOW,
    SPARKLE_CONFETTI,
    PETALS,
    RAIN,
    GOLDEN_MOTES,
    AMBER_LEAVES
}

enum class SeasonalVibe(
    val title: String,
    val shortPeriodPrefix: String,
    val effectLabel: String,
    val style: SeasonalParticleStyle,
    val accentHex: Long,
    val queryKeywords: String
) {
    CHRISTMAS(
        title = "Christmas Snowfall",
        shortPeriodPrefix = "Christmas",
        effectLabel = "Christmas Snowfall",
        style = SeasonalParticleStyle.SNOW,
        accentHex = 0xFF93C5FD,
        queryKeywords = "christmas holiday cozy acoustic pop"
    ),
    NEW_YEAR(
        title = "New Year Spark",
        shortPeriodPrefix = "New Year",
        effectLabel = "New Year Fireworks",
        style = SeasonalParticleStyle.SPARKLE_CONFETTI,
        accentHex = 0xFFFDE047,
        queryKeywords = "new year party celebration dance hits"
    ),
    WINTER_FROST(
        title = "Winter Frost",
        shortPeriodPrefix = "Winter",
        effectLabel = "Winter Flurries",
        style = SeasonalParticleStyle.SNOW,
        accentHex = 0xFFBAE6FD,
        queryKeywords = "winter chill cozy indie acoustic"
    ),
    VALENTINE(
        title = "Valentine Bloom",
        shortPeriodPrefix = "Valentine",
        effectLabel = "Valentine Glow",
        style = SeasonalParticleStyle.PETALS,
        accentHex = 0xFFF472B6,
        queryKeywords = "romantic love acoustic pop hits"
    ),
    SPRING_BLOSSOM(
        title = "Spring Blossom",
        shortPeriodPrefix = "Spring",
        effectLabel = "Blossom Petals",
        style = SeasonalParticleStyle.PETALS,
        accentHex = 0xFFF9A8D4,
        queryKeywords = "spring fresh feel good acoustic"
    ),
    SUMMER_GLOW(
        title = "Summer Glow",
        shortPeriodPrefix = "Summer",
        effectLabel = "Golden Sunbeams",
        style = SeasonalParticleStyle.GOLDEN_MOTES,
        accentHex = 0xFFFBBF24,
        queryKeywords = "summer upbeat sunshine chill hits"
    ),
    MONSOON_RAIN(
        title = "Monsoon Rain",
        shortPeriodPrefix = "Monsoon",
        effectLabel = "Rain Streaks",
        style = SeasonalParticleStyle.RAIN,
        accentHex = 0xFF60A5FA,
        queryKeywords = "monsoon rainy day lofi acoustic chill"
    ),
    AUTUMN_BREEZE(
        title = "Autumn Breeze",
        shortPeriodPrefix = "Autumn",
        effectLabel = "Falling Leaves",
        style = SeasonalParticleStyle.AMBER_LEAVES,
        accentHex = 0xFFFB923C,
        queryKeywords = "autumn indie folk cozy warm"
    ),
    HALLOWEEN(
        title = "Midnight Embers",
        shortPeriodPrefix = "Spooky",
        effectLabel = "Midnight Embers",
        style = SeasonalParticleStyle.AMBER_LEAVES,
        accentHex = 0xFFF97316,
        queryKeywords = "dark synthwave midnight bass"
    ),
    FESTIVE_LIGHTS(
        title = "Festive Lights",
        shortPeriodPrefix = "Festive",
        effectLabel = "Festive Sparkles",
        style = SeasonalParticleStyle.SPARKLE_CONFETTI,
        accentHex = 0xFFFCD34D,
        queryKeywords = "festive celebration acoustic fusion hits"
    )
}

data class HomeSessionInfo(
    val headline: String,
    val badgeText: String,
    val subtitle: String,
    val vibe: SeasonalVibe,
    val browseToken: String
)

object SeasonalSessionManager {

    fun currentSeasonalVibe(calendar: Calendar = Calendar.getInstance()): SeasonalVibe {
        val month = calendar.get(Calendar.MONTH) + 1 // 1..12
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        return when {
            (month == 12 && day in 18..26) -> SeasonalVibe.CHRISTMAS
            (month == 12 && day >= 27) || (month == 1 && day <= 4) -> SeasonalVibe.NEW_YEAR
            (month == 1 && day >= 5) || (month == 2 && day <= 9) -> SeasonalVibe.WINTER_FROST
            (month == 2 && day in 10..16) -> SeasonalVibe.VALENTINE
            (month == 2 && day >= 17) || month in 3..4 || (month == 5 && day <= 15) -> SeasonalVibe.SPRING_BLOSSOM
            (month == 5 && day >= 16) || (month == 6 && day <= 20) -> SeasonalVibe.SUMMER_GLOW
            (month == 6 && day >= 21) || month in 7..8 || (month == 9 && day <= 15) -> SeasonalVibe.MONSOON_RAIN
            (month == 9 && day >= 16) || (month == 10 && day <= 23) -> SeasonalVibe.AUTUMN_BREEZE
            (month == 10 && day >= 24) || (month == 11 && day == 1) -> SeasonalVibe.HALLOWEEN
            (month == 11 && day in 2..20) -> SeasonalVibe.FESTIVE_LIGHTS
            else -> SeasonalVibe.WINTER_FROST
        }
    }

    fun buildHomeSession(
        seasonalEnabled: Boolean,
        calendar: Calendar = Calendar.getInstance()
    ): HomeSessionInfo {
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val vibe = currentSeasonalVibe(calendar)
        val (dayPart, baseHeadline, timeQuery) = when (hour) {
            in 5..11 -> Triple("Morning", "Morning Mix", "morning chill coffee acoustic pop")
            in 12..16 -> Triple("Afternoon", "Afternoon Spin", "afternoon upbeat grooves feel good")
            in 17..21 -> Triple("Evening", "Evening Session", "evening chill indie soul hits")
            else -> Triple("Night", "Velvet Night", "late night lofi chill synth drives")
        }

        if (!seasonalEnabled) {
            val sub = "Curated $dayPart tracks • Tap to play"
            val token = InnertubeClient.encodeSessionBrowseToken(
                title = baseHeadline,
                subtitle = "$dayPart Session • YouTube Music",
                query = timeQuery
            )
            return HomeSessionInfo(
                headline = baseHeadline,
                badgeText = dayPart,
                subtitle = sub,
                vibe = vibe,
                browseToken = token
            )
        }

        val sessionTitle = when (vibe) {
            SeasonalVibe.CHRISTMAS -> "Christmas $dayPart"
            SeasonalVibe.NEW_YEAR -> "New Year $dayPart"
            SeasonalVibe.VALENTINE -> "Valentine $dayPart"
            SeasonalVibe.HALLOWEEN -> "Midnight ${if (dayPart == "Night") "Haunt" else dayPart}"
            else -> "${vibe.shortPeriodPrefix} $dayPart"
        }
        val subtitle = "${vibe.title} • Tap for mix"
        val query = "${vibe.queryKeywords} ${dayPart.lowercase()}"
        val token = InnertubeClient.encodeSessionBrowseToken(
            title = sessionTitle,
            subtitle = "${vibe.title} • $dayPart Session",
            query = query
        )
        return HomeSessionInfo(
            headline = sessionTitle,
            badgeText = vibe.effectLabel,
            subtitle = subtitle,
            vibe = vibe,
            browseToken = token
        )
    }
}

private class ParticleField(count: Int, seed: Int) {
    private val rng = Random(seed)
    val nx = FloatArray(count) { rng.nextFloat() }
    val ny = FloatArray(count) { rng.nextFloat() }
    val speedY = FloatArray(count) { 0.045f + rng.nextFloat() * 0.085f }
    val drift = FloatArray(count) { (rng.nextFloat() - 0.5f) * 0.04f }
    val radius = FloatArray(count) { 2.0f + rng.nextFloat() * 4.2f }
    val alpha = FloatArray(count) { 0.25f + rng.nextFloat() * 0.45f }
    val phase = FloatArray(count) { rng.nextFloat() * (2.0 * PI).toFloat() }
    val colorIdx = IntArray(count) { rng.nextInt(4) }
}

@Composable
fun SeasonalEffectsOverlay(
    vibe: SeasonalVibe,
    enabled: Boolean,
    reduceAnimation: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled || reduceAnimation) return

    val count = when (vibe.style) {
        SeasonalParticleStyle.RAIN -> 36
        SeasonalParticleStyle.SPARKLE_CONFETTI -> 28
        else -> 26
    }
    val field = remember(vibe.style) { ParticleField(count, vibe.ordinal * 997 + 42) }
    var elapsedNs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(vibe, enabled, reduceAnimation) {
        var startNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (startNs == 0L) startNs = frameNs
                elapsedNs = frameNs - startNs
            }
        }
    }

    val confettiPalette = remember(vibe) {
        when (vibe.style) {
            SeasonalParticleStyle.SPARKLE_CONFETTI -> listOf(
                Color(0xFFFDE047), Color(0xFF38BDF8), Color(0xFFF472B6), Color(0xFFA78BFA)
            )
            SeasonalParticleStyle.PETALS -> listOf(
                Color(0xFFF9A8D4), Color(0xFFF472B6), Color(0xFFFBCFE8), Color(0xFFFDA4AF)
            )
            SeasonalParticleStyle.AMBER_LEAVES -> listOf(
                Color(0xFFFB923C), Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFFFBBF24)
            )
            SeasonalParticleStyle.GOLDEN_MOTES -> listOf(
                Color(0xFFFDE68A), Color(0xFFFBBF24), Color.White, Color(0xFFFCD34D)
            )
            SeasonalParticleStyle.RAIN -> listOf(
                Color(0xFF93C5FD), Color(0xFFBFDBFE), Color.White, Color(0xFF60A5FA)
            )
            SeasonalParticleStyle.SNOW -> listOf(
                Color.White, Color(0xFFE0F2FE), Color(0xFFBAE6FD), Color.White
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = elapsedNs / 1_000_000_000f
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        for (i in 0 until count) {
            val baseColor = confettiPalette[field.colorIdx[i]]
            val a = field.alpha[i] * (0.72f + 0.28f * sin(t * 1.4f + field.phase[i]))
            when (vibe.style) {
                SeasonalParticleStyle.SNOW -> {
                    val px = ((field.nx[i] + field.drift[i] * t + 0.025f * sin(t * 0.9f + field.phase[i])) % 1f + 1f) % 1f * w
                    val py = ((field.ny[i] + field.speedY[i] * t) % 1f) * h
                    val r = field.radius[i] * density * 0.85f
                    drawCircle(color = baseColor.copy(alpha = a * 0.28f), radius = r * 2.1f, center = Offset(px, py))
                    drawCircle(color = baseColor.copy(alpha = a), radius = r, center = Offset(px, py))
                }
                SeasonalParticleStyle.SPARKLE_CONFETTI -> {
                    // Gently rising celebration sparkles & confetti
                    val px = ((field.nx[i] + 0.03f * sin(t * 1.2f + field.phase[i])) % 1f + 1f) % 1f * w
                    val py = (1f - ((field.ny[i] + field.speedY[i] * 1.15f * t) % 1f)) * h
                    val r = field.radius[i] * density * 0.9f
                    rotate(degrees = (t * 45f + i * 27f) % 360f, pivot = Offset(px, py)) {
                        drawRect(
                            color = baseColor.copy(alpha = a),
                            topLeft = Offset(px - r, py - r * 0.45f),
                            size = Size(r * 2f, r * 0.9f)
                        )
                    }
                    if (i % 4 == 0) {
                        drawCircle(color = baseColor.copy(alpha = a * 0.3f), radius = r * 2.4f, center = Offset(px, py))
                    }
                }
                SeasonalParticleStyle.RAIN -> {
                    val px = ((field.nx[i] - 0.06f * t) % 1f + 1f) % 1f * w
                    val py = ((field.ny[i] + field.speedY[i] * 6.5f * t) % 1f) * h
                    val len = (10f + field.radius[i] * 3.5f) * density
                    drawLine(
                        color = baseColor.copy(alpha = a * 0.42f),
                        start = Offset(px, py),
                        end = Offset(px - len * 0.18f, py + len),
                        strokeWidth = 1.2f * density
                    )
                }
                SeasonalParticleStyle.PETALS, SeasonalParticleStyle.AMBER_LEAVES -> {
                    val px = ((field.nx[i] + 0.045f * sin(t * 0.8f + field.phase[i]) + field.drift[i] * t) % 1f + 1f) % 1f * w
                    val py = ((field.ny[i] + field.speedY[i] * 0.85f * t) % 1f) * h
                    val r = field.radius[i] * density * 1.1f
                    rotate(degrees = (t * 32f + i * 41f) % 360f, pivot = Offset(px, py)) {
                        drawOval(
                            color = baseColor.copy(alpha = a * 0.72f),
                            topLeft = Offset(px - r * 1.1f, py - r * 0.55f),
                            size = Size(r * 2.2f, r * 1.1f)
                        )
                    }
                }
                SeasonalParticleStyle.GOLDEN_MOTES -> {
                    val px = ((field.nx[i] + 0.03f * cos(t * 0.6f + field.phase[i])) % 1f + 1f) % 1f * w
                    val py = ((field.ny[i] + 0.03f * sin(t * 0.5f + field.phase[i])) % 1f + 1f) % 1f * h
                    val r = field.radius[i] * density * 1.1f
                    drawCircle(color = baseColor.copy(alpha = a * 0.25f), radius = r * 2.8f, center = Offset(px, py))
                    drawCircle(color = baseColor.copy(alpha = a * 0.75f), radius = r * 0.85f, center = Offset(px, py))
                }
            }
        }
    }
}

internal class SnowBreakChunk(
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var sizePx: Float = 0f,
    var rotDeg: Float = 0f,
    var vRotDeg: Float = 0f,
    var alpha: Float = 0f,
    var isFlake: Boolean = false,
    var active: Boolean = false
)

class DockSnowpileState {
    var widthPx: Float = 0f
    var densityPx: Float = 3f
    internal val heights = FloatArray(BIN_COUNT)
    private val targetEnvelope = FloatArray(BIN_COUNT)
    private val binCooldowns = FloatArray(BIN_COUNT)
    internal val chunks = Array(48) { SnowBreakChunk() }
    private var chunkCursor = 0
    private val rng = Random(System.currentTimeMillis().toInt())

    init {
        for (i in 0 until BIN_COUNT) {
            val u = i.toFloat() / (BIN_COUNT - 1).toFloat()
            val edge = (minOf(u, 1f - u) / 0.08f).coerceIn(0f, 1f)
            val smoothEdge = edge * edge * (3f - 2f * edge)
            val dunes = (
                0.48f +
                    0.26f * sin(u * 21.0f + 0.7f) +
                    0.16f * sin(u * 43.0f + 2.1f) +
                    0.10f * cos(u * 79.0f + 0.3f)
                ).coerceIn(0.14f, 1f)
            targetEnvelope[i] = smoothEdge * dunes
            heights[i] = targetEnvelope[i] * 0.76f
        }
    }

    val averageFill: Float
        get() = heights.average().toFloat()

    fun hasActiveChunks(): Boolean = chunks.any { it.active }

    internal fun clearChunks() {
        chunks.forEach { it.active = false }
    }

    internal fun resetToInitial() {
        for (i in 0 until BIN_COUNT) {
            binCooldowns[i] = 0f
            heights[i] = targetEnvelope[i] * 0.76f
        }
        clearChunks()
    }

    /**
     * Carves & shatters only the localized snowbank around [localX], spawning upward splashing
     * snow droplets & chunks while leaving unaffected mounds intact until cleared or regrown.
     */
    fun shatterAt(localX: Float, isBrushMove: Boolean = false) {
        val w = widthPx
        if (w <= 20f) return

        val d = densityPx.coerceAtLeast(1f)
        val inset = minOf(18f * d, w * 0.075f)
        val span = (w - inset * 2f).coerceAtLeast(24f)
        val tapU = ((localX - inset) / span).coerceIn(0f, 1f)
        val centerBin = tapU * (BIN_COUNT - 1)
        val impactRadiusBins = if (isBrushMove) 4.5f else 8.2f
        val maxDepthPx = 14.5f * d

        for (i in 0 until BIN_COUNT) {
            val dist = kotlin.math.abs(i - centerBin)
            if (dist > impactRadiusBins) continue

            val norm = (dist / impactRadiusBins).coerceIn(0f, 1f)
            val prev = heights[i]
            if (prev <= 0.03f) {
                binCooldowns[i] = maxOf(binCooldowns[i], 0.9f * (1f - norm * 0.4f))
                continue
            }

            val nextHeight = if (norm < 0.42f) 0f else (prev * norm * norm * 0.65f)
            val carved = (prev - nextHeight).coerceAtLeast(0f)
            heights[i] = nextHeight
            binCooldowns[i] = maxOf(binCooldowns[i], 1.1f * (1f - norm * 0.35f))

            // Spawn splashes proportional to snow broken at this bin
            if (carved > 0.06f && (!isBrushMove || i % 2 == 0)) {
                val u = i.toFloat() / (BIN_COUNT - 1).toFloat()
                val binX = inset + u * span
                val splashCount = if (isBrushMove) 2 else if (norm < 0.5f) 3 else 2
                for (s in 0 until splashCount) {
                    val c = chunks[chunkCursor]
                    chunkCursor = (chunkCursor + 1) % chunks.size
                    val pushSign = if (kotlin.math.abs(i - centerBin) < 0.8f) {
                        if (rng.nextBoolean()) 1f else -1f
                    } else {
                        kotlin.math.sign(i - centerBin)
                    }
                    c.x = binX + (rng.nextFloat() - 0.5f) * 8f * d
                    c.y = -(prev * maxDepthPx * rng.nextFloat().coerceIn(0.25f, 0.95f))
                    c.vx = pushSign * (22f + rng.nextFloat() * 110f) * d + (rng.nextFloat() - 0.5f) * 35f * d
                    c.vy = -(75f + rng.nextFloat() * 155f * (0.4f + carved)) * d
                    c.sizePx = (1.8f + rng.nextFloat() * 3.4f) * d
                    c.rotDeg = rng.nextFloat() * 360f
                    c.vRotDeg = (rng.nextFloat() - 0.5f) * 420f
                    c.alpha = 0.85f + rng.nextFloat() * 0.15f
                    c.isFlake = true
                    c.active = true
                }
            }
        }
    }

    internal fun step(dtSec: Float) {
        val d = densityPx.coerceAtLeast(1f)
        for (i in 0 until BIN_COUNT) {
            if (binCooldowns[i] > 0f) {
                binCooldowns[i] = (binCooldowns[i] - dtSec).coerceAtLeast(0f)
            } else {
                val target = targetEnvelope[i]
                if (heights[i] < target) {
                    val growth = dtSec * (0.095f + 0.045f * target)
                    heights[i] = (heights[i] + growth).coerceAtMost(target)
                }
            }
        }

        // Gentle neighbor diffusion keeps mound shoulders natural without abrupt cliff edges
        if (BIN_COUNT >= 3) {
            var left = heights[0]
            for (i in 1 until BIN_COUNT - 1) {
                val cur = heights[i]
                val right = heights[i + 1]
                val settled = cur * 0.94f + (left + right) * 0.03f
                left = cur
                heights[i] = settled.coerceIn(0f, 1f)
            }
        }

        val gravity = 560f * d
        for (c in chunks) {
            if (!c.active) continue
            c.x += c.vx * dtSec
            c.y += c.vy * dtSec
            c.vy += gravity * dtSec
            c.vx *= (1f - 1.2f * dtSec).coerceAtLeast(0.72f)
            c.rotDeg += c.vRotDeg * dtSec
            c.alpha -= dtSec * 0.95f
            if (c.alpha <= 0.02f || c.y > 120f * d) {
                c.active = false
            }
        }
    }

    companion object {
        const val BIN_COUNT = 56
    }
}

@Composable
fun rememberDockSnowpileState(enabled: Boolean): DockSnowpileState {
    val state = remember { DockSnowpileState() }
    LaunchedEffect(enabled) {
        if (!enabled) {
            state.resetToInitial()
        }
    }
    return state
}

@Composable
fun DockSnowpileOverlay(
    state: DockSnowpileState,
    snowEnabled: Boolean,
    reduceAnimation: Boolean,
    modifier: Modifier = Modifier
) {
    if (!snowEnabled || reduceAnimation) return

    var frameTick by remember { mutableLongStateOf(0L) }
    val snowBodyPath = remember { Path() }
    val ridgePath = remember { Path() }

    LaunchedEffect(snowEnabled, reduceAnimation, state) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    state.step(dtSec)
                }
                lastNs = nowNs
                frameTick = nowNs
            }
        }
    }

    val snowBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White,
                Color(0xFFEAF5FF),
                Color(0xFFB5D8F5).copy(alpha = 0.88f)
            )
        )
    }

    Canvas(modifier = modifier) {
        // Subscribe to frame clock inside draw scope only (zero parent recomposition)
        val _tick = frameTick
        val w = size.width
        if (w <= 20f) return@Canvas
        state.widthPx = w
        state.densityPx = density

        val inset = minOf(18f * density, w * 0.075f)
        val usableW = (w - inset * 2f).coerceAtLeast(16f)
        val maxDepth = 14.5f * density
        val baselineY = size.height
        val bins = state.heights

        if (bins.any { it > 0.015f }) {
            snowBodyPath.reset()
            ridgePath.reset()

            val stepX = usableW / (bins.size - 1).toFloat()
            fun xAt(idx: Int): Float = inset + idx * stepX
            fun yAt(idx: Int): Float {
                val u = idx.toFloat() / (bins.size - 1).toFloat()
                val edge = (minOf(u, 1f - u) / 0.08f).coerceIn(0f, 1f)
                val smoothEdge = edge * edge * (3f - 2f * edge)
                val cornerDrop = (1f - smoothEdge) * 3.8f * density
                return baselineY + cornerDrop - (bins[idx] * maxDepth)
            }

            val startX = xAt(0)
            val startBotY = baselineY + 4.2f * density
            snowBodyPath.moveTo(startX, startBotY)
            snowBodyPath.lineTo(startX, yAt(0))
            ridgePath.moveTo(startX, yAt(0))

            // Quadratic Bezier smoothing across bins creates plush rounded snow hills
            for (i in 0 until bins.size - 1) {
                val x1 = xAt(i)
                val y1 = yAt(i)
                val x2 = xAt(i + 1)
                val y2 = yAt(i + 1)
                val midX = (x1 + x2) * 0.5f
                val midY = (y1 + y2) * 0.5f
                snowBodyPath.quadraticTo(x1, y1, midX, midY)
                ridgePath.quadraticTo(x1, y1, midX, midY)
            }
            val endX = xAt(bins.lastIndex)
            val endY = yAt(bins.lastIndex)
            snowBodyPath.lineTo(endX, endY)
            ridgePath.lineTo(endX, endY)
            snowBodyPath.lineTo(endX, baselineY + 4.2f * density)
            snowBodyPath.lineTo(startX, startBotY)
            snowBodyPath.close()

            drawPath(path = snowBodyPath, brush = snowBrush, alpha = 0.96f)
            drawPath(
                path = ridgePath,
                color = Color.White.copy(alpha = 0.95f),
                style = Stroke(width = 1.4f * density, cap = StrokeCap.Round)
            )
        }

        // Draw upward-splashing & falling snow particles from carved regions
        for (c in state.chunks) {
            if (!c.active) continue
            val a = c.alpha.coerceIn(0f, 1f)
            drawCircle(
                color = Color.White.copy(alpha = a * 0.32f),
                radius = c.sizePx * 1.45f,
                center = Offset(c.x, baselineY + c.y)
            )
            drawCircle(
                color = Color.White.copy(alpha = a * 0.95f),
                radius = c.sizePx * 0.72f,
                center = Offset(c.x, baselineY + c.y)
            )
        }
    }
}
