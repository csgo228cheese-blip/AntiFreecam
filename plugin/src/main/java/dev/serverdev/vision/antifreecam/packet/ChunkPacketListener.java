package dev.serverdev.vision.antifreecam.packet;

import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import dev.serverdev.vision.antifreecam.vision.PlayerVisionStates;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import org.bukkit.entity.Player;

import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Masks chunk columns right before they reach a player.
 */
public final class ChunkPacketListener implements PacketListener {
    private final AntiFreecamPlugin plugin;
    private final WorldCache worlds;
    private final PlayerVisionStates visions;
    private final Logger logger;
    private final AtomicLong seen = new AtomicLong();
    private final AtomicLong masked = new AtomicLong();
    private final AtomicLong maskNanos = new AtomicLong();
    private final AtomicLong maskCalls = new AtomicLong();

    public ChunkPacketListener(AntiFreecamPlugin plugin, WorldCache worlds, PlayerVisionStates visions) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.visions = visions;
        this.logger = plugin.getLogger();
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (PacketGuard.SELF_SEND.get() || !plugin.config().enabled()) {
            return;
        }
        if (event.getPacketType() != PacketType.Play.Server.CHUNK_DATA) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || player.getGameMode() == org.bukkit.GameMode.SPECTATOR || !worlds.isEnabled(player.getWorld())) {
            return;
        }
        if (player.hasPermission("antifreecam.bypass")) {
            return;
        }
        WrapperPlayServerChunkData wrapper = new WrapperPlayServerChunkData(event);
        Column column = wrapper.getColumn();
        LightData light = wrapper.getLightData();
        if (column == null) {
            return;
        }
        visions.markDirty(player.getUniqueId());
        long maskStart = System.nanoTime();
        PlayerVisionStates.MaskedColumn maskedColumn = visions.maskFor(player, column, light);
        maskNanos.addAndGet(System.nanoTime() - maskStart);
        maskCalls.incrementAndGet();
        boolean changed = maskedColumn.column() != column;
        wrapper.setColumn(maskedColumn.column());
        if (maskedColumn.light() != light) {
            wrapper.setLightData(maskedColumn.light());
            changed = true;
        }
        if (changed) {
            masked.incrementAndGet();
            event.markForReEncode(true);
        }
        long count = seen.incrementAndGet();
        if (plugin.debug() && count <= 10) {
            logger.info("CHUNK player=" + player.getName() + " chunk=" + column.getX() + "," + column.getZ()
                    + " changed=" + changed + " light=" + (light != null));
        }
    }

    public long seen() {
        return seen.get();
    }

    public long masked() {
        return masked.get();
    }

    public long maskCalls() {
        return maskCalls.get();
    }

    public double averageMaskMillis() {
        long calls = maskCalls.get();
        return calls == 0 ? 0.0 : maskNanos.get() / 1_000_000.0 / calls;
    }
}

