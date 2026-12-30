package com.minimaltv.launcher

import com.minimaltv.launcher.ui.theme.isSystemReducedMotionScale
import com.minimaltv.launcher.ui.theme.resolveEffectiveReducedMotion
import com.minimaltv.launcher.ui.theme.resolveReducedMotionFocusScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReducedMotionPolicyTest {

    @Test
    fun systemReducedMotionTriggersOnlyWhenAnimatorDurationScaleIsZero() {
        assertTrue(isSystemReducedMotionScale(0f))
        assertFalse(isSystemReducedMotionScale(0.5f))
        assertFalse(isSystemReducedMotionScale(1f))
        assertFalse(isSystemReducedMotionScale(1.5f))
    }

    @Test
    fun effectiveReducedMotionCombinesUserPreferenceAndSystemSetting() {
        assertFalse(resolveEffectiveReducedMotion(userReducedMotion = false, systemReducedMotion = false))
        assertTrue(resolveEffectiveReducedMotion(userReducedMotion = true, systemReducedMotion = false))
        assertTrue(resolveEffectiveReducedMotion(userReducedMotion = false, systemReducedMotion = true))
        assertTrue(resolveEffectiveReducedMotion(userReducedMotion = true, systemReducedMotion = true))
    }

    @Test
    fun focusScaleIsDisabledUnderReducedMotionAndPreservedOtherwise() {
        assertEquals(1.0f, resolveReducedMotionFocusScale(reducedMotion = true, normalScale = 1.03f), 0f)
        assertEquals(1.0f, resolveReducedMotionFocusScale(reducedMotion = true, normalScale = 1.04f), 0f)
        assertEquals(1.0f, resolveReducedMotionFocusScale(reducedMotion = true, normalScale = 1.05f), 0f)

        assertEquals(1.03f, resolveReducedMotionFocusScale(reducedMotion = false, normalScale = 1.03f), 0f)
        assertEquals(1.04f, resolveReducedMotionFocusScale(reducedMotion = false, normalScale = 1.04f), 0f)
        assertEquals(1.05f, resolveReducedMotionFocusScale(reducedMotion = false, normalScale = 1.05f), 0f)
    }
}
