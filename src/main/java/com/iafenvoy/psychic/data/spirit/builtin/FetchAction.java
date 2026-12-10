package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.data.spirit.FlightAction;
import com.iafenvoy.psychic.runtime.MaterialFetch;
import com.iafenvoy.psychic.runtime.MaterialSources;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

import java.util.Optional;

public enum FetchAction implements FlightAction {
    INSTANCE;
    public static final MapCodec<FetchAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<FetchAction> codec() {
        return CODEC;
    }

    @Override
    public boolean parsesArguments(String arguments) {
        return MaterialWords.defaults().fetchRequest(arguments) != null;
    }

    @Override
    public Optional<String> resolveArguments(MaterialWords words, String arguments) {
        return Optional.ofNullable(words.fetchRequest(arguments)).map(MaterialSources.FetchRequest::arguments);
    }

    @Override
    public boolean compactCommand() {
        return true;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return MaterialFetch.start(context);
    }
}
