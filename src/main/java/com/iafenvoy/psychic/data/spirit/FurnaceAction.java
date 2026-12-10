package com.iafenvoy.psychic.data.spirit;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Set;

public interface FurnaceAction extends SpiritAction {
    @Override
    default boolean compactCommand() {
        return true;
    }

    @Override
    default Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.FIXED);
    }

    @Override
    default Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
    }

    @Override
    default boolean supports(SpiritTarget target) {
        return target instanceof SpiritTarget.Fixed(
                BlockEntity blockEntity
        ) && blockEntity instanceof FurnaceBlockEntity;
    }
}
