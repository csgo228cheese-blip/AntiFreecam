package dev.serverdev.vision.antifreecam.mask;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import dev.serverdev.vision.anticore.api.ChunkMaskLayer;
import dev.serverdev.vision.anticore.api.MaskedChunk;
import dev.serverdev.vision.antifreecam.config.BlockStateResolver;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.packet.LightMasker;
import dev.serverdev.vision.core.mask.ChunkMasker;
import dev.serverdev.vision.core.mask.MaskSettings;
import dev.serverdev.vision.core.visibility.PlayerVisibility;
import dev.serverdev.vision.core.world.ChunkData;
import dev.serverdev.vision.core.world.WorldData;

import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AntiFreecam's chunk layer: fills hidden terrain below the protected surface
 * band and blanks the light of fully hidden sections. The expensive masked
 * form of a column is player-independent for most chunks at a large view
 * distance, so it is built once and shared by every viewer.
 */
public final class TerrainMaskLayer implements ChunkMaskLayer {
    private static final class Base {
        volatile Column column;
        volatile ChunkData sourceData;
        volatile LightData light;
        volatile int layers = -1;
        volatile int fill = Integer.MIN_VALUE;
        volatile boolean hideLight;
        volatile long sourceVersion = -1L;
        volatile StructureIndex.Volumes volumes;

        Column get(TerrainMaskLayer owner, ChunkData data, Column original, LightData originalLight,
                   MaskSettings settings, boolean maskLight, StructureIndex.Volumes currentVolumes) {
            Column result = column;
            long version = data.version();
            if (result != null && sourceData == data && sourceVersion == version
                    && layers == settings.surfaceLayers() && fill == settings.fillStateId()
                    && hideLight == maskLight && volumes == currentVolumes) {
                return result;
            }
            synchronized (this) {
                if (column == null || sourceData != data || sourceVersion != version
                        || layers != settings.surfaceLayers() || fill != settings.fillStateId()
                        || hideLight != maskLight || volumes != currentVolumes) {
                    Column masked = ChunkMasker.mask(original, data, null, settings, owner.version);
                    LightData maskedLight = maskLight && originalLight != null
                            ? LightMasker.mask(originalLight, data, null, settings) : originalLight;
                    light = maskedLight;
                    sourceData = data;
                    layers = settings.surfaceLayers();
                    fill = settings.fillStateId();
                    hideLight = maskLight;
                    volumes = currentVolumes;
                    sourceVersion = version;
                    column = masked;
                    owner.baseBuilds.increment();
                }
                return column;
            }
        }
    }

    private final ClientVersion version;
    private final BlockStateResolver fillResolver;
    private final StructureIndex structures;
    private volatile PluginConfig config;
    private final Map<UUID, Map<Long, Base>> bases = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.LongAdder baseBuilds = new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder maskedColumns = new java.util.concurrent.atomic.LongAdder();

    public TerrainMaskLayer(PluginConfig config, ClientVersion version, BlockStateResolver fillResolver,
                            StructureIndex structures) {
        this.config = config;
        this.version = version;
        this.fillResolver = fillResolver;
        this.structures = structures;
    }

    public void reload(PluginConfig newConfig) {
        this.config = newConfig;
        bases.clear();
    }

    @Override
    public int order() {
        return 200;
    }

    @Override
    public boolean enabled(World world) {
        PluginConfig current = config;
        return current.enabled() && current.world(world.getName()).enabled();
    }

    public int surfaceLayers(World world) {
        return config.world(world.getName()).surfaceLayers();
    }

    public MaskSettings settings(World world) {
        PluginConfig current = config;
        PluginConfig.WorldOptions options = current.world(world.getName());
        int fill = fillResolver.resolve(options.fillMaterial());
        return new MaskSettings(options.surfaceLayers(), fill, current.mask().filterBlockEntities());
    }

    @Override
    public MaskedChunk mask(Player player, ChunkData data, Column column, LightData light,
                            PlayerVisibility visibility) {
        World world = player.getWorld();
        if (!enabled(world) || player.hasPermission("antifreecam.bypass")) {
            return new MaskedChunk(column, light);
        }
        StructureIndex.Volumes volumes = structures == null ? null
                : structures.volumes(world, data.chunkX(), data.chunkZ());
        MaskSettings settings = settings(world);
        if (volumes != null && !volumes.isEmpty()) {
            settings = settings.withExempt(volumes);
        } else {
            volumes = null;
        }
        boolean maskLight = config.mask().hideLight() && volumes == null;
        Base base = bases.computeIfAbsent(world.getUID(), id -> new ConcurrentHashMap<>())
                .computeIfAbsent(WorldData.chunkKey(data.chunkX(), data.chunkZ()), key -> new Base());
        Column baseColumn = base.get(this, data, column, light, settings, maskLight, volumes);
        // Spectators use the same line-of-sight volume as players: flying
        // inside a wall still reveals nothing, and switching game mode no
        // longer leaves a half-masked chunk set behind.
        PlayerVisibility maskVisibility = visibility;
        if (maskVisibility == null || !maskVisibility.hasVisibilityInChunk(data.chunkX(), data.chunkZ())) {
            // Even without a reveal volume the protected surface band must come
            // from the incoming column: AntiXray may have hidden ores there.
            // When the pipeline still uses the real section array, the
            // cached base already contains its protected surface. A prior
            // per-player layer (e.g. AntiXray) requires the full overlay.
            Column preserved = column.getChunks() == data.sections() ? baseColumn
                    : ChunkMasker.reveal(baseColumn, column, data, null, settings, version);
            return new MaskedChunk(preserved, light == null ? null : (maskLight ? base.light : light));
        }
        Column revealed = ChunkMasker.reveal(baseColumn, column, data, maskVisibility, settings, version);
        LightData maskedLight = light;
        if (maskLight && light != null) {
            maskedLight = LightMasker.mask(light, data, maskVisibility, settings);
        }
        maskedColumns.increment();
        return new MaskedChunk(revealed, maskedLight);
    }

    @Override
    public void onBlockChange(World world, int x, int y, int z) {
        removeBase(world, x, z);
    }

    @Override
    public void onBlockChange(World world, int x, int y, int z, ChunkData.BlockUpdate update) {
        int layers = surfaceLayers(world);
        int minSurface = Math.min(update.oldSurfaceY(), update.newSurfaceY());
        // Hidden blocks are replaced by the section fill material, so their
        // state is irrelevant to the shared base. Only a surface move or a
        // change inside the protected band can alter the base column.
        if (update.oldSurfaceY() == update.newSurfaceY() && y < minSurface - layers) {
            return;
        }
        removeBase(world, x, z);
    }

    private void removeBase(World world, int x, int z) {
        Map<Long, Base> worldBases = bases.get(world.getUID());
        if (worldBases != null) {
            worldBases.remove(WorldData.chunkKey(x >> 4, z >> 4));
        }
    }

    /** Drops a cached masked base, for example after the structure index changed. */
    public void invalidateChunk(World world, int chunkX, int chunkZ) {
        Map<Long, Base> worldBases = bases.get(world.getUID());
        if (worldBases != null) {
            worldBases.remove(WorldData.chunkKey(chunkX, chunkZ));
        }
    }

    @Override
    public void onChunkUnload(World world, int chunkX, int chunkZ) {
        Map<Long, Base> worldBases = bases.get(world.getUID());
        if (worldBases != null) {
            worldBases.remove(WorldData.chunkKey(chunkX, chunkZ));
        }
    }

    @Override
    public void onWorldUnload(World world) {
        bases.remove(world.getUID());
    }

    public long baseBuilds() {
        return baseBuilds.sum();
    }

    public long playerMasks() {
        return maskedColumns.sum();
    }

    public long cachedBases() {
        long total = 0;
        for (Map<Long, Base> map : bases.values()) {
            total += map.size();
        }
        return total;
    }
}