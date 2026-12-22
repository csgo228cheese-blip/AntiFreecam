package dev.serverdev.vision.antifreecam;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import dev.serverdev.vision.anticore.api.AntiCoreApi;
import dev.serverdev.vision.antifreecam.command.AntiFreecamCommand;
import dev.serverdev.vision.antifreecam.config.BlockStateResolver;
import dev.serverdev.vision.antifreecam.config.ConfigLoader;
import dev.serverdev.vision.antifreecam.config.Messages;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.listener.StructureExemptListener;
import dev.serverdev.vision.antifreecam.mask.StructureIndex;
import dev.serverdev.vision.antifreecam.mask.TerrainMaskLayer;
import dev.serverdev.vision.antifreecam.packet.BlockPacketListener;
import dev.serverdev.vision.antifreecam.packet.EffectPacketListener;
import dev.serverdev.vision.antifreecam.packet.InteractionGuard;
import dev.serverdev.vision.antifreecam.packet.RecentBlockEdits;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

public final class AntiFreecamPlugin extends JavaPlugin {
    private PluginConfig config;
    private Messages messages;
    private AntiCoreApi core;
    private StructureIndex structures;
    private StructureExemptListener structureListener;
    private TerrainMaskLayer layer;
    private BlockPacketListener blockListener;
    private EffectPacketListener effectListener;
    private InteractionGuard interactionGuard;
    private RecentBlockEdits recentEdits;
    private final List<PacketListenerCommon> packetListeners = new ArrayList<>();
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
        core = getServer().getServicesManager().load(AntiCoreApi.class);
        if (core == null) {
            getLogger().severe("AntiCore is not available; disabling AntiFreecam");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        startRuntime();
        dev.serverdev.vision.anticore.diag.UpdateChecker.check(this, "csgo228cheese-blip/AntiFreecam");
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
        ClientVersion version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        BlockStateResolver fillResolver = new BlockStateResolver(version, getLogger());
        structures = new StructureIndex(getLogger());
        structures.configure(config);
        layer = new TerrainMaskLayer(config, version, fillResolver, structures);
        core.registerLayer(this, layer);
        recentEdits = new RecentBlockEdits();
        getServer().getPluginManager().registerEvents(recentEdits, this);
        structureListener = new StructureExemptListener(this);
        getServer().getPluginManager().registerEvents(structureListener, this);
        for (World world : getServer().getWorlds()) {
            structures.rescan(world);
        }
        registerPacketListeners();
        getLogger().info("AntiFreecam enabled (surface-layers=" + config.surfaceLayers() + ")");
    }

    private void registerPacketListeners() {
        blockListener = new BlockPacketListener(this, recentEdits);
        effectListener = new EffectPacketListener(this);
        interactionGuard = new InteractionGuard(this);
        registerPacketListener(blockListener, PacketListenerPriority.HIGHEST);
        registerPacketListener(effectListener, PacketListenerPriority.HIGHEST);
        registerPacketListener(interactionGuard, PacketListenerPriority.HIGHEST);
    }

    private void unregisterPacketListeners() {
        for (PacketListenerCommon listener : packetListeners) {
            PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        }
        packetListeners.clear();
    }

    private void registerPacketListener(PacketListener listener, PacketListenerPriority priority) {
        packetListeners.add(PacketEvents.getAPI().getEventManager().registerListener(listener, priority));
    }

    private void stopRuntime() {
        unregisterPacketListeners();
        if (recentEdits != null) {
            HandlerList.unregisterAll(recentEdits);
            recentEdits = null;
        }
        if (structureListener != null) {
            HandlerList.unregisterAll(structureListener);
            structureListener = null;
        }
        if (structures != null) {
            structures.clear();
        }
        if (core != null && layer != null) {
            core.unregisterLayers(this);
        }
        layer = null;
        blockListener = null;
        effectListener = null;
        interactionGuard = null;
    }

    public void reloadPlugin() {
        unregisterPacketListeners();
        config = ConfigLoader.load(this, getLogger());
        messages = Messages.load(this);
        debug = config.debug();
        if (structures != null) {
            structures.configure(config);
            for (World world : getServer().getWorlds()) {
                structures.rescan(world);
            }
        }
        layer.reload(config);
        registerPacketListeners();
        for (Player player : getServer().getOnlinePlayers()) {
            core.markDirty(player);
        }
        // Re-send the neighbourhood so the new surface layers/fill material
        // reach clients that already have the old masked columns.
        Set<Long> chunks = new HashSet<>();
        int radius = Math.max(2, Math.min(8, getServer().getViewDistance()));
        for (Player player : getServer().getOnlinePlayers()) {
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
            for (World world : getServer().getWorlds()) {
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

    public AntiCoreApi core() {
        return core;
    }

    public TerrainMaskLayer layer() {
        return layer;
    }

    public StructureIndex structures() {
        return structures;
    }

    public boolean debug() {
        return debug;
    }

    public boolean toggleDebug() {
        debug = !debug;
        return debug;
    }
}