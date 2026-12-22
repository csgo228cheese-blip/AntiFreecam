package dev.serverdev.vision.antifreecam.mask;

import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.core.mask.MaskSettings;
import dev.serverdev.vision.core.world.WorldData;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Index of generated structures that AntiFreecam must leave completely real.
 * Built on the main thread from {@link Chunk#getStructures()} and read
 * lock-free from the chunk mask path.
 */
public final class StructureIndex {
    /** Immutable bounding boxes of exempt structures intersecting one chunk. */
    public static final class Volumes implements MaskSettings.Exempt {
        private final int[] minX;
        private final int[] minY;
        private final int[] minZ;
        private final int[] maxX;
        private final int[] maxY;
        private final int[] maxZ;
        private final int size;

        Volumes(List<int[]> boxes) {
            this.size = boxes.size();
            this.minX = new int[size];
            this.minY = new int[size];
            this.minZ = new int[size];
            this.maxX = new int[size];
            this.maxY = new int[size];
            this.maxZ = new int[size];
            for (int i = 0; i < size; i++) {
                int[] box = boxes.get(i);
                minX[i] = box[0];
                minY[i] = box[1];
                minZ[i] = box[2];
                maxX[i] = box[3];
                maxY[i] = box[4];
                maxZ[i] = box[5];
            }
        }

        @Override
        public boolean contains(int x, int y, int z) {
            for (int i = 0; i < size; i++) {
                if (x >= minX[i] && x <= maxX[i] && y >= minY[i] && y <= maxY[i]
                        && z >= minZ[i] && z <= maxZ[i]) {
                    return true;
                }
            }
            return false;
        }

        public boolean isEmpty() {
            return size == 0;
        }
    }

    private final Logger logger;
    private volatile boolean enabled;
    private volatile Set<String> exemptKeys = Set.of();
    private final Map<UUID, Map<Long, Volumes>> worlds = new ConcurrentHashMap<>();
    private final Map<UUID, Long> versions = new ConcurrentHashMap<>();

    public StructureIndex(Logger logger) {
        this.logger = logger;
    }

    public void configure(PluginConfig config) {
        PluginConfig.StructureOptions options = config.structures();
        this.enabled = options.exemptEnabled() && !options.exempt().isEmpty();
        this.exemptKeys = Set.copyOf(options.exempt());
    }

    /** Rebuilds the index for one loaded chunk; must run on the server thread. */
    public void refreshChunk(World world, Chunk chunk) {
        if (!enabled) {
            removeChunk(world, chunk.getX(), chunk.getZ());
            return;
        }
        Collection<GeneratedStructure> generated;
        try {
            generated = chunk.getStructures();
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Could not read structures of chunk "
                    + chunk.getX() + "," + chunk.getZ() + " in " + world.getName(), ex);
            return;
        }
        List<int[]> boxes = new ArrayList<>();
        for (GeneratedStructure structure : generated) {
            Structure type = structure.getStructure();
            String key = type == null || type.getKey() == null ? "" : type.getKey().toString();
            if (!matches(key)) {
                continue;
            }
            BoundingBox box = structure.getBoundingBox();
            boxes.add(new int[]{
                    (int) Math.floor(box.getMinX()),
                    (int) Math.floor(box.getMinY()),
                    (int) Math.floor(box.getMinZ()),
                    (int) Math.ceil(box.getMaxX()),
                    (int) Math.ceil(box.getMaxY()),
                    (int) Math.ceil(box.getMaxZ())
            });
        }
        long chunkKey = WorldData.chunkKey(chunk.getX(), chunk.getZ());
        Map<Long, Volumes> worldMap = worlds.computeIfAbsent(world.getUID(), id -> new ConcurrentHashMap<>());
        if (boxes.isEmpty()) {
            if (worldMap.remove(chunkKey) != null) {
                bumped(world);
            }
            return;
        }
        Volumes next = new Volumes(boxes);
        Volumes previous = worldMap.put(chunkKey, next);
        if (previous == null || !sameBoxes(previous, next)) {
            bumped(world);
        }
    }

    public void removeChunk(World world, int chunkX, int chunkZ) {
        Map<Long, Volumes> worldMap = worlds.get(world.getUID());
        if (worldMap != null) {
            worldMap.remove(WorldData.chunkKey(chunkX, chunkZ));
            bumped(world);
        }
    }

    public void clearWorld(World world) {
        worlds.remove(world.getUID());
        versions.remove(world.getUID());
    }

    /** Clears and rescans all loaded chunks; must run on the server thread. */
    public void rescan(World world) {
        worlds.remove(world.getUID());
        if (!enabled) {
            return;
        }
        for (Chunk chunk : world.getLoadedChunks()) {
            refreshChunk(world, chunk);
        }
    }

    public void clear() {
        worlds.clear();
        versions.clear();
    }

    public Volumes volumes(World world, int chunkX, int chunkZ) {
        Map<Long, Volumes> worldMap = worlds.get(world.getUID());
        return worldMap == null ? null : worldMap.get(WorldData.chunkKey(chunkX, chunkZ));
    }

    public boolean isExempt(World world, int x, int y, int z) {
        Volumes volumes = volumes(world, x >> 4, z >> 4);
        return volumes != null && volumes.contains(x, y, z);
    }

    public long version(World world) {
        Long version = versions.get(world.getUID());
        return version == null ? 0L : version;
    }

    private void bumped(World world) {
        versions.merge(world.getUID(), 1L, Long::sum);
    }

    private boolean matches(String key) {
        Set<String> keys = exemptKeys;
        return keys.contains("*") || keys.contains(key);
    }

    private static boolean sameBoxes(Volumes a, Volumes b) {
        if (a.size != b.size) {
            return false;
        }
        return java.util.Arrays.equals(a.minX, b.minX) && java.util.Arrays.equals(a.minY, b.minY)
                && java.util.Arrays.equals(a.minZ, b.minZ) && java.util.Arrays.equals(a.maxX, b.maxX)
                && java.util.Arrays.equals(a.maxY, b.maxY) && java.util.Arrays.equals(a.maxZ, b.maxZ);
    }
}
