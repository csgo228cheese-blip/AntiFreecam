package dev.serverdev.vision.antifreecam.packet;

import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import dev.serverdev.vision.core.mask.MaskSettings;
import dev.serverdev.vision.core.visibility.PlayerVisibility;
import dev.serverdev.vision.core.world.ChunkData;

/**
 * Blanks light arrays of sections that are completely hidden from a player.
 * Mixed sections keep their light because their visible part must remain lit.
 */
public final class LightMasker {
    private LightMasker() {
    }

    public static LightData mask(LightData source, ChunkData data, PlayerVisibility visibility, MaskSettings settings) {
        if (source == null) {
            return null;
        }
        LightData result = source.clone();
        byte[][] sky = result.getSkyLightArray();
        byte[][] block = result.getBlockLightArray();
        int minSectionY = data.minSectionY();
        int layers = settings.surfaceLayers();
        for (int i = 0; i < data.sectionCount(); i++) {
            int sectionY = minSectionY + i;
            int baseY = sectionY << 4;
            int topY = baseY + 15;
            boolean fullyHidden = true;
            for (int z = 0; z < 16 && fullyHidden; z++) {
                for (int x = 0; x < 16; x++) {
                    if (data.surfaceY(x, z) - layers < topY) {
                        fullyHidden = false;
                        break;
                    }
                }
            }
            if (!fullyHidden) {
                continue;
            }
            if (visibility != null && visibility.mask(PlayerVisibility.sectionKey(data.chunkX(), data.chunkZ(), sectionY)) != null) {
                continue;
            }
            int lightIndex = sectionY - minSectionY + 1;
            if (sky != null && lightIndex >= 0 && lightIndex < sky.length && sky[lightIndex] != null) {
                sky[lightIndex] = new byte[sky[lightIndex].length];
            }
            if (block != null && lightIndex >= 0 && lightIndex < block.length && block[lightIndex] != null) {
                block[lightIndex] = new byte[block[lightIndex].length];
            }
        }
        return result;
    }
}