package dev.serverdev.vision.antifreecam.config;

import dev.serverdev.vision.core.visibility.VisibilitySettings;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

public final class ConfigLoader {
    private ConfigLoader() {
    }

    public static PluginConfig load(JavaPlugin plugin, Logger logger) {
        File file = new File(plugin.getDataFolder(), "config.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        int version = yaml.getInt("config-version", 1);
        if (version != 1) {
            logger.warning("Unknown config-version " + version + "; loading with v1 semantics");
        }

        boolean enabled = yaml.getBoolean("enabled", true);
        boolean defaultEnabled = yaml.getBoolean("default-enabled", true);
        int surfaceLayers = clamp(yaml.getInt("surface-layers", 5), 0, 32, logger, "surface-layers");
        String fillMaterial = yaml.getString("fill-material", "AUTO");

        VisibilitySettings visibility = new VisibilitySettings(
                clamp(yaml.getDouble("visibility.reveal-radius", 40.0), 8.0, 128.0, logger, "visibility.reveal-radius"),
                clamp(yaml.getDouble("visibility.near-radius", 6.0), 1.0, 32.0, logger, "visibility.near-radius"),
                clamp(yaml.getDouble("visibility.dilation-radius", 16.0), 2.0, 64.0, logger, "visibility.dilation-radius"),
                clamp(yaml.getInt("visibility.ray-count", 512), 16, 4096, logger, "visibility.ray-count"),
                surfaceLayers,
                clamp(yaml.getLong("visibility.max-millis-per-tick", 4L), 1L, 20L, logger, "visibility.max-millis-per-tick")
        );

        PluginConfig.MaskOptions mask = new PluginConfig.MaskOptions(
                yaml.getBoolean("masking.hide-light", true),
                yaml.getBoolean("masking.filter-block-entities", true),
                yaml.getBoolean("masking.filter-block-actions", true),
                yaml.getBoolean("masking.filter-effects", true),
                yaml.getBoolean("masking.filter-sounds", true),
                clamp(yaml.getInt("masking.max-chunk-resends-per-tick", 4), 1, 32, logger, "masking.max-chunk-resends-per-tick"),
                clamp(yaml.getInt("masking.resend-min-changed-blocks", 24), 1, 4096, logger, "masking.resend-min-changed-blocks")
        );

        PluginConfig.InteractionOptions interaction = new PluginConfig.InteractionOptions(
                yaml.getBoolean("interaction.guard", true),
                clamp(yaml.getDouble("interaction.reach", 6.0), 3.0, 8.0, logger, "interaction.reach")
        );

        Map<String, PluginConfig.WorldOptions> worlds = new HashMap<>();
        ConfigurationSection worldSection = yaml.getConfigurationSection("worlds");
        if (worldSection != null) {
            for (String worldName : worldSection.getKeys(false)) {
                ConfigurationSection section = worldSection.getConfigurationSection(worldName);
                if (section == null) {
                    logger.warning("worlds." + worldName + " is not a section; ignored");
                    continue;
                }
                worlds.put(worldName, new PluginConfig.WorldOptions(
                        section.getBoolean("enabled", defaultEnabled),
                        clamp(section.getInt("surface-layers", surfaceLayers), 0, 32, logger, "worlds." + worldName + ".surface-layers"),
                        section.getString("fill-material", fillMaterial)
                ));
            }
        }

        return new PluginConfig(
                version,
                enabled,
                defaultEnabled,
                surfaceLayers,
                fillMaterial,
                visibility,
                clamp(yaml.getInt("visibility.update-interval-ticks", 4), 1, 40, logger, "visibility.update-interval-ticks"),
                clamp(yaml.getDouble("visibility.movement-threshold", 2.0), 0.0, 32.0, logger, "visibility.movement-threshold"),
                clamp(yaml.getLong("visibility.max-millis-per-tick", 4L), 1L, 20L, logger, "visibility.max-millis-per-tick"),
                mask,
                interaction,
                Map.copyOf(worlds),
                yaml.getBoolean("debug", false)
        );
    }

    private static int clamp(int value, int min, int max, Logger logger, String key) {
        if (value < min || value > max) {
            logger.warning(key + "=" + value + " is outside " + min + ".." + max + "; clamped");
        }
        return Math.max(min, Math.min(max, value));
    }

    private static long clamp(long value, long min, long max, Logger logger, String key) {
        if (value < min || value > max) {
            logger.warning(key + "=" + value + " is outside " + min + ".." + max + "; clamped");
        }
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max, Logger logger, String key) {
        if (value < min || value > max) {
            logger.warning(key + "=" + value + " is outside " + min + ".." + max + "; clamped");
        }
        return Math.max(min, Math.min(max, value));
    }
}
