package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.spirit.MaterialSources;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Set;

public record BlockPulseAbility(HolderSet<Block> blocks) implements AbilityType {
    public static final MapCodec<BlockPulseAbility> CODEC = RegistryCodecs.homogeneousList(Registries.BLOCK)
            .fieldOf("blocks").xmap(BlockPulseAbility::new, BlockPulseAbility::blocks);
    private static final Identifier PULSE = Psychic.id("pulse_block");

    @Override
    public MapCodec<BlockPulseAbility> codec() {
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
                    || !(this.ability.value().type() instanceof BlockPulseAbility(HolderSet<Block> blocks1)))
                return Result.error("psychic.reply.unsupported");
            ServerLevel level = context.level();
            BlockPos pos = block.getBlockPos();
            if (!AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, PULSE, pos)
                    || level.getBlockEntity(pos) != block || !MaterialSources.canReadInventory(block, context.player()))
                return Result.error("psychic.reply.access");
            BlockState state = block.getBlockState();
            if (!state.is(blocks1)) return Result.error("psychic.reply.unsupported");
            Direction front = state.getOptionalValue(BlockStateProperties.ORIENTATION).map(FrontAndTop::front)
                    .orElseGet(() -> state.getOptionalValue(BlockStateProperties.FACING).orElse(null));
            if (front != null) {
                BlockPos output = pos.relative(front);
                if (!AbilityAccess.at(context, PULSE, output)
                        || !MaterialSources.canReadInventory(level.getBlockEntity(output), context.player()))
                    return Result.error("psychic.reply.access");
            }
            if (level.getBlockState(pos) != state || level.getBlockEntity(pos) != block)
                return Result.error("psychic.reply.access");
            // Run the native scheduled-tick action now, while this exact block entity is still authorized.
            state.tick(level, pos, level.getRandom());
            return Result.ok("psychic.ability.pulse.sent");
        }
    }
}
