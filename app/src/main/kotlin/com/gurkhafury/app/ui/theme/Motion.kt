package com.gurkhafury.app.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** True when the phone has animations turned off (Remove animations / reduced motion). Read at start and on resume. */
object MotionPrefs {
  var reduced = false
  fun refresh(ctx: android.content.Context) { reduced = runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
}

/** Spring tokens from the premium-ui-motion skill. damping ratio = damping / (2 * sqrt(stiffness * mass)). */
object Springs {
  fun <T> sheet() = spring<T>(dampingRatio = 0.87f, stiffness = 380f)      // 380 / 34 / 1
  fun <T> hero() = spring<T>(dampingRatio = 0.88f, stiffness = 320f)       // 320 / 30 / 0.9
  fun <T> tab() = spring<T>(dampingRatio = 0.85f, stiffness = 450f)        // 450 / 36
  fun <T> toggle() = spring<T>(dampingRatio = 0.72f, stiffness = 500f)     // 500 / 32
}

/** Material Motion (M3 spec) easings and durations, built from Compose animation primitives. */
object Motion {
  val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
  val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
  val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
  const val Long = 400
  const val Medium = 300
  const val Short = 200
}

/** Shared axis (X): screens in a flow. Forward slides left, backward slides right; ~30dp travel on a 360dp-wide phone. */
fun sharedAxisX(forward: Boolean): ContentTransform {
  // reduced motion: no travel, just a short crossfade
  if (MotionPrefs.reduced) return fadeIn(tween(150)) togetherWith fadeOut(tween(100))
  val dir = if (forward) 1 else -1
  val enter: EnterTransition = slideInHorizontally(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) { dir * it / 12 } +
    fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing))
  val exit: ExitTransition = slideOutHorizontally(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { -dir * it / 12 } +
    fadeOut(tween(90, easing = FastOutLinearInEasing))
  return enter togetherWith exit
}

/** Fade through: switching between top-level destinations (bottom navigation tabs). */
fun fadeThrough(): ContentTransform =
  if (MotionPrefs.reduced) fadeIn(tween(150)) togetherWith fadeOut(tween(100)) else (fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) + scaleIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing), initialScale = 0.92f)) togetherWith
    fadeOut(tween(90, easing = FastOutLinearInEasing))
