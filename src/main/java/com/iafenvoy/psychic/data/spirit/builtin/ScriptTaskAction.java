package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.*;
import com.iafenvoy.psychic.data.spirit.ScriptCallbacks;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import java.util.Set;

public record ScriptTaskAction(Identifier callback) implements SpiritAction {
    public static final MapCodec<ScriptTaskAction> CODEC = Identifier.CODEC.fieldOf("callback").xmap(ScriptTaskAction::new, ScriptTaskAction::callback);

    @Override
    public MapCodec<ScriptTaskAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        if (!ScriptCallbacks.hasTask(this.callback)) return SpiritReplies.error("psychic.reply.script_unavailable");
        if (context.target() instanceof SpiritTarget.Carried carried && SpiritCompanions.deploy(context.player(), carried) == null)
            return SpiritReplies.error("psychic.reply.flight_limit");
        ServerLevel level = context.level();
        if (!SpiritTasks.submit(context, new TaskExecution() {
            private int elapsed;

            @Override
            public boolean valid() {
                return context.actor().level() == level && context.actor().isAlive()
                        && !context.actor().isRemoved() && !context.actor().isSpectator()
                        && ScriptCallbacks.hasTask(ScriptTaskAction.this.callback);
            }

            @Override
            public boolean tick() {
                return ScriptCallbacks.tick(ScriptTaskAction.this.callback, context, ++this.elapsed);
            }
        })) return SpiritReplies.error("psychic.reply.busy");
        return SpiritReplies.ok("psychic.reply.working");
    }
}
