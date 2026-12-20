package dev.serverdev.vision.antifreecam.packet;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentBlockEditsTest {
    @Test
    void keepsAFreshEdit() {
        AtomicLong clock = new AtomicLong(1_000L);
        RecentBlockEdits edits = new RecentBlockEdits(clock::get);
        UUID player = UUID.randomUUID();

        edits.record(player, 10, 64, -3);

        assertTrue(edits.contains(player, 10, 64, -3));
        assertFalse(edits.contains(player, 10, 65, -3));
    }

    @Test
    void expiresAnOldEdit() {
        AtomicLong clock = new AtomicLong(1_000L);
        RecentBlockEdits edits = new RecentBlockEdits(clock::get);
        UUID player = UUID.randomUUID();

        edits.record(player, 10, 64, -3);
        clock.addAndGet(999_999_999L);
        assertTrue(edits.contains(player, 10, 64, -3));
        clock.addAndGet(1L);
        assertFalse(edits.contains(player, 10, 64, -3));
    }

    @Test
    void isolatesPlayersAndNegativeHeights() {
        AtomicLong clock = new AtomicLong(1_000L);
        RecentBlockEdits edits = new RecentBlockEdits(clock::get);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        edits.record(first, -32, -40, 511);

        assertTrue(edits.contains(first, -32, -40, 511));
        assertFalse(edits.contains(second, -32, -40, 511));
    }
}
