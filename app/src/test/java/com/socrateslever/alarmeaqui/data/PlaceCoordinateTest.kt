package com.socrateslever.alarmeaqui.data

import com.google.android.gms.maps.model.LatLng
import com.socrateslever.alarmeaqui.data.places.isValidPlaceCoordinate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceCoordinateTest {

    @Test
    fun `real place coordinate is valid`() {
        assertTrue(LatLng(-3.1190275, -60.0217314).isValidPlaceCoordinate())
        assertTrue(LatLng(-3.1437, -58.4439).isValidPlaceCoordinate())
    }

    @Test
    fun `missing or corrupt coordinate is rejected`() {
        // (0, 0) is what a missing lat/lng decodes to; saving it would
        // silently mark a place in the ocean instead of the selected one.
        assertFalse(LatLng(0.0, 0.0).isValidPlaceCoordinate())
        assertFalse(LatLng(Double.NaN, -60.0).isValidPlaceCoordinate())
        assertFalse(LatLng(-3.0, Double.POSITIVE_INFINITY).isValidPlaceCoordinate())
        assertFalse(LatLng(-91.0, -60.0).isValidPlaceCoordinate())
        assertFalse(LatLng(-3.0, -181.0).isValidPlaceCoordinate())
    }
}
