package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.data.spirit.FlightAction;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

public record AssistAction(Holder<Ability> ability) implements FlightAction {
    public static final MapCodec<AssistAction> CODEC = Ability.CODEC.fieldOf("ability").xmap(AssistAction::new, AssistAction::ability);

    @Override
    public MapCodec<AssistAction> codec() {
        return CODEC;
    }

    @Override
    public boolean supportsActor(LivingEntity actor) {
        return true;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritService.assist(context, this.ability);
    }
}
