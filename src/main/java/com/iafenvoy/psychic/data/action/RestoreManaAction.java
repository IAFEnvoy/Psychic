package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.saturn.data.action.BlockAction;
import com.iafenvoy.saturn.data.action.ItemAction;
import com.iafenvoy.saturn.data.context.action.BlockActionContext;
import com.iafenvoy.saturn.data.context.action.ItemActionContext;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.NonNull;

public record RestoreManaAction(NumberProvider amount) implements ItemAction, BlockAction {
    public static final MapCodec<RestoreManaAction> CODEC = NumberProvider.CODEC.fieldOf("amount")
            .xmap(RestoreManaAction::new, RestoreManaAction::amount);

    @Override
    public @NonNull MapCodec<RestoreManaAction> codec() {
        return CODEC;
    }

    @Override
    public void execute(@NonNull ItemActionContext context) {
        if (context.holder().level() instanceof ServerLevel level && level.getServer().isSameThread())
            SpiritProgression.restoreMana(level, new SpiritTarget.Carried(context.stack()),
                    context.holder() instanceof LivingEntity holder ? holder : null, this.amount.evaluate(context.formula()));
    }

    @Override
    public void execute(@NonNull BlockActionContext context) {
        if (!(context.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !level.hasChunkAt(context.pos())) return;
        BlockEntity block = level.getBlockEntity(context.pos());
        if (block != null)
            SpiritProgression.restoreMana(level, new SpiritTarget.Fixed(block),
                    context.formula().caster() instanceof LivingEntity caster ? caster : null, this.amount.evaluate(context.formula()));
    }
}
