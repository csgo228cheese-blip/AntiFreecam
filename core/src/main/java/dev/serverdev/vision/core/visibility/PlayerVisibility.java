package dev.serverdev.vision.core.visibility;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player, per-section visibility bitsets.
 *
 * <p>A missing section mask means "nothing in this section is visible to the
 * player". Masks are replaced as a whole (copy-on-publish), so packet threads
 * always read a consistent snapshot.</p>
 */
public final class PlayerVisibility {
    private final UUID playerId;
    private volatile Map<Long, long[]> masks = Collections.emptyMap();
    private volatile long epoch;
    private volatile long lastComputeNanos;
    private volatile double eyeX;
    private volatile double eyeY;
    private volatile double eyeZ;
    private volatile float yaw;
    private volatile float pitch;

    public PlayerVisibility(UUID playerId) {
        this.playerId = playerId;
    }

    public UUID playerId() {
        return playerId;
    }

    public static long sectionKey(int chunkX, int chunkZ, int sectionY) {
        return ((long) (chunkX & 0x3FFFFFF) << 38)
                | ((long) (chunkZ & 0x3FFFFFF) << 12)
                | ((sectionY + 2048) & 0xFFF);
    }

    public void publish(Map<Long, long[]> newMasks, double eyeX, double eyeY, double eyeZ, float yaw, float pitch) {
        this.masks = newMasks == null || newMasks.isEmpty() ? Collections.emptyMap() : Map.copyOf(newMasks);
        this.eyeX = eyeX;
        this.eyeY = eyeY;
        this.eyeZ = eyeZ;
        this.yaw = yaw;
        this.pitch = pitch;
        this.lastComputeNanos = System.nanoTime();
        this.epoch++;
    }

    public Map<Long, long[]> masks() {
        return masks;
    }

    public long[] mask(long sectionKey) {
        return masks.get(sectionKey);
    }

    public boolean isVisible(int x, int y, int z) {
        long key = sectionKey(x >> 4, z >> 4, y >> 4);
        long[] mask = masks.get(key);
        if (mask == null) {
            return false;
        }
        int i = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
        return (mask[i >>> 6] & (1L << (i & 63))) != 0;
    }

    public long epoch() {
        return epoch;
    }

    public long lastComputeNanos() {
        return lastComputeNanos;
    }

    public double eyeX() {
        return eyeX;
    }

    public double eyeY() {
        return eyeY;
    }

    public double eyeZ() {
        return eyeZ;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public void clear() {
        masks = Collections.emptyMap();
        epoch++;
    }
}