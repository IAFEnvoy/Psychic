package com.iafenvoy.psychic.data.condition;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.saturn.data.context.condition.BlockConditionContext;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;
import java.util.function.Predicate;

public final class SpiritConditionHelper {
    private SpiritConditionHelper() {
    }

    public static boolean onBlock(BlockConditionContext context, Predicate<SpiritTarget> condition) {
        if (!context.level().hasChunkAt(context.pos())) return false;
        BlockEntity block = context.level().getBlockEntity(context.pos());
        return block != null && condition.test(new SpiritTarget.Fixed(block));
    }

    public static Optional<SpiritIdentity> spirit(SpiritTarget target) {
        return target.identity();
    }
}
