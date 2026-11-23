package com.iafenvoy.psychic.spirit;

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
import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.spirit.SpiritService.TaskCall;
import com.iafenvoy.psychic.task.SpiritTasks;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SpiritTaskRouter implements AutoCloseable {
    private static final String NO_MATCH = "no_matching_task";
    private static final Pattern CHAT = Pattern.compile("(?iu)^(?:chat(?:\\s+|$)|聊聊)\\s*(.*)$");
    private static final Duration CHAT_TIMEOUT = Duration.ofSeconds(12);
    private static final int HISTORY_LIMIT = 128;
    private static final String INSTRUCTIONS = """
            Route the player's Minecraft companion request to exactly one supplied function.
            The target companion is already selected. Interpret the user's language and preserve their requested effect.
            Choose no_matching_task if the task, parameters or requested follow-up are unsupported or unclear.
            For a multi-step request, select a function only if it implements the whole request.
            Preserve explicit source, destination, quantity, and condition constraints. Never turn a negated request into its affirmative action.
            Translate item names to namespaced Minecraft item IDs where the function expects them. Never invent a quantity.
            The request may include reference and quantity hints with UTF-16 offsets into its original text.
            Use them to identify arguments where the text supports it. Preserve ambiguity when multiple candidates still fit.
            A task with text arguments takes only the argument text in the syntax described by the function, without its command prefix.
            """;
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Map<MinecraftServer, SpiritTaskRouter> SERVERS = new IdentityHashMap<>();
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.ConfigValue<String> ENDPOINT;
    private static final ModConfigSpec.ConfigValue<String> MODEL;
    private static final ModConfigSpec.BooleanValue KEY_REQUIRED;
    private static final ModConfigSpec.ConfigValue<String> TOKEN_PARAMETER;
    public static final ModConfigSpec CONFIG;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLED = builder.define("enabled", true);
        ENDPOINT = builder.define("endpoint", "https://api.deepseek.com/chat/completions");
        MODEL = builder.define("model", "deepseek-chat");
        KEY_REQUIRED = builder.define("api_key_required", true);
        TOKEN_PARAMETER = builder.define("output_token_parameter", "max_tokens");
        CONFIG = builder.build();
    }

    private final ModelGateway model;
    private final MinecraftServer server;
    private final TaskExecutor workers = new TaskExecutor("psychic-routing", 2, 16);
    private final Map<UUID, Object> pending = new HashMap<>();
    private final Map<UUID, PendingChat> chats = new HashMap<>();
    private final LinkedHashMap<ChatKey, List<ModelClient.Message>> history = new LinkedHashMap<>(16, 0.75f, true);

    private SpiritTaskRouter(MinecraftServer server, ModelGateway model) {
        this.server = server;
        this.model = model;
    }

    public static void start(MinecraftServer server) {
        if (!ENABLED.get()) return;
        try {
            URI endpoint = URI.create(ENDPOINT.get());
            String host = Objects.toString(endpoint.getHost(), "").toLowerCase(Locale.ROOT);
            boolean deepSeek = host.equals("deepseek.com") || host.endsWith(".deepseek.com");
            ModelSettings settings = new ModelSettings(MODEL.get(), endpoint, deepSeek, false, "", KEY_REQUIRED.get(), false,
                    TOKEN_PARAMETER.get());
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
            router.cancelChat(player.getUUID());
            router.history.keySet().removeIf(key -> key.player().equals(player.getUUID()));
        }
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
                .filter(target -> target.state().filter(state -> SpiritService.available(player, target, state)).isPresent())
                .toList();
        if (targets.isEmpty()) {
            player.sendSystemMessage(Component.translatable("psychic.reply.no_target"));
            return;
        }
        Matcher chat = CHAT.matcher(text);
        if (chat.matches()) {
            if (targets.size() != 1) player.sendSystemMessage(Component.translatable("psychic.growth.chat_target"));
            else if (chat.group(1).isBlank())
                SpiritService.reply(player, targets.getFirst(), Result.error("psychic.growth.chat_usage"));
            else if (router == null)
                SpiritService.reply(player, targets.getFirst(), Result.error("psychic.reply.ai_unavailable"));
            else router.chat(player, targets.getFirst(), chat.group(1).strip());
            return;
        }
        Map<Map<Identifier, List<String>>, DirectiveGrammar.Parse> parses = new HashMap<>();
        Map<List<Tool>, List<BoundTarget>> unresolved = new LinkedHashMap<>();
        for (SpiritTarget target : targets) {
            List<Holder.Reference<SpiritBehavior>> tasks = SpiritService.callableTasks(player, target);
            Map<Identifier, List<String>> concepts = SpiritDirectiveRouting.triggerConcepts(player, target, tasks);
            DirectiveGrammar.Parse parsed = parses.computeIfAbsent(concepts, key -> SpiritDirectiveRouting.parse(player, text, words, key));
            SpiritDirectiveRouting.Decision directive = SpiritDirectiveRouting.bind(player, target, tasks, words, parsed);
            if (directive.reply().isPresent()) {
                SpiritService.reply(player, target, Result.error(directive.reply().get()));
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
            Optional<SpiritState> state = target.state().filter(value -> SpiritService.available(player, target, value));
            if (state.isEmpty()) {
                SpiritService.reply(player, target, Result.error("psychic.reply.access"));
                continue;
            }
            if (router == null || text.length() > 256) {
                SpiritService.reply(player, target, Result.error("psychic.reply.unknown"));
                continue;
            }
            List<Tool> tools = tools(tasks.stream().filter(entry -> SpiritTasks.requirements(player.level(), target, entry.value())).toList());
            if (tools.isEmpty()) {
                SpiritService.reply(player, target, Result.error("psychic.reply.unknown"));
                continue;
            }
            unresolved.computeIfAbsent(tools, ignored -> new ArrayList<>()).add(new BoundTarget(target, state.get().id()));
        }
        if (router != null && !unresolved.isEmpty()) router.submit(player, modelInput(text, annotations), unresolved);
    }

    private void chat(ServerPlayer player, SpiritTarget target, String prompt) {
        ServerLevel level = player.level();
        SpiritState state = target.state().filter(value -> SpiritService.available(player, target, value)).orElse(null);
        if (state == null) {
            SpiritService.reply(player, target, Result.error("psychic.reply.access"));
            return;
        }
        UUID playerId = player.getUUID();
        if (this.chats.containsKey(playerId)) {
            SpiritService.reply(player, target, Result.error("psychic.reply.ai_busy"));
            return;
        }
        if (SpiritProgression.chatPending(this.server, state.id())) {
            SpiritService.reply(player, target, Result.error("psychic.reply.ai_busy"));
            return;
        }
        SpiritProgression.Reservation reservation = SpiritProgression.reserveChat(level, target).orElse(null);
        if (reservation == null) {
            SpiritService.reply(player, target, Result.error("psychic.growth.no_mana"));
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
                        .filter(candidate -> candidate.state().filter(live -> live.id().equals(key.spirit())
                                && SpiritService.available(player, candidate, live)).isPresent())
                        .findFirst().orElse(null);
                if (current == null) return;
                String answer = error == null && reply != null ? reply.value().replaceAll("\\s+", " ").strip() : "";
                if (answer.isEmpty()) {
                    SpiritService.reply(player, current, Result.error("psychic.reply.ai_unavailable"));
                    return;
                }
                answer = answer.substring(0, answer.offsetByCodePoints(0, Math.min(160, answer.codePointCount(0, answer.length()))));
                if (!SpiritProgression.commitChat(level, current, reservation)) {
                    SpiritService.reply(player, current, Result.error("psychic.growth.no_mana"));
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

    private void submit(ServerPlayer player, String text, Map<List<Tool>, List<BoundTarget>> requests) {
        UUID playerId = player.getUUID();
        Object request = new Object();
        if (this.pending.putIfAbsent(playerId, request) != null) {
            player.sendSystemMessage(Result.error("psychic.reply.ai_busy").message());
            return;
        }
        ServerLevel level = player.level();
        int[] remaining = {requests.size()};
        requests.forEach((tools, targets) -> this.workers.submit(() -> this.complete(playerId, text, tools))
                .whenComplete((call, error) -> level.getServer().execute(() -> {
                    if (this.pending.get(playerId) != request) return;
                    if (--remaining[0] == 0) this.pending.remove(playerId);
                    if (player.level() != level || level.getServer().getPlayerList().getPlayer(playerId) != player || !player.isAlive())
                        return;
                    for (BoundTarget bound : targets) this.dispatch(player, bound, call, error);
                })));
    }

    private Optional<TaskCall> complete(UUID player, String text, List<Tool> tools) throws Exception {
        List<ModelClient.Function> functions = new ArrayList<>(tools.stream().map(Tool::function).toList());
        functions.add(new ModelClient.Function(NO_MATCH, "The player's request cannot be fulfilled by one supplied task.", schema(false)));
        ModelClient.Reply reply = this.model.complete(player, List.of(new ModelClient.Message("system", INSTRUCTIONS),
                new ModelClient.Message("user", text)), functions, 256, Duration.ofSeconds(12));
        if (reply.toolCalls().size() != 1) throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
        ModelClient.ToolCall call = reply.toolCalls().getFirst();
        JsonObject arguments = JSON.fromJson(call.arguments(), JsonObject.class);
        if (arguments == null) throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
        if (call.name().equals(NO_MATCH) && arguments.isEmpty()) return Optional.empty();
        Tool tool = tools.stream().filter(candidate -> candidate.function().name().equals(call.name())).findFirst()
                .orElseThrow(() -> new AssistantException(AssistantException.Reason.MODEL_INVALID));
        if (!tool.arguments() && arguments.isEmpty()) return Optional.of(new TaskCall(tool.id(), ""));
        if (tool.arguments() && arguments.size() == 1 && arguments.get("arguments") instanceof JsonPrimitive raw && raw.isString())
            return Optional.of(new TaskCall(tool.id(), raw.getAsString().strip()));
        throw new AssistantException(AssistantException.Reason.MODEL_INVALID);
    }

    private void dispatch(ServerPlayer player, BoundTarget bound, @Nullable Optional<TaskCall> call, @Nullable Throwable error) {
        SpiritTarget target = bound.target();
        if (target.state().filter(state -> state.id().equals(bound.id()) && SpiritService.available(player, target, state)).isEmpty())
            return;
        if (error != null || call == null) {
            Psychic.LOGGER.debug("Psychic AI routing failed ({})", error instanceof AssistantException assistant ? assistant.reason()
                    : error == null ? "missing reply" : error.getClass().getSimpleName());
            SpiritService.reply(player, target, Result.error("psychic.reply.ai_unavailable"));
            return;
        }
        Result result = call.flatMap(value -> resolve(SpiritService.callableTasks(player, target), MaterialWords.forPlayer(player), value))
                .map(value -> value.execute(player, target)).orElseGet(() -> Result.error("psychic.reply.unknown"));
        SpiritService.reply(player, target, result);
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

    @Override
    public void close() {
        this.pending.clear();
        List.copyOf(this.chats.keySet()).forEach(this::cancelChat);
        this.history.clear();
        this.workers.close();
        this.model.close();
    }

    private record Tool(Identifier id, boolean arguments, ModelClient.Function function) {
    }

    private record BoundTarget(SpiritTarget target, UUID id) {
    }

    private record ChatKey(UUID player, UUID spirit) {
    }

    private record PendingChat(SpiritProgression.Reservation reservation, CompletableFuture<ModelClient.Reply> future) {
    }
}
