package dev.serverdev.vision.core.visibility;

import dev.serverdev.vision.core.ray.RayDirections;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibilityCoreTest {
    @Test
    void fibonacciDirectionsAreUnitLengthAndDeterministic() {
        double[] first = RayDirections.fibonacci(512);
        double[] second = RayDirections.fibonacci(512);
        assertEquals(512 * 3, first.length);
        for (int i = 0; i < 512; i++) {
            double x = first[i * 3];
            double y = first[i * 3 + 1];
            double z = first[i * 3 + 2];
            assertEquals(1.0, Math.sqrt(x * x + y * y + z * z), 1e-9);
            assertEquals(first[i * 3], second[i * 3], 0.0);
        }
    }

    @Test
    void markAndVisibilityUseTheSameSectionIndexing() {
        Map<Long, long[]> masks = new HashMap<>();
        VisibilityEngine.mark(masks, 10, 75, 0);
        VisibilityEngine.mark(masks, -8, 74, -3);

        PlayerVisibility visibility = new PlayerVisibility(UUID.randomUUID());
        visibility.publish(masks, 0.5, 75.62, 0.5, 0, 0);
        assertTrue(visibility.isVisible(10, 75, 0));
        assertTrue(visibility.isVisible(-8, 74, -3));
        assertFalse(visibility.isVisible(10, 74, 0));

        long key = PlayerVisibility.sectionKey(0, 0, 4);
        assertTrue(visibility.mask(key) != null);
    }

    @Test
    void settingsClampUnsafeValues() {
        VisibilitySettings settings = new VisibilitySettings(1.0, 0.0, 100.0, 1, -5, 0);
        assertEquals(8.0, settings.revealRadius());
        assertEquals(1.0, settings.nearRadius());
        assertEquals(8.0, settings.dilationRadius());
        assertEquals(16, settings.rayCount());
        assertEquals(0, settings.surfaceLayers());
        assertEquals(1, settings.maxComputeMillis());
    }

    @Test
    void clearRemovesAllMasks() {
        PlayerVisibility visibility = new PlayerVisibility(UUID.randomUUID());
        Map<Long, long[]> masks = new HashMap<>();
        VisibilityEngine.mark(masks, 0, 0, 0);
        visibility.publish(masks, 0, 0, 0, 0, 0);
        assertTrue(visibility.isVisible(0, 0, 0));
        visibility.clear();
        assertFalse(visibility.isVisible(0, 0, 0));
    }
}