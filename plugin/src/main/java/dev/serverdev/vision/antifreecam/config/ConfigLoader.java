package dev.serverdev.vision.antifreecam.config;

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

        PluginConfig.MaskOptions mask = new PluginConfig.MaskOptions(
                yaml.getBoolean("masking.hide-light", true),
                yaml.getBoolean("masking.filter-block-entities", true),
                yaml.getBoolean("masking.filter-block-actions", true),
                yaml.getBoolean("masking.filter-effects", true),
                yaml.getBoolean("masking.filter-sounds", true)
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

    private static double clamp(double value, double min, double max, Logger logger, String key) {
        if (value < min || value > max) {
            logger.warning(key + "=" + value + " is outside " + min + ".." + max + "; clamped");
        }
        return Math.max(min, Math.min(max, value));
    }
}