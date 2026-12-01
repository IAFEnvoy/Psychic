package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.data.action.BlockAction;
import com.iafenvoy.saturn.data.action.ItemAction;
import com.iafenvoy.saturn.data.context.action.BlockActionContext;
import com.iafenvoy.saturn.data.context.action.ItemActionContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.NonNull;

public record AwakenAction(boolean assignOwner) implements ItemAction, BlockAction {
    public static final MapCodec<AwakenAction> CODEC = Codec.BOOL.optionalFieldOf("assign_owner", true)
            .xmap(AwakenAction::new, AwakenAction::assignOwner);

    @Override
    public @NonNull MapCodec<AwakenAction> codec() {
        return CODEC;
    }

    @Override
    public void execute(@NonNull ItemActionContext context) {
        if (context.holder().level() instanceof ServerLevel level)
            SpiritService.awaken(level, new SpiritTarget.Carried(context.stack()),
                    context.holder() instanceof LivingEntity holder ? holder : null, this.assignOwner);
    }

    @Override
    public void execute(@NonNull BlockActionContext context) {
        if (!(context.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !level.hasChunkAt(context.pos())) return;
        BlockEntity block = level.getBlockEntity(context.pos());
        if (block != null)
            SpiritService.awaken(level, new SpiritTarget.Fixed(block),
                    context.formula().caster() instanceof LivingEntity caster ? caster : null, this.assignOwner);
    }
}
