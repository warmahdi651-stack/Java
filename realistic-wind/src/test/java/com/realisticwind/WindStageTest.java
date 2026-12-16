package com.realisticwind;

import com.realisticwind.weather.WindStage;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WindStageTest {

    @Test
    void stagesAreStrictlyIncreasingInSpeed() {
        WindStage[] vals = WindStage.values();
        assertEquals(6, vals.length);
        for (int i = 1; i < vals.length; i++) {
            assertTrue(vals[i].baseSpeed > vals[i - 1].baseSpeed,
                vals[i] + " should be faster than " + vals[i - 1]);
        }
    }

    @Test
    void lookupByIdAndOrdinalAreSafe() {
        Set<String> ids = new HashSet<>();
        for (WindStage s : WindStage.values()) {
            assertTrue(ids.add(s.id));
            assertEquals(s, WindStage.byId(s.id));
            assertEquals(s, WindStage.byId(s.id.toUpperCase()));
            assertEquals(s, WindStage.fromOrdinal(s.ordinal()));
            assertEquals("realisticwind.stage." + s.id, s.translationKey());
        }
        assertNull(WindStage.byId(null));
        assertNull(WindStage.byId("hurricane"));
        assertEquals(WindStage.CALM, WindStage.fromOrdinal(-1));
        assertEquals(WindStage.CALM, WindStage.fromOrdinal(99));
    }

    @Test
    void fromSpeedMapsExpectedStages() {
        assertEquals(WindStage.CALM, WindStage.fromSpeed(0.05F));
        assertEquals(WindStage.BREEZE, WindStage.fromSpeed(0.28F));
        assertEquals(WindStage.MODERATE, WindStage.fromSpeed(0.55F));
        assertEquals(WindStage.STRONG, WindStage.fromSpeed(0.90F));
        assertEquals(WindStage.GALE, WindStage.fromSpeed(1.25F));
        assertEquals(WindStage.TEMPEST, WindStage.fromSpeed(1.80F));
    }

    @Test
    void severityHelpersMatchThresholds() {
        assertFalse(WindStage.MODERATE.isStrongOrHigher());
        assertTrue(WindStage.STRONG.isStrongOrHigher());
        assertFalse(WindStage.STRONG.isGaleOrHigher());
        assertTrue(WindStage.GALE.isGaleOrHigher());
        assertTrue(WindStage.TEMPEST.isGaleOrHigher());
    }

    @Test
    void kmhConversionIsNonNegative() {
        assertEquals(0, WindStage.toKmh(0.0F));
        assertEquals(0, WindStage.toKmh(-0.5F));
        assertTrue(WindStage.toKmh(WindStage.TEMPEST.baseSpeed) > WindStage.toKmh(WindStage.BREEZE.baseSpeed));
    }

    @Test
    void compassLabelsMatchMinecraftAxes() {
        assertEquals("E", WindStage.compassLabel(0.0F));
        assertEquals("S", WindStage.compassLabel((float) (Math.PI / 2.0)));
        assertEquals("W", WindStage.compassLabel((float) Math.PI));
        assertEquals("N", WindStage.compassLabel((float) (3.0 * Math.PI / 2.0)));
    }
}
