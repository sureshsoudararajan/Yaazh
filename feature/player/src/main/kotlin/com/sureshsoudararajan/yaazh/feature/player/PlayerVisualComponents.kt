package com.sureshsoudararajan.yaazh.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ANIMATION_FRAME_STEP_MS = 33L

private val HexagonShape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = minOf(cx, cy)
    for (i in 0 until 6) {
        val angle = (PI / 3.0 * i - PI / 6.0).toFloat()
        val x = cx + r * cos(angle)
        val y = cy + r * sin(angle)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
fun PlayerArtworkStage(
    song: Song,
    style: ArtworkPlayerStyle,
    isPlaying: Boolean,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val shouldAnimate = isPlaying && animationsEnabled
    val rotationAngle = remember(song.id, style) { mutableFloatStateOf(0f) }
    val needsPulse = shouldAnimate && (
        style == ArtworkPlayerStyle.CIRCLE_PULSE ||
            style == ArtworkPlayerStyle.AURORA_GLOW ||
            style == ArtworkPlayerStyle.BREATHING_SQUARE
        )
    val pulseFactorState = remember { mutableFloatStateOf(1f) }
    val glowAlphaState = remember { mutableFloatStateOf(0.18f) }

    LaunchedEffect(shouldAnimate, needsPulse, style) {
        if (!needsPulse) {
            pulseFactorState.floatValue = 1f
            glowAlphaState.floatValue = 0.18f
        }
        if (!shouldAnimate) return@LaunchedEffect
        val degreesPerSecond = when (style) {
            ArtworkPlayerStyle.VINYL_ROTATING, ArtworkPlayerStyle.VINYL_SLEEVE -> 42f
            ArtworkPlayerStyle.CD_DISC -> 65f
            ArtworkPlayerStyle.CASSETTE_TAPE -> 75f
            ArtworkPlayerStyle.ORBIT_RINGS -> 32f
            ArtworkPlayerStyle.ROTATING_SQUARE -> 20f
            else -> 0f
        }
        if (degreesPerSecond <= 0f && !needsPulse) return@LaunchedEffect
        var lastNanos = 0L
        var pulseElapsedSec = 0f
        while (isActive) {
            delay(ANIMATION_FRAME_STEP_MS)
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos).coerceAtMost(250_000_000L)) / 1_000_000_000f
                    if (degreesPerSecond > 0f) {
                        rotationAngle.floatValue = (rotationAngle.floatValue + degreesPerSecond * dt) % 360f
                    }
                    if (needsPulse) {
                        pulseElapsedSec += dt
                        val pulseFrac = 0.5f - 0.5f * cos((pulseElapsedSec * PI / 1.2).toFloat())
                        val glowFrac = 0.5f - 0.5f * cos((pulseElapsedSec * PI / 1.4).toFloat())
                        pulseFactorState.floatValue = 0.96f + 0.085f * pulseFrac
                        glowAlphaState.floatValue = 0.25f + 0.40f * glowFrac
                    }
                }
                lastNanos = now
            }
        }
    }

    val tonearmAngleState = animateFloatAsState(
        targetValue = if (shouldAnimate) 22f else 4f,
        animationSpec = tween(durationMillis = 320),
        label = "tonearm",
    )

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(
        modifier = modifier.aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        when (style) {
            ArtworkPlayerStyle.VINYL_ROTATING -> {
                Box(modifier = Modifier.fillMaxSize(0.92f), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotationAngle.floatValue },
                    ) {
                        val radius = size.minDimension / 2f
                        drawCircle(Color(0xFF141518), radius = radius)
                        for (ring in 1..6) {
                            drawCircle(
                                color = Color.White.copy(alpha = if (ring % 2 == 0) 0.08f else 0.04f),
                                radius = radius * (0.48f + ring * 0.075f),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 152.dp,
                        cornerRadius = 76.dp,
                        modifier = Modifier
                            .fillMaxSize(0.54f)
                            .graphicsLayer { rotationZ = rotationAngle.floatValue },
                    )
                    // Center spindle hole
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(surface)
                            .border(2.dp, primary.copy(alpha = 0.7f), CircleShape),
                    )
                    // Animated Tonearm
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(96.dp)
                            .graphicsLayer { rotationZ = tonearmAngleState.value },
                    ) {
                        drawCircle(color = Color(0xFFBDBDBD), radius = 8.dp.toPx(), center = Offset(size.width * 0.76f, size.height * 0.16f))
                        drawLine(
                            color = Color(0xFFE0E0E0),
                            start = Offset(size.width * 0.76f, size.height * 0.16f),
                            end = Offset(size.width * 0.30f, size.height * 0.76f),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            ArtworkPlayerStyle.CD_DISC -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.9f)
                        .graphicsLayer { rotationZ = rotationAngle.floatValue },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    primary.copy(alpha = 0.55f),
                                    Color.White.copy(alpha = 0.25f),
                                    tertiary.copy(alpha = 0.55f),
                                    Color(0xFF282B32),
                                    primary.copy(alpha = 0.55f),
                                ),
                            ),
                            radius = r,
                        )
                        drawCircle(color = Color.White.copy(alpha = 0.2f), radius = r * 0.94f, style = Stroke(2.dp.toPx()))
                        drawCircle(color = Color.White.copy(alpha = 0.2f), radius = r * 0.34f, style = Stroke(3.dp.toPx()))
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 180.dp,
                        cornerRadius = 90.dp,
                        modifier = Modifier.fillMaxSize(0.68f),
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(surface.copy(alpha = 0.92f))
                            .border(2.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    )
                }
            }

            ArtworkPlayerStyle.CASSETTE_TAPE -> {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xFF1F222A),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .height(215.dp)
                        .border(2.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(22.dp)),
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = primary.copy(alpha = 0.16f),
                                modifier = Modifier.fillMaxWidth().height(92.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    YaazhArtwork(
                                        artworkUri = song.artworkUri,
                                        contentDescription = song.album,
                                        size = 72.dp,
                                        cornerRadius = 10.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            color = Color.White,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "TYPE IV METAL • YAAZH",
                                            color = primary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(2) {
                                    Canvas(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .graphicsLayer { rotationZ = rotationAngle.floatValue },
                                    ) {
                                        val r = size.minDimension / 2f
                                        drawCircle(Color(0xFF0E1014), radius = r)
                                        drawCircle(Color.White.copy(alpha = 0.7f), radius = r * 0.56f, style = Stroke(3.dp.toPx()))
                                        for (spoke in 0 until 3) {
                                            val ang = (spoke * 2f * PI / 3f).toFloat()
                                            drawLine(
                                                Color.White,
                                                start = Offset(center.x, center.y),
                                                end = Offset(center.x + r * 0.5f * cos(ang), center.y + r * 0.5f * sin(ang)),
                                                strokeWidth = 3.dp.toPx(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ArtworkPlayerStyle.CIRCLE_PULSE -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val base = size.minDimension / 2f
                        val pf = pulseFactorState.value
                        val ga = glowAlphaState.value
                        drawCircle(color = primary.copy(alpha = ga * 0.35f), radius = base * 0.96f * pf)
                        drawCircle(color = primary.copy(alpha = ga * 0.55f), radius = base * 0.85f * pf, style = Stroke(2.dp.toPx()))
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 240.dp,
                        cornerRadius = 120.dp,
                        modifier = Modifier
                            .fillMaxSize(0.78f)
                            .graphicsLayer {
                                val pf = pulseFactorState.value
                                val s = if (shouldAnimate) 1f + (pf - 1f) * 0.5f else 1f
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }

            ArtworkPlayerStyle.VINYL_SLEEVE -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxSize(0.76f)
                            .offset(x = (-6).dp)
                            .graphicsLayer { rotationZ = rotationAngle.floatValue },
                    ) {
                        val r = size.minDimension / 2f
                        drawCircle(Color(0xFF16181D), radius = r)
                        for (i in 1..4) {
                            drawCircle(Color.White.copy(alpha = 0.08f), radius = r * (0.45f + i * 0.1f), style = Stroke(1.5.dp.toPx()))
                        }
                        drawCircle(primary, radius = r * 0.25f)
                        drawCircle(Color(0xFF16181D), radius = r * 0.07f)
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 220.dp,
                        cornerRadius = 18.dp,
                        modifier = Modifier
                            .fillMaxSize(0.72f)
                            .shadow(16.dp, RoundedCornerShape(18.dp)),
                    )
                }
            }

            ArtworkPlayerStyle.ORBIT_RINGS -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotationAngle.floatValue },
                    ) {
                        val r = size.minDimension / 2f
                        drawCircle(primary.copy(alpha = 0.35f), radius = r * 0.94f, style = Stroke(2.dp.toPx()))
                        drawCircle(tertiary.copy(alpha = 0.30f), radius = r * 0.84f, style = Stroke(1.5.dp.toPx()))
                        drawCircle(primary, radius = 6.dp.toPx(), center = Offset(center.x + r * 0.94f, center.y))
                        drawCircle(tertiary, radius = 5.dp.toPx(), center = Offset(center.x - r * 0.84f, center.y))
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 216.dp,
                        cornerRadius = 108.dp,
                        modifier = Modifier.fillMaxSize(0.73f),
                    )
                }
            }

            ArtworkPlayerStyle.ROUNDED_CARD -> {
                YaazhArtwork(
                    artworkUri = song.artworkUri,
                    contentDescription = song.album,
                    size = 280.dp,
                    cornerRadius = 28.dp,
                    modifier = Modifier
                        .fillMaxSize(0.88f)
                        .shadow(if (shouldAnimate) 18.dp else 8.dp, RoundedCornerShape(28.dp)),
                )
            }

            ArtworkPlayerStyle.POLAROID_FRAME -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxSize(0.86f)
                        .graphicsLayer { rotationZ = if (shouldAnimate) -2f else 0f },
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        YaazhArtwork(
                            artworkUri = song.artworkUri,
                            contentDescription = song.album,
                            size = 220.dp,
                            cornerRadius = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = song.album.ifBlank { song.artist },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            ArtworkPlayerStyle.HEXAGON_BADGE -> {
                Box(modifier = Modifier.fillMaxSize(0.86f), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(HexagonShape)
                            .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.65f), tertiary.copy(alpha = 0.65f))))
                            .padding(5.dp)
                            .clip(HexagonShape),
                    ) {
                        YaazhArtwork(
                            artworkUri = song.artworkUri,
                            contentDescription = song.album,
                            size = 260.dp,
                            cornerRadius = 0.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            ArtworkPlayerStyle.AURORA_GLOW -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val ga = glowAlphaState.value
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(
                                    primary.copy(alpha = ga),
                                    tertiary.copy(alpha = ga * 0.45f),
                                    Color.Transparent,
                                ),
                            ),
                            radius = size.minDimension / 2f,
                        )
                    }
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 236.dp,
                        cornerRadius = 32.dp,
                        modifier = Modifier
                            .fillMaxSize(0.78f)
                            .graphicsLayer {
                                val pf = pulseFactorState.value
                                val s = if (shouldAnimate) 1f + (pf - 1f) * 0.35f else 1f
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }

            ArtworkPlayerStyle.BREATHING_SQUARE -> {
                YaazhArtwork(
                    artworkUri = song.artworkUri,
                    contentDescription = song.album,
                    size = 248.dp,
                    cornerRadius = 38.dp,
                    modifier = Modifier
                        .fillMaxSize(0.82f)
                        .graphicsLayer {
                            val s = pulseFactorState.value
                            scaleX = s
                            scaleY = s
                        }
                        .border(2.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(38.dp)),
                )
            }

            ArtworkPlayerStyle.ROTATING_SQUARE -> {
                Box(modifier = Modifier.fillMaxSize(0.84f), contentAlignment = Alignment.Center) {
                    YaazhArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.album,
                        size = 210.dp,
                        cornerRadius = 42.dp,
                        modifier = Modifier
                            .fillMaxSize(0.78f)
                            .graphicsLayer { rotationZ = rotationAngle.floatValue }
                            .border(3.dp, Brush.linearGradient(listOf(primary, tertiary)), RoundedCornerShape(42.dp)),
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerProgressBar(
    songId: Long,
    style: ProgressBarStyle,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    animationsEnabled: Boolean,
    onDragStartOrChange: (Float) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
    val progress = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)

    if (style == ProgressBarStyle.CLASSIC_SLIDER) {
        Slider(
            value = positionMs.toFloat().coerceIn(0f, safeDuration),
            onValueChange = onDragStartOrChange,
            onValueChangeFinished = onDragFinished,
            valueRange = 0f..safeDuration,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }

    val animateWave = isPlaying && animationsEnabled &&
        (style == ProgressBarStyle.WAVY_SQUIGGLE || style == ProgressBarStyle.EQUALIZER_BARS)
    val wavePhaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animateWave) {
        if (!animateWave) return@LaunchedEffect
        var lastNanos = 0L
        val radPerSec = (2.0 * PI / 1.5).toFloat()
        val twoPi = (2.0 * PI).toFloat()
        while (isActive) {
            delay(ANIMATION_FRAME_STEP_MS)
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos).coerceAtMost(250_000_000L)) / 1_000_000_000f
                    wavePhaseState.floatValue = (wavePhaseState.floatValue + radPerSec * dt) % twoPi
                }
                lastNanos = now
            }
        }
    }
    val wavePath = remember { Path() }

    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceContainerHighest
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    var widthPx by remember { mutableFloatStateOf(1f) }
    val seekAt: (Float) -> Unit = { x ->
        val fraction = (x / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        onDragStartOrChange(fraction * safeDuration)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = "Playback progress"
                stateDescription =
                    "${Formatters.formatDuration(positionMs)} of ${Formatters.formatDuration(durationMs)}"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = positionMs.toFloat().coerceIn(0f, safeDuration),
                    range = 0f..safeDuration,
                )
                setProgress { targetMs ->
                    onDragStartOrChange(targetMs.coerceIn(0f, safeDuration))
                    onDragFinished()
                    true
                }
            }
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    seekAt(offset.x)
                    onDragFinished()
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> seekAt(offset.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        seekAt(change.position.x)
                    },
                    onDragEnd = { onDragFinished() },
                    onDragCancel = { onDragFinished() },
                )
            },
    ) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val thumbX = w * progress

        when (style) {
            ProgressBarStyle.WAVY_SQUIGGLE -> {
                val effectivePhase = if (animateWave) wavePhaseState.value else 0f
                // Remaining flat track
                drawLine(
                    color = inactive,
                    start = Offset(thumbX, cy),
                    end = Offset(w, cy),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Active sine wave track (reuse Path instance cleanly)
                wavePath.reset()
                val amp = 5.dp.toPx()
                val step = 6f
                var x = 0f
                while (x <= thumbX) {
                    val y = cy + amp * sin(x * 0.09f - effectivePhase)
                    if (x == 0f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                    x += step
                }
                if (thumbX > 0f) {
                    wavePath.lineTo(thumbX, cy + amp * sin(thumbX * 0.09f - effectivePhase))
                    drawPath(wavePath, color = primary, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
                }
                drawCircle(color = primary, radius = 7.dp.toPx(), center = Offset(thumbX, cy))
                drawCircle(color = onPrimary, radius = 3.dp.toPx(), center = Offset(thumbX, cy))
            }

            ProgressBarStyle.EQUALIZER_BARS -> {
                val effectivePhase = if (animateWave) wavePhaseState.value else 0f
                val barCount = 36
                val slotW = w / barCount
                val barW = slotW * 0.56f
                val maxAmp = h * 0.78f
                for (i in 0 until barCount) {
                    val seed = abs(sin((songId * 0.13f + i * 0.77f).toDouble())).toFloat()
                    val anim = if (animateWave) 0.78f + 0.22f * sin(effectivePhase + i * 0.5f) else 0.85f
                    val barH = (maxAmp * (0.22f + 0.78f * seed) * anim).coerceAtLeast(6.dp.toPx())
                    val cx = i * slotW + slotW / 2f
                    val active = cx <= thumbX
                    drawRoundRect(
                        color = if (active) primary else inactive,
                        topLeft = Offset(cx - barW / 2f, cy - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }

            ProgressBarStyle.CAPSULE_PILL -> {
                val trackH = 14.dp.toPx()
                val top = cy - trackH / 2f
                drawRoundRect(
                    color = inactive,
                    topLeft = Offset(0f, top),
                    size = Size(w, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
                if (thumbX > trackH / 2f) {
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(0f, top),
                        size = Size(thumbX.coerceAtLeast(trackH), trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                    )
                }
                drawCircle(color = Color.White, radius = 5.dp.toPx(), center = Offset(thumbX.coerceIn(6.dp.toPx(), w - 6.dp.toPx()), cy))
            }

            ProgressBarStyle.DOTTED_STEP -> {
                val dots = 26
                val stepW = w / (dots - 1).coerceAtLeast(1)
                val currentDot = (progress * (dots - 1)).roundToInt()
                for (i in 0 until dots) {
                    val x = i * stepW
                    val active = i <= currentDot
                    val r = if (i == currentDot) 6.5.dp.toPx() else if (active) 3.8.dp.toPx() else 2.8.dp.toPx()
                    drawCircle(
                        color = if (active) primary else inactive,
                        radius = r,
                        center = Offset(x.coerceIn(7.dp.toPx(), w - 7.dp.toPx()), cy),
                    )
                }
            }

            ProgressBarStyle.MIRROR_WAVEFORM -> {
                val bars = 44
                val slotW = w / bars
                val barW = slotW * 0.5f
                for (i in 0 until bars) {
                    val envelope = sin((i.toFloat() / bars) * PI).toFloat().coerceAtLeast(0.25f)
                    val seed = 0.35f + 0.65f * abs(cos((songId * 0.07f + i * 1.15f).toDouble())).toFloat()
                    val halfH = (h * 0.44f) * envelope * seed
                    val x = i * slotW + (slotW - barW) / 2f
                    val active = x + barW / 2f <= thumbX
                    drawRoundRect(
                        color = if (active) primary else inactive,
                        topLeft = Offset(x, cy - halfH),
                        size = Size(barW, halfH * 2f),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }

            ProgressBarStyle.CLASSIC_SLIDER -> Unit
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerStyleSheet(
    currentArtworkStyle: ArtworkPlayerStyle,
    currentProgressStyle: ProgressBarStyle,
    onSelectArtworkStyle: (ArtworkPlayerStyle) -> Unit,
    onSelectProgressStyle: (ProgressBarStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Player Visuals",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Artwork Animation Style (${ArtworkPlayerStyle.entries.size} styles)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ArtworkPlayerStyle.entries) { style ->
                    FilterChip(
                        selected = style == currentArtworkStyle,
                        onClick = { onSelectArtworkStyle(style) },
                        label = { Text(style.displayName) },
                    )
                }
            }

            Text(
                text = "Progress Wave Bar (${ProgressBarStyle.entries.size} styles)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ProgressBarStyle.entries) { style ->
                    FilterChip(
                        selected = style == currentProgressStyle,
                        onClick = { onSelectProgressStyle(style) },
                        label = { Text(style.displayName) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
