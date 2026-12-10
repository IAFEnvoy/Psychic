package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.data.spirit.ScriptCallbacks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public record ScriptAction(Identifier callback) implements SpiritAction {
    public static final MapCodec<ScriptAction> CODEC = Identifier.CODEC.fieldOf("callback").xmap(ScriptAction::new, ScriptAction::callback);

    @Override
    public MapCodec<ScriptAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return ScriptCallbacks.execute(this.callback, context);
    }
}
