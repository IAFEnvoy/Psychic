package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * A single server-side execution. A tick returns true when the task has finished.
 */
@FunctionalInterface
public interface TaskExecution {
    Identifier WORK = Psychic.id("work");

    boolean tick();

    default boolean valid() {
        return true;
    }

    /**
     * Whether the next tick advances work and incurs its configured mana cost.
     */
    default boolean advancing() {
        return true;
    }

    default boolean prepareTick(boolean starting) {
        return true;
    }

    default boolean manaForTick(boolean starting, boolean charge) {
        return true;
    }

    /**
     * Check readiness without charging when polled, and charge before advancing when requested.
     */
    default boolean manaForTick(SpiritContext context, boolean starting, boolean charge) {
        return SpiritProgression.work(context, starting, this.advancing(), charge);
    }

    default void started(boolean resuming) {
    }

    default void paused() {
    }

    default void waitingForMana() {
    }

    default void stopped(End reason) {
    }

    default boolean interruptible() {
        return true;
    }

    default Identifier channel() {
        return WORK;
    }

    default Optional<Component> progress() {
        return Optional.empty();
    }

    /**
     * World-space direction for the active flight pose. Zero selects the default orientation.
     */
    default Vec3 poseDirection() {
        return Vec3.ZERO;
    }

    /**
     * World-space direction to blend toward before work starts, including during takeoff.
     * Zero selects the default orientation.
     */
    default Vec3 departurePoseDirection() {
        return Vec3.ZERO;
    }

    enum End {
        COMPLETE, CANCELLED, INTERRUPTED, INVALID, TIMED_OUT, FAILED
    }
}
