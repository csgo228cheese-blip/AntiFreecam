package dev.serverdev.vision.antifreecam.packet;

import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import dev.serverdev.vision.antifreecam.api.PlayerFreecamAttemptEvent;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/**
 * Rejects remote interaction with masked blocks. Legitimate mining targets a
 * visible block and is therefore never affected.
 */
public final class InteractionGuard implements PacketListener {
    private final AntiFreecamPlugin plugin;

    public InteractionGuard(AntiFreecamPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PluginConfig config = plugin.config();
        if (!config.enabled() || !config.interaction().guard()) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || !plugin.layer().enabled(player.getWorld())) {
            return;
        }
        if (player.hasPermission("antifreecam.bypass")) {
            return;
        }
        var type = event.getPacketType();
        Vector3i pos;
        PlayerFreecamAttemptEvent.Action action;
        if (type == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging wrapper = new WrapperPlayClientPlayerDigging(event);
            DiggingAction digging = wrapper.getAction();
            if (digging != DiggingAction.START_DIGGING && digging != DiggingAction.FINISHED_DIGGING) {
                return;
            }
            pos = wrapper.getBlockPosition();
            action = PlayerFreecamAttemptEvent.Action.BREAK;
        } else if (type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            WrapperPlayClientPlayerBlockPlacement wrapper = new WrapperPlayClientPlayerBlockPlacement(event);
            if (wrapper.getBlockPosition() == null) {
                return;
            }
            pos = wrapper.getBlockPosition();
            action = PlayerFreecamAttemptEvent.Action.PLACE;
        } else {
            return;
        }
        if (plugin.structures() != null
                && plugin.structures().isExempt(player.getWorld(), pos.getX(), pos.getY(), pos.getZ())) {
            return;
        }
        int surfaceLayers = plugin.layer().surfaceLayers(player.getWorld());
        if (!plugin.core().isHidden(player, pos.getX(), pos.getY(), pos.getZ(), surfaceLayers)) {
            return;
        }
        Location eye = player.getEyeLocation();
        double dx = pos.getX() + 0.5 - eye.getX();
        double dy = pos.getY() + 0.5 - eye.getY();
        double dz = pos.getZ() + 0.5 - eye.getZ();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= config.interaction().reach()) {
            return;
        }
        event.setCancelled(true);
        int bx = pos.getX();
        int by = pos.getY();
        int bz = pos.getZ();
        plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> {
            Player online = Bukkit.getPlayer(player.getUniqueId());
            if (online == null || !online.isOnline()) {
                return;
            }
            Block block = online.getWorld().getBlockAt(bx, by, bz);
            Bukkit.getPluginManager().callEvent(new PlayerFreecamAttemptEvent(online, block, action, distance));
        });
    }
}