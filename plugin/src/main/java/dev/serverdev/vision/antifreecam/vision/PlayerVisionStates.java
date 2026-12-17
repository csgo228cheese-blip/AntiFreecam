package dev.serverdev.vision.antifreecam.vision;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.packet.LightMasker;
import dev.serverdev.vision.antifreecam.packet.PacketGuard;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import dev.serverdev.vision.core.mask.ChunkMasker;
import dev.serverdev.vision.core.mask.MaskSettings;
import dev.serverdev.vision.core.visibility.PlayerVisibility;
import dev.serverdev.vision.core.visibility.VisibilityEngine;
import dev.serverdev.vision.core.world.ChunkData;
import dev.serverdev.vision.core.world.WorldData;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;

/**
 * Schedules visibility recomputation and chunk resends for online players.
 */
public final class PlayerVisionStates {
    private static final class RuntimeState {
        long lastComputeTick = Long.MIN_VALUE / 2;
        double eyeX;
        double eyeY;
        double eyeZ;
        float yaw;
        float pitch;
        volatile boolean dirty = true;
        final Set<Long> pendingResends = new HashSet<>();
    }

    public record MaskedColumn(Column column, LightData light) {
    }

    private final AntiFreecamPlugin plugin;
    private final PluginConfig config;
    private final WorldCache worlds;
    private final VisibilityEngine engine;
    private final ClientVersion version;
    private final Map<UUID, PlayerVisibility> states = new ConcurrentHashMap<>();
    private final Map<UUID, RuntimeState> runtimes = new ConcurrentHashMap<>();
    private long tickCounter;
    private int resendBudget;
    private final LongAdder totalComputeNanos = new LongAdder();
    private final LongAdder computeCount = new LongAdder();
    private final LongAdder resendCount = new LongAdder();
    private final LongAdder resendNanos = new LongAdder();
    private final LongAdder dirtyComputes = new LongAdder();
    private final LongAdder movedComputes = new LongAdder();
    private final LongAdder blockChangeCalls = new LongAdder();
    private final LongAdder scheduledChunks = new LongAdder();

    public PlayerVisionStates(AntiFreecamPlugin plugin, PluginConfig config, WorldCache worlds) {
        this.plugin = plugin;
        this.config = config;
        this.worlds = worlds;
        this.engine = new VisibilityEngine(config.visibility());
        this.version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
    }

    public VisibilityEngine engine() {
        return engine;
    }

    public PlayerVisibility getOrCreate(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), PlayerVisibility::new);
    }

    public PlayerVisibility get(UUID playerId) {
        return states.get(playerId);
    }

    public void onJoin(Player player) {
        getOrCreate(player);
        runtimes.computeIfAbsent(player.getUniqueId(), id -> new RuntimeState());
        markDirty(player.getUniqueId());
    }

    public void onQuit(Player player) {
        states.remove(player.getUniqueId());
        runtimes.remove(player.getUniqueId());
    }

    public void onWorldChange(Player player) {
        PlayerVisibility state = getOrCreate(player);
        state.clear();
        RuntimeState runtime = runtimes.computeIfAbsent(player.getUniqueId(), id -> new RuntimeState());
        runtime.pendingResends.clear();
        runtime.dirty = true;
    }

    public void markDirty(UUID playerId) {
        RuntimeState runtime = runtimes.get(playerId);
        if (runtime != null) {
            runtime.dirty = true;
        }
    }

    public void onBlockChanged(World world, int x, int y, int z) {
        if (!worlds.isEnabled(world)) {
            return;
        }
        blockChangeCalls.increment();
        double radius = config.visibility().revealRadius();
        double radiusSq = radius * radius;
        for (Player player : world.getPlayers()) {
            Location eye = player.getEyeLocation();
            double dx = eye.getX() - (x + 0.5);
            double dy = eye.getY() - (y + 0.5);
            double dz = eye.getZ() - (z + 0.5);
            if (dx * dx + dy * dy + dz * dz <= radiusSq) {
                markDirty(player.getUniqueId());
            }
        }
    }

    public void tick() {
        if (!config.enabled()) {
            return;
        }
        long tick = tickCounter++;
        long now = System.nanoTime();
        long deadline = now + config.maxComputeMillisPerTick() * 1_000_000L;
        resendBudget = config.mask().maxChunkResendsPerTick();
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                processPlayer(player, tick, deadline);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Visibility update failed for " + player.getName(), ex);
            }
            if (System.nanoTime() > deadline) {
                break;
            }
        }
    }

    private void processPlayer(Player player, long tick, long deadline) {
        if (!worlds.isEnabled(player.getWorld())) {
            return;
        }
        RuntimeState runtime = runtimes.computeIfAbsent(player.getUniqueId(), id -> new RuntimeState());
        Location eye = player.getEyeLocation();
        float yaw = eye.getYaw();
        float pitch = eye.getPitch();
        boolean wasDirty = runtime.dirty;
        boolean due = wasDirty || tick - runtime.lastComputeTick >= config.updateIntervalTicks();
        boolean movedEnough = false;
        if (due && !wasDirty) {
            double dx = eye.getX() - runtime.eyeX;
            double dy = eye.getY() - runtime.eyeY;
            double dz = eye.getZ() - runtime.eyeZ;
            double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
            movedEnough = moved >= config.movementThreshold();
            due = movedEnough;
        }
        if (due) {
            if (wasDirty) {
                dirtyComputes.increment();
            } else if (movedEnough) {
                movedComputes.increment();
            }
            compute(player, runtime, eye, yaw, pitch, deadline);
        }
        flushResends(player, runtime, tick);
    }

    private void compute(Player player, RuntimeState runtime, Location eye, float yaw, float pitch, long deadline) {
        World world = player.getWorld();
        WorldData data = worlds.data(world);
        if (data == null) {
            return;
        }
        PlayerVisibility visibility = getOrCreate(player);
        Map<Long, long[]> previous = visibility.masks();
        long computeStart = System.nanoTime();
        long perPlayerDeadline = Math.min(deadline, System.nanoTime() + config.visibility().maxComputeMillis() * 1_000_000L);
        Map<Long, long[]> computed = engine.compute(data, eye.getX(), eye.getY(), eye.getZ(), perPlayerDeadline);
        totalComputeNanos.add(System.nanoTime() - computeStart);
        computeCount.increment();
        visibility.publish(computed, eye.getX(), eye.getY(), eye.getZ(), yaw, pitch);
        runtime.lastComputeTick = tickCounter;
        runtime.eyeX = eye.getX();
        runtime.eyeY = eye.getY();
        runtime.eyeZ = eye.getZ();
        runtime.yaw = yaw;
        runtime.pitch = pitch;
        runtime.dirty = false;
        if (plugin.debug()) {
            plugin.getLogger().info("STATE eye=" + eye.getBlockX() + "," + eye.getBlockY() + "," + eye.getBlockZ()
                    + " surface=" + data.surfaceY(eye.getBlockX(), eye.getBlockZ())
                    + " flags74=" + data.flags(0, 74, 0) + " flags75=" + data.flags(0, 75, 0)
                    + " flags75z2=" + data.flags(0, 75, 2)
                    + " visible74=" + visibility.isVisible(0, 74, 0)
                    + " visible75z0=" + visibility.isVisible(0, 75, 0)
                    + " visible75z2=" + visibility.isVisible(0, 75, 2)
                    + " visible10=" + visibility.isVisible(10, 75, 0)
                    + " visiblem8=" + visibility.isVisible(-8, 75, 0)
                    + " flags10=" + data.flags(10, 75, 0)
                    + " flagsm8=" + data.flags(-8, 75, 0));
        }

        Set<Long> changedChunks = new HashSet<>();
        int minChanged = config.mask().resendMinChangedBlocks();
        for (Map.Entry<Long, long[]> entry : computed.entrySet()) {
            long[] old = previous.get(entry.getKey());
            int changed = old == null ? bitCount(entry.getValue()) : bitDifference(old, entry.getValue());
            if (changed >= minChanged || (old == null && changed > 0)) {
                changedChunks.add(chunkKeyOfSection(entry.getKey()));
            }
        }
        for (Long key : previous.keySet()) {
            if (!computed.containsKey(key) && bitCount(previous.get(key)) >= minChanged) {
                changedChunks.add(chunkKeyOfSection(key));
            }
        }
        if (changedChunks.isEmpty()) {
            return;
        }
        if (plugin.debug()) {
            plugin.getLogger().info("VIS player=" + player.getName() + " masks=" + computed.size()
                    + " changedChunks=" + changedChunks.size());
        }
        scheduledChunks.add(changedChunks.size());
        List<Long> sorted = new ArrayList<>(changedChunks);
        int pcx = eye.getBlockX() >> 4;
        int pcz = eye.getBlockZ() >> 4;
        sorted.sort((a, b) -> Integer.compare(distanceSq(a, pcx, pcz), distanceSq(b, pcx, pcz)));
        int limit = Math.max(32, config.mask().maxChunkResendsPerTick() * 8);
        for (int i = 0; i < sorted.size() && i < limit; i++) {
            runtime.pendingResends.add(sorted.get(i));
        }
    }

    private void flushResends(Player player, RuntimeState runtime, long tick) {
        if (runtime.pendingResends.isEmpty()) {
            return;
        }
        int budget = resendBudget;
        List<Long> keys = new ArrayList<>(runtime.pendingResends);
        keys.sort((a, b) -> Integer.compare(distanceSq(a, player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4),
                distanceSq(b, player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4)));
        for (int i = 0; i < keys.size() && budget > 0; i++) {
            long key = keys.get(i);
            runtime.pendingResends.remove(key);
            int cx = (int) (key >> 32);
            int cz = (int) key;
            if (Math.abs(cx - (player.getLocation().getBlockX() >> 4)) > 16
                    || Math.abs(cz - (player.getLocation().getBlockZ() >> 4)) > 16) {
                continue;
            }
            if (resendChunk(player, cx, cz)) {
                budget--;
                resendBudget--;
            }
        }
    }

    private boolean resendChunk(Player player, int chunkX, int chunkZ) {
        World world = player.getWorld();
        WorldCache.CachedColumn cached = worlds.cachedColumn(world, chunkX, chunkZ);
        if (cached == null) {
            return false;
        }
        WorldData worldData = worlds.data(world);
        if (worldData == null) {
            return false;
        }
        ChunkData data = worldData.chunk(chunkX, chunkZ);
        if (data == null) {
            return false;
        }
        PlayerVisibility visibility = states.get(player.getUniqueId());
        MaskSettings settings = worlds.maskSettings(world);
        Column masked = ChunkMasker.mask(cached.column(), data, visibility, settings, version);
        LightData light = cached.light();
        if (light != null && config.mask().hideLight()) {
            light = LightMasker.mask(light, data, visibility, settings);
        }
        WrapperPlayServerChunkData wrapper = new WrapperPlayServerChunkData(masked, light);
        if (plugin.debug()) {
            plugin.getLogger().info("RESEND player=" + player.getName() + " chunk=" + chunkX + "," + chunkZ);
        }
        long resendStart = System.nanoTime();
        boolean previous = PacketGuard.SELF_SEND.get();
        PacketGuard.SELF_SEND.set(true);
        try {
            // Silently: our own resend must never be re-cached as the real column.
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(player, wrapper);
        } finally {
            PacketGuard.SELF_SEND.set(previous);
        }
        resendCount.increment();
        resendNanos.add(System.nanoTime() - resendStart);
        return true;
    }

    public MaskedColumn maskFor(Player player, Column column, LightData light) {
        World world = player.getWorld();
        if (!worlds.isEnabled(world)) {
            return new MaskedColumn(column, light);
        }
        ChunkData data = worlds.cacheColumn(world, column, light);
        PlayerVisibility visibility = getOrCreate(player);
        MaskSettings settings = worlds.maskSettings(world);
        Column masked = ChunkMasker.mask(column, data, visibility, settings, version);
        LightData maskedLight = light;
        if (light != null && config.mask().hideLight()) {
            maskedLight = LightMasker.mask(light, data, visibility, settings);
        }
        return new MaskedColumn(masked, maskedLight);
    }

    public boolean isHidden(Player player, int x, int y, int z) {
        World world = player.getWorld();
        if (!worlds.isEnabled(world)) {
            return false;
        }
        WorldData data = worlds.data(world);
        if (data == null) {
            return false;
        }
        ChunkData chunk = data.chunkAt(x, z);
        if (chunk == null) {
            return false;
        }
        int layers = worlds.maskSettings(world).surfaceLayers();
        if (chunk.isProtected(x, y, z, layers)) {
            return false;
        }
        PlayerVisibility visibility = states.get(player.getUniqueId());
        return visibility == null || !visibility.isVisible(x, y, z);
    }

    public boolean isBlockVisible(Player player, int x, int y, int z) {
        return !isHidden(player, x, y, z);
    }

    public int surfaceY(World world, int x, int z) {
        WorldData data = worlds.data(world);
        return data == null ? world.getMinHeight() - 1 : data.surfaceY(x, z);
    }

    public boolean hasLineOfSight(Player player, double sx, double sy, double sz, double ex, double ey, double ez) {
        WorldData data = worlds.data(player.getWorld());
        return data != null && engine.hasLineOfSight(data, sx, sy, sz, ex, ey, ez);
    }

    public double averageComputeMillis() {
        long count = computeCount.sum();
        return count == 0 ? 0.0 : totalComputeNanos.sum() / 1_000_000.0 / count;
    }

    public long computeCount() {
        return computeCount.sum();
    }

    public long resendCount() {
        return resendCount.sum();
    }

    public String computeReasons() {
        return "dirty=" + dirtyComputes.sum() + " moved=" + movedComputes.sum()
                + " blockCalls=" + blockChangeCalls.sum() + " scheduled=" + scheduledChunks.sum();
    }

    public double averageResendMillis() {
        long count = resendCount.sum();
        return count == 0 ? 0.0 : resendNanos.sum() / 1_000_000.0 / count;
    }

    public int trackedPlayers() {
        return states.size();
    }

    public void clear() {
        states.clear();
        runtimes.clear();
    }

    private static long chunkKeyOfSection(long sectionKey) {
        int cx = (int) (sectionKey >> 38);
        if ((cx & 0x2000000) != 0) {
            cx |= ~0x3FFFFFF;
        }
        int cz = (int) ((sectionKey << 26) >> 38);
        if ((cz & 0x2000000) != 0) {
            cz |= ~0x3FFFFFF;
        }
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    private static int bitCount(long[] mask) {
        int total = 0;
        for (long word : mask) {
            total += Long.bitCount(word);
        }
        return total;
    }

    private static int bitDifference(long[] a, long[] b) {
        int total = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            total += Long.bitCount(a[i] ^ b[i]);
        }
        return total;
    }

    private static int distanceSq(long chunkKey, int cx, int cz) {
        int x = (int) (chunkKey >> 32);
        int z = (int) chunkKey;
        int dx = x - cx;
        int dz = z - cz;
        return dx * dx + dz * dz;
    }

}












