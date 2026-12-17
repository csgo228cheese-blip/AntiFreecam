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
                plugin.messages().send(sender, "command.status.line", Map.of("key", "enabled", "value", Boolean.toString(plugin.config().enabled())));
                plugin.messages().send(sender, "command.status.line", Map.of("key", "worlds", "value", Integer.toString(plugin.worlds().worldCount())));
                plugin.messages().send(sender, "command.status.line", Map.of("key", "tracked players", "value", Integer.toString(plugin.visions().trackedPlayers())));
                plugin.messages().send(sender, "command.status.line", Map.of("key", "computes", "value", Long.toString(plugin.visions().computeCount())));
                plugin.messages().send(sender, "command.status.line", Map.of("key", "avg compute ms", "value", String.format("%.3f", plugin.visions().averageComputeMillis())));
                plugin.messages().send(sender, "command.status.line", Map.of("key", "debug", "value", Boolean.toString(plugin.debug())));
                if (plugin.chunkListener() != null) {
                    plugin.messages().send(sender, "command.status.line", Map.of("key", "chunks seen", "value", Long.toString(plugin.chunkListener().seen())));
                    plugin.messages().send(sender, "command.status.line", Map.of("key", "chunks masked", "value", Long.toString(plugin.chunkListener().masked())));
        plugin.messages().send(sender, "command.status.line", Map.of("key", "last compute", "value", plugin.visions().engine().lastTiming()));
        plugin.messages().send(sender, "command.status.line", Map.of("key", "chunk mask avg ms", "value", String.format("%.3f", plugin.chunkListener().averageMaskMillis())));
        plugin.messages().send(sender, "command.status.line", Map.of("key", "resends", "value", Long.toString(plugin.visions().resendCount()) + " avg " + String.format("%.3f", plugin.visions().averageResendMillis()) + "ms"));
        plugin.messages().send(sender, "command.status.line", Map.of("key", "reasons", "value", plugin.visions().computeReasons()));
                }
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
                int surface = plugin.visions().surfaceY(player.getWorld(), x, z);
                boolean hidden = plugin.visions().isHidden(player, x, y, z);
                plugin.messages().send(sender, "command.block.header", Map.of());
                plugin.messages().send(sender, "command.block.position", Map.of("x", Integer.toString(x), "y", Integer.toString(y), "z", Integer.toString(z)));
                plugin.messages().send(sender, "command.block.surface", Map.of("surface", Integer.toString(surface)));
                plugin.messages().send(sender, "command.block.state", Map.of("visible", Boolean.toString(!hidden)));
                plugin.messages().send(sender, "command.block.hidden", Map.of("hidden", Boolean.toString(hidden)));
            }
            default -> plugin.messages().send(sender, "command.unknown", Map.of());
        }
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


