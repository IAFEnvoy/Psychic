package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public record MaterialLanguage(String language, Map<Identifier, List<String>> items,
                               Map<Identifier, List<String>> blocks,
                               Map<String, Integer> units, Map<String, Integer> quantities, Map<String, Integer> digits,
                               Optional<String> ten) {
    private static final Codec<String> WORD = Codec.string(1, 80);
    private static final Codec<Map<Identifier, List<String>>> NAMES = Codec.unboundedMap(Identifier.CODEC, WORD.listOf());
    private static final Codec<Map<String, Integer>> AMOUNTS = Codec.unboundedMap(WORD, Codec.intRange(1, 64));
    public static final Codec<MaterialLanguage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.string(0, 16).optionalFieldOf("language", "").forGetter(MaterialLanguage::language),
            NAMES.optionalFieldOf("items", Map.of()).forGetter(MaterialLanguage::items),
            NAMES.optionalFieldOf("blocks", Map.of()).forGetter(MaterialLanguage::blocks),
            AMOUNTS.optionalFieldOf("units", Map.of()).forGetter(MaterialLanguage::units),
            AMOUNTS.optionalFieldOf("quantities", Map.of()).forGetter(MaterialLanguage::quantities),
            Codec.unboundedMap(Codec.string(1, 1), Codec.intRange(0, 9)).optionalFieldOf("digits", Map.of()).forGetter(MaterialLanguage::digits),
            Codec.string(1, 1).optionalFieldOf("ten").forGetter(MaterialLanguage::ten)
    ).apply(instance, MaterialLanguage::new));
}
