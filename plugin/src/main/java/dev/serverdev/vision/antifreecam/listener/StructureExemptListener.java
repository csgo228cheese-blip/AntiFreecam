package dev.serverdev.vision.antifreecam.listener;

import dev.serverdev.vision.antifreecam.AntiFreecamPlugin;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/** Maintains the generated-structure exemption index on the server thread. */
public final class StructureExemptListener implements Listener {
    private final AntiFreecamPlugin plugin;

    public StructureExemptListener(AntiFreecamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        plugin.structures().refreshChunk(world, chunk);
        plugin.layer().invalidateChunk(world, chunk.getX(), chunk.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        plugin.structures().removeChunk(chunk.getWorld(), chunk.getX(), chunk.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldUnload(WorldUnloadEvent event) {
        plugin.structures().clearWorld(event.getWorld());
    }
}
