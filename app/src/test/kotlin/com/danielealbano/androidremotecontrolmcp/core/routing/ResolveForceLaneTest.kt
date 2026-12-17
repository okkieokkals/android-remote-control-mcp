package com.danielealbano.androidremotecontrolmcp.core.routing

import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_AUTO
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_CLOUD
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_PC
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Default target lane")
class ResolveForceLaneTest {
    @Test
    fun `an explicit lane wins and auto stays on the probe path`() {
        assertNull(resolveForceLane(null, DEFAULT_TARGET_AUTO))
        assertNull(resolveForceLane("", DEFAULT_TARGET_AUTO))
        assertNull(resolveForceLane(null, "sideways"))
        assertEquals(DEFAULT_TARGET_PC, resolveForceLane(null, DEFAULT_TARGET_PC))
        assertEquals(DEFAULT_TARGET_CLOUD, resolveForceLane(null, DEFAULT_TARGET_CLOUD))
        assertEquals("cloud", resolveForceLane("cloud", DEFAULT_TARGET_PC))
        assertEquals("pc", resolveForceLane("pc", DEFAULT_TARGET_CLOUD))
    }
}
