package dev.serverdev.vision.antifreecam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

public final class ConfigLoader {
    /** Surface structures shown to clients in full by default. */
    private static final List<String> DEFAULT_EXEMPT_STRUCTURES = List.of(
            "minecraft:mansion",
            "minecraft:pillager_outpost",
            "minecraft:village_plains",
            "minecraft:village_desert",
            "minecraft:village_savanna",
            "minecraft:village_snowy",
            "minecraft:village_taiga",
            "minecraft:desert_pyramid",
            "minecraft:jungle_pyramid",
            "minecraft:swamp_hut",
            "minecraft:igloo",
            "minecraft:shipwreck",
            "minecraft:shipwreck_beached",
            "minecraft:ocean_ruin_cold",
            "minecraft:ocean_ruin_warm",
            "minecraft:monument",
            "minecraft:ruined_portal",
            "minecraft:ruined_portal_desert",
            "minecraft:ruined_portal_jungle",
            "minecraft:ruined_portal_mountain",
            "minecraft:ruined_portal_swamp",
            "minecraft:ruined_portal_ocean",
            "minecraft:trail_ruins",
            "minecraft:end_city"
    );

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

        boolean exemptStructures = yaml.getBoolean("structures.exempt-enabled", true);
        List<String> configuredStructures = yaml.contains("structures.exempt")
                ? yaml.getStringList("structures.exempt") : DEFAULT_EXEMPT_STRUCTURES;
        Set<String> exemptKeys = new LinkedHashSet<>();
        for (String raw : configuredStructures) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String key = raw.trim().toLowerCase(Locale.ROOT);
            if (key.equals("*") || key.contains(":")) {
                exemptKeys.add(key);
            } else {
                exemptKeys.add("minecraft:" + key);
            }
        }
        PluginConfig.StructureOptions structures = new PluginConfig.StructureOptions(
                exemptStructures, Set.copyOf(exemptKeys));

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
                structures,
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