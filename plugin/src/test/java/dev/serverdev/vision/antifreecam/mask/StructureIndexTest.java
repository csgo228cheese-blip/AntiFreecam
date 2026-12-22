package dev.serverdev.vision.antifreecam.mask;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureIndexTest {
    @Test
    void volumesContainOnlyTheirBoundingBoxes() {
        StructureIndex.Volumes volumes = new StructureIndex.Volumes(List.of(
                new int[]{100, 64, 200, 110, 90, 210},
                new int[]{-5, 0, -5, -1, 4, -1}
        ));
        assertTrue(volumes.contains(100, 64, 200));
        assertTrue(volumes.contains(110, 90, 210));
        assertTrue(volumes.contains(-3, 2, -3));
        assertFalse(volumes.contains(99, 64, 200));
        assertFalse(volumes.contains(111, 64, 200));
        assertFalse(volumes.contains(100, 91, 200));
        assertFalse(volumes.isEmpty());
    }
}
