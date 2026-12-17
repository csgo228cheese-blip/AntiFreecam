package dev.serverdev.vision.antifreecam.packet;

import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import dev.serverdev.vision.antifreecam.config.PluginConfig;
import dev.serverdev.vision.antifreecam.vision.PlayerVisionStates;
import dev.serverdev.vision.antifreecam.world.WorldCache;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/**
 * Suppresses world sounds, particles and effects whose origin is a block that
 * is currently masked for the receiving player. Entity-owned sound/particle
 * packets are deliberately left to AntiESP.
 */
public final class EffectPacketListener implements PacketListener {
    private final PluginConfig config;
    private final WorldCache worlds;
    private final PlayerVisionStates visions;

    public EffectPacketListener(PluginConfig config, WorldCache worlds, PlayerVisionStates visions) {
        this.config = config;
        this.worlds = worlds;
        this.visions = visions;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (PacketGuard.SELF_SEND.get() || !config.enabled()) {
            return;
        }
        boolean sound = event.getPacketType() == PacketType.Play.Server.SOUND_EFFECT;
        boolean particle = event.getPacketType() == PacketType.Play.Server.PARTICLE;
        boolean effect = event.getPacketType() == PacketType.Play.Server.EFFECT;
        if (!(sound || particle || effect)) {
            return;
        }
        if (sound && !config.mask().filterSounds()) {
            return;
        }
        if (!sound && !config.mask().filterEffects()) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || player.getGameMode() == GameMode.SPECTATOR
                || !worlds.isEnabled(player.getWorld()) || player.hasPermission("antifreecam.bypass")) {
            return;
        }
        if (sound) {
            WrapperPlayServerSoundEffect wrapper = new WrapperPlayServerSoundEffect(event);
            if (hidden(player, wrapper.getPosition())) {
                event.setCancelled(true);
            }
        } else if (particle) {
            WrapperPlayServerParticle wrapper = new WrapperPlayServerParticle(event);
            if (hidden(player, wrapper.getPosition())) {
                event.setCancelled(true);
            }
        } else {
            WrapperPlayServerEffect wrapper = new WrapperPlayServerEffect(event);
            Vector3i pos = wrapper.getPosition();
            if (visions.isHidden(player, pos.getX(), pos.getY(), pos.getZ())) {
                event.setCancelled(true);
            }
        }
    }

    private boolean hidden(Player player, Vector3d position) {
        if (position == null) {
            return false;
        }
        return visions.isHidden(player, (int) Math.floor(position.getX()),
                (int) Math.floor(position.getY()), (int) Math.floor(position.getZ()));
    }
}