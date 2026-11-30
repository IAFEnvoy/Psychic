package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;
import java.util.Set;

public record RedstoneSensorAbility(Optional<Direction> side) implements AbilityType {
    public static final MapCodec<RedstoneSensorAbility> CODEC =
            Direction.CODEC.optionalFieldOf("side").xmap(RedstoneSensorAbility::new, RedstoneSensorAbility::side);
    private static final Identifier SENSE = Psychic.id("read_redstone");

    @Override
    public MapCodec<RedstoneSensorAbility> codec() {
        return CODEC;
    }

    public record Action(Holder<Ability> ability) implements SpiritAction {
        public static final MapCodec<Action> CODEC = Ability.CODEC.fieldOf("ability").xmap(Action::new, Action::ability);

        @Override
        public MapCodec<Action> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Target> targets() {
            return Set.of(TaskPolicy.Target.FIXED);
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.INSTANT);
        }

        @Override
        public Result execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block))
                    || !(this.ability.value().type() instanceof RedstoneSensorAbility(Optional<Direction> side1)))
                return Result.error("psychic.reply.unsupported");
            ServerLevel level = context.level();
            BlockPos pos = block.getBlockPos();
            if (!AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, SENSE, pos)
                    || level.getBlockEntity(pos) != block) return Result.error("psychic.reply.access");
            int signal = 0;
            for (Direction side : Direction.values()) {
                if (side1.isPresent() && side1.get() != side) continue;
                BlockPos neighbor = pos.relative(side);
                if (!level.hasChunkAt(neighbor)) return Result.error("psychic.ability.redstone.unloaded");
                // A solid adjacent block can relay direct power from one more block away.
                if (level.getBlockState(neighbor).shouldCheckWeakPower(level, neighbor, side)) {
                    for (Direction source : Direction.values())
                        if (!level.hasChunkAt(neighbor.relative(source)))
                            return Result.error("psychic.ability.redstone.unloaded");
                }
                signal = Math.max(signal, level.getSignal(neighbor, side));
            }
            return Result.ok("psychic.ability.redstone.signal", signal);
        }
    }
}
