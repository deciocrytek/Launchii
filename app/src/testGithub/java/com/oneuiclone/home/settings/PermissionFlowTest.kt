package com.oneuiclone.home.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionFlowTest {
    @Test fun editionSetup() {
        assertEquals(false, BUBBLE_OPT_IN)
        assertEquals(false, APP_DISCOVERY_NOTICE.contains("installed apps"))
    }
}
