package dev.serverdev.vision.antifreecam.world;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import dev.serverdev.vision.antifreecam.config.BlockStateResolver;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.core.block.BlockClassifier;
import dev.serverdev.vision.core.mask.MaskSettings;
import dev.serverdev.vision.core.world.ChunkData;
import dev.serverdev.vision.core.world.WorldData;
import org.bukkit.World;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns per-world terrain metadata. The first received column of a chunk is the
 * authoritative real snapshot; later (already masked) columns are ignored.
 */
public final class WorldCache {
    public record CachedColumn(Column column, LightData light, long cachedAt) {
    }

    private final PluginConfig config;
    private final BlockClassifier classifier;
    private final BlockStateResolver fillResolver;
    private final int fallbackFillState;
    private final Map<UUID, WorldData> worlds = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Long, CachedColumn>> columns = new ConcurrentHashMap<>();

    public WorldCache(PluginConfig config, ClientVersion version, BlockStateResolver fillResolver) {
        this.config = config;
        this.classifier = new BlockClassifier(version);
        this.fillResolver = fillResolver;
        int stone = fillResolver.resolve("STONE");
        this.fallbackFillState = stone > 0 ? stone : 1;
    }

    public WorldData world(org.bukkit.World world) {
        return worlds.computeIfAbsent(world.getUID(), id -> {
            PluginConfig.WorldOptions options = config.world(world.getName());
            int explicit = fillResolver.resolve(options.fillMaterial());
            int defaultFill = explicit > 0 ? explicit : fallbackFillState;
            return new WorldData(id, world.getName(), world.getMinHeight(), world.getMaxHeight(),
                    classifier, defaultFill);
        });
    }

    public WorldData world(UUID worldId) {
        return worlds.get(worldId);
    }

    public ChunkData cacheColumn(World world, Column column, LightData light) {
        WorldData data = world(world);
        long key = WorldData.chunkKey(column.getX(), column.getZ());
        Map<Long, CachedColumn> worldColumns = columns.computeIfAbsent(world.getUID(), id -> new ConcurrentHashMap<>());
        ChunkData created = new ChunkData(column.getX(), column.getZ(), data.minSectionY(), data.sectionCount(),
                column.getChunks().clone(), classifier, data.defaultFillStateId());
        data.putChunk(created);
        worldColumns.put(key, new CachedColumn(column, light, System.currentTimeMillis()));
        return created;
    }

    public CachedColumn cachedColumn(World world, int chunkX, int chunkZ) {
        Map<Long, CachedColumn> worldColumns = columns.get(world.getUID());
        if (worldColumns == null) {
            return null;
        }
        return worldColumns.get(WorldData.chunkKey(chunkX, chunkZ));
    }

    public void removeChunk(World world, int chunkX, int chunkZ) {
        WorldData data = worlds.get(world.getUID());
        if (data != null) {
            data.removeChunk(chunkX, chunkZ);
        }
        Map<Long, CachedColumn> worldColumns = columns.get(world.getUID());
        if (worldColumns != null) {
            worldColumns.remove(WorldData.chunkKey(chunkX, chunkZ));
        }
    }

    public void removeWorld(World world) {
        worlds.remove(world.getUID());
        columns.remove(world.getUID());
    }

    public int worldCount() {
        return worlds.size();
    }

    public void clear() {
        worlds.clear();
        columns.clear();
    }

    public boolean isEnabled(World world) {
        return config.enabled() && config.world(world.getName()).enabled();
    }

    public MaskSettings maskSettings(World world) {
        PluginConfig.WorldOptions options = config.world(world.getName());
        int fill = fillResolver.resolve(options.fillMaterial());
        return new MaskSettings(options.surfaceLayers(), fill, config.mask().filterBlockEntities());
    }

    public void applyBlockChange(World world, int x, int y, int z, int stateId) {
        WorldData data = worlds.get(world.getUID());
        if (data != null) {
            data.applyBlockChange(x, y, z, stateId);
        }
    }

    public int flags(World world, int x, int y, int z) {
        WorldData data = worlds.get(world.getUID());
        return data == null ? dev.serverdev.vision.core.block.BlockFlags.AIR : data.flags(x, y, z);
    }

    public WorldData data(World world) {
        return worlds.get(world.getUID());
    }

}
