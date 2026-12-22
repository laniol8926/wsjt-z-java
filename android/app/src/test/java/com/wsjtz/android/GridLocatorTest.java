package com.wsjtz.android;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GridLocatorTest {

    @Test
    void invalidGridsResolveToNull() {
        assertNull(GridLocator.toLatLon("XX"));
        assertNull(GridLocator.toLatLon(null));
        assertNull(GridLocator.distanceKm("EM71HF", "@@@@"));
    }

    @Test
    void sameGridIsZeroDistance() {
        Double km = GridLocator.distanceKm("EM71HF", "EM71HF");
        assertEquals(0.0, km, 1.0);
    }

    @Test
    void distanceBetweenRealGridsIsPlausible() {
        // EM71 (TX) to EM72 (TX, ~50mi NE): one field over, roughly a day's drive, not a
        // continent away. Exact value isn't the point -- just that it's in the right range.
        Double km = GridLocator.distanceKm("EM71HF", "EM72II");
        assertTrue(km != null && km > 10 && km < 200, "expected a short local hop, got " + km);
    }

    @Test
    void formatRespectsMilesToggle() {
        String km = GridLocator.format("EM71HF", "EM72II", true, false, false);
        String mi = GridLocator.format("EM71HF", "EM72II", true, false, true);
        assertTrue(km.endsWith("km"));
        assertTrue(mi.endsWith("mi"));
    }

    @Test
    void formatIsEmptyWhenNeitherToggleIsOn() {
        assertEquals("", GridLocator.format("EM71HF", "EM72II", false, false, false));
    }

    @Test
    void formatCombinesDistanceAndBearing() {
        String combined = GridLocator.format("EM71HF", "EM72II", true, true, false);
        assertTrue(combined.contains("km"));
        assertTrue(combined.contains("/"));
        assertTrue(combined.contains("\u00b0"));
    }
}
