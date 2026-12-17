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
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.vision.PlayerVisionStates;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Filters block-level packets for blocks that are currently masked for the
 * receiving player and keeps the terrain cache in sync with the real world.
 */
public final class BlockPacketListener implements PacketListener {
    private final PluginConfig config;
    private final WorldCache worlds;
    private final PlayerVisionStates visions;

    public BlockPacketListener(PluginConfig config, WorldCache worlds, PlayerVisionStates visions) {
        this.config = config;
        this.worlds = worlds;
        this.visions = visions;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (PacketGuard.SELF_SEND.get() || !config.enabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || player.getGameMode() == org.bukkit.GameMode.SPECTATOR || !worlds.isEnabled(player.getWorld())) {
            return;
        }
        if (player.hasPermission("antifreecam.bypass")) {
            return;
        }
        World world = player.getWorld();
        var type = event.getPacketType();
        if (type == PacketType.Play.Server.BLOCK_CHANGE) {
            handleBlockChange(event, player, world);
        } else if (type == PacketType.Play.Server.MULTI_BLOCK_CHANGE) {
            handleMultiBlockChange(event, player, world);
        } else if (type == PacketType.Play.Server.BLOCK_ENTITY_DATA && config.mask().filterBlockEntities()) {
            handleBlockEntityData(event, player);
        } else if (type == PacketType.Play.Server.BLOCK_ACTION && config.mask().filterBlockActions()) {
            handleBlockAction(event, player);
        } else if (type == PacketType.Play.Server.BLOCK_BREAK_ANIMATION && config.mask().filterBlockEntities()) {
            handleBlockBreakAnimation(event, player);
        }
    }

    private void handleBlockChange(PacketSendEvent event, Player player, World world) {
        WrapperPlayServerBlockChange wrapper = new WrapperPlayServerBlockChange(event);
        Vector3i pos = wrapper.getBlockPosition();
        int oldFlags = worlds.flags(world, pos.getX(), pos.getY(), pos.getZ());
        worlds.applyBlockChange(world, pos.getX(), pos.getY(), pos.getZ(), wrapper.getBlockId());
        int newFlags = worlds.flags(world, pos.getX(), pos.getY(), pos.getZ());
        if (((oldFlags ^ newFlags) & dev.serverdev.vision.core.block.BlockFlags.OCCLUDING) != 0) {
            visions.onBlockChanged(world, pos.getX(), pos.getY(), pos.getZ());
        }
        if (visions.isHidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleMultiBlockChange(PacketSendEvent event, Player player, World world) {
        WrapperPlayServerMultiBlockChange wrapper = new WrapperPlayServerMultiBlockChange(event);
        WrapperPlayServerMultiBlockChange.EncodedBlock[] blocks = wrapper.getBlocks();
        if (blocks == null || blocks.length == 0) {
            return;
        }
        List<WrapperPlayServerMultiBlockChange.EncodedBlock> kept = new ArrayList<>(blocks.length);
        int changedX = 0;
        int changedY = 0;
        int changedZ = 0;
        boolean occlusionChanged = false;
        for (WrapperPlayServerMultiBlockChange.EncodedBlock block : blocks) {
            int oldFlags = worlds.flags(world, block.getX(), block.getY(), block.getZ());
            worlds.applyBlockChange(world, block.getX(), block.getY(), block.getZ(), block.getBlockId());
            int newFlags = worlds.flags(world, block.getX(), block.getY(), block.getZ());
            if (((oldFlags ^ newFlags) & dev.serverdev.vision.core.block.BlockFlags.OCCLUDING) != 0) {
                occlusionChanged = true;
                changedX = block.getX();
                changedY = block.getY();
                changedZ = block.getZ();
            }
            if (!visions.isHidden(player, block.getX(), block.getY(), block.getZ())) {
                kept.add(block);
            }
        }
        if (kept.isEmpty()) {
            event.setCancelled(true);
            if (occlusionChanged) {
                visions.onBlockChanged(world, changedX, changedY, changedZ);
            }
            return;
        }
        if (kept.size() != blocks.length) {
            wrapper.setBlocks(kept.toArray(new WrapperPlayServerMultiBlockChange.EncodedBlock[0]));
            event.markForReEncode(true);
        }
        if (occlusionChanged) {
            visions.onBlockChanged(world, changedX, changedY, changedZ);
        }
    }

    private void handleBlockEntityData(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockEntityData wrapper = new WrapperPlayServerBlockEntityData(event);
        Vector3i pos = wrapper.getPosition();
        if (visions.isHidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleBlockAction(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockAction wrapper = new WrapperPlayServerBlockAction(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (visions.isHidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }

    private void handleBlockBreakAnimation(PacketSendEvent event, Player player) {
        WrapperPlayServerBlockBreakAnimation wrapper = new WrapperPlayServerBlockBreakAnimation(event);
        Vector3i pos = wrapper.getBlockPosition();
        if (visions.isHidden(player, pos.getX(), pos.getY(), pos.getZ())) {
            event.setCancelled(true);
        }
    }
}

