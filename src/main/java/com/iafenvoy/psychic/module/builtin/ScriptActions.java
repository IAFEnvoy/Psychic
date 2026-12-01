package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.api.*;
import com.iafenvoy.psychic.spirit.SpiritCompanions;
import com.iafenvoy.psychic.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Common code refers only to callback interfaces, so KubeJS remains optional.
 */
public final class ScriptActions {
    private static BiFunction<Identifier, SpiritContext, Result<Component>> actions =
            (_, _) -> SpiritReplies.error("psychic.reply.script_unavailable");
    private static TaskCallback tasks = (_, _, _) -> true;
    private static Predicate<Identifier> hasTask = _ -> false;
    private static SlotCallback slots = (_, _, _) -> List.of();

    private ScriptActions() {
    }

    public static void install(BiFunction<Identifier, SpiritContext, Result<Component>> action,
                               Predicate<Identifier> taskRegistered,
                               TaskCallback task) {
        actions = action;
        tasks = task;
        hasTask = taskRegistered;
    }

    @FunctionalInterface
    public interface TaskCallback {
        boolean tick(Identifier callback, SpiritContext context, int tick);
    }

    @FunctionalInterface
    public interface SlotCallback {
        List<String> resolve(Identifier slot, ServerPlayer player, String text);
    }

    public static void installSlots(SlotCallback callback) {
        slots = callback;
    }

    public static List<String> resolveSlot(Identifier slot, ServerPlayer player, String text) {
        return slots.resolve(slot, player, text);
    }

    public record Scheduled(Identifier callback) implements SpiritAction {
        public static final MapCodec<Scheduled> CODEC = Identifier.CODEC.fieldOf("callback").xmap(Scheduled::new, Scheduled::callback);

        @Override
        public MapCodec<Scheduled> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!hasTask.test(this.callback)) return SpiritReplies.error("psychic.reply.script_unavailable");
            if (context.target() instanceof SpiritTarget.Carried carried
                    && SpiritCompanions.deploy(context.player(), carried) == null)
                return SpiritReplies.error("psychic.reply.flight_limit");
            if (!SpiritTasks.submit(context, new TaskExecution() {
                private int elapsed;

                @Override
                public boolean valid() {
                    return hasTask.test(Scheduled.this.callback);
                }

                @Override
                public boolean tick() {
                    return tasks.tick(Scheduled.this.callback, context, ++this.elapsed);
                }
            })) return SpiritReplies.error("psychic.reply.busy");
            return SpiritReplies.ok("psychic.reply.working");
        }
    }

    public record Action(Identifier callback) implements SpiritAction {
        public static final MapCodec<Action> CODEC = Identifier.CODEC.fieldOf("callback").xmap(Action::new, Action::callback);

        @Override
        public MapCodec<Action> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return actions.apply(this.callback, context);
        }
    }
}
