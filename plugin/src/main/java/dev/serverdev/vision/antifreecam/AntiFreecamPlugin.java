package dev.serverdev.vision.antifreecam;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import dev.serverdev.vision.antifreecam.command.AntiFreecamCommand;
import dev.serverdev.vision.antifreecam.config.BlockStateResolver;
import dev.serverdev.vision.antifreecam.config.ConfigLoader;
import dev.serverdev.vision.antifreecam.config.Messages;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.listener.PlayerSessionListener;
import dev.serverdev.vision.antifreecam.packet.BlockPacketListener;
import dev.serverdev.vision.antifreecam.packet.ChunkPacketListener;
import dev.serverdev.vision.antifreecam.packet.EffectPacketListener;
import dev.serverdev.vision.antifreecam.packet.InteractionGuard;
import dev.serverdev.vision.antifreecam.vision.PlayerVisionStates;
import dev.serverdev.vision.antifreecam.vision.VisionServiceProvider;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import dev.serverdev.vision.core.api.VisionService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public final class AntiFreecamPlugin extends JavaPlugin {
    private PluginConfig config;
    private Messages messages;
    private WorldCache worlds;
    private PlayerVisionStates visions;
    private VisionServiceProvider visionService;
    private ScheduledTask tickTask;
    private final List<PacketListenerCommon> packetListeners = new ArrayList<>();
    private PlayerSessionListener sessionListener;
    private ChunkPacketListener chunkListener;
    private volatile boolean debug;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "messages.yml").exists()) {
            saveResource("messages.yml", false);
        }
        if (PacketEvents.getAPI() == null) {
            getLogger().severe("PacketEvents is not initialized; disabling AntiFreecam");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        startRuntime();
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register("antifreecam", List.of("afc"), new AntiFreecamCommand(this)));
    }

    @Override
    public void onDisable() {
        stopRuntime();
    }

    private void startRuntime() {
        config = ConfigLoader.load(this, getLogger());
        messages = Messages.load(this);
        debug = config.debug();
        ServerVersion serverVersion = PacketEvents.getAPI().getServerManager().getVersion();
        ClientVersion version = serverVersion.toClientVersion();
        BlockStateResolver fillResolver = new BlockStateResolver(version, getLogger());
        worlds = new WorldCache(config, version, fillResolver);
        visions = new PlayerVisionStates(this, config, worlds);
        visionService = new VisionServiceProvider(worlds, visions);

        getServer().getServicesManager().register(VisionService.class, visionService, this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(sessionListener = new PlayerSessionListener(worlds, visions), this);

        chunkListener = new ChunkPacketListener(this, worlds, visions);
        BlockPacketListener blockListener = new BlockPacketListener(config, worlds, visions);
        EffectPacketListener effectListener = new EffectPacketListener(config, worlds, visions);
        InteractionGuard interactionGuard = new InteractionGuard(this, config, worlds, visions);
        registerPacketListener(chunkListener, PacketListenerPriority.HIGHEST);
        registerPacketListener(blockListener, PacketListenerPriority.HIGHEST);
        registerPacketListener(effectListener, PacketListenerPriority.HIGHEST);
        registerPacketListener(interactionGuard, PacketListenerPriority.HIGHEST);

        tickTask = getServer().getGlobalRegionScheduler().runAtFixedRate(this, task -> {
            try {
                visions.tick();
            } catch (RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Visibility tick failed", ex);
            }
        }, 1L, 1L);
        getLogger().info("AntiFreecam enabled (surface-layers=" + config.surfaceLayers()
                + ", reveal-radius=" + config.visibility().revealRadius()
                + ", ray-count=" + config.visibility().rayCount() + ")");
    }

    private void stopRuntime() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (PacketListenerCommon listener : packetListeners) {
            PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        }
        packetListeners.clear();
        if (sessionListener != null) {
            HandlerList.unregisterAll(sessionListener);
            sessionListener = null;
        }
        if (visionService != null) {
            getServer().getServicesManager().unregister(VisionService.class, visionService);
            visionService = null;
        }
        if (visions != null) {
            visions.clear();
        }
        if (worlds != null) {
            worlds.clear();
        }
    }

    private void registerPacketListener(PacketListener listener, PacketListenerPriority priority) {
        packetListeners.add(PacketEvents.getAPI().getEventManager().registerListener(listener, priority));
    }

    public void reloadPlugin() {
        stopRuntime();
        startRuntime();
        // Existing players keep chunks they already received. Re-prime the cache
        // through one resend per unique chunk (refreshChunk sends to every player
        // tracking that chunk, so calling it once per player would duplicate work).
        java.util.Set<Long> chunks = new java.util.HashSet<>();
        int radius = Math.max(2, Math.min(8, getServer().getViewDistance()));
        for (org.bukkit.entity.Player player : getServer().getOnlinePlayers()) {
            visions.onJoin(player);
            int cx = player.getLocation().getBlockX() >> 4;
            int cz = player.getLocation().getBlockZ() >> 4;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    chunks.add((((long) (cx + dx)) << 32) ^ ((cz + dz) & 0xFFFFFFFFL));
                }
            }
        }
        for (long key : chunks) {
            int cx = (int) (key >> 32);
            int cz = (int) key;
            for (org.bukkit.World world : getServer().getWorlds()) {
                if (!world.getPlayers().isEmpty()) {
                    world.refreshChunk(cx, cz);
                }
            }
        }
    }

    public PluginConfig config() {
        return config;
    }

    public Messages messages() {
        return messages;
    }

    public WorldCache worlds() {
        return worlds;
    }

    public ChunkPacketListener chunkListener() {
        return chunkListener;
    }

    public PlayerVisionStates visions() {
        return visions;
    }

    public boolean debug() {
        return debug;
    }

    public boolean toggleDebug() {
        debug = !debug;
        return debug;
    }
}

