package com.example

import android.view.WindowManager
import com.example.player.BrightnessState
import com.example.player.DoubleTapZone
import com.example.player.PlayerGestureEngine
import com.example.player.SingleFingerAxisMode
import com.example.player.TwoFingerGestureMode
import com.example.player.VideoZoomState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureEngineTest {

    @Test
    fun brightnessState_autoFollowsSystemAndManualSpansZeroToHundred() {
        val auto = BrightnessState(isAuto = true, manualPercent = 40)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, auto.toWindowBrightness(), 0.0001f)
        assertEquals("Auto", auto.hudLabel())

        val minManual = BrightnessState(isAuto = false, manualPercent = 0)
        assertEquals("0%", minManual.hudLabel())
        assertTrue(minManual.toWindowBrightness() in 0.001f..0.01f)

        val maxManual = BrightnessState(isAuto = false, manualPercent = 100)
        assertEquals("100%", maxManual.hudLabel())
        assertEquals(1.0f, maxManual.toWindowBrightness(), 0.0001f)

        // Clamping extreme swipe deltas cleanly into [0..100]
        assertEquals(0, PlayerGestureEngine.adjustManualBrightnessPercent(10, verticalDragDeltaPx = 900f, viewportHeightPx = 1000f))
        assertEquals(100, PlayerGestureEngine.adjustManualBrightnessPercent(85, verticalDragDeltaPx = -900f, viewportHeightPx = 1000f))
    }

    @Test
    fun doubleTapZones_classifyLeftCenterAndRightAccurately() {
        val width = 1000f
        assertEquals(DoubleTapZone.LEFT_REWIND, PlayerGestureEngine.classifyDoubleTapZone(120f, width))
        assertEquals(DoubleTapZone.LEFT_REWIND, PlayerGestureEngine.classifyDoubleTapZone(299f, width))
        assertEquals(DoubleTapZone.CENTER_PLAY_PAUSE, PlayerGestureEngine.classifyDoubleTapZone(300f, width))
        assertEquals(DoubleTapZone.CENTER_PLAY_PAUSE, PlayerGestureEngine.classifyDoubleTapZone(500f, width))
        assertEquals(DoubleTapZone.CENTER_PLAY_PAUSE, PlayerGestureEngine.classifyDoubleTapZone(700f, width))
        assertEquals(DoubleTapZone.RIGHT_FORWARD, PlayerGestureEngine.classifyDoubleTapZone(701f, width))
        assertEquals(DoubleTapZone.RIGHT_FORWARD, PlayerGestureEngine.classifyDoubleTapZone(960f, width))
    }

    @Test
    fun twoFingerDisambiguation_separatesPinchZoomFromHorizontalSpeedDrag() {
        // Spreading fingers apart with small centroid drift MUST classify as PINCH_ZOOM, never speed
        val pinch = PlayerGestureEngine.resolveTwoFingerMode(
            initialDistancePx = 200f,
            currentDistancePx = 290f,
            centroidDxPx = 14f,
            centroidDyPx = 6f
        )
        assertEquals(TwoFingerGestureMode.PINCH_ZOOM, pinch)

        // Moving both fingers horizontally together while keeping finger distance steady MUST classify as TWO_FINGER_SPEED
        val speedDrag = PlayerGestureEngine.resolveTwoFingerMode(
            initialDistancePx = 200f,
            currentDistancePx = 206f,
            centroidDxPx = 65f,
            centroidDyPx = 10f
        )
        assertEquals(TwoFingerGestureMode.TWO_FINGER_SPEED, speedDrag)

        // Respects disabled settings toggles
        assertEquals(
            TwoFingerGestureMode.UNDECIDED,
            PlayerGestureEngine.resolveTwoFingerMode(
                initialDistancePx = 200f,
                currentDistancePx = 300f,
                centroidDxPx = 5f,
                centroidDyPx = 2f,
                pinchZoomEnabled = false,
                twoFingerSpeedEnabled = true
            )
        )
        assertEquals(
            TwoFingerGestureMode.UNDECIDED,
            PlayerGestureEngine.resolveTwoFingerMode(
                initialDistancePx = 200f,
                currentDistancePx = 203f,
                centroidDxPx = 70f,
                centroidDyPx = 5f,
                pinchZoomEnabled = true,
                twoFingerSpeedEnabled = false
            )
        )
    }

    @Test
    fun twoFingerDragSpeed_stepsThrough2To4xAndStrictlyClampsAt4x() {
        val viewportWidth = 1000f
        // Starting from 1.0x with small drag starts at 2.0x
        assertEquals(2.0f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 0f, viewportWidth), 0.001f)
        // Dragging right steps smoothly through 2.5x, 3.0x, 3.5x, 4.0x
        assertEquals(2.5f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 115f, viewportWidth), 0.001f)
        assertEquals(3.0f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 225f, viewportWidth), 0.001f)
        assertEquals(3.5f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 335f, viewportWidth), 0.001f)
        assertEquals(4.0f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 450f, viewportWidth), 0.001f)
        // Extreme right drag NEVER exceeds 4.0x
        assertEquals(4.0f, PlayerGestureEngine.computeTwoFingerDragSpeed(1.0f, 5_000f, viewportWidth), 0.001f)
        // Dragging left from 3.5x reduces speed down to 2.0x minimum
        assertEquals(2.5f, PlayerGestureEngine.computeTwoFingerDragSpeed(3.5f, -220f, viewportWidth), 0.001f)
        assertEquals(2.0f, PlayerGestureEngine.computeTwoFingerDragSpeed(3.5f, -900f, viewportWidth), 0.001f)
    }

    @Test
    fun pinchZoomAndPan_clampsScale1To4xAndKeepsFrameWithinBounds() {
        val zoomed = PlayerGestureEngine.applyZoomAndPan(
            current = VideoZoomState(scale = 1.0f, panX = 0f, panY = 0f),
            zoomRatio = 2.0f,
            panDeltaX = 120f,
            panDeltaY = -80f,
            viewportWidthPx = 1000f,
            viewportHeightPx = 600f
        )
        assertEquals(2.0f, zoomed.scale, 0.001f)
        assertTrue(zoomed.isZoomed)
        assertEquals(120f, zoomed.panX, 0.001f)
        assertEquals(-80f, zoomed.panY, 0.001f)

        // Over-zoom clamps strictly at 4.0x, and pan clamps to max half-overflow
        val maxZoomed = PlayerGestureEngine.applyZoomAndPan(
            current = zoomed,
            zoomRatio = 10f,
            panDeltaX = 99_999f,
            panDeltaY = -99_999f,
            viewportWidthPx = 1000f,
            viewportHeightPx = 600f
        )
        assertEquals(4.0f, maxZoomed.scale, 0.001f)
        assertEquals(1500f, maxZoomed.panX, 0.001f)
        assertEquals(-900f, maxZoomed.panY, 0.001f)

        // Pinch inward zooms out smoothly down to MIN_ZOOM (0.4x) with pan centered at (0, 0)
        val zoomedOut = PlayerGestureEngine.applyZoomAndPan(
            current = maxZoomed,
            zoomRatio = 0.05f,
            panDeltaX = 50f,
            panDeltaY = 50f,
            viewportWidthPx = 1000f,
            viewportHeightPx = 600f
        )
        assertEquals(PlayerGestureEngine.MIN_ZOOM, zoomedOut.scale, 0.001f)
        assertTrue(zoomedOut.isZoomed)
        assertEquals(0f, zoomedOut.panX, 0.001f)
        assertEquals(0f, zoomedOut.panY, 0.001f)

        // Zooming back to 1.0x clears isZoomed
        val reset = PlayerGestureEngine.applyZoomAndPan(
            current = zoomedOut,
            zoomRatio = 2.5f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            viewportWidthPx = 1000f,
            viewportHeightPx = 600f
        )
        assertEquals(1.0f, reset.scale, 0.001f)
        assertFalse(reset.isZoomed)
        assertEquals(0f, reset.panX, 0.001f)
        assertEquals(0f, reset.panY, 0.001f)
    }

    @Test
    fun singleFingerAxis_disambiguatesSwipeSeekFromBrightnessAndVolume() {
        val width = 1000f
        assertEquals(
            SingleFingerAxisMode.HORIZONTAL_SEEK,
            PlayerGestureEngine.resolveSingleFingerAxis(
                totalDx = 80f, totalDy = 15f, startX = 200f, viewportWidth = width,
                touchSlopPx = 24f, swipeSeekEnabled = true, brightnessEnabled = true, volumeEnabled = true
            )
        )
        assertEquals(
            SingleFingerAxisMode.VERTICAL_BRIGHTNESS,
            PlayerGestureEngine.resolveSingleFingerAxis(
                totalDx = 10f, totalDy = -75f, startX = 200f, viewportWidth = width,
                touchSlopPx = 24f, swipeSeekEnabled = true, brightnessEnabled = true, volumeEnabled = true
            )
        )
        assertEquals(
            SingleFingerAxisMode.VERTICAL_VOLUME,
            PlayerGestureEngine.resolveSingleFingerAxis(
                totalDx = 12f, totalDy = -75f, startX = 800f, viewportWidth = width,
                touchSlopPx = 24f, swipeSeekEnabled = true, brightnessEnabled = true, volumeEnabled = true
            )
        )

        val seekDelta = PlayerGestureEngine.computeHorizontalSwipeSeekDeltaMs(
            cumulativeDxPx = 200f,
            viewportWidthPx = 1000f,
            videoDurationMs = 600_000L
        )
        // 20% swipe across 10-minute video seeks 60s (5 min full-width scrubbing speed)
        assertEquals(60_000L, seekDelta)

        // Full-width swipe across a long video spans 4.5 to 5 minutes (270s - 300s)
        val fullSwipeLong = PlayerGestureEngine.computeHorizontalSwipeSeekDeltaMs(
            cumulativeDxPx = 1000f,
            viewportWidthPx = 1000f,
            videoDurationMs = 3_600_000L
        )
        assertTrue(fullSwipeLong in 270_000L..300_000L)

        // Full-width swipe on a 7-minute video scales inside 4.5-5 min (273s)
        val fullSwipeMedium = PlayerGestureEngine.computeHorizontalSwipeSeekDeltaMs(
            cumulativeDxPx = 1000f,
            viewportWidthPx = 1000f,
            videoDurationMs = 420_000L
        )
        assertEquals(273_000L, fullSwipeMedium)
    }

    @Test
    fun systemEdgeExclusionZone_blocksTopNotificationPullAndBottomNavBarOnly() {
        val height = 1000f
        val topZone = 140f
        val bottomZone = 90f

        assertTrue(PlayerGestureEngine.isInSystemEdgeExclusionZone(0f, height, topZone, bottomZone))
        assertTrue(PlayerGestureEngine.isInSystemEdgeExclusionZone(140f, height, topZone, bottomZone))
        assertFalse(PlayerGestureEngine.isInSystemEdgeExclusionZone(141f, height, topZone, bottomZone))
        assertFalse(PlayerGestureEngine.isInSystemEdgeExclusionZone(500f, height, topZone, bottomZone))
        assertFalse(PlayerGestureEngine.isInSystemEdgeExclusionZone(909f, height, topZone, bottomZone))
        assertTrue(PlayerGestureEngine.isInSystemEdgeExclusionZone(910f, height, topZone, bottomZone))
        assertTrue(PlayerGestureEngine.isInSystemEdgeExclusionZone(1000f, height, topZone, bottomZone))
    }
}
