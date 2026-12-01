package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

public interface SpiritAction {
    Codec<SpiritAction> CODEC = PsychicRegistries.ACTION_TYPES.byNameCodec().dispatch(SpiritAction::codec, Function.identity());

    MapCodec<? extends SpiritAction> codec();

    Result<Component> execute(SpiritContext context);

    /**
     * Validate the syntax of textual task arguments without changing the world.
     */
    default boolean parsesArguments(String arguments) {
        return true;
    }

    default Optional<String> resolveArguments(MaterialWords words, String arguments) {
        return this.parsesArguments(arguments) ? Optional.of(arguments) : Optional.empty();
    }

    default Optional<String> localArguments(String message) {
        return Optional.empty();
    }

    /**
     * Allow a Chinese command to touch its arguments without a space.
     */
    default boolean compactCommand() {
        return false;
    }

    default Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.CARRIED, TaskPolicy.Target.FIXED);
    }

    default Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.INSTANT, TaskPolicy.Kind.TRIGGERED);
    }

    default boolean supports(SpiritTarget target) {
        return this.targets().contains(TaskPolicy.Target.of(target));
    }

    default boolean supportsActor(LivingEntity actor) {
        return actor instanceof ServerPlayer;
    }

    default @Nullable Goal createGoal(SpiritEntity entity) {
        return null;
    }
}
