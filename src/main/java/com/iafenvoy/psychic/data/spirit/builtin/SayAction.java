package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public record SayAction(Component text) implements SpiritAction {
    public static final MapCodec<SayAction> CODEC = MiscCodecs.TRANSLATABLE_COMPONENT.fieldOf("text").xmap(SayAction::new, SayAction::text);

    @Override
    public MapCodec<SayAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return Result.success(this.text);
    }
}
