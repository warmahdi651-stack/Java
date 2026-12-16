package com.realisticrain;

import com.realisticrain.weather.RainStage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RainStageTest {
    @Test
    void stagesAreMonotonicInIntensityAndPuddleRate() {
        RainStage[] all = RainStage.values();
        for (int i = 1; i < all.length; i++) {
            assertTrue(all[i].targetIntensity > all[i - 1].targetIntensity,
                all[i] + " should be more intense than " + all[i - 1]);
            assertTrue(all[i].puddleRate > all[i - 1].puddleRate,
                all[i] + " should have higher puddleRate than " + all[i - 1]);
            assertTrue(all[i].baseWind > all[i - 1].baseWind,
                all[i] + " should have stronger baseWind than " + all[i - 1]);
        }
    }

    @Test
    void lookupByIdAndOrdinalHandlesInvalidInputs() {
        assertEquals(RainStage.DRIZZLE, RainStage.byId("drizzle"));
        assertEquals(RainStage.STORM, RainStage.byId(" STORM "));
        assertNull(RainStage.byId("monsoon"));
        assertNull(RainStage.byId(null));

        assertEquals(RainStage.CLEAR, RainStage.fromOrdinal(-1));
        assertEquals(RainStage.CLEAR, RainStage.fromOrdinal(999));
        assertEquals(RainStage.HEAVY, RainStage.fromOrdinal(RainStage.HEAVY.ordinal()));
    }

    @Test
    void intensityMappingClassifiesExpectedStages() {
        assertEquals(RainStage.CLEAR, RainStage.fromIntensity(0.0F, false));
        assertEquals(RainStage.DRIZZLE, RainStage.fromIntensity(0.20F, false));
        assertEquals(RainStage.LIGHT, RainStage.fromIntensity(0.42F, false));
        assertEquals(RainStage.MODERATE, RainStage.fromIntensity(0.65F, false));
        assertEquals(RainStage.HEAVY, RainStage.fromIntensity(0.90F, false));
        assertEquals(RainStage.STORM, RainStage.fromIntensity(0.90F, true));
    }
}
