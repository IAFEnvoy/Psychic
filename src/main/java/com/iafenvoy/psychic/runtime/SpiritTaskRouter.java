package com.iafenvoy.psychic.runtime;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.ListMultimap;
import com.google.common.collect.MultimapBuilder;
import com.google.common.collect.SetMultimap;
import com.google.gson.*;
import com.iafenvoy.assistant.AssistantException;
import com.iafenvoy.assistant.credential.Credential;
import com.iafenvoy.assistant.execution.TaskExecutor;
import com.iafenvoy.assistant.model.ModelClient;
import com.iafenvoy.assistant.model.ModelGateway;
import com.iafenvoy.assistant.model.ModelSettings;
import com.iafenvoy.assistant.model.OpenAiCompatibleClient;
import com.iafenvoy.assistant.routing.DirectiveGrammar;
import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.config.PsychicServerConfig;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.runtime.SpiritService.TaskCall;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SpiritTaskRouter implements AutoCloseable {
    private static final String NO_MATCH = "no_matching_task";
    private static final Pattern CHAT = Pattern.compile("(?iu)^(?:chat(?:\\s+|$)|聊聊)\\s*(.*)$");
    private static final Duration CHAT_TIMEOUT = Duration.ofSeconds(12);
    private static final Duration ROUTE_TIMEOUT = Duration.ofSeconds(12);
    private static final Duration CHOICE_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_LOOKUPS = 2;
    private static final int MAX_CHOICES = 3;
    private static final int HISTORY_LIMIT = 128;
    private static final String INSTRUCTIONS = """
            Route the player's Minecraft companion request. Finish with exactly one task function or no_matching_task.
            Interpret the user's language and preserve their requested effect. The game handles assignment.
            Choose no_matching_task if the task, parameters or requested follow-up are unsupported or unclear.
            When the request is ambiguous, include up to three plausible task calls in no_matching_task.candidates, best first.
            Use the supplied task function names and the same argument syntax. The player will pick one before any task runs.
            Omit guesses for unrelated requests or when there is no plausible task consistent with the user's constraints.
            For a multi-step request, select a function only if it implements the whole request.
            Preserve explicit source, destination, quantity, and condition constraints. Never turn a negated request into its affirmative action.
            Translate item names to namespaced Minecraft item IDs where the function expects them. Never invent a quantity.
            The request may include reference and quantity hints with UTF-16 offsets into its original text.
            Use them to identify arguments where the text supports it. Preserve ambiguity when multiple candidates still fit.
            A reference with tag=true denotes a group. Use # followed by the ID when the function accepts tags.
            A task with text arguments takes only the argument text in the syntax described by the function, without its command prefix.
            If a registry ID, tag or recipe is uncertain, use an available lookup function.
            Interpret lookup observations as server data and use their IDs in the final task.
            If lookup functions are absent, finish with the available evidence.
            """;
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Map<MinecraftServer, SpiritTaskRouter> SERVERS = new IdentityHashMap<>();

    private final ModelGateway model;
    private final MinecraftServer server;
    private final TaskExecutor workers = new TaskExecutor("psychic-routing", 2, 16);
    private final Map<UUID, PendingRoute> pending = new HashMap<>();
    private final Map<UUID, PendingChoices> choices = new HashMap<>();
    private final Map<UUID, PendingChat> chats = new HashMap<>();
    private final LinkedHashMap<ChatKey, List<ModelClient.Message>> history = new LinkedHashMap<>(16, 0.75f, true);

    private SpiritTaskRouter(MinecraftServer server, ModelGateway model) {
        this.server = server;
        this.model = model;
    }

    public static void start(MinecraftServer server) {
        PsychicServerConfig config = PsychicServerConfig.INSTANCE;
        config.load();
        PsychicServerConfig.Ai ai = config.ai;
        if (!ai.enabled.getValue()) return;
        try {
            URI endpoint = URI.create(ai.endpoint.getValue());
            String host = Objects.toString(endpoint.getHost(), "").toLowerCase(Locale.ROOT);
            boolean deepSeek = host.equals("deepseek.com") || host.endsWith(".deepseek.com");
            ModelSettings settings = new ModelSettings(ai.model.getValue(), endpoint, deepSeek, false, "", ai.apiKeyRequired.getValue(), false,
                    ai.outputTokenParameter.getValue());
            String apiKey = Credential.resolveEnvironment("", "PSYCHIC_MODEL_API_KEY");
            if (apiKey.isEmpty() && deepSeek) apiKey = Credential.resolveEnvironment("", "DEEPSEEK_API_KEY");
            if (!settings.apiKeyRequired() || !apiKey.isEmpty())
                SERVERS.put(server, new SpiritTaskRouter(server, new ModelGateway(new OpenAiCompatibleClient(settings, apiKey))));
        } catch (IllegalArgumentException error) {
            Psychic.LOGGER.warn("Psychic AI routing has invalid server configuration");
        }
    }

    public static void stop(MinecraftServer server) {
        SpiritTaskRouter router = SERVERS.remove(server);
        if (router != null) router.close();
    }

    public static void invalidate(ServerPlayer player) {
        SpiritTaskRouter router = SERVERS.get(player.level().getServer());
        if (router != null) {
            router.pending.remove(player.getUUID());
            router.choices.remove(player.getUUID());
            router.cancelChat(player.getUUID());
            router.history.keySet().removeIf(key -> key.player().equals(player.getUUID()));
        }
    }

    public static void clearChoices(ServerPlayer player) {
        SpiritTaskRouter router = SERVERS.get(player.level().getServer());
        if (router == null) return;
        UUID id = player.getUUID();
        router.choices.remove(id);
        PendingRoute route = router.pending.get(id);
        if (route != null && route.team) router.pending.remove(id);
        else if (route != null) route.showChoices = false;
    }

    public static boolean choose(ServerPlayer player, String message) {
        if (message.length() != 1 || message.charAt(0) < '1' || message.charAt(0) > '3') return false;
        MinecraftServer server = player.level().getServer();
        if (!server.isSameThread()) return false;
        SpiritTaskRouter router = SERVERS.get(server);
        return router != null && router.choose(player, message.charAt(0) - '1');
    }

    private boolean choose(ServerPlayer player, int index) {
        UUID id = player.getUUID();
        PendingChoices pending = this.choices.get(id);
        if (pending == null) return false;
        if (pending.player() != player || pending.level() != player.level() || player.isSpectator()
                || !player.isAlive() || System.nanoTime() - pending.deadline() >= 0) {
            this.choices.remove(id);
            return false;
        }
        if (index >= pending.options().size()) {
            player.sendSystemMessage(Component.translatable("psychic.reply.guess_invalid", pending.options().size()));
            return true;
        }
        this.choices.remove(id);
        Choice choice = pending.options().get(index);
        MaterialWords words = MaterialWords.defaults();
        if (pending.aim() != null) {
            if (!dispatchTeam(player, choice.targets(), words, choice.task(), pending.aim()))
                player.sendSystemMessage(Component.translatable("psychic.reply.guess_unavailable"));
            return true;
        }
        boolean available = false;
        for (BoundTarget bound : choice.targets()) {
            if (!bound.available(player) || resolveChoice(player, bound.target(), words, choice.task())
                    .filter(choice.task()::equals).isEmpty()) continue;
            available = true;
            SpiritService.reply(player, bound.target(), choice.task().execute(player, bound.target()));
        }
        if (!available) player.sendSystemMessage(Component.translatable("psychic.reply.guess_unavailable"));
        return true;
    }

    public static boolean routeTeamWithModel(ServerPlayer player, String text, MaterialWords words, TextAnnotations annotations) {
        SpiritTaskRouter router = SERVERS.get(player.level().getServer());
        if (router == null || text.length() > 256 || CHAT.matcher(text).matches()) return false;
        Map<Identifier, Holder.Reference<SpiritBehavior>> tasks = new LinkedHashMap<>();
        List<BoundTarget> targets = new ArrayList<>();
        for (SpiritTarget.Carried target : SpiritService.carried(player)) {
            List<Holder.Reference<SpiritBehavior>> available = SpiritService.callableTasks(player, target).stream()
                    .filter(entry -> entry.value().kind() == TaskPolicy.Kind.ACTIVE
                            && SpiritTasks.unlocked(player.level(), target, entry.value())
                            && SpiritTasks.requirements(player.level(), target, entry.value())).toList();
            if (available.isEmpty()) continue;
            targets.add(new BoundTarget(target, target.identity().orElseThrow().id()));
            available.forEach(entry -> tasks.putIfAbsent(entry.key().identifier(), entry));
        }
        if (tasks.isEmpty()) return false;
        router.submitTeam(player, modelInput(text, annotations), words, tools(List.copyOf(tasks.values())), targets);
        return true;
    }

    private void submitTeam(ServerPlayer player, String text, MaterialWords words, List<Tool> tools, List<BoundTarget> targets) {
        UUID playerId = player.getUUID();
        PendingRoute request = new PendingRoute();
        request.team = true;
        if (this.pending.putIfAbsent(playerId, request) != null) {
            player.sendSystemMessage(Component.translatable("psychic.reply.ai_busy"));
            return;
        }
        ServerLevel level = player.level();
        SpiritTeam.Aim aim = SpiritTeam.captureAim(player);
        long deadline = System.nanoTime() + ROUTE_TIMEOUT.toNanos();
        this.workers.submit(() -> this.complete(playerId, text, tools, new Semaphore(MAX_LOOKUPS), deadline,
                        (lookup, arguments) -> this.lookup(player, level, request, targets, words, lookup, arguments, deadline)))
                .whenComplete((route, error) -> level.getServer().execute(() -> {
                    if (!this.pending.remove(playerId, request) || player.level() != level || !player.isAlive()
                            || this.server.getPlayerList().getPlayer(playerId) != player) return;
                    if (route == null || error != null) {
                        player.sendSystemMessage(Component.translatable("psychic.reply.ai_unavailable"));
                        return;
                    }
                    if (route.task().filter(task -> dispatchTeam(player, targets, words, task, aim)).isPresent())
                        return;
                    SetMultimap<TaskCall, BoundTarget> guesses = LinkedHashMultimap.create();
                    for (TaskCall guess : route.guesses()) {
                        for (BoundTarget bound : targets) {
                            if (!bound.available(player)) continue;
                            resolveChoice(player, bound.target(), words, guess)
                                    .ifPresent(call -> guesses.put(call, bound));
                        }
                    }
                    if (guesses.isEmpty()) player.sendSystemMessage(Component.translatable("psychic.reply.unknown"));
                    else this.showChoices(player, guesses, aim);
                }));
    }

    private static boolean dispatchTeam(ServerPlayer player, List<BoundTarget> targets, MaterialWords words,
                                        TaskCall task, SpiritTeam.Aim aim) {
        List<SpiritTeam.Option> options = new ArrayList<>();
        for (BoundTarget bound : targets) {
            if (!bound.available(player) || !(bound.target() instanceof SpiritTarget.Carried carried)) continue;
            List<Holder.Reference<SpiritBehavior>> tasks = SpiritService.callableTasks(player, carried).stream()
                    .filter(entry -> entry.value().kind() == TaskPolicy.Kind.ACTIVE).toList();
            resolve(tasks, words, task).flatMap(call -> SpiritTeam.option(carried, tasks, call)).ifPresent(options::add);
        }
        if (options.isEmpty()) return false;
        SpiritTeam.dispatch(player, options, aim);
        return true;
    }

    public static void route(ServerPlayer player, List<? extends SpiritTarget> targets, String text, MaterialWords words,
                             TextAnnotations annotations) {
        if (text.isBlank()) return;
        SpiritTaskRouter router = SERVERS.get(player.level().getServer());
        if (text.equals("取消聊天") || text.equalsIgnoreCase("cancel chat")) {
            boolean cancelled = router != null && router.cancelChat(player.getUUID());
            player.sendSystemMessage(Component.translatable(cancelled ? "psychic.growth.chat_cancelled" : "psychic.growth.chat_idle"));
            return;
        }
        targets = targets.stream()
                .filter(target -> target.identity().filter(state -> SpiritService.available(player, target, state)).isPresent())
                .toList();
        if (targets.isEmpty()) {
            player.sendSystemMessage(Component.translatable("psychic.reply.no_target"));
            return;
        }
        Matcher chat = CHAT.matcher(text);
        if (chat.matches()) {
            if (targets.size() != 1) player.sendSystemMessage(Component.translatable("psychic.growth.chat_target"));
            else if (chat.group(1).isBlank())
                SpiritService.reply(player, targets.getFirst(), SpiritReplies.error("psychic.growth.chat_usage"));
            else if (router == null)
                SpiritService.reply(player, targets.getFirst(), SpiritReplies.error("psychic.reply.ai_unavailable"));
            else router.chat(player, targets.getFirst(), chat.group(1).strip());
            return;
        }
        Map<Map<Identifier, List<String>>, DirectiveGrammar.Parse> parses = new HashMap<>();
        ListMultimap<List<Tool>, BoundTarget> unresolved = MultimapBuilder.linkedHashKeys().arrayListValues().build();
        for (SpiritTarget target : targets) {
            List<Holder.Reference<SpiritBehavior>> tasks = SpiritService.callableTasks(player, target);
            Map<Identifier, List<String>> concepts = SpiritDirectiveRouting.triggerConcepts(player, target, tasks);
            DirectiveGrammar.Parse parsed = parses.computeIfAbsent(concepts, key -> SpiritDirectiveRouting.parse(player, text, words, key));
            SpiritDirectiveRouting.Decision directive = SpiritDirectiveRouting.bind(player, target, tasks, words, parsed);
            if (directive.reply().isPresent()) {
                SpiritService.reply(player, target, SpiritReplies.error(directive.reply().get()));
                continue;
            }
            if (directive.call().isPresent()) {
                SpiritService.reply(player, target, directive.call().get().execute(player, target));
                continue;
            }
            Optional<TaskCall> local = SpiritService.localTask(player.level().getServer(), text, tasks, words);
            if (local.isPresent() && (router == null || resolve(tasks, words, local.get()).isPresent())) {
                SpiritService.reply(player, target, local.get().execute(player, target));
                continue;
            }
            Optional<SpiritIdentity> state = target.identity().filter(value -> SpiritService.available(player, target, value));
            if (state.isEmpty()) {
                SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.access"));
                continue;
            }
            if (router == null || text.length() > 256) {
                SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.unknown"));
                continue;
            }
            List<Tool> tools = tools(tasks.stream().filter(entry -> SpiritTasks.unlocked(player.level(), target, entry.value())
                    && SpiritTasks.requirements(player.level(), target, entry.value())).toList());
            if (tools.isEmpty()) {
                SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.unknown"));
                continue;
            }
            unresolved.put(tools, new BoundTarget(target, state.get().id()));
        }
        if (router != null && !unresolved.isEmpty())
            router.submit(player, modelInput(text, annotations), words, unresolved);
    }

    private void chat(ServerPlayer player, SpiritTarget target, String prompt) {
        ServerLevel level = player.level();
        SpiritIdentity state = target.identity().filter(value -> SpiritService.available(player, target, value)).orElse(null);
        if (state == null) {
            SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.access"));
            return;
        }
        UUID playerId = player.getUUID();
        if (this.chats.containsKey(playerId)) {
            SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.ai_busy"));
            return;
        }
        if (SpiritProgression.chatPending(this.server, state.id())) {
            SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.ai_busy"));
            return;
        }
        SpiritProgression.Reservation reservation = SpiritProgression.reserveChat(level, target).orElse(null);
        if (reservation == null) {
            SpiritService.reply(player, target, SpiritReplies.error("psychic.growth.no_mana"));
            return;
        }
        ChatKey key = new ChatKey(playerId, state.id());
        ModelClient.Message message = new ModelClient.Message("user", prompt);
        List<ModelClient.Message> messages = new ArrayList<>();
        messages.add(new ModelClient.Message("system", """
                Speak as an awakened companion in Minecraft. Reply in the player's language in one or two short sentences.
                This is a conversation. You can talk about the adventure but cannot perform gameplay actions.
                """));
        messages.addAll(this.history.getOrDefault(key, List.of()));
        messages.add(message);
        CompletableFuture<ModelClient.Reply> future = this.workers.submit(() -> this.model.complete(playerId, messages, 160, CHAT_TIMEOUT))
                .orTimeout(CHAT_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        PendingChat pendingChat = new PendingChat(reservation, future);
        this.chats.put(playerId, pendingChat);
        future.whenComplete((reply, error) -> this.server.execute(() -> {
            if (!this.chats.remove(playerId, pendingChat)) return;
            try {
                if (player.level() != level || !player.isAlive() || this.server.getPlayerList().getPlayer(playerId) != player)
                    return;
                SpiritTarget current = SpiritService.nearby(player).stream()
                        .filter(candidate -> !(target instanceof SpiritTarget.Fixed) || candidate.equals(target))
                        .filter(candidate -> candidate.identity().filter(live -> live.id().equals(key.spirit())
                                && SpiritService.available(player, candidate, live)).isPresent())
                        .findFirst().orElse(null);
                if (current == null) return;
                String answer = error == null && reply != null ? reply.value().replaceAll("\\s+", " ").strip() : "";
                if (answer.isEmpty()) {
                    SpiritService.reply(player, current, SpiritReplies.error("psychic.reply.ai_unavailable"));
                    return;
                }
                answer = answer.substring(0, answer.offsetByCodePoints(0, Math.min(160, answer.codePointCount(0, answer.length()))));
                if (!SpiritProgression.commitChat(level, current, reservation)) {
                    SpiritService.reply(player, current, SpiritReplies.error("psychic.growth.no_mana"));
                    return;
                }
                List<ModelClient.Message> turns = new ArrayList<>(this.history.getOrDefault(key, List.of()));
                turns.add(message);
                turns.add(new ModelClient.Message("assistant", answer));
                this.history.put(key, List.copyOf(turns.subList(Math.max(0, turns.size() - 8), turns.size())));
                if (this.history.size() > HISTORY_LIMIT) this.history.pollFirstEntry();
                SpiritService.reply(player, current, Component.literal(answer));
            } finally {
                SpiritProgression.releaseChat(this.server, reservation);
            }
        }));
    }

    private boolean cancelChat(UUID player) {
        PendingChat chat = this.chats.remove(player);
        if (chat != null) {
            SpiritProgression.releaseChat(this.server, chat.reservation());
            chat.future().cancel(false);
            return true;
        }
        return false;
    }

    private static String modelInput(String text, TextAnnotations annotations) {
        if (annotations.references().isEmpty() && annotations.quantities().isEmpty()) return text;
        JsonObject input = new JsonObject();
        input.addProperty("text", text);
        JsonArray references = new JsonArray();
        for (TextAnnotations.Reference reference : annotations.references()) {
            JsonObject mention = modelMention(reference.span());
            JsonArray candidates = new JsonArray();
            for (TextAnnotations.Candidate candidate : reference.candidates()) {
                JsonObject entry = new JsonObject();
                entry.addProperty("registry", candidate.registry().toString());
                entry.addProperty("id", candidate.id().toString());
                if (candidate.tag()) entry.addProperty("tag", true);
                candidates.add(entry);
            }
            mention.add("candidates", candidates);
            references.add(mention);
        }
        JsonArray quantities = new JsonArray();
        for (TextAnnotations.Quantity quantity : annotations.quantities()) {
            JsonObject mention = modelMention(quantity.span());
            mention.addProperty("value", quantity.value());
            quantities.add(mention);
        }
        input.add("references", references);
        input.add("quantities", quantities);
        return JSON.toJson(input);
    }

    private static JsonObject modelMention(TextAnnotations.Span span) {
        JsonObject mention = new JsonObject();
        mention.addProperty("start", span.start());
        mention.addProperty("end", span.end());
        return mention;
    }

    private void submit(ServerPlayer player, String text, MaterialWords words, ListMultimap<List<Tool>, BoundTarget> requests) {
        UUID playerId = player.getUUID();
        PendingRoute request = new PendingRoute();
        if (this.pending.putIfAbsent(playerId, request) != null) {
            player.sendSystemMessage(Component.translatable("psychic.reply.ai_busy"));
            return;
        }
        this.choices.remove(playerId);
        ServerLevel level = player.level();
        long deadline = System.nanoTime() + ROUTE_TIMEOUT.toNanos();
        Semaphore lookups = new Semaphore(MAX_LOOKUPS);
        List<List<Tool>> toolGroups = List.copyOf(requests.keySet());
        int[] remaining = {toolGroups.size()};
        SetMultimap<TaskCall, BoundTarget> guesses = LinkedHashMultimap.create();
        for (List<Tool> tools : toolGroups) {
            List<BoundTarget> targets = List.copyOf(requests.get(tools));
            this.workers.submit(() -> this.complete(playerId, text, tools, lookups, deadline,
                            (lookup, arguments) -> this.lookup(player, level, request, targets, words, lookup, arguments, deadline)))
                    .whenComplete((result, error) -> level.getServer().execute(() -> {
                        if (this.pending.get(playerId) != request) return;
                        boolean finished = --remaining[0] == 0;
                        if (finished) this.pending.remove(playerId);
                        if (player.level() != level || level.getServer().getPlayerList().getPlayer(playerId) != player || !player.isAlive())
                            return;
                        for (BoundTarget bound : targets)
                            this.dispatch(player, bound, words, result, error, guesses, request.showChoices);
                        if (finished && request.showChoices && !guesses.isEmpty()) this.showChoices(player, guesses);
                    }));
        }
    }

    private RouteResult complete(UUID player, String text, List<Tool> tools, Semaphore lookups, long deadline,
                                 LookupQuery query) throws Exception {
        List<ModelClient.Function> finalFunctions = new ArrayList<>(tools.stream().map(Tool::function).toList());
        finalFunctions.add(new ModelClient.Function(NO_MATCH, "The request has no certain match. Optionally return up to three task candidates for the player to confirm.",
                guessSchema(tools)));
        List<ModelClient.Function> allFunctions = new ArrayList<>(finalFunctions);
        Map<String, SpiritRouteLookups> lookupFunctions = new HashMap<>();
        for (SpiritRouteLookups lookup : SpiritRouteLookups.values()) {
            allFunctions.add(lookup.function());
            lookupFunctions.put(lookup.function().name(), lookup);
        }
        List<ModelClient.Message> messages = new ArrayList<>(List.of(new ModelClient.Message("system", INSTRUCTIONS),
                new ModelClient.Message("user", text)));
        Set<JsonObject> previousQueries = new HashSet<>();
        while (true) {
            // Reserve a single lookup before offering it so that concurrent target groups share the same budget.
            boolean offeredLookup = lookups.tryAcquire();
            boolean usedLookup = false;
            try {
                ModelClient.Reply reply = this.model.complete(player, messages, offeredLookup ? allFunctions : finalFunctions,
                        512, remaining(deadline));
                if (reply.toolCalls().size() != 1)
                    throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
                ModelClient.ToolCall call = reply.toolCalls().getFirst();
                JsonObject arguments = JSON.fromJson(call.arguments(), JsonObject.class);
                if (arguments == null) throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
                SpiritRouteLookups lookup = lookupFunctions.get(call.name());
                if (lookup == null) return finishRoute(tools, call, arguments);
                if (!offeredLookup) throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
                usedLookup = true;
                JsonObject observation = new JsonObject();
                observation.addProperty("lookup", call.name());
                boolean withinLimits = arguments.toString().length() <= 1_024;
                if (withinLimits) observation.add("arguments", arguments);
                if (!withinLimits || previousQueries.add(observation.deepCopy())) {
                    observation.add("result", query.run(lookup, arguments));
                } else {
                    JsonObject result = new JsonObject();
                    result.addProperty("error", "repeated_lookup");
                    observation.add("result", result);
                }
                messages.add(new ModelClient.Message("user", JSON.toJson(observation)));
            } finally {
                if (offeredLookup && !usedLookup) lookups.release();
            }
        }
    }

    private JsonObject lookup(ServerPlayer player, ServerLevel level, PendingRoute request, List<BoundTarget> targets, MaterialWords words,
                              SpiritRouteLookups lookup, JsonObject arguments, long deadline) throws Exception {
        Duration timeout = remaining(deadline);
        try {
            return this.server.submit(() -> {
                remaining(deadline);
                if (this.pending.get(player.getUUID()) != request || player.level() != level || !player.isAlive()
                        || this.server.getPlayerList().getPlayer(player.getUUID()) != player
                        || targets.stream().noneMatch(bound -> bound.available(player)))
                    throw new AssistantException(AssistantException.Reason.CANCELLED);
                return lookup.query(level, words, arguments);
            }).get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException error) {
            throw new AssistantException(AssistantException.Reason.MODEL_TIMEOUT, error);
        } catch (ExecutionException error) {
            if (error.getCause() instanceof AssistantException assistant) throw assistant;
            throw new AssistantException(AssistantException.Reason.TOOL_FAILED, error.getCause());
        }
    }

    private static Duration remaining(long deadline) {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new AssistantException(AssistantException.Reason.MODEL_TIMEOUT);
        return Duration.ofNanos(nanos);
    }

    private static RouteResult finishRoute(List<Tool> tools, ModelClient.ToolCall call, JsonObject arguments) {
        if (call.name().equals(NO_MATCH)) {
            if (arguments.isEmpty()) return new RouteResult(Optional.empty(), List.of());
            if (arguments.size() != 1 || !(arguments.get("candidates") instanceof JsonArray options))
                throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
            Set<TaskCall> guesses = new LinkedHashSet<>();
            for (int i = 0; i < Math.min(MAX_CHOICES, options.size()); i++) {
                JsonElement raw = options.get(i);
                if (!(raw instanceof JsonObject option) || option.size() > 2
                        || option.size() == 2 && !option.has("arguments")
                        || !(option.get("task") instanceof JsonPrimitive task) || !task.isString()) continue;
                decodeTask(tools, task.getAsString(), option.get("arguments")).ifPresent(guesses::add);
            }
            return new RouteResult(Optional.empty(), List.copyOf(guesses));
        }
        if (arguments.size() > (arguments.has("arguments") ? 1 : 0))
            throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
        TaskCall task = decodeTask(tools, call.name(), arguments.get("arguments"))
                .orElseThrow(() -> new AssistantException(AssistantException.Reason.MODEL_INVALID));
        return new RouteResult(Optional.of(task), List.of());
    }

    private static Optional<TaskCall> decodeTask(List<Tool> tools, String name, @Nullable JsonElement raw) {
        Tool tool = tools.stream().filter(candidate -> candidate.function().name().equals(name)).findFirst().orElse(null);
        if (tool == null) return Optional.empty();
        if (!tool.arguments() && raw == null) return Optional.of(new TaskCall(tool.id(), ""));
        if (!(raw instanceof JsonPrimitive text) || !text.isString()) return Optional.empty();
        String arguments = text.getAsString();
        if (arguments.length() > 256 || !arguments.chars().allMatch(value -> StringUtil.isAllowedChatCharacter((char) value)))
            return Optional.empty();
        return tool.arguments() || arguments.isEmpty() ? Optional.of(new TaskCall(tool.id(), arguments.strip())) : Optional.empty();
    }

    private void dispatch(ServerPlayer player, BoundTarget bound, MaterialWords words, @Nullable RouteResult route,
                          @Nullable Throwable error, SetMultimap<TaskCall, BoundTarget> guesses, boolean showChoices) {
        SpiritTarget target = bound.target();
        if (!bound.available(player)) return;
        if (error != null || route == null) {
            Psychic.LOGGER.debug("Psychic AI routing failed ({})", error instanceof AssistantException assistant ? assistant.reason()
                    : error == null ? "missing reply" : error.getClass().getSimpleName());
            SpiritService.reply(player, target, SpiritReplies.error("psychic.reply.ai_unavailable"));
            return;
        }
        if (showChoices && route.task().isEmpty()) {
            List<TaskCall> choices = route.guesses().stream().flatMap(task -> resolveChoice(player, target, words, task).stream())
                    .distinct().toList();
            if (!choices.isEmpty()) {
                choices.forEach(task -> guesses.put(task, bound));
                return;
            }
        }
        Result<Component> result = route.task().flatMap(value -> resolve(SpiritService.callableTasks(player, target), words, value))
                .map(task -> task.execute(player, target)).orElseGet(() -> SpiritReplies.error("psychic.reply.unknown"));
        SpiritService.reply(player, target, result);
    }

    private static Optional<TaskCall> resolveChoice(ServerPlayer player, SpiritTarget target, MaterialWords words, TaskCall task) {
        List<Holder.Reference<SpiritBehavior>> available = SpiritService.callableTasks(player, target).stream()
                .filter(entry -> entry.value().action().supportsActor(player)
                        && SpiritTasks.requirements(player.level(), target, entry.value())).toList();
        return resolve(available, words, task);
    }

    private void showChoices(ServerPlayer player, SetMultimap<TaskCall, BoundTarget> guesses) {
        this.showChoices(player, guesses, null);
    }

    private void showChoices(ServerPlayer player, SetMultimap<TaskCall, BoundTarget> guesses, SpiritTeam.@Nullable Aim aim) {
        List<Choice> options = guesses.asMap().entrySet().stream()
                .map(entry -> new Choice(entry.getKey(), entry.getValue().stream().filter(bound -> bound.available(player)).toList()))
                .filter(choice -> !choice.targets().isEmpty()).limit(MAX_CHOICES).toList();
        if (options.isEmpty()) return;
        this.choices.put(player.getUUID(), new PendingChoices(player, player.level(), options,
                System.nanoTime() + CHOICE_TIMEOUT.toNanos(), aim));
        player.sendSystemMessage(Component.translatable("psychic.reply.guess_prompt", CHOICE_TIMEOUT.toSeconds()));
        for (int i = 0; i < options.size(); i++) {
            Choice choice = options.get(i);
            SpiritTarget target = choice.targets().getFirst().target();
            Component name = SpiritService.name(target);
            if (choice.targets().size() > 1)
                name = Component.translatable("psychic.reply.guess_targets", name, choice.targets().size());
            player.sendSystemMessage(Component.translatable("psychic.command.entry", i + 1, name,
                    displayCommand(player, target, choice.task())));
        }
    }

    private static Component displayCommand(ServerPlayer player, SpiritTarget target, TaskCall task) {
        boolean chinese = player.getLanguage().toLowerCase(Locale.ROOT).startsWith("zh");
        List<String> commands = SpiritService.callableTasks(player, target).stream()
                .filter(entry -> entry.key().identifier().equals(task.id())).findFirst()
                .map(entry -> entry.value().commands()).orElse(List.of());
        String command = commands.stream().filter(value -> chinese == value.codePoints().anyMatch(point ->
                        Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN)).findFirst()
                .orElseGet(() -> commands.isEmpty() ? task.id().toString() : commands.getFirst());
        return Component.literal(task.arguments().isEmpty() ? command : command + " " + task.arguments());
    }

    private static Optional<TaskCall> resolve(List<Holder.Reference<SpiritBehavior>> tasks, MaterialWords words, TaskCall call) {
        return tasks.stream().filter(entry -> entry.key().identifier().equals(call.id())).findFirst()
                .flatMap(entry -> entry.value().resolveArguments(words, call.arguments()))
                .map(arguments -> new TaskCall(call.id(), arguments));
    }

    private static List<Tool> tools(List<Holder.Reference<SpiritBehavior>> tasks) {
        List<Tool> tools = new ArrayList<>();
        for (Holder.Reference<SpiritBehavior> entry : tasks.stream().sorted(Comparator.comparing(value -> value.key().identifier().toString())).toList()) {
            Identifier id = entry.key().identifier();
            SpiritBehavior task = entry.value();
            String name = "task_" + tools.size() + "_" + id.toString().replaceAll("[^a-z0-9_-]", "_");
            String examples = String.join(" | ", task.examples().values().stream().flatMap(Collection::stream).limit(6).toList());
            String description = id + ". " + task.toolDescription().orElse("") + " Commands: " + String.join(", ", task.commands())
                    + (examples.isEmpty() ? "" : ". Examples: " + examples);
            tools.add(new Tool(id, task.arguments(), new ModelClient.Function(name.substring(0, Math.min(name.length(), 64)),
                    description.substring(0, Math.min(description.length(), 768)), schema(task.arguments()))));
        }
        return List.copyOf(tools);
    }

    private static JsonObject schema(boolean arguments) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.addProperty("additionalProperties", false);
        JsonObject properties = new JsonObject();
        if (arguments) {
            JsonObject text = new JsonObject();
            text.addProperty("type", "string");
            text.addProperty("maxLength", 256);
            properties.add("arguments", text);
            JsonArray required = new JsonArray();
            required.add("arguments");
            schema.add("required", required);
        }
        schema.add("properties", properties);
        return schema;
    }

    private static JsonObject guessSchema(List<Tool> tools) {
        JsonObject schema = schema(false);
        JsonObject option = schema(true);
        JsonObject task = new JsonObject();
        task.addProperty("type", "string");
        JsonArray names = new JsonArray();
        tools.forEach(tool -> names.add(tool.function().name()));
        task.add("enum", names);
        option.getAsJsonObject("properties").add("task", task);
        JsonArray required = new JsonArray();
        required.add("task");
        option.add("required", required);
        JsonObject list = new JsonObject();
        list.addProperty("type", "array");
        list.addProperty("maxItems", MAX_CHOICES);
        list.add("items", option);
        schema.getAsJsonObject("properties").add("candidates", list);
        return schema;
    }

    @Override
    public void close() {
        this.pending.clear();
        this.choices.clear();
        List.copyOf(this.chats.keySet()).forEach(this::cancelChat);
        this.history.clear();
        this.workers.close();
        this.model.close();
    }

    private record Tool(Identifier id, boolean arguments, ModelClient.Function function) {
    }

    private static final class PendingRoute {
        private boolean showChoices = true;
        private boolean team;
    }

    private record RouteResult(Optional<TaskCall> task, List<TaskCall> guesses) {
    }

    private record Choice(TaskCall task, List<BoundTarget> targets) {
    }

    private record PendingChoices(ServerPlayer player, ServerLevel level, List<Choice> options, long deadline,
                                  SpiritTeam.@Nullable Aim aim) {
    }

    @FunctionalInterface
    private interface LookupQuery {
        JsonObject run(SpiritRouteLookups lookup, JsonObject arguments) throws Exception;
    }

    private record BoundTarget(SpiritTarget target, UUID id) {
        boolean available(ServerPlayer player) {
            return this.target.identity().filter(state -> state.id().equals(this.id)
                    && SpiritService.available(player, this.target, state)).isPresent();
        }
    }

    private record ChatKey(UUID player, UUID spirit) {
    }

    private record PendingChat(SpiritProgression.Reservation reservation, CompletableFuture<ModelClient.Reply> future) {
    }
}
