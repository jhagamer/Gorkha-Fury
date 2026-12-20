package com.gurkhafury.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme

/** 4 / 8 spacing scale. */
object Space { val xs = 4.dp; val s = 8.dp; val m = 16.dp; val l = 24.dp; val xl = 32.dp }

/** Concentric corners: a child sitting inside a rounded parent uses outer radius minus the padding between them. */
fun nestedRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)

/** Tabular figures for any number that changes (timers, scores, counters). */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val PressEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** Press feedback: scale 0.97 and opacity 0.92 (90 ms in, 160 ms out). With reduced motion only the opacity dips. */
fun Modifier.pressScale(onClick: () -> Unit): Modifier = composed {
  val src = remember { MutableInteractionSource() }
  val pressed by src.collectIsPressedAsState()
  val ms = if (pressed) 90 else 160
  val scale by animateFloatAsState(if (pressed && !MotionPrefs.reduced) 0.97f else 1f, tween(ms, easing = PressEase), label = "pressScale")
  val alpha by animateFloatAsState(if (pressed) 0.92f else 1f, tween(ms, easing = PressEase), label = "pressAlpha")
  graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }.clickable(interactionSource = src, indication = null, onClick = onClick)
}

/** A light tick, used when a selection settles (tab switch, picks). */
@Composable
fun rememberTick(): () -> Unit {
  val h = LocalHapticFeedback.current
  return remember(h) { { h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}

/** Skeleton shimmer: a linear luminance sweep every 1400 ms; with reduced motion a still pulse between 0.6 and 0.85 opacity. */
@Composable
fun Modifier.shimmer(): Modifier {
  val base = MaterialTheme.colorScheme.surfaceContainerHigh
  val hi = MaterialTheme.colorScheme.surfaceContainerHighest
  val t = rememberInfiniteTransition(label = "shimmer")
  if (MotionPrefs.reduced) {
    val pulse by t.animateFloat(0.6f, 0.85f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse")
    return this.drawWithContent { drawRect(base.copy(alpha = pulse)) }
  }
  val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = androidx.compose.animation.core.LinearEasing)), label = "sweep")
  return this.drawWithContent {
    val w = size.width.coerceAtLeast(1f)
    drawRect(Brush.horizontalGradient(listOf(base, hi, base), startX = (x - 0.5f) * w, endX = (x + 0.5f) * w))
  }
}

