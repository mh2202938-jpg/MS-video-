package com.example.player

import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Pure, deterministic gesture & brightness engine for MS Player's video player.
 *
 * Cleanly disambiguates:
 * 1. Two-finger Pinch-to-Zoom (1.0x..4.0x + clamped pan) vs Two-Finger Hold & Horizontal Drag Speed
 *    (2.0x, 2.5x, 3.0x, 3.5x, 4.0x — retained on release, clamped <= 4.0x).
 * 2. Single-finger Horizontal Swipe-to-Seek (no initial tap needed) vs Vertical Brightness (left)
 *    & Volume (right).
 * 3. Double-tap Middle zone (Pause/Play) vs Left zone (Rewind) vs Right zone (Forward).
 * 4. Player-only Brightness (Auto = system adaptive brightness, or Manual 0%..100%).
 */
enum class DoubleTapZone {
    LEFT_REWIND,
    CENTER_PLAY_PAUSE,
    RIGHT_FORWARD
}

enum class SingleFingerAxisMode {
    UNDECIDED,
    HORIZONTAL_SEEK,
    VERTICAL_BRIGHTNESS,
    VERTICAL_VOLUME
}

enum class TwoFingerGestureMode {
    UNDECIDED,
    PINCH_ZOOM,
    TWO_FINGER_SPEED
}

data class VideoZoomState(
    val scale: Float = 1.0f,
    val panX: Float = 0f,
    val panY: Float = 0f
) {
    val isZoomed: Boolean get() = abs(scale - 1.0f) > 0.02f
}

data class BrightnessState(
    val isAuto: Boolean = true,
    val manualPercent: Int = 50 // 0..100
) {
    /**
     * Converts to Android WindowManager.LayoutParams.screenBrightness.
     * - Auto -> BRIGHTNESS_OVERRIDE_NONE (-1f), letting system adaptive brightness work untouched.
     * - Manual 0% -> 0.005f (visually minimum 0% without making screen unrecoverable/blacked out).
     * - Manual 1..100% -> smooth linear 0.005f..1.0f.
     */
    fun toWindowBrightness(): Float {
        if (isAuto) return WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val clamped = manualPercent.coerceIn(0, 100)
        return (0.005f + (clamped / 100f) * 0.995f).coerceIn(0.005f, 1.0f)
    }

    fun hudLabel(): String = if (isAuto) "Auto" else "${manualPercent.coerceIn(0, 100)}%"
}

object PlayerGestureEngine {

    const val MIN_ZOOM = 0.4f
    const val MAX_ZOOM = 4.0f

    val TWO_FINGER_SPEED_STEPS: List<Float> = listOf(2.0f, 2.5f, 3.0f, 3.5f, 4.0f)
    const val MAX_TWO_FINGER_SPEED = 4.0f
    const val MIN_TWO_FINGER_SPEED = 2.0f

    // Smooth step ladder for Long-Press Hold (starts at 2.0x) + Horizontal Slide Right (up to 4.0x) / Left (down smoothly)
    val LONG_PRESS_SPEED_STEPS: List<Float> = listOf(
        0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f,
        2.0f, 2.2f, 2.5f, 2.8f, 3.0f, 3.2f, 3.5f, 3.8f, 4.0f
    )
    const val LONG_PRESS_DEFAULT_SPEED = 2.0f
    const val LONG_PRESS_DEFAULT_INDEX = 6 // 2.0f
    const val MAX_LONG_PRESS_SPEED = 4.0f
    const val MIN_LONG_PRESS_SPEED = 0.5f

    /**
     * Maps cumulative horizontal finger drag (in px) after activating Long-Press 2.0x Speed:
     * - Dragging right increases speed gradually step-by-step: 2.0 -> 2.2 -> 2.5 -> 2.8 -> 3.0 -> 3.2 -> 3.5 -> 3.8 -> 4.0x (strictly capped at 4.0x).
     * - Dragging left decreases speed gradually step-by-step back down through 2.0x -> 1.75 -> 1.5 -> 1.25 -> 1.0 -> 0.75 -> 0.5x.
     */
    fun computeLongPressSlideSpeed(
        cumulativeDxPx: Float,
        viewportWidthPx: Float
    ): Float {
        val width = viewportWidthPx.coerceAtLeast(300f)
        // ~5.5% of viewport width per smooth step (min 28px) so sliding right/left feels crisp & controlled
        val stepPx = (width * 0.055f).coerceAtLeast(28f)
        val stepDelta = (cumulativeDxPx / stepPx).roundToInt()
        val targetIdx = (LONG_PRESS_DEFAULT_INDEX + stepDelta).coerceIn(0, LONG_PRESS_SPEED_STEPS.lastIndex)
        return LONG_PRESS_SPEED_STEPS[targetIdx].coerceIn(MIN_LONG_PRESS_SPEED, MAX_LONG_PRESS_SPEED)
    }

    /**
     * Classifies a double-tap X position into Left (<30%), Center (30%..70%), or Right (>70%).
     */
    fun classifyDoubleTapZone(tapX: Float, viewportWidth: Float): DoubleTapZone {
        if (viewportWidth <= 0f) return DoubleTapZone.CENTER_PLAY_PAUSE
        val fraction = (tapX / viewportWidth).coerceIn(0f, 1f)
        return when {
            fraction < 0.30f -> DoubleTapZone.LEFT_REWIND
            fraction > 0.70f -> DoubleTapZone.RIGHT_FORWARD
            else -> DoubleTapZone.CENTER_PLAY_PAUSE
        }
    }

    /**
     * Disambiguates single-finger drag into Horizontal Seek vs Left Vertical Brightness vs Right Vertical Volume.
     */
    fun resolveSingleFingerAxis(
        totalDx: Float,
        totalDy: Float,
        startX: Float,
        viewportWidth: Float,
        touchSlopPx: Float,
        swipeSeekEnabled: Boolean,
        brightnessEnabled: Boolean,
        volumeEnabled: Boolean
    ): SingleFingerAxisMode {
        val absX = abs(totalDx)
        val absY = abs(totalDy)
        if (absX < touchSlopPx && absY < touchSlopPx) return SingleFingerAxisMode.UNDECIDED

        return if (absX > absY * 1.25f) {
            if (swipeSeekEnabled) SingleFingerAxisMode.HORIZONTAL_SEEK else SingleFingerAxisMode.UNDECIDED
        } else if (absY > absX * 1.15f) {
            val isLeftHalf = startX < (viewportWidth / 2f)
            when {
                isLeftHalf && brightnessEnabled -> SingleFingerAxisMode.VERTICAL_BRIGHTNESS
                !isLeftHalf && volumeEnabled -> SingleFingerAxisMode.VERTICAL_VOLUME
                else -> SingleFingerAxisMode.UNDECIDED
            }
        } else {
            SingleFingerAxisMode.UNDECIDED
        }
    }

    /**
     * Deterministic two-finger disambiguation:
     * - Pinch (fingers spreading or contracting noticeably more than their centroid shifts horizontally)
     *   locks to PINCH_ZOOM so it NEVER changes playback speed.
     * - Parallel horizontal drag (centroid moves horizontally while inter-finger distance stays roughly steady)
     *   locks to TWO_FINGER_SPEED so it NEVER changes zoom.
     */
    fun resolveTwoFingerMode(
        initialDistancePx: Float,
        currentDistancePx: Float,
        centroidDxPx: Float,
        centroidDyPx: Float,
        pinchThresholdPx: Float = 28f,
        speedDragThresholdPx: Float = 30f,
        pinchZoomEnabled: Boolean = true,
        twoFingerSpeedEnabled: Boolean = true
    ): TwoFingerGestureMode {
        val distanceDelta = abs(currentDistancePx - initialDistancePx)
        val absDx = abs(centroidDxPx)
        val absDy = abs(centroidDyPx)

        // Check pinch first if distance change dominates horizontal centroid movement
        if (pinchZoomEnabled &&
            distanceDelta >= pinchThresholdPx &&
            distanceDelta >= absDx * 1.15f
        ) {
            return TwoFingerGestureMode.PINCH_ZOOM
        }

        // Check two-finger horizontal speed drag if centroid moved horizontally while distance stayed stable
        if (twoFingerSpeedEnabled &&
            absDx >= speedDragThresholdPx &&
            absDx > absDy * 1.25f &&
            distanceDelta < pinchThresholdPx * 0.90f
        ) {
            return TwoFingerGestureMode.TWO_FINGER_SPEED
        }

        return TwoFingerGestureMode.UNDECIDED
    }

    /**
     * Maps cumulative two-finger horizontal drag (in pixels) to a snapped speed in [2.0x, 2.5x, 3.0x, 3.5x, 4.0x].
     * Dragging right increases speed; dragging left decreases speed back down to 2.0x.
     * Strictly clamped to [2.0x..4.0x].
     */
    fun computeTwoFingerDragSpeed(
        baseSpeedBeforeGesture: Float,
        cumulativeDxPx: Float,
        viewportWidthPx: Float
    ): Float {
        val width = viewportWidthPx.coerceAtLeast(300f)
        // Starting point for the 2-finger speed gesture: if user was at 1.0x..2.0x, start from 2.0x (index 0);
        // if already in 2.0x..4.0x, start from the nearest step index so adjusting left/right feels natural!
        val startIdx = if (baseSpeedBeforeGesture < MIN_TWO_FINGER_SPEED) {
            0
        } else {
            TWO_FINGER_SPEED_STEPS.indices.minByOrNull { abs(TWO_FINGER_SPEED_STEPS[it] - baseSpeedBeforeGesture) } ?: 0
        }
        // Each ~11% of viewport width shifts one 0.5x step
        val stepPx = (width * 0.11f).coerceAtLeast(48f)
        val stepDelta = (cumulativeDxPx / stepPx).roundToInt()
        val targetIdx = (startIdx + stepDelta).coerceIn(0, TWO_FINGER_SPEED_STEPS.lastIndex)
        return TWO_FINGER_SPEED_STEPS[targetIdx].coerceIn(MIN_TWO_FINGER_SPEED, MAX_TWO_FINGER_SPEED)
    }

    /**
     * Applies pinch zoom factor and pan delta while smoothly allowing both zoom OUT (down to 0.4x)
     * and zoom IN (up to 4.0x). Pan is centered when zoomed out <= 1.0x and clamped when zoomed in > 1.0x.
     */
    fun applyZoomAndPan(
        current: VideoZoomState,
        zoomRatio: Float,
        panDeltaX: Float,
        panDeltaY: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float
    ): VideoZoomState {
        val nextScale = (current.scale * zoomRatio).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (nextScale <= 1.0f) {
            return VideoZoomState(scale = nextScale, panX = 0f, panY = 0f)
        }
        val maxPanX = ((viewportWidthPx * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxPanY = ((viewportHeightPx * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
        return VideoZoomState(
            scale = nextScale,
            panX = (current.panX + panDeltaX).coerceIn(-maxPanX, maxPanX),
            panY = (current.panY + panDeltaY).coerceIn(-maxPanY, maxPanY)
        )
    }

    /**
     * Converts a horizontal swipe distance into seek delta in milliseconds.
     * Responsive fast-scrubbing sensitivity: a full-width horizontal swipe covers 4.5 to 5 minutes
     * (270,000ms - 300,000ms) smoothly, clamped appropriately for very short clips.
     */
    fun computeHorizontalSwipeSeekDeltaMs(
        cumulativeDxPx: Float,
        viewportWidthPx: Float,
        videoDurationMs: Long
    ): Long {
        val width = viewportWidthPx.coerceAtLeast(240f)
        val fullWidthWindowMs = if (videoDurationMs > 0L) {
            minOf(300_000L, maxOf(270_000L, (videoDurationMs * 0.65).toLong())).coerceAtMost(videoDurationMs)
        } else {
            285_000L
        }
        return ((cumulativeDxPx / width) * fullWidthWindowMs).toLong()
    }

    /**
     * Adjusts manual brightness (0..100%) from a vertical drag delta (negative dy = swipe up = brighter).
     */
    fun adjustManualBrightnessPercent(
        currentPercent: Int,
        verticalDragDeltaPx: Float,
        viewportHeightPx: Float
    ): Int {
        val height = viewportHeightPx.coerceAtLeast(240f)
        val deltaPercent = ((-verticalDragDeltaPx / height) * 135f).roundToInt()
        return (currentPercent + deltaPercent).coerceIn(0, 100)
    }

    fun pointerDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        hypot(x2 - x1, y2 - y1)

    /**
     * Returns true when a touch starts inside the reserved top or bottom system-bar pull zone
     * so pulling down the status/notification bar or pulling up the navigation bar never triggers
     * player brightness, volume, seek, or long-press speed gestures.
     */
    fun isInSystemEdgeExclusionZone(
        startY: Float,
        viewportHeightPx: Float,
        topExclusionPx: Float,
        bottomExclusionPx: Float
    ): Boolean {
        if (viewportHeightPx <= 0f) return false
        return startY <= topExclusionPx || startY >= (viewportHeightPx - bottomExclusionPx)
    }
}
