package com.iafenvoy.psychic.spirit;

import com.iafenvoy.assistant.routing.DirectiveContract;
import com.iafenvoy.assistant.routing.DirectiveGrammar;
import com.iafenvoy.assistant.routing.RoutingGrammar;
import com.iafenvoy.assistant.routing.RoutingLexicon;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.module.SpiritModules;
import com.iafenvoy.psychic.module.builtin.ScriptActions;
import com.iafenvoy.psychic.task.SpiritTasks;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.EntityBlock;

import java.util.*;
import java.util.function.BiFunction;

public final class SpiritDirectiveRouting {
    private static final Identifier SCOPE = Psychic.id("spirit_call");
    private static final Map<Identifier, BiFunction<ServerPlayer, String, List<String>>> SLOT_RESOLVERS = new HashMap<>();

    private SpiritDirectiveRouting() {
    }

    /**
     * Values must be canonical argument strings. The callback is a read-only lookup on the server thread.
     */
    public static void registerSlot(Identifier id, BiFunction<ServerPlayer, String, List<String>> resolver) {
        if (SLOT_RESOLVERS.putIfAbsent(id, resolver) != null)
            throw new IllegalArgumentException("Duplicate spirit routing slot " + id);
    }

    static Map<Identifier, List<String>> triggerConcepts(ServerPlayer player, SpiritTarget target,
                                                         List<Holder.Reference<SpiritBehavior>> tasks) {
        ServerLevel level = player.level();
        return SpiritModules.triggerConcepts(level, target, tasks);
    }

    static DirectiveGrammar.Parse parse(ServerPlayer player, String text, MaterialWords words,
                                        Map<Identifier, List<String>> triggerConcepts) {
        String language = text.codePoints().anyMatch(point -> Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN)
                ? "zh" : "en";
        MinecraftServer server = player.level().getServer();
        Map<String, List<String>> lexicon = RoutingLexicon.forScope(server, SCOPE).concepts().getOrDefault(language, Map.of());
        Map<Identifier, List<String>> triggers = new HashMap<>();
        triggerConcepts.forEach((operation, concepts) -> {
            List<String> aliases = concepts.stream().flatMap(concept -> lexicon.getOrDefault(concept, List.of()).stream()).distinct().toList();
            if (!aliases.isEmpty()) triggers.put(operation, aliases);
        });
        return RoutingGrammar.forScope(server, SCOPE, language).withOperationWords(triggers).parse(text, (field, fragment) -> switch (field) {
            case "item" -> words.itemIds(fragment).stream()
                    .filter(id -> BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).isPresent())
                    .sorted().map(Identifier::toString).toList();
            case "container" -> words.blockIds(fragment).stream()
                    .filter(id -> BuiltInRegistries.BLOCK.getOptional(id).orElse(null) instanceof EntityBlock)
                    .sorted().map(Identifier::toString).toList();
            case "count" -> {
                int amount = words.quantity(fragment);
                yield amount > 0 ? List.of(Integer.toString(amount)) : List.of();
            }
            default -> customSlot(player, field, fragment);
        });
    }

    private static List<String> customSlot(ServerPlayer player, String field, String fragment) {
        if (!field.contains(":")) return List.of();
        Identifier id = Identifier.tryParse(field);
        if (id == null) return List.of();
        BiFunction<ServerPlayer, String, List<String>> resolver = SLOT_RESOLVERS.get(id);
        try {
            return resolver == null ? ScriptActions.resolveSlot(id, player, fragment) : List.copyOf(resolver.apply(player, fragment));
        } catch (RuntimeException error) {
            Psychic.LOGGER.debug("Spirit routing slot {} failed", id, error);
            return List.of();
        }
    }

    static Decision bind(ServerPlayer player, SpiritTarget target, List<Holder.Reference<SpiritBehavior>> tasks,
                         MaterialWords words, DirectiveGrammar.Parse parse) {
        return switch (parse.status()) {
            case NO_MATCH -> Decision.PASS;
            case AMBIGUOUS -> Decision.error("psychic.reply.directive_ambiguous");
            case LIMIT -> Decision.error("psychic.reply.unknown");
            case MATCH -> bindFields(player, target, tasks, words, parse.fields());
        };
    }

    private static Decision bindFields(ServerPlayer player, SpiritTarget target, List<Holder.Reference<SpiritBehavior>> tasks,
                                       MaterialWords words, Map<String, String> fields) {
        if ("negative".equals(fields.get("polarity"))) return Decision.error("psychic.reply.directive_negated");
        List<SpiritService.TaskCall> results = new ArrayList<>();
        boolean accepts = false;
        boolean known = false;
        for (Holder.Reference<SpiritBehavior> task : tasks) {
            SpiritBehavior behavior = task.value();
            DirectiveContract contract = behavior.routing().orElse(null);
            if (contract == null || !contract.operation().toString().equals(fields.get("operation"))) continue;
            known = true;
            if (!contract.accepts(fields) || !behavior.action().supportsActor(player)
                    || !SpiritTasks.requirements(player.level(), target, behavior)) continue;
            accepts = true;
            contract.bind(fields).flatMap(arguments -> behavior.resolveArguments(words, arguments))
                    .map(arguments -> new SpiritService.TaskCall(task.key().identifier(), arguments)).ifPresent(results::add);
        }
        if (!known) return Decision.PASS;
        if (results.size() > 1) return Decision.error("psychic.reply.directive_ambiguous");
        if (results.isEmpty())
            return Decision.error(accepts ? "psychic.reply.directive_missing" : "psychic.reply.directive_unsupported");
        return new Decision(Optional.of(results.getFirst()), Optional.empty());
    }

    record Decision(Optional<SpiritService.TaskCall> call, Optional<String> reply) {
        private static final Decision PASS = new Decision(Optional.empty(), Optional.empty());

        private static Decision error(String message) {
            return new Decision(Optional.empty(), Optional.of(message));
        }
    }
}
