package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.spirit.CarriedAction;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.Set;

public enum FollowAction implements CarriedAction {
    INSTANCE;
    public static final MapCodec<FollowAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<FollowAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.PASSIVE);
    }

    @Override
    public Goal createGoal(SpiritEntity entity) {
        return entity.followGoal();
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritReplies.error("psychic.reply.unsupported");
    }
}
