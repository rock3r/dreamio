package dev.rock3r.dreamine.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** In-app / system reduce-motion signal. All motion tokens collapse to their resting state when true. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** No-overshoot scheme used when reduced motion is requested for spatial movement (colour still fades). */
private object ReducedSpatialScheme : MotionScheme {
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = MotionScheme.expressive().fastEffectsSpec()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = MotionScheme.expressive().defaultEffectsSpec()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = MotionScheme.expressive().slowEffectsSpec()
}

/**
 * Named motion intents. Every call site resolves to one of these tokens or directly to
 * MaterialTheme.motionScheme; raw tween/spring literals live only in this file.
 */
@Immutable
class DreamineMotion(
    val scheme: MotionScheme,
    val reduceMotion: Boolean,
) {
    private val spatialScheme: MotionScheme = if (reduceMotion) ReducedSpatialScheme else scheme

    /** Standard container / card movement and shared-axis transitions. */
    fun <T> containerSpatial(): FiniteAnimationSpec<T> = spatialScheme.defaultSpatialSpec()

    /** Small in-place spatial changes. */
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spatialScheme.fastSpatialSpec()

    /** Values read as data (charts, progress, map coordinates) settle without expressive bounce. */
    fun <T> dataSpatial(): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else MotionScheme.standard().defaultSpatialSpec()

    /** Shared fade + short vertical movement for in-place state/content swaps. */
    fun contentSwap(): ContentTransform {
        return if (reduceMotion) {
            fadeIn(fade()) togetherWith fadeOut(fade())
        } else {
            (fadeIn(fade()) + slideInVertically(fastSpatial()) { it / 4 }) togetherWith
                (fadeOut(fade()) + slideOutVertically(fastSpatial()) { -it / 4 })
        }
    }

    /** Colour/opacity-only crossfade for in-place changes. */
    fun colourCrossfade(): ContentTransform = fadeIn(fade()) togetherWith fadeOut(fade())

    /** Quick fades. */
    fun <T> fade(): FiniteAnimationSpec<T> = spatialScheme.fastEffectsSpec()

    /** Colour, alpha, elevation changes. */
    fun <T> colour(): FiniteAnimationSpec<T> = spatialScheme.defaultEffectsSpec()

    /** Navigation movement binds to the no-bounce Standard spatial curve. */
    fun <T> navigationSpatial(): FiniteAnimationSpec<T> = dataSpatial()

    fun <T> navigationFadeOut(): FiniteAnimationSpec<T> =
        tween(NavigationFadeOutMillis, easing = EmphasizedAccelerate)

    fun <T> navigationFadeIn(): FiniteAnimationSpec<T> =
        tween(
            durationMillis = NavigationFadeInMillis,
            delayMillis = NavigationFadeOutMillis,
            easing = EmphasizedDecelerate,
        )

    /** Slow entrance for rare illustration/empty-state moments. */
    fun <T> entrance(): FiniteAnimationSpec<T> = if (reduceMotion) snap() else spatialScheme.slowSpatialSpec()

    /** Short self-stopping ambient loop for the find-robot locator; callers skip it under reduce motion. */
    fun ambientLoop(periodMillis: Int): InfiniteRepeatableSpec<Float> = infiniteRepeatable(
        animation = tween(durationMillis = if (reduceMotion) 1 else periodMillis, easing = LinearEasing),
        repeatMode = RepeatMode.Restart,
    )

    companion object {
        const val NavigationFadeOutMillis = 90
        const val NavigationFadeInMillis = 210
        private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
        private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    }
}

/** Current motion token set; installed by DreamineTheme. */
val LocalDreamineMotion = staticCompositionLocalOf {
    DreamineMotion(MotionScheme.expressive(), reduceMotion = false)
}

/** Reads Android's "Remove animations" (ANIMATOR_DURATION_SCALE == 0) reactively. */
@Composable
fun rememberSystemAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(readAnimationsEnabled(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled = readAnimationsEnabled(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return enabled
}

private fun readAnimationsEnabled(context: android.content.Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
} catch (_: Exception) {
    true
}

/** Navigation transitions bound to DreamineMotion tokens (never NavDisplay's raw defaults). */
@Immutable
class DreamineTransitions(
    private val motion: DreamineMotion,
    private val axisOffsetPx: Int,
    private val layoutDirection: LayoutDirection,
) {
    private val forwardSign: Int get() = if (layoutDirection == LayoutDirection.Ltr) 1 else -1

    fun topLevel(): ContentTransform =
        if (motion.reduceMotion) {
            fadeIn(motion.navigationFadeIn()).togetherWith(fadeOut(motion.navigationFadeOut()))
        } else {
            (fadeIn(motion.navigationFadeIn()) + scaleIn(motion.navigationSpatial(), initialScale = 0.92f))
                .togetherWith(fadeOut(motion.navigationFadeOut()))
        }

    fun forward(): ContentTransform = sharedAxis(forwardSign)

    fun backward(): ContentTransform = sharedAxis(-forwardSign)

    fun predictiveBack(): ContentTransform {
        if (motion.reduceMotion) {
            return fadeIn(motion.navigationFadeIn()).togetherWith(fadeOut(motion.navigationFadeOut()))
        }
        val drift = forwardSign
        val enter = slideInHorizontally(motion.navigationSpatial()) { -drift * axisOffsetPx / 2 } +
            fadeIn(motion.navigationFadeIn())
        val exit = scaleOut(motion.navigationSpatial(), targetScale = 0.94f) +
            slideOutHorizontally(motion.navigationSpatial()) { drift * axisOffsetPx } +
            fadeOut(motion.colour())
        return enter togetherWith exit
    }

    private fun sharedAxis(sign: Int): ContentTransform {
        val enter = slideInHorizontally(motion.navigationSpatial()) { sign * axisOffsetPx } +
            fadeIn(motion.navigationFadeIn())
        val exit = slideOutHorizontally(motion.navigationSpatial()) { -sign * axisOffsetPx } +
            fadeOut(motion.navigationFadeOut())
        return enter togetherWith exit
    }
}

@Composable
fun rememberDreamineTransitions(): DreamineTransitions {
    val motion = LocalDreamineMotion.current
    val direction = LocalLayoutDirection.current
    val offset = with(LocalDensity.current) { 24.dp.roundToPx() }
    return remember(motion, direction, offset) { DreamineTransitions(motion, offset, direction) }
}
