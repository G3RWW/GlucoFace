package com.g3rww.glucoface.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {
    @Test fun autoDarkIsCosmic() = assertEquals(AppTheme.COSMIC, AppTheme.resolve(AppTheme.AUTO, true))
    @Test fun autoLightIsDawn() = assertEquals(AppTheme.DAWN, AppTheme.resolve(AppTheme.AUTO, false))
    @Test fun explicitKept() = assertEquals(AppTheme.ORRERY_WHITE, AppTheme.resolve(AppTheme.ORRERY_WHITE, true))
    @Test fun unknownIsCosmic() = assertEquals(AppTheme.COSMIC, AppTheme.resolve(99, false))
    @Test fun lightThemes() {
        assertTrue(AppTheme.isLight(AppTheme.DAWN))
        assertTrue(AppTheme.isLight(AppTheme.ORRERY_WHITE))
        assertFalse(AppTheme.isLight(AppTheme.ORRERY_BLACK))
        assertFalse(AppTheme.isLight(AppTheme.COSMIC))
    }
    @Test fun simpleAuto() {
        assertEquals(AppTheme.SIMPLE_DARK, AppTheme.resolve(AppTheme.SIMPLE_AUTO, true))
        assertEquals(AppTheme.SIMPLE_LIGHT, AppTheme.resolve(AppTheme.SIMPLE_AUTO, false))
    }
    @Test fun simpleFlags() {
        assertTrue(AppTheme.isSimple(AppTheme.SIMPLE_LIGHT))
        assertTrue(AppTheme.isLight(AppTheme.SIMPLE_LIGHT))
        assertFalse(AppTheme.isLight(AppTheme.SIMPLE_DARK))
        assertFalse(AppTheme.isSimple(AppTheme.COSMIC))
    }
}
