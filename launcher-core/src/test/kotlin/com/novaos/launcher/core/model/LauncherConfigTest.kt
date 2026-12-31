package com.novaos.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherConfigTest {
    @Test
    fun defaults_matchImportedOnlyAndOneSecondAnimationContract() {
        val cfg = LauncherConfig()
        assertTrue("Imported-only mode must default ON", cfg.showOnlyImportedApps)
        assertEquals("Default app open/close animation must be 1000ms", 1000, cfg.appTransitionDurationMs)
        assertFalse("Root policy must default OFF", cfg.rootAccessEnabled)
        assertTrue("Imported package registry starts empty", cfg.importedPackages.isEmpty())
    }
}
