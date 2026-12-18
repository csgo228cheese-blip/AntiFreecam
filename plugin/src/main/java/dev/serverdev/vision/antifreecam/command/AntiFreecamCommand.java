package dev.serverdev.vision.antifreecam.command;

import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public final class AntiFreecamCommand implements BasicCommand {
    private final AntiFreecamPlugin plugin;

    public AntiFreecamCommand(AntiFreecamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        if (!sender.hasPermission("antifreecam.admin")) {
            plugin.messages().send(sender, "command.no-permission", Map.of());
            return;
        }
        if (args.length == 0) {
            plugin.messages().sendList(sender, "command.help", Map.of());
            return;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                long start = System.nanoTime();
                plugin.reloadPlugin();
                long millis = (System.nanoTime() - start) / 1_000_000L;
                plugin.messages().send(sender, "command.reloaded", Map.of("time", Long.toString(millis)));
            }
            case "status" -> {
                plugin.messages().send(sender, "command.status.header", Map.of());
                line(sender, "enabled", Boolean.toString(plugin.config().enabled()));
                line(sender, "surface layers", Integer.toString(plugin.config().surfaceLayers()));
                line(sender, "fill material", plugin.config().fillMaterial());
                line(sender, "cached base masks", Long.toString(plugin.layer().cachedBases()));
                line(sender, "base builds", Long.toString(plugin.layer().baseBuilds()));
                line(sender, "per-player masks", Long.toString(plugin.layer().playerMasks()));
                line(sender, "debug", Boolean.toString(plugin.debug()));
                plugin.messages().send(sender, "command.status.hint", Map.of());
            }
            case "debug" -> {
                boolean now = plugin.toggleDebug();
                plugin.messages().send(sender, now ? "command.debug-on" : "command.debug-off", Map.of());
            }
            case "block" -> {
                if (!(sender instanceof Player player)) {
                    plugin.messages().send(sender, "command.player-only", Map.of());
                    return;
                }
                Block target = player.getTargetBlockExact(8);
                if (target == null) {
                    plugin.messages().send(sender, "command.block.header", Map.of());
                    plugin.messages().send(sender, "command.block.position", Map.of("x", "?", "y", "?", "z", "?"));
                    return;
                }
                int x = target.getX();
                int y = target.getY();
                int z = target.getZ();
                int surface = plugin.core().surfaceY(player.getWorld(), x, z);
                int layers = plugin.layer().surfaceLayers(player.getWorld());
                boolean hidden = plugin.core().isHidden(player, x, y, z, layers);
                plugin.messages().send(sender, "command.block.header", Map.of());
                plugin.messages().send(sender, "command.block.position", Map.of("x", Integer.toString(x), "y", Integer.toString(y), "z", Integer.toString(z)));
                plugin.messages().send(sender, "command.block.surface", Map.of("surface", Integer.toString(surface)));
                plugin.messages().send(sender, "command.block.state", Map.of("visible", Boolean.toString(!hidden)));
                plugin.messages().send(sender, "command.block.hidden", Map.of("hidden", Boolean.toString(hidden)));
            }
            default -> plugin.messages().send(sender, "command.unknown", Map.of());
        }
    }

    private void line(CommandSender sender, String key, String value) {
        plugin.messages().send(sender, "command.status.line", Map.of("key", key, "value", value));
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase();
            return List.of("reload", "status", "debug", "block", "help").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        return List.of();
    }

    @Override
    public String permission() {
        return "antifreecam.admin";
    }
}