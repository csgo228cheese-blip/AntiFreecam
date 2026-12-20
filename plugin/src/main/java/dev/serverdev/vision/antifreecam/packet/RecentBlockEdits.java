package dev.serverdev.vision.antifreecam.packet;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Short-lived record of blocks a player just broke or placed. Their own block
 * change must reach the client even when the visibility snapshot has not
 * caught up yet; otherwise the client keeps the predicted break only until a
 * later chunk resend turns it into a ghost block.
 */
public final class RecentBlockEdits implements Listener {
    private static final long TTL_NANOS = 1_000_000_000L;
    private static final int MAX_ENTRIES_PER_PLAYER = 8192;

    private final LongSupplier clock;
    private final Map<UUID, Map<Long, Long>> edits = new ConcurrentHashMap<>();

    public RecentBlockEdits() {
        this(System::nanoTime);
    }

    RecentBlockEdits(LongSupplier clock) {
        this.clock = clock;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        record(event.getPlayer().getUniqueId(), event.getBlock().getX(),
                event.getBlock().getY(), event.getBlock().getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        record(event.getPlayer().getUniqueId(), event.getBlock().getX(),
                event.getBlock().getY(), event.getBlock().getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        edits.remove(event.getPlayer().getUniqueId());
    }

    public boolean editorOf(Player player, int x, int y, int z) {
        return contains(player.getUniqueId(), x, y, z);
    }

    void record(UUID playerId, int x, int y, int z) {
        long now = clock.getAsLong();
        Map<Long, Long> map = edits.computeIfAbsent(playerId, id -> new ConcurrentHashMap<>());
        if (map.size() >= MAX_ENTRIES_PER_PLAYER) {
            prune(map, now);
            if (map.size() >= MAX_ENTRIES_PER_PLAYER) {
                Iterator<Long> iterator = map.keySet().iterator();
                if (iterator.hasNext()) {
                    iterator.next();
                    iterator.remove();
                }
            }
        }
        map.put(key(x, y, z), now + TTL_NANOS);
    }

    boolean contains(UUID playerId, int x, int y, int z) {
        Map<Long, Long> map = edits.get(playerId);
        if (map == null) {
            return false;
        }
        long position = key(x, y, z);
        Long expiresAt = map.get(position);
        if (expiresAt == null) {
            return false;
        }
        long now = clock.getAsLong();
        if (now - expiresAt >= 0L) {
            map.remove(position, expiresAt);
            return false;
        }
        return true;
    }

    private void prune(Map<Long, Long> map, long now) {
        Iterator<Map.Entry<Long, Long>> iterator = map.entrySet().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().getValue() >= 0L) {
                iterator.remove();
            }
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (z & 0x3FFFFFF) << 12)
                | ((y + 2048) & 0xFFF);
    }
}
