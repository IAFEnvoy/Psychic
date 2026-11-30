package com.iafenvoy.psychic.network;

import com.iafenvoy.assistant.client.RegistryTextNames;
import com.iafenvoy.assistant.text.TextAnnotations.Candidate;
import com.iafenvoy.assistant.text.TextAnnotator.Name;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.Tags;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class SpiritCallRegistries {
    private static final RegistryAccess BUILTIN = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    private static final List<Source<?>> SOURCES = List.of(
            named(Registries.ITEM, Item::getDescriptionId),
            named(Registries.BLOCK, Block::getDescriptionId),
            named(Registries.ENTITY_TYPE, EntityType::getDescriptionId),
            named(Registries.MOB_EFFECT, MobEffect::getDescriptionId),
            named(Registries.ATTRIBUTE, Attribute::getDescriptionId),
            described(Registries.VILLAGER_PROFESSION, VillagerProfession::name),
            described(Registries.ENCHANTMENT, Enchantment::description),
            described(Registries.PAINTING_VARIANT, painting -> painting.title().orElse(null)),
            described(Registries.TRIM_MATERIAL, TrimMaterial::description),
            described(Registries.TRIM_PATTERN, TrimPattern::description),
            described(Registries.INSTRUMENT, Instrument::description),
            described(Registries.JUKEBOX_SONG, JukeboxSong::description),
            byId(Registries.BIOME, "biome"),
            byId(Registries.DIMENSION_TYPE, "dimension_type"),
            new Source<>(Registries.POTION, (id, potion) -> Stream.concat(Stream.of(id.toLanguageKey("potion")),
                    Stream.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW)
                            .map(item -> item.getDescriptionId() + ".effect." + potion.name()))),
            new Source<>(Registries.BANNER_PATTERN, (id, pattern) -> Stream.concat(Stream.of(pattern.translationKey()),
                    Arrays.stream(DyeColor.values()).map(color -> pattern.translationKey() + "." + color.getName())))
    );
    private static final Map<Identifier, Source<?>> BY_ID = SOURCES.stream()
            .collect(Collectors.toUnmodifiableMap(source -> source.key().identifier(), Function.identity()));

    private SpiritCallRegistries() {
    }

    static void collect(List<Name> names, RegistryAccess access, Language language, Set<ResourceKey<Level>> dimensions,
                        List<Identifier> structures, List<Identifier> structureTags) {
        for (Source<?> source : SOURCES) source.collect(names, access, language);
        for (ResourceKey<Level> dimension : dimensions) {
            Identifier id = dimension.identifier();
            RegistryTextNames.translated(language, Registries.DIMENSION.identifier(), id, false, id.toLanguageKey("dimension"))
                    .ifPresent(names::add);
        }
        for (Identifier id : structures)
            RegistryTextNames.translated(language, Registries.STRUCTURE.identifier(), id, false, id.toLanguageKey("structure"))
                    .ifPresent(names::add);
        for (Identifier id : structureTags)
            RegistryTextNames.translated(language, Registries.STRUCTURE.identifier(), id, true,
                    Tags.getTagTranslationKey(TagKey.create(Registries.STRUCTURE, id))).ifPresent(names::add);
    }

    static boolean exists(ServerLevel level, Candidate candidate) {
        if (candidate.registry().equals(Registries.DIMENSION.identifier()))
            return !candidate.tag() && level.getServer().levelKeys().contains(ResourceKey.create(Registries.DIMENSION, candidate.id()));
        if (candidate.registry().equals(Registries.STRUCTURE.identifier()))
            return exists(level.registryAccess(), Registries.STRUCTURE, candidate);
        Source<?> source = BY_ID.get(candidate.registry());
        return source != null && exists(level.registryAccess(), source.key(), candidate);
    }

    private static <T> boolean exists(RegistryAccess access, ResourceKey<Registry<T>> key, Candidate candidate) {
        return lookup(access, key).filter(registry -> candidate.tag()
                ? registry.get(TagKey.create(key, candidate.id())).filter(set -> set.size() > 0).isPresent()
                : registry.containsKey(candidate.id())).isPresent();
    }

    private static <T> Optional<Registry<T>> lookup(RegistryAccess access, ResourceKey<Registry<T>> key) {
        return access.lookup(key).or(() -> BUILTIN.lookup(key));
    }

    private static <T> Source<T> named(ResourceKey<Registry<T>> key, Function<T, String> translationKey) {
        return new Source<>(key, (id, value) -> Stream.of(translationKey.apply(value)));
    }

    private static <T> Source<T> described(ResourceKey<Registry<T>> key, Function<T, Component> name) {
        return new Source<>(key, (id, value) -> {
            Component component = name.apply(value);
            return component != null && component.getContents() instanceof TranslatableContents translated
                    && translated.getArgs().length == 0 ? Stream.of(translated.getKey()) : Stream.empty();
        });
    }

    private static <T> Source<T> byId(ResourceKey<Registry<T>> key, String prefix) {
        return new Source<>(key, (id, value) -> Stream.of(id.toLanguageKey(prefix)));
    }

    private record Source<T>(ResourceKey<Registry<T>> key, BiFunction<Identifier, T, Stream<String>> translationKeys) {
        void collect(List<Name> names, RegistryAccess access, Language language) {
            lookup(access, this.key).ifPresent(registry -> {
                names.addAll(RegistryTextNames.collect(registry, language, this.translationKeys));
                names.addAll(RegistryTextNames.collectTags(registry, language));
            });
        }
    }
}
