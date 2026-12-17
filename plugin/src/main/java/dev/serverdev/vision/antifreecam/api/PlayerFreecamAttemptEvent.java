package dev.serverdev.vision.antifreecam.api;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired (on the main thread) when a player interacts with a block that is
 * masked for them and farther away than the configured interaction reach.
 */
public final class PlayerFreecamAttemptEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    public enum Action {
        BREAK,
        PLACE
    }

    private final Player player;
    private final Block block;
    private final Action action;
    private final double distance;

    public PlayerFreecamAttemptEvent(@NotNull Player player, @NotNull Block block, @NotNull Action action, double distance) {
        this.player = player;
        this.block = block;
        this.action = action;
        this.distance = distance;
    }

    public Player getPlayer() {
        return player;
    }

    public Block getBlock() {
        return block;
    }

    public Action getAction() {
        return action;
    }

    public double getDistance() {
        return distance;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}