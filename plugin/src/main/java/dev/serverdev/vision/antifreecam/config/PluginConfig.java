package dev.serverdev.vision.antifreecam.config;

import dev.serverdev.vision.core.visibility.VisibilitySettings;

import java.util.Map;

public record PluginConfig(
        int configVersion,
        boolean enabled,
        boolean defaultEnabled,
        int surfaceLayers,
        String fillMaterial,
        VisibilitySettings visibility,
        int updateIntervalTicks,
        double movementThreshold,
        long maxComputeMillisPerTick,
        MaskOptions mask,
        InteractionOptions interaction,
        Map<String, WorldOptions> worlds,
        boolean debug
) {
    public record WorldOptions(boolean enabled, int surfaceLayers, String fillMaterial) {
    }

    public record MaskOptions(boolean hideLight, boolean filterBlockEntities, boolean filterBlockActions,
                              boolean filterEffects, boolean filterSounds, int maxChunkResendsPerTick,
                              int resendMinChangedBlocks) {
    }

    public record InteractionOptions(boolean guard, double reach) {
    }

    public WorldOptions world(String worldName) {
        WorldOptions options = worlds.get(worldName);
        if (options != null) {
            return options;
        }
        return new WorldOptions(defaultEnabled, surfaceLayers, fillMaterial);
    }
}