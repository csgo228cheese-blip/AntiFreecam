package dev.serverdev.vision.antifreecam.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Messages {
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final YamlConfiguration english;
    private final YamlConfiguration russian;
    private final boolean playerLocale;
    private final boolean defaultRussian;

    private Messages(YamlConfiguration english, YamlConfiguration russian,
                     boolean playerLocale, boolean defaultRussian) {
        this.english = english;
        this.russian = russian;
        this.playerLocale = playerLocale;
        this.defaultRussian = defaultRussian;
    }

    public static Messages load(JavaPlugin plugin) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
                new File(plugin.getDataFolder(), "config.yml"));
        boolean playerLocale = config.getBoolean("player-locale", true);
        boolean defaultRussian = "ru_RU".equalsIgnoreCase(config.getString("language", "en_EN"));
        YamlConfiguration english = loadYaml(plugin, "messages.yml");
        YamlConfiguration russian = loadYaml(plugin, "messages_ru_RU.yml");
        russian.setDefaults(english);
        return new Messages(english, russian, playerLocale, defaultRussian);
    }

    private static YamlConfiguration loadYaml(JavaPlugin plugin, String resource) {
        File file = new File(plugin.getDataFolder(), resource);
        if (!file.exists()) {
            plugin.saveResource(resource, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try (var in = plugin.getResource(resource)) {
            if (in != null) {
                yaml.setDefaults(YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)));
            }
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("Could not load bundled " + resource + " defaults: " + e.getMessage());
        }
        return yaml;
    }

    private YamlConfiguration yamlFor(CommandSender sender) {
        if (playerLocale) {
            if (sender instanceof Player player && "ru".equalsIgnoreCase(player.locale().getLanguage())) {
                return russian;
            }
            return english;
        }
        return defaultRussian ? russian : english;
    }

    public Component component(String key, Map<String, String> placeholders) {
        return component(english, key, placeholders);
    }

    public Component component(CommandSender sender, String key, Map<String, String> placeholders) {
        return component(yamlFor(sender), key, placeholders);
    }

    private Component component(YamlConfiguration yaml, String key, Map<String, String> placeholders) {
        String raw = yaml.getString(key);
        return raw == null ? Component.text(key) : miniMessage.deserialize(raw, resolvers(placeholders));
    }

    public List<Component> components(String key, Map<String, String> placeholders) {
        return components(english, key, placeholders);
    }

    private List<Component> components(YamlConfiguration yaml, String key, Map<String, String> placeholders) {
        List<String> lines = yaml.getStringList(key);
        List<Component> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(miniMessage.deserialize(line, resolvers(placeholders)));
        }
        return result;
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        YamlConfiguration yaml = yamlFor(sender);
        String prefix = yaml.getString("prefix", "");
        Component head = prefix.isEmpty() ? Component.empty() : miniMessage.deserialize(prefix);
        sender.sendMessage(head.append(component(yaml, key, placeholders)));
    }

    public void sendList(CommandSender sender, String key, Map<String, String> placeholders) {
        YamlConfiguration yaml = yamlFor(sender);
        String prefix = yaml.getString("prefix", "");
        Component head = prefix.isEmpty() ? Component.empty() : miniMessage.deserialize(prefix);
        for (Component line : components(yaml, key, placeholders)) {
            sender.sendMessage(head.append(line));
        }
    }

    private static TagResolver[] resolvers(Map<String, String> placeholders) {
        if (placeholders == null || placeholders.isEmpty()) {
            return new TagResolver[0];
        }
        TagResolver[] resolvers = new TagResolver[placeholders.size()];
        int i = 0;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            resolvers[i++] = Placeholder.unparsed(entry.getKey(), entry.getValue());
        }
        return resolvers;
    }
}