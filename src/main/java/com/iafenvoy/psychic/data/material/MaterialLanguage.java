package com.iafenvoy.psychic.data.material;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;

//TODO::Extensible
public record MaterialLanguage(String language, Map<Identifier, List<String>> items,
                               Map<Identifier, List<String>> blocks, Map<String, Integer> units,
                               Map<String, Integer> quantities, Map<String, Integer> digits, Optional<String> ten) {
    public static final Codec<MaterialLanguage> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.string(0, 16).optionalFieldOf("language", "").forGetter(MaterialLanguage::language),
            Codec.unboundedMap(Identifier.CODEC, Codec.STRING.listOf()).optionalFieldOf("items", Map.of()).forGetter(MaterialLanguage::items),
            Codec.unboundedMap(Identifier.CODEC, Codec.STRING.listOf()).optionalFieldOf("blocks", Map.of()).forGetter(MaterialLanguage::blocks),
            Codec.unboundedMap(Codec.STRING, Codec.intRange(1, 64)).optionalFieldOf("units", Map.of()).forGetter(MaterialLanguage::units),
            Codec.unboundedMap(Codec.STRING, Codec.intRange(1, 64)).optionalFieldOf("quantities", Map.of()).forGetter(MaterialLanguage::quantities),
            Codec.unboundedMap(Codec.string(1, 1), Codec.intRange(0, 9)).optionalFieldOf("digits", Map.of()).forGetter(MaterialLanguage::digits),
            Codec.string(1, 1).optionalFieldOf("ten").forGetter(MaterialLanguage::ten)
    ).apply(i, MaterialLanguage::new));
}
