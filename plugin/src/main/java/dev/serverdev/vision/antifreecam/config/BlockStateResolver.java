package dev.serverdev.vision.antifreecam.config;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;

import java.util.Locale;
import java.util.logging.Logger;

/**
 * Resolves a human-readable material name to a protocol block state id.
 * {@code AUTO} returns {@code -1}, which makes the masker use the section's
 * dominant natural material.
 */
public final class BlockStateResolver {
    private final ClientVersion version;
    private final Logger logger;

    public BlockStateResolver(ClientVersion version, Logger logger) {
        this.version = version;
        this.logger = logger;
    }

    public int resolve(String material) {
        if (material == null || material.isBlank() || material.equalsIgnoreCase("AUTO")) {
            return -1;
        }
        String name = material.toLowerCase(Locale.ROOT);
        if (!name.contains(":")) {
            name = "minecraft:" + name;
        }
        WrappedBlockState state = WrappedBlockState.getByString(version, name);
        if (state == null) {
            logger.warning("Unknown fill-material '" + material + "'; falling back to AUTO");
            return -1;
        }
        return state.getGlobalId();
    }
}