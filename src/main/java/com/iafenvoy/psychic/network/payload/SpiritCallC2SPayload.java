package com.iafenvoy.psychic.network.payload;

import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.psychic.Psychic;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

public record SpiritCallC2SPayload(long id, String text, TextAnnotations annotations) implements CustomPacketPayload {
    public static final Type<SpiritCallC2SPayload> TYPE = new Type<>(Psychic.id("spirit_call"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpiritCallC2SPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, SpiritCallC2SPayload::id,
            ByteBufCodecs.stringUtf8(TextAnnotations.MAX_TEXT_LENGTH), SpiritCallC2SPayload::text,
            TextAnnotations.STREAM_CODEC, SpiritCallC2SPayload::annotations,
            SpiritCallC2SPayload::new);

    public static boolean isCall(String text) {
        return text.startsWith("!") || text.startsWith("！");
    }

    @Override
    public @NonNull Type<SpiritCallC2SPayload> type() {
        return TYPE;
    }
}
