package dev.serverdev.vision.antifreecam.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Messages {
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final YamlConfiguration yaml;
    private final String prefix;

    private Messages(YamlConfiguration yaml) {
        this.yaml = yaml;
        this.prefix = yaml.getString("prefix", "");
    }

    public static Messages load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        return new Messages(YamlConfiguration.loadConfiguration(file));
    }

    public Component component(String key, Map<String, String> placeholders) {
        String raw = yaml.getString(key);
        if (raw == null) {
            return Component.text(key);
        }
        return miniMessage.deserialize(raw, resolvers(placeholders));
    }

    public List<Component> components(String key, Map<String, String> placeholders) {
        List<String> lines = yaml.getStringList(key);
        List<Component> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(miniMessage.deserialize(line, resolvers(placeholders)));
        }
        return result;
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(prefixComponent().append(component(key, placeholders)));
    }

    public void sendList(CommandSender sender, String key, Map<String, String> placeholders) {
        Component prefixComponent = prefixComponent();
        for (Component line : components(key, placeholders)) {
            sender.sendMessage(prefixComponent.append(line));
        }
    }

    private Component prefixComponent() {
        return prefix.isEmpty() ? Component.empty() : miniMessage.deserialize(prefix);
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