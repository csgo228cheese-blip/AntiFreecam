package dev.serverdev.vision.antifreecam.vision;

import dev.serverdev.vision.antifreecam.world.WorldCache;
import dev.serverdev.vision.core.api.VisionService;
import dev.serverdev.vision.core.world.ChunkData;
import dev.serverdev.vision.core.world.WorldData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class VisionServiceProvider implements VisionService {
    private final WorldCache worlds;
    private final PlayerVisionStates visions;

    public VisionServiceProvider(WorldCache worlds, PlayerVisionStates visions) {
        this.worlds = worlds;
        this.visions = visions;
    }

    @Override
    public boolean isBlockVisible(UUID playerId, UUID worldId, int x, int y, int z) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.getWorld().getUID().equals(worldId)) {
            return false;
        }
        return visions.isBlockVisible(player, x, y, z);
    }

    @Override
    public boolean hasLineOfSight(UUID playerId, UUID worldId, double startX, double startY, double startZ,
                                  double endX, double endY, double endZ) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null && player.getWorld().getUID().equals(worldId)) {
            return visions.hasLineOfSight(player, startX, startY, startZ, endX, endY, endZ);
        }
        WorldData data = worlds.world(worldId);
        return data != null && visions.engine().hasLineOfSight(data, startX, startY, startZ, endX, endY, endZ);
    }

    @Override
    public int surfaceY(UUID worldId, int x, int z) {
        WorldData data = worlds.world(worldId);
        if (data == null) {
            return Integer.MIN_VALUE;
        }
        ChunkData chunk = data.chunkAt(x, z);
        return chunk == null ? Integer.MIN_VALUE : chunk.surfaceY(x, z);
    }
}