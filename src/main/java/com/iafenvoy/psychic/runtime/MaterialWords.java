package com.iafenvoy.psychic.runtime;

import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.assistant.text.TextAnnotator;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.material.MaterialLanguage;
import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Resolves material words to registry entries and tags.
 */
public final class MaterialWords {
    private static final Set<Identifier> FALLBACK_LANGUAGES = Set.of(Psychic.id("en_us"), Psychic.id("zh_cn"));
    private static final MaterialWords DEFAULTS = new MaterialWords(List.of(), "", TextAnnotations.EMPTY);
    private final Map<String, Set<Identifier>> items = new HashMap<>();
    private final Map<String, Set<Identifier>> blocks = new HashMap<>();
    private final Map<String, Set<Identifier>> localizedItems = new HashMap<>();
    private final Map<String, Set<Identifier>> localizedBlocks = new HashMap<>();
    private final Map<String, Set<Identifier>> localizedItemTags = new HashMap<>();
    private final Map<String, IntSet> localizedQuantities = new HashMap<>();
    private final Map<String, Integer> units = new HashMap<>();
    private final Map<String, Integer> quantities = new HashMap<>();
    private final Map<String, Integer> digits = new HashMap<>();
    private final @Nullable String ten;
    private final Pattern count;
    private final Pattern prefix;
    private final Pattern suffix;
    private final Pattern multiplied;
    private final Pattern quantityMentions;

    private MaterialWords(List<MaterialLanguage> languages, String text, TextAnnotations annotations) {
        String tens = null;
        for (MaterialLanguage language : languages) {
            language.items().forEach((id, words) -> words.forEach(word -> add(this.items, word, id)));
            language.blocks().forEach((id, words) -> words.forEach(word -> add(this.blocks, word, id)));
            language.units().forEach((word, amount) -> putAmount(this.units, word, amount));
            language.quantities().forEach((word, amount) -> putAmount(this.quantities, word, amount));
            language.digits().forEach((word, amount) -> {
                String symbol = normalize(word);
                if (symbol.length() == 1) this.digits.put(symbol, amount);
            });
            String symbol = language.ten().map(MaterialWords::normalize).orElse("");
            if (symbol.length() == 1) tens = symbol;
        }
        for (TextAnnotations.Reference ref : annotations.references()) {
            String name = ref.span().text(text);
            for (TextAnnotations.Candidate candidate : ref.candidates()) {
                if (candidate.registry().equals(Registries.ITEM.identifier()))
                    add(candidate.tag() ? this.localizedItemTags : this.localizedItems, name, candidate.id());
                if (!candidate.tag() && candidate.registry().equals(Registries.BLOCK.identifier()))
                    add(this.localizedBlocks, name, candidate.id());
            }
        }
        for (TextAnnotations.Quantity quantity : annotations.quantities()) {
            String word = normalize(quantity.span().text(text));
            this.localizedQuantities.computeIfAbsent(word, ignored -> new IntOpenHashSet()).add(quantity.value());
        }
        this.ten = tens;
        Set<String> symbols = new HashSet<>(this.digits.keySet());
        if (this.ten != null) symbols.add(this.ten);
        String number = "(?:[0-9]{1,2}(?![0-9])|" + alternatives(symbols) + "{1,3})";
        String unit = alternatives(this.units.keySet());
        String fixed = alternatives(this.quantities.keySet());
        String localized = alternatives(this.localizedQuantities.keySet());
        String quantity = "(?:" + localized + "|" + fixed + "|" + number + "(?: *" + unit + ")?)";
        this.count = Pattern.compile("(" + number + ")(?: *(" + unit + "))?");
        this.prefix = Pattern.compile("(" + quantity + ") *(.+)");
        this.multiplied = Pattern.compile("(.+?) *[x×] *(" + quantity + ")");
        this.suffix = Pattern.compile("(.+?) *(" + localized + "|" + fixed + "|" + number + " *" + unit + ")");
        this.quantityMentions = Pattern.compile("(?<![a-z0-9_:])" + quantity + "(?![a-z0-9_:])");
    }

    public static MaterialWords defaults() {
        return DEFAULTS;
    }

    public static MaterialWords fromAnnotations(String text, TextAnnotations annotations) {
        return annotations.values().isEmpty() ? DEFAULTS : new MaterialWords(List.of(), text, annotations);
    }

    public static MaterialWords forLanguage(String locale, Map<Identifier, MaterialLanguage> entries) {
        return new MaterialWords(languages(locale, entries), "", TextAnnotations.EMPTY);
    }

    private static List<MaterialLanguage> languages(String locale, Map<Identifier, MaterialLanguage> entries) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().language().isEmpty()
                        || entry.getValue().language().equals(locale) || FALLBACK_LANGUAGES.contains(entry.getKey()))
                .sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue)
                .sorted(Comparator.comparingInt(entry -> entry.language().equals(locale) ? 1 : 0)).toList();
    }

    public List<TextAnnotator.Name> aliasNames() {
        List<TextAnnotator.Name> aliases = new ArrayList<>();
        this.items.forEach((name, ids) -> ids.stream().filter(BuiltInRegistries.ITEM::containsKey).sorted().forEach(id ->
                aliases.add(new TextAnnotator.Name(name, new TextAnnotations.Candidate(Registries.ITEM.identifier(), id, Optional.empty())))));
        this.blocks.forEach((name, ids) -> ids.stream().filter(BuiltInRegistries.BLOCK::containsKey).sorted().forEach(id ->
                aliases.add(new TextAnnotator.Name(name, new TextAnnotations.Candidate(Registries.BLOCK.identifier(), id, Optional.empty())))));
        return aliases;
    }

    /**
     * Receives the annotator's normalized text and returns ranges in that text.
     */
    public List<TextAnnotations.Quantity> quantityMentions(String text) {
        List<TextAnnotations.Quantity> found = new ArrayList<>();
        Matcher matcher = this.quantityMentions.matcher(text);
        while (matcher.find()) {
            int value = this.amount(matcher.group());
            if (value >= 1 && value <= 64)
                found.add(new TextAnnotations.Quantity(new TextAnnotations.Span(matcher.start(), matcher.end()), value));
        }
        return found;
    }

    public @Nullable Item item(String text) {
        Item item = resolve(this.itemIds(text), BuiltInRegistries.ITEM);
        return item == Items.AIR ? null : item;
    }

    public @Nullable Block block(String text) {
        return resolve(this.blockIds(text), BuiltInRegistries.BLOCK);
    }

    Set<Identifier> itemIds(String text) {
        return this.ids(text, this.items, this.localizedItems, BuiltInRegistries.ITEM);
    }

    Set<Identifier> blockIds(String text) {
        return this.ids(text, this.blocks, this.localizedBlocks, BuiltInRegistries.BLOCK);
    }

    private List<String> itemTagArguments(String word) {
        if (word.startsWith("#")) {
            Identifier id = Identifier.tryParse(word.substring(1));
            return id != null && hasItemTag(id) ? List.of("#" + id) : List.of();
        }
        return this.localizedItemTags.getOrDefault(word, Set.of()).stream().filter(MaterialWords::hasItemTag)
                .sorted().map(id -> "#" + id).toList();
    }

    List<String> itemArguments(String text) {
        String word = normalize(text);
        List<String> items = this.itemIds(word).stream()
                .filter(id -> BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).isPresent())
                .sorted().map(Identifier::toString).toList();
        return items.isEmpty() ? this.itemTagArguments(word) : items;
    }

    private static boolean hasItemTag(Identifier id) {
        return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, id)).filter(tag -> tag.size() > 0).isPresent();
    }

    int quantity(String text) {
        int amount = this.amount(normalize(text));
        return amount >= 1 && amount <= 64 ? amount : 0;
    }

    public MaterialSources.@Nullable Request request(String arguments) {
        return this.parseRequest(arguments, (name, amount) -> {
            Item item = this.item(name);
            return item == null ? null : new MaterialSources.Request(item, amount);
        });
    }

    public MaterialSources.@Nullable FetchRequest fetchRequest(String arguments) {
        return this.parseRequest(arguments, (name, amount) -> {
            List<String> candidates = this.itemArguments(name);
            if (candidates.size() != 1) return null;
            String material = candidates.getFirst();
            if (material.startsWith("#"))
                return new MaterialSources.FetchRequest(Either.right(TagKey.create(Registries.ITEM,
                        Identifier.parse(material.substring(1)))), amount);
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(material));
            return new MaterialSources.FetchRequest(Either.left(item), amount);
        });
    }

    private <T> @Nullable T parseRequest(String arguments, BiFunction<String, Integer, @Nullable T> resolve) {
        String text = normalize(arguments);
        T exact = resolve.apply(text, 1);
        if (exact != null) return exact;
        Matcher matcher = this.prefix.matcher(text);
        if (matcher.matches()) {
            int amount = this.quantity(matcher.group(1));
            T request = amount == 0 ? null : resolve.apply(matcher.group(2), amount);
            if (request != null) return request;
        }
        matcher = this.multiplied.matcher(text);
        if (!matcher.matches()) {
            matcher = this.suffix.matcher(text);
            if (!matcher.matches()) return null;
        }
        int amount = this.quantity(matcher.group(2));
        return amount == 0 ? null : resolve.apply(matcher.group(1), amount);
    }

    private int amount(String text) {
        Integer fixed = this.quantities.get(text);
        if (fixed != null) return fixed;
        Matcher matcher = this.count.matcher(text);
        if (!matcher.matches()) {
            IntSet values = this.localizedQuantities.get(text);
            return values != null && values.size() == 1 ? values.iterator().nextInt() : 0;
        }
        String number = matcher.group(1);
        int value = Character.isDigit(number.charAt(0)) ? Integer.parseInt(number) : this.writtenNumber(number);
        return value * (matcher.group(2) == null ? 1 : this.units.get(matcher.group(2)));
    }

    private int writtenNumber(String number) {
        if (this.ten == null) return this.digits.getOrDefault(number, 0);
        if (number.length() == 1) return number.equals(this.ten) ? 10 : this.digits.getOrDefault(number, 0);
        int tens = number.indexOf(this.ten);
        if (tens < 0 || tens > 1 || number.length() - tens > 2) return 0;
        int high = tens == 0 ? 1 : this.digits.getOrDefault(number.substring(0, tens), 0);
        int low = tens + 1 == number.length() ? 0 : this.digits.getOrDefault(number.substring(tens + 1), -1);
        return high > 0 && low >= 0 ? high * 10 + low : 0;
    }

    public static String normalize(String text) {
        return TextAnnotator.normalize(text);
    }

    private Set<Identifier> ids(String text, Map<String, Set<Identifier>> aliases,
                                Map<String, Set<Identifier>> localized, Registry<?> registry) {
        String word = normalize(text);
        if (word.isEmpty()) return Set.of();
        Identifier id = Identifier.tryParse(word);
        if (id != null && word.contains(":")) return registry.containsKey(id) ? Set.of(id) : Set.of();
        Set<Identifier> ids = aliases.get(word);
        if (ids == null) ids = localized.get(word);
        if (ids == null && id != null && registry.containsKey(id)) return Set.of(id);
        return ids == null ? Set.of() : ids;
    }

    private static <T> @Nullable T resolve(Set<Identifier> ids, Registry<T> registry) {
        return ids.size() == 1 ? registry.getOptional(ids.iterator().next()).orElse(null) : null;
    }

    private static void add(Map<String, Set<Identifier>> names, String text, Identifier id) {
        String word = normalize(text);
        if (!word.isEmpty()) names.computeIfAbsent(word, ignored -> new HashSet<>()).add(id);
    }

    private static void putAmount(Map<String, Integer> amounts, String text, int amount) {
        String word = normalize(text);
        if (!word.isEmpty()) amounts.put(word, amount);
    }

    private static String alternatives(Set<String> words) {
        if (words.isEmpty()) return "(?!)";
        return words.stream().sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote)
                .collect(Collectors.joining("|", "(?:", ")"));
    }
}
