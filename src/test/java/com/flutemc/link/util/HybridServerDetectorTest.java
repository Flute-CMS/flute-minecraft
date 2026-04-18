package com.flutemc.link.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HybridServerDetectorTest {

    @Test
    void classifiesCoreServers() {
        assertEquals(HybridServerDetector.Kind.PAPER,
                HybridServerDetector.classify("Paper"));
        assertEquals(HybridServerDetector.Kind.PURPUR,
                HybridServerDetector.classify("Purpur"));
        assertEquals(HybridServerDetector.Kind.PUFFERFISH,
                HybridServerDetector.classify("Pufferfish"));
        assertEquals(HybridServerDetector.Kind.FOLIA,
                HybridServerDetector.classify("Folia"));
    }

    @Test
    void classifiesForgeHybrids() {
        assertEquals(HybridServerDetector.Kind.MOHIST,
                HybridServerDetector.classify("Mohist"));
        assertEquals(HybridServerDetector.Kind.MAGMA,
                HybridServerDetector.classify("Magma"));
        assertEquals(HybridServerDetector.Kind.ARCLIGHT,
                HybridServerDetector.classify("Arclight"));
        assertEquals(HybridServerDetector.Kind.KEIYOUSHI,
                HybridServerDetector.classify("Keiyoushi"));
    }

    @Test
    void classifiesFabricHybrids() {
        assertEquals(HybridServerDetector.Kind.BANNER,
                HybridServerDetector.classify("Banner"));
        assertEquals(HybridServerDetector.Kind.CARDBOARD,
                HybridServerDetector.classify("Cardboard"));
    }

    @Test
    void paperDerivativesBeatPaperItself() {
        // "Purpur" brand string usually also contains "Paper"; we want to
        // classify it as Purpur, not Paper.
        assertEquals(HybridServerDetector.Kind.PURPUR,
                HybridServerDetector.classify("Purpur (Paper fork)"));
        assertEquals(HybridServerDetector.Kind.FOLIA,
                HybridServerDetector.classify("Folia-Paper"));
    }

    @Test
    void unsupportedPlatformsAreDetected() {
        assertEquals(HybridServerDetector.Kind.SPIGOT,
                HybridServerDetector.classify("spigot"));
        assertEquals(HybridServerDetector.Kind.CRAFTBUKKIT,
                HybridServerDetector.classify("craftbukkit"));
    }

    @Test
    void unknownDefaultsToUnknown() {
        assertEquals(HybridServerDetector.Kind.UNKNOWN,
                HybridServerDetector.classify("SomeRandomFork"));
        assertEquals(HybridServerDetector.Kind.UNKNOWN,
                HybridServerDetector.classify(""));
        assertEquals(HybridServerDetector.Kind.UNKNOWN,
                HybridServerDetector.classify(null));
    }

    @Test
    void kindFlagsReflectSupport() {
        assertTrue(HybridServerDetector.Kind.PAPER.supported);
        assertTrue(HybridServerDetector.Kind.MOHIST.supported);
        assertFalse(HybridServerDetector.Kind.SPIGOT.supported);
        assertFalse(HybridServerDetector.Kind.CRAFTBUKKIT.supported);
    }
}
