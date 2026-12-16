package com.realisticrain;

import com.realisticrain.weather.RainStage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RainStageTest {
    @Test
    void coreProgressionIsMonotonicInIntensityPuddleRateWindAndCloudCover() {
        RainStage[] core = RainStage.CORE_PROGRESSION;
        assertEquals(6, core.length);
        assertEquals(RainStage.CLEAR, core[0]);
        assertEquals(RainStage.STORM, core[core.length - 1]);
        for (int i = 1; i < core.length; i++) {
            assertTrue(core[i].targetIntensity > core[i - 1].targetIntensity,
                core[i] + " should be more intense than " + core[i - 1]);
            assertTrue(core[i].puddleRate > core[i - 1].puddleRate,
                core[i] + " should have higher puddleRate than " + core[i - 1]);
            assertTrue(core[i].baseWind > core[i - 1].baseWind,
                core[i] + " should have stronger baseWind than " + core[i - 1]);
            assertTrue(core[i].cloudCover > core[i - 1].cloudCover,
                core[i] + " should have higher cloudCover than " + core[i - 1]);
        }
    }

    @Test
    void v1OrdinalsRemainStableForExistingSaves() {
        assertEquals(0, RainStage.CLEAR.ordinal());
        assertEquals(1, RainStage.DRIZZLE.ordinal());
        assertEquals(2, RainStage.LIGHT.ordinal());
        assertEquals(3, RainStage.MODERATE.ordinal());
        assertEquals(4, RainStage.HEAVY.ordinal());
        assertEquals(5, RainStage.STORM.ordinal());
        assertEquals(6, RainStage.SUNSHOWER.ordinal());
        assertEquals(7, RainStage.HAIL.ordinal());
    }

    @Test
    void specialStagesExposeExpectedFlags() {
        assertTrue(RainStage.SUNSHOWER.isRaining());
        assertTrue(RainStage.SUNSHOWER.isSunshower());
        assertFalse(RainStage.SUNSHOWER.isStormy());
        assertFalse(RainStage.SUNSHOWER.hasHail());

        assertTrue(RainStage.HAIL.isRaining());
        assertTrue(RainStage.HAIL.isStormy());
        assertTrue(RainStage.HAIL.hasHail());
        assertTrue(RainStage.HAIL.vanillaThunder);

        assertTrue(RainStage.STORM.isStormy());
        assertFalse(RainStage.STORM.hasHail());
        assertFalse(RainStage.CLEAR.isRaining());
    }

    @Test
    void lookupByIdAndOrdinalHandlesInvalidInputs() {
        assertEquals(RainStage.DRIZZLE, RainStage.byId("drizzle"));
        assertEquals(RainStage.STORM, RainStage.byId(" STORM "));
        assertEquals(RainStage.SUNSHOWER, RainStage.byId("SunShower"));
        assertEquals(RainStage.HAIL, RainStage.byId("hail"));
        assertNull(RainStage.byId("monsoon"));
        assertNull(RainStage.byId(null));

        assertEquals(RainStage.CLEAR, RainStage.fromOrdinal(-1));
        assertEquals(RainStage.CLEAR, RainStage.fromOrdinal(999));
        assertEquals(RainStage.HEAVY, RainStage.fromOrdinal(RainStage.HEAVY.ordinal()));
        assertEquals(RainStage.HAIL, RainStage.fromOrdinal(RainStage.HAIL.ordinal()));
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

    @Test
    void stageIdsAndTranslationKeysAreUnique() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (RainStage s : RainStage.values()) {
            assertTrue(ids.add(s.id), "Duplicate stage id: " + s.id);
            assertEquals(s, RainStage.byId(s.id));
            assertEquals("realisticrain.stage." + s.id, s.translationKey());
        }
    }

    @Test
    void stageProbabilitiesAndBoundsAreValid() {
        for (RainStage s : RainStage.values()) {
            assertTrue(s.targetIntensity >= 0.0F && s.targetIntensity <= 1.0F);
            assertTrue(s.cloudCover >= 0.0F && s.cloudCover <= 1.0F);
            assertTrue(s.fogFactor >= 0.0F && s.fogFactor <= 1.0F);
            assertTrue(s.baseWind >= 0.0F);
            assertTrue(s.puddleRate >= 0.0F);
        }
        assertTrue(RainStage.STORM.vanillaThunder);
        assertTrue(RainStage.HAIL.vanillaThunder);
        assertFalse(RainStage.SUNSHOWER.vanillaThunder);
    }
}
