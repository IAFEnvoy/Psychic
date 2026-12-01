package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.ability.BlockPulseAbility;
import com.iafenvoy.psychic.runtime.MaterialSources;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Set;

public record BlockPulseAction(Holder<Ability> ability) implements SpiritAction {
    private static final Identifier PULSE = Psychic.id("pulse_block");
    public static final MapCodec<BlockPulseAction> CODEC = Ability.CODEC.fieldOf("ability").xmap(BlockPulseAction::new, BlockPulseAction::ability);

    @Override
    public MapCodec<BlockPulseAction> codec() {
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
    public Result<Component> execute(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block))
                || !(this.ability.value().type() instanceof BlockPulseAbility(HolderSet<Block> blocks1)))
            return SpiritReplies.error("psychic.reply.unsupported");
        ServerLevel level = context.level();
        BlockPos pos = block.getBlockPos();
        if (!AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, PULSE, pos)
                || level.getBlockEntity(pos) != block || !MaterialSources.canReadInventory(block, context.player()))
            return SpiritReplies.error("psychic.reply.access");
        BlockState state = block.getBlockState();
        if (!state.is(blocks1)) return SpiritReplies.error("psychic.reply.unsupported");
        Direction front = state.getOptionalValue(BlockStateProperties.ORIENTATION).map(FrontAndTop::front)
                .orElseGet(() -> state.getOptionalValue(BlockStateProperties.FACING).orElse(null));
        if (front != null) {
            BlockPos output = pos.relative(front);
            if (!AbilityAccess.at(context, PULSE, output)
                    || !MaterialSources.canReadInventory(level.getBlockEntity(output), context.player()))
                return SpiritReplies.error("psychic.reply.access");
        }
        if (level.getBlockState(pos) != state || level.getBlockEntity(pos) != block)
            return SpiritReplies.error("psychic.reply.access");
        // Run the native scheduled-tick action now, while this exact block entity is still authorized.
        state.tick(level, pos, level.getRandom());
        return SpiritReplies.ok("psychic.ability.pulse.sent");
    }
}
