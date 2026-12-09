package io.github.gptniang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PetStateTest {
    @Test
    fun headStrokeAndDragHaveDifferentMovementThresholds() {
        assertEquals(PetState.Gesture.WAITING, PetState.classifyMovement(true, 7f, 8))
        assertEquals(PetState.Gesture.PETTING, PetState.classifyMovement(true, 8f, 8))
        assertEquals(PetState.Gesture.PETTING, PetState.classifyMovement(true, 23f, 8))
        assertEquals(PetState.Gesture.DRAGGING, PetState.classifyMovement(true, 24f, 8))
        assertEquals(PetState.Gesture.DRAGGING, PetState.classifyMovement(false, 8f, 8))
    }

    @Test
    fun petNeverLeavesTheAvailableScreen() {
        assertEquals(PetState.Position(0, 50), PetState.clamp(-6, 700, 100, 100, 140, 50))
        assertEquals(PetState.Position(190, 0), PetState.clamp(500, -10, 240, 190, 50, 76))
    }

    @Test
    fun relativePositionSurvivesAResizeOrRotation() {
        val relative = PetState.fraction(120, 160)
        assertEquals(300, PetState.position(relative, 400))
        assertEquals(0, PetState.position(relative, -12))
    }

    @Test
    fun petSleepsAtTheInactivityThreshold() {
        assertEquals(PetState.Rest.AWAKE, PetState.rest(PetState.SLEEP_AFTER - 1))
        assertEquals(PetState.Rest.ASLEEP, PetState.rest(PetState.SLEEP_AFTER))
        assertEquals(PetState.Rest.AWAKE, PetState.rest(0))
    }

    @Test
    fun lowPowerDefaultsToOnForTheVivoY93s() {
        assertTrue(PetState.defaultsToLowPower("V1818CA"))
        assertTrue(PetState.defaultsToLowPower("vivo Y93s"))
        assertFalse(PetState.defaultsToLowPower("sdk_gphone64_x86_64"))
    }

    @Test
    fun lowPowerReducesAnimationWorkWhileKeepingInteractiveFrames() {
        val standard = PetState.PowerMode.STANDARD
        val lowPower = PetState.PowerMode.LOW_POWER
        assertEquals(50L, standard.frameIntervalMs)
        assertEquals(66L, lowPower.frameIntervalMs)
        assertTrue(standard.automaticWalk)
        assertFalse(lowPower.automaticWalk)
        assertTrue(lowPower.blinkIntervalMs > standard.blinkIntervalMs)
    }

    @Test
    fun trustTheDecodedImageFormatAndLimitSourcePixels() {
        assertTrue(PetState.allowedImage("image/png", 8_000, 6_000))
        assertTrue(PetState.allowedImage("image/webp", 512, 512))
        assertFalse(PetState.allowedImage("image/png", 8_001, 6_000))
        assertFalse(PetState.allowedImage("image/png", Int.MAX_VALUE, Int.MAX_VALUE))
        assertFalse(PetState.allowedImage("image/png", -1, 1))
        assertFalse(PetState.allowedImage("image/gif", 512, 512))
    }
}
