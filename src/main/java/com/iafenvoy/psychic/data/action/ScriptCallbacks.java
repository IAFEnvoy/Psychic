package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Keeps KubeJS callback bindings available to built-in actions without loading KubeJS classes.
 */
public final class ScriptCallbacks {
    private static BiFunction<Identifier, SpiritContext, Result<Component>> actions =
            (_, _) -> SpiritReplies.error("psychic.reply.script_unavailable");
    private static TaskCallback tasks = (_, _, _) -> true;
    private static Predicate<Identifier> hasTask = _ -> false;
    private static SlotCallback slots = (_, _, _) -> List.of();

    private ScriptCallbacks() {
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

    static Result<Component> execute(Identifier callback, SpiritContext context) {
        return actions.apply(callback, context);
    }

    static boolean hasTask(Identifier callback) {
        return hasTask.test(callback);
    }

    static boolean tick(Identifier callback, SpiritContext context, int elapsed) {
        return tasks.tick(callback, context, elapsed);
    }
}
