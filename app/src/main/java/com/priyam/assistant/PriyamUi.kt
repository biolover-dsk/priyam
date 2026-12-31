package com.priyam.assistant

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/** Priyam AI professional palette — dark premium base, colourful section accents. */
object PriyamColors {
    val Bg = Color(0xFF070816)
    val Bg2 = Color(0xFF0D0F2B)
    val Card = Color(0xFF12142E)
    val TextMain = Color(0xFFF1F5FF)
    val TextDim = Color(0xFFA5B4D4)
    val Violet = Color(0xFF8B5CF6)
    val Pink = Color(0xFFEC4899)
    val Cyan = Color(0xFF22D3EE)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFFB7185)
    val Blue = Color(0xFF60A5FA)
    val Orange = Color(0xFFFB923C)
    val Teal = Color(0xFF2DD4BF)
    val Lime = Color(0xFFA3E635)

    val brandGradient = Brush.linearGradient(listOf(Violet, Pink, Cyan))
    fun gradient(a: Color, b: Color) = Brush.linearGradient(listOf(a, b))
}

/** Halki UI sounds — koi external audio file nahi, ToneGenerator se. */
object SoundFx {
    private var tone: ToneGenerator? = null
    private fun play(t: Int, ms: Int) {
        if (!Prefs.soundOn) return
        try {
            if (tone == null) tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            tone?.startTone(t, ms)
        } catch (e: Exception) { /* sound optional hai */ }
    }
    fun wake() = play(ToneGenerator.TONE_PROP_BEEP, 140)
    fun success() = play(ToneGenerator.TONE_PROP_ACK, 160)
    fun error() = play(ToneGenerator.TONE_PROP_NACK, 180)
    fun tap() = play(ToneGenerator.TONE_PROP_BEEP2, 60)
}

/** Stylish Priyam AI logo mark — gradient rounded square, "P" + sparkle/orb. */
@Composable
fun PriyamLogo(size: Dp = 56.dp, animated: Boolean = false) {
    val infinite = rememberInfiniteTransition(label = "logo")
    val pulse by infinite.animateFloat(
        initialValue = 0.96f, targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logoPulse")
    val scale = if (animated) pulse else 1f
    Box(
        modifier = Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(size * 0.28f))
            .background(PriyamColors.brandGradient)
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width; val h = this.size.height
            // Orb ring
            drawCircle(Color.White.copy(alpha = 0.28f), radius = w * 0.34f,
                center = Offset(w * 0.5f, h * 0.52f), style = Stroke(width = w * 0.035f))
            drawCircle(Color.White.copy(alpha = 0.16f), radius = w * 0.42f,
                center = Offset(w * 0.5f, h * 0.52f), style = Stroke(width = w * 0.02f))
            // Sparkle (4-point star) top-right
            val cx = w * 0.76f; val cy = h * 0.24f; val r = w * 0.11f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - r); quadraticBezierTo(cx, cy, cx + r, cy)
                quadraticBezierTo(cx, cy, cx, cy + r); quadraticBezierTo(cx, cy, cx - r, cy)
                quadraticBezierTo(cx, cy, cx, cy - r); close()
            }
            drawPath(path, Color.White)
            // Orbit dot
            drawCircle(Color.White, radius = w * 0.045f, center = Offset(w * 0.20f, h * 0.78f))
        }
        Text("P", color = Color.White, fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.46f).sp)
    }
}

/**
 * Priyam ka animated avatar — gradient orb, glowing rings, orbiting sparkles,
 * waveform bars. Status ke hisaab se rang aur speed badalti hai.
 * Canvas animation; view hidden hote hi composition band, battery safe.
 */
@Composable
fun PriyamOrb(status: String, kill: Boolean, size: Dp = 170.dp) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val active = status == "Listening" || status == "Thinking" || status == "Working"
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(if (active) 6000 else 14000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbRot")
    val breathe by infinite.animateFloat(
        initialValue = 0.94f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            tween(if (active) 900 else 2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbBreathe")
    val wave by infinite.animateFloat(
        initialValue = 0f, targetValue = 6.283f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "orbWave")

    val (c1, c2) = when {
        kill -> PriyamColors.Red to Color(0xFF7F1D1D)
        status == "Listening" -> PriyamColors.Violet to PriyamColors.Cyan
        status == "Thinking" -> PriyamColors.Pink to PriyamColors.Amber
        status == "Working" -> PriyamColors.Teal to PriyamColors.Green
        status == "Paused" -> PriyamColors.Amber to PriyamColors.Orange
        else -> PriyamColors.Violet to PriyamColors.Pink
    }
    val animC1 by animateColorAsState(c1, tween(600), label = "orbC1")
    val animC2 by animateColorAsState(c2, tween(600), label = "orbC2")

    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val center = Offset(w / 2, h / 2)
        val baseR = w * 0.30f * breathe
        // Outer glow rings (pulse)
        for (i in 0..2) {
            val rr = baseR * (1.25f + i * 0.22f)
            drawCircle(animC1.copy(alpha = 0.16f - i * 0.04f), radius = rr, center = center,
                style = Stroke(width = w * 0.012f))
        }
        // Rotating dashed-feel ring: arc segments
        for (i in 0 until 12) {
            val start = rotation + i * 30f
            drawArc(animC2.copy(alpha = 0.75f), startAngle = start, sweepAngle = 16f,
                useCenter = false,
                topLeft = Offset(center.x - baseR * 1.42f, center.y - baseR * 1.42f),
                size = Size(baseR * 2.84f, baseR * 2.84f),
                style = Stroke(width = w * 0.016f, cap = StrokeCap.Round))
        }
        // Main gradient orb
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), animC1, animC2),
                center = Offset(center.x - baseR * 0.35f, center.y - baseR * 0.4f),
                radius = baseR * 1.5f),
            radius = baseR, center = center)
        // Inner ring
        drawCircle(Color.White.copy(alpha = 0.55f), radius = baseR * 0.72f, center = center,
            style = Stroke(width = w * 0.010f))
        // Orbiting sparkles
        for (i in 0 until 6) {
            val ang = Math.toRadians((rotation * (if (i % 2 == 0) 1.0 else -0.7) + i * 60).toDouble())
            val orbitR = baseR * (1.55f + (i % 3) * 0.14f)
            val p = Offset(center.x + (cos(ang) * orbitR).toFloat(),
                center.y + (sin(ang) * orbitR).toFloat())
            drawCircle(if (i % 2 == 0) animC2 else Color.White,
                radius = w * (0.012f + (i % 3) * 0.006f), center = p)
        }
        // Waveform bars (listening/speaking feel)
        val bars = 9
        val barW = w * 0.028f
        val totalW = bars * barW * 1.7f
        for (i in 0 until bars) {
            val phase = wave + i * 0.7f
            val amp = if (active) (0.35f + 0.65f * kotlin.math.abs(sin(phase.toDouble()).toFloat()))
                      else 0.22f
            val bh = baseR * 0.85f * amp
            val x = center.x - totalW / 2 + i * barW * 1.7f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.92f),
                topLeft = Offset(x, center.y - bh / 2),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2, barW / 2))
        }
    }
}

/** Cards ka staggered entrance — fade + slide up, ek ke baad ek. */
@Composable
fun Stagger(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(60L * index.coerceAtMost(12)); shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "stagA")
    val offsetY by animateFloatAsState(if (shown) 0f else 42f,
        tween(450, easing = FastOutSlowInEasing), label = "stagY")
    Box(Modifier.graphicsLayer { this.alpha = alpha; translationY = offsetY }) { content() }
}

/** Button/tile press animation — dabane par halka scale. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(120), label = "press")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Colourful section tile (SP Docs style) — gradient icon, title, description. */
@Composable
fun SectionTile(
    icon: String, title: String, subtitle: String,
    colorA: Color, colorB: Color, modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier.pressScale(interaction)
            .clip(RoundedCornerShape(18.dp))
            .background(PriyamColors.Card)
            .border(1.dp, colorA.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null) {
                SoundFx.tap(); onClick()
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
                .background(PriyamColors.gradient(colorA, colorB)),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Text(title, color = PriyamColors.TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(subtitle, color = PriyamColors.TextDim, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

/** Status pill with pulsing dot. */
@Composable
fun StatusPill(status: String, kill: Boolean) {
    val infinite = rememberInfiniteTransition(label = "pill")
    val dotAlpha by infinite.animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot")
    val color = when {
        kill -> PriyamColors.Red
        status == "Listening" -> PriyamColors.Cyan
        status == "Thinking" -> PriyamColors.Amber
        status == "Working" -> PriyamColors.Green
        status == "Paused" -> PriyamColors.Amber
        else -> PriyamColors.TextDim
    }
    val label = when {
        kill -> "Paused — Kill Switch ON"
        status == "Listening" -> "Sun rahi hoon"
        status == "Thinking" -> "Soch rahi hoon"
        status == "Working" -> "Kaam kar rahi hoon"
        status == "Paused" -> "Ruki hui hoon"
        else -> "Idle — Priyam bolo"
    }
    Row(
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(9.dp).graphicsLayer { alpha = dotAlpha }
            .clip(CircleShape).background(color))
        Spacer(Modifier.width(7.dp))
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
