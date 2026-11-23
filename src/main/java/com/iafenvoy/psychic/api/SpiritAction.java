package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.MaterialWords;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.Set;

public interface SpiritAction {
    Codec<SpiritAction> CODEC = Codec.lazyInitialized(() ->
            PsychicRegistries.ACTION_TYPES.byNameCodec().dispatch(SpiritAction::codec, codec -> codec));

    MapCodec<? extends SpiritAction> codec();

    Result execute(SpiritContext context);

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

    record Result(boolean success, Component message) {
        public static Result ok(String key, Object... arguments) {
            return new Result(true, Component.translatable(key, arguments));
        }

        public static Result error(String key, Object... arguments) {
            return new Result(false, Component.translatable(key, arguments));
        }
    }
}
