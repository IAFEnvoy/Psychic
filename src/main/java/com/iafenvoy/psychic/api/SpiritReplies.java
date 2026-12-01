package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.FailureSource;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.network.chat.Component;

public final class SpiritReplies {
    private static final FailureSource SOURCE = FailureSource.of(PsychicResourceKeys.BEHAVIOR);

    private SpiritReplies() {
    }

    public static Result<Component> ok(String key, Object... arguments) {
        return Result.success(Component.translatable(key, arguments));
    }

    public static Result<Component> error(String key, Object... arguments) {
        return Result.failure(new ActionFailure(key, Component.translatable(key, arguments)));
    }

    public static Result<Component> error(Component message) {
        return Result.failure(new ActionFailure("psychic.reply.failed", message));
    }

    public static Component message(Result<Component> result) {
        return result.getData().orElseGet(() -> result.getFailure().map(Failure::message)
                .orElseGet(() -> Component.translatable("psychic.reply.done")));
    }

    private record ActionFailure(String key, Component message) implements Failure {
        @Override
        public String name() {
            return this.key;
        }

        @Override
        public FailureSource source() {
            return SOURCE;
        }
    }
}
