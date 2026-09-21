package com.hades.safepath.map.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies offline tile cache / zoom band constants used by
 * [OfflineTileRepository] and [OfflineMapFragment].
 */
class OfflineTileCacheConfigTest {

    @Test
    fun zoomBand_coversSriLankaPilotRange() {
        assertEquals(8, OfflineTileRepository.ZOOM_MIN)
        assertEquals(16, OfflineTileRepository.ZOOM_MAX)
        assertTrue(OfflineTileRepository.ZOOM_MAX > OfflineTileRepository.ZOOM_MIN)
    }

    @Test
    fun assetsTilesDir_isBundledRelativePath() {
        assertEquals("tiles", OfflineTileRepository.ASSETS_TILES_DIR)
    }
}
