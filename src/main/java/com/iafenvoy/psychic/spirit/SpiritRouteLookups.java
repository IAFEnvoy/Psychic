package com.iafenvoy.psychic.spirit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.iafenvoy.assistant.model.ModelClient;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.Tags;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

enum SpiritRouteLookups {
    REGISTRY("lookup_registry",
            "Search loaded registries by ID or list entries of one registry by ID, path or name. Include namespaced IDs in task arguments.",
            List.of(), "registry", "query"),
    TAG("lookup_tag",
            "Search tags in a registry by ID or display name, or list tags containing an entry ID. Returns a sample of members and total member count.",
            List.of("registry"), "registry", "query", "entry"),
    RECIPE("lookup_recipe",
            "Find loaded recipes by recipe ID, recipe type, or input/output item IDs or #tag IDs. Returns ingredient alternatives and advertised results. Supply at least one filter.",
            List.of(), "query", "type", "input", "output");

    private static final int QUERY_LIMIT = 128;
    private static final int RESULT_LIMIT = 6;
    private static final int MEMBER_LIMIT = 8;
    private static final int OBSERVATION_LIMIT = 6_000;
    private final ModelClient.Function function;
    private final Set<String> keys;

    SpiritRouteLookups(String name, String description, List<String> required, String... keys) {
        this.keys = Set.of(keys);
        JsonObject properties = new JsonObject();
        for (String key : keys) {
            JsonObject property = new JsonObject();
            property.addProperty("type", "string");
            property.addProperty("maxLength", QUERY_LIMIT);
            properties.add(key, property);
        }
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.addProperty("additionalProperties", false);
        schema.add("properties", properties);
        JsonArray mandatory = new JsonArray();
        required.forEach(mandatory::add);
        schema.add("required", mandatory);
        this.function = new ModelClient.Function(name, description, schema);
    }

    ModelClient.Function function() {
        return this.function;
    }

    JsonObject query(ServerLevel level, MaterialWords words, JsonObject arguments) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (var entry : arguments.entrySet()) {
            if (!this.keys.contains(entry.getKey())
                    || !(entry.getValue() instanceof JsonPrimitive value) || !value.isString()
                    || value.getAsString().length() > QUERY_LIMIT)
                return error("invalid_arguments");
            fields.put(entry.getKey(), MaterialWords.normalize(value.getAsString()));
        }
        String registry = fields.getOrDefault("registry", "");
        String query = fields.getOrDefault("query", "");
        if (this == REGISTRY && registry.isEmpty()) {
            return result(Stream.concat(level.registryAccess().listRegistryKeys().map(ResourceKey::identifier),
                            BuiltInRegistries.REGISTRY.keySet().stream()).distinct()
                    .filter(id -> rank(query, id, "") < Integer.MAX_VALUE)
                    .sorted(Comparator.<Identifier>comparingInt(id -> rank(query, id, "")).thenComparing(Comparator.naturalOrder()))
                    .map(id -> entry(id, "")));
        }
        if (this == RECIPE) return recipes(level, fields, query);
        Identifier registryId = Identifier.tryParse(registry);
        if (registry.isEmpty() || registryId == null) return error("invalid_registry");
        HolderLookup.RegistryLookup<?> lookup = level.registryAccess().lookup(ResourceKey.createRegistryKey(registryId)).orElse(null);
        if (lookup == null) lookup = BuiltInRegistries.REGISTRY.getValue(registryId);
        if (lookup == null) return error("unknown_registry");
        return this == REGISTRY ? entries(lookup, words, query) : tags(lookup, words, query, fields.getOrDefault("entry", ""));
    }

    private static JsonObject entries(HolderLookup.RegistryLookup<?> lookup, MaterialWords words, String query) {
        var aliases = lookup.key().equals(Registries.ITEM) ? words.itemIds(query)
                : lookup.key().equals(Registries.BLOCK) ? words.blockIds(query) : Set.<Identifier>of();
        return result(lookup.listElements().map(holder -> {
                    Identifier id = holder.key().identifier();
                    String key = switch (holder.value()) {
                        case Item item -> item.getDescriptionId();
                        case Block block -> block.getDescriptionId();
                        case EntityType<?> type -> type.getDescriptionId();
                        default -> "";
                    };
                    return new Match(id, key, aliases.contains(id) ? 0 : rank(query, id, key));
                }).filter(Match::found).sorted(Match.ORDER)
                .map(match -> entry(match.id(), match.translationKey())));
    }

    private static <T> JsonObject tags(HolderLookup.RegistryLookup<T> lookup, MaterialWords words, String query, String member) {
        Identifier memberId = Identifier.tryParse(member);
        Holder<T> holder = member.isEmpty() || memberId == null ? null
                : lookup.get(ResourceKey.create(ResourceKey.<T>createRegistryKey(lookup.key().identifier()), memberId)).orElse(null);
        if (!member.isEmpty() && holder == null) return error("unknown_entry");
        String name = query.startsWith("#") ? query.substring(1) : query;
        List<String> aliases = lookup.key().equals(Registries.ITEM) ? words.itemArguments(query) : List.of();
        return result(lookup.listTags().filter(tag -> holder == null || tag.contains(holder))
                .map(tag -> {
                    Identifier id = tag.key().location();
                    String key = Tags.getTagTranslationKey(tag.key());
                    return Map.entry(tag, new Match(id, key, aliases.contains("#" + id) ? 0 : rank(name, id, key)));
                })
                .filter(candidate -> candidate.getValue().found()).sorted(Map.Entry.comparingByValue(Match.ORDER))
                .map(candidate -> {
                    HolderSet.Named<T> tag = candidate.getKey();
                    JsonObject data = entry(tag.key().location(), candidate.getValue().translationKey());
                    data.addProperty("id", "#" + tag.key().location());
                    data.addProperty("member_count", tag.size());
                    data.add("members", identifiers(tag.stream().flatMap(value -> value.unwrapKey().stream())
                            .map(ResourceKey::identifier).limit(MEMBER_LIMIT)));
                    return data;
                }));
    }

    private static JsonObject recipes(ServerLevel level, Map<String, String> fields, String query) {
        String type = fields.getOrDefault("type", "");
        String input = fields.getOrDefault("input", "");
        String output = fields.getOrDefault("output", "");
        if (query.isEmpty() && type.isEmpty() && input.isEmpty() && output.isEmpty()) return error("missing_recipe_filter");
        Identifier typeId = Identifier.tryParse(type);
        if (!type.isEmpty() && (typeId == null || !BuiltInRegistries.RECIPE_TYPE.containsKey(typeId)))
            return error("unknown_recipe_type");
        Predicate<Holder<Item>> inputFilter = itemFilter(input);
        Predicate<Holder<Item>> outputFilter = itemFilter(output);
        if (inputFilter == null || outputFilter == null) return error("unknown_item_or_tag");
        ContextMap context = SlotDisplayContext.fromLevel(level);
        return result(level.getServer().getRecipeManager().getRecipes().stream()
                .filter(recipe -> type.isEmpty() || typeId.equals(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.value().getType())))
                .map(recipe -> Map.entry(recipe, new Match(recipe.id().identifier(), "", rank(query, recipe.id().identifier(), ""))))
                .filter(candidate -> candidate.getValue().found()).sorted(Map.Entry.comparingByValue(Match.ORDER))
                .map(Map.Entry::getKey)
                .filter(recipe -> input.isEmpty() || recipe.value().placementInfo().ingredients().stream()
                        .anyMatch(ingredient -> ingredient.items().anyMatch(inputFilter)))
                .<JsonObject>mapMulti((recipe, accepted) -> {
                    List<ItemStack> outputs = recipe.value().display().stream()
                            .filter(display -> display.isEnabled(level.enabledFeatures()))
                            .flatMap(display -> display.result().resolve(context, SlotDisplay.ItemStackContentsFactory.INSTANCE))
                            .limit(16).filter(stack -> !stack.isEmpty() && outputFilter.test(stack.getItem().builtInRegistryHolder()))
                            .limit(4).toList();
                    if (output.isEmpty() || !outputs.isEmpty()) accepted.accept(recipe(recipe, outputs));
                }));
    }

    private static @Nullable Predicate<Holder<Item>> itemFilter(String text) {
        if (text.isEmpty()) return ignored -> true;
        if (text.startsWith("#")) {
            Identifier id = Identifier.tryParse(text.substring(1));
            if (id == null) return null;
            return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, id))
                    .<Predicate<Holder<Item>>>map(tag -> tag::contains).orElse(null);
        }
        Identifier id = Identifier.tryParse(text);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        return item -> item.is(id);
    }

    private static JsonObject recipe(RecipeHolder<?> recipe, List<ItemStack> outputs) {
        JsonObject data = entry(recipe.id().identifier(), "");
        data.addProperty("type", String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.value().getType())));
        JsonArray results = new JsonArray();
        for (ItemStack output : outputs) {
            JsonObject stack = entry(BuiltInRegistries.ITEM.getKey(output.getItem()), "");
            stack.addProperty("count", output.getCount());
            results.add(stack);
        }
        data.add("outputs", results);
        var ingredients = recipe.value().placementInfo().ingredients();
        JsonArray inputs = new JsonArray();
        ingredients.stream().limit(9).map(SpiritRouteLookups::ingredient).forEach(inputs::add);
        data.add("ingredients", inputs);
        data.addProperty("ingredient_count", ingredients.size());
        return data;
    }

    private static JsonObject ingredient(Ingredient ingredient) {
        JsonObject data = new JsonObject();
        if (!ingredient.isCustom()) ingredient.getValues().unwrapKey().ifPresent(tag -> data.addProperty("tag", "#" + tag.location()));
        data.add("items", identifiers(ingredient.items().flatMap(item -> item.unwrapKey().stream())
                .map(ResourceKey::identifier).limit(MEMBER_LIMIT)));
        return data;
    }

    private static JsonArray identifiers(Stream<Identifier> ids) {
        JsonArray array = new JsonArray();
        ids.map(Identifier::toString).forEach(array::add);
        return array;
    }

    private static int rank(String query, Identifier id, String translationKey) {
        if (query.isEmpty() || id.toString().equals(query)) return 0;
        String path = words(id.getPath());
        String name = translationKey.isEmpty() ? "" : MaterialWords.normalize(Language.getInstance().getOrDefault(translationKey, ""));
        if (id.getPath().equals(query) || path.equals(words(query)) || name.equals(query)) return 1;
        return id.toString().contains(query) || path.contains(words(query)) || name.contains(query) ? 2 : Integer.MAX_VALUE;
    }

    private static String words(String value) {
        return value.replace('_', ' ').replace('/', ' ');
    }

    private static JsonObject entry(Identifier id, String translationKey) {
        JsonObject data = new JsonObject();
        data.addProperty("id", id.toString());
        if (!translationKey.isEmpty()) data.addProperty("translation_key", translationKey);
        return data;
    }

    private static JsonObject result(Stream<JsonObject> matches) {
        JsonObject result = new JsonObject();
        JsonArray entries = new JsonArray();
        int length = 0;
        boolean truncated = false;
        var iterator = matches.limit(RESULT_LIMIT + 1L).iterator();
        while (iterator.hasNext()) {
            JsonObject entry = iterator.next();
            length += entry.toString().length();
            if (entries.size() == RESULT_LIMIT || length > OBSERVATION_LIMIT) {
                truncated = true;
                break;
            }
            entries.add(entry);
        }
        result.add("matches", entries);
        result.addProperty("truncated", truncated);
        return result;
    }

    private static JsonObject error(String reason) {
        JsonObject result = new JsonObject();
        result.addProperty("error", reason);
        return result;
    }

    private record Match(Identifier id, String translationKey, int rank) {
        private static final Comparator<Match> ORDER = Comparator.comparingInt(Match::rank).thenComparing(Match::id);

        boolean found() {
            return this.rank < Integer.MAX_VALUE;
        }
    }
}
