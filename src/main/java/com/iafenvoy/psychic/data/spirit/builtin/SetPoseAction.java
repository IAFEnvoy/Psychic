package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.data.spirit.CarriedAction;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public record SetPoseAction(SpiritState.Pose pose) implements CarriedAction {
    public static final MapCodec<SetPoseAction> CODEC = SpiritState.Pose.CODEC.fieldOf("pose").xmap(SetPoseAction::new, SetPoseAction::pose);

    @Override
    public MapCodec<SetPoseAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Carried carried))
            return SpiritReplies.error("psychic.reply.unsupported");
        return SpiritCompanions.setPose(context.player(), carried, this.pose);
    }
}
