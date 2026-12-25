package dev.serverdev.vision.antifreecam.packet;

import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockBreakAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockEntityData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.Arrays;

/**
 * Filters block-level packets for blocks that are currently masked for the
 * receiving player. The shared terrain cache is updated by AntiCore before
 * this listener runs.
 */
public final class BlockPacketListener implements PacketListener {
    private final AntiFreecamPlugin plugin;
    private final RecentBlockEdits recentEdits;

    public BlockPacketListener(AntiFreecamPlugin plugin, RecentBlockEdits recentEdits) {
        this.plugin = plugin;
        this.recentEdits = recentEdits;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PluginConfig config = plugin.config();
        if (PacketGuard.SELF_SEND.get()
                || dev.serverdev.vision.anticore.packet.PacketGuard.SELF_SEND.get()
                || !config.enabled()) {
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
        if (type == PacketType.Play.Server.BLOCK_CHANGE) {
            handleBlockChange(event, player);
        } else if (type == PacketType.Play.Server.MULTI_BLOCK_CHANGE) {
            handleMultiBlockChange(event, player);
        } else if (type == PacketType.Play.Server.BLOCK_ENTITY_DATA && config.mask().filterBlockEntities()) {
            handleBlockEntityData(event, player);
        } else if (type == PacketType.Play.Server.BLOCK_ACTION && config.mask().filterBlockActions()) {
            handleBlockAction(event, player);
        } else if (type == PacketType.Play.Server.BLOCK_BREAK_ANIMATION && config.mask().filterBlockEntities()) {
            handleBlockBreakAnimation(event, player);
        }
    }

    private boolean hidden(Player player, int x, int y, int z) {
        World world = player.getWorld();
        if (plugin.structures() != null && plugin.structures().isExempt(world, x, y, z)) {
            return false;
        }
        int layers = plugin.layer().surfaceLayers(world);
        return plugin.core().isHidden(player, x, y, z, layers);
    }

    private void handleBlockChange(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockChange wrapper = new WrapperPlayServerBlockChange(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (hidden(player, pos.getX(), pos.getY(), pos.getZ())
                && !recentEdits.editorOf(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleMultiBlockChange(PacketSendEvent event, Player player) {
        WrapperPlayServerMultiBlockChange wrapper = new WrapperPlayServerMultiBlockChange(event);
        WrapperPlayServerMultiBlockChange.EncodedBlock[] blocks = wrapper.getBlocks();
        if (blocks == null || blocks.length == 0) {
            return;
        }
        // The common case is all-visible. Keep the original packet intact
        // and allocate only when a visible entry follows a filtered one.
        WrapperPlayServerMultiBlockChange.EncodedBlock[] filtered = null;
        int kept = 0;
        for (int i = 0; i < blocks.length; i++) {
            var block = blocks[i];
            if (hidden(player, block.getX(), block.getY(), block.getZ())
                    && !recentEdits.editorOf(player, block.getX(), block.getY(), block.getZ())) {
                continue;
            }
            if (kept != i) {
                if (filtered == null) filtered = Arrays.copyOf(blocks, blocks.length - 1);
                filtered[kept] = block;
            }
            kept++;
        }
        if (kept == 0) {
            event.setCancelled(true);
        } else if (kept < blocks.length) {
            wrapper.setBlocks(filtered == null ? Arrays.copyOf(blocks, kept)
                    : filtered.length == kept ? filtered : Arrays.copyOf(filtered, kept));
            event.markForReEncode(true);
        }
    }

    private void handleBlockEntityData(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockEntityData wrapper = new WrapperPlayServerBlockEntityData(event);
        Vector3i pos = wrapper.getPosition();
        if (hidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleBlockAction(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockAction wrapper = new WrapperPlayServerBlockAction(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (hidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleBlockBreakAnimation(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockBreakAnimation wrapper = new WrapperPlayServerBlockBreakAnimation(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (hidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }
}