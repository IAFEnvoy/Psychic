package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;

import java.util.UUID;

public record RecoveryToken(UUID spirit, UUID fracture) {
    public static final Codec<RecoveryToken> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("spirit").forGetter(RecoveryToken::spirit),
            UUIDUtil.CODEC.fieldOf("fracture").forGetter(RecoveryToken::fracture)
    ).apply(i, RecoveryToken::new));
}
