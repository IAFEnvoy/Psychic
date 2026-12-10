package com.iafenvoy.psychic.runtime;

import com.iafenvoy.assistant.routing.IntentRouter;
import com.iafenvoy.assistant.routing.LexicalIndex;
import com.iafenvoy.assistant.routing.RoutingLexicon;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.*;
import com.iafenvoy.psychic.data.ability.StrikeAbility;
import com.iafenvoy.psychic.data.spirit.builtin.AssistAction;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.context.action.BiEntityActionContext;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Nameable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

public final class SpiritService {
    private static final double ASSIST_RANGE = 6;
    public static final Identifier HIT = Psychic.id("hit");
    public static final Identifier HURT = Psychic.id("hurt");
    private static final Identifier AWAKEN = Psychic.id("awaken");
    private static final ThreadLocal<LivingEntity> APPLYING_ASSIST = new ThreadLocal<>();
    private static final Map<LivingEntity, Map<UUID, SpiritAttack>> ATTACKS = new WeakHashMap<>();

    private SpiritService() {
    }

    public static Optional<Holder.Reference<SpiritDefinition>> definition(ServerLevel level, SpiritTarget target) {
        Registry<SpiritDefinition> definitions = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT);
        Optional<Identifier> bound = target.identity().map(SpiritIdentity::definition);
        return bound.map(identifier -> definitions.get(identifier).filter(entry -> entry.value().matches(target))).orElseGet(() -> definitions.listElements().filter(entry -> entry.value().matches(target))
                .min(Comparator.<Holder.Reference<SpiritDefinition>>comparingInt(entry -> entry.value().priority())
                        .reversed().thenComparing(entry -> entry.key().identifier().toString())));
    }

    public static Result<Component> forceAwaken(ServerPlayer player, SpiritTarget target) {
        if (target instanceof SpiritTarget.Fixed(BlockEntity blockEntity) && !reachable(player, blockEntity)
                || target instanceof SpiritTarget.Carried carried && !carried.heldBy(player))
            return SpiritReplies.error("psychic.reply.access");
        SpiritIdentity existing = target.identity().orElse(null);
        if (existing != null) {
            if (!available(player, target, existing)) return SpiritReplies.error("psychic.reply.access");
            LivingSpiritData.of(player).select(existing.id());
            return SpiritReplies.ok("psychic.reply.selected", name(target));
        }
        Result<Component> result = awaken(player.level(), target, player, true);
        if (result.getFailure().isEmpty()) {
            target.identity().ifPresent(identity -> LivingSpiritData.of(player).select(identity.id()));
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6f, 1.15f);
        }
        return result;
    }

    /**
     * Awaken a supported target at the request of a datapack action or Java integration.
     */
    public static Result<Component> awaken(ServerLevel level, SpiritTarget target, @Nullable LivingEntity actor, boolean assignOwner) {
        if ((assignOwner && actor == null) || !canModify(level, target, actor, AWAKEN))
            return SpiritReplies.error("psychic.reply.access");
        if (target.identity().isPresent())
            return SpiritReplies.error("psychic.reply.already_awakened", name(target));
        if (target instanceof SpiritTarget.Carried(ItemStack stack)) {
            if (stack.isEmpty()) return SpiritReplies.error("psychic.reply.no_target");
            if (stack.getCount() != 1) return SpiritReplies.error("psychic.reply.single_item");
            if (new SpiritTarget.Carried(stack).data().blockType().isPresent())
                return SpiritReplies.error("psychic.reply.unsupported");
        }
        Holder.Reference<SpiritDefinition> definition = definition(level, target).orElse(null);
        if (definition == null) return SpiritReplies.error("psychic.reply.unsupported");
        Optional<EntityReference<LivingEntity>> owner = assignOwner
                ? Optional.of(EntityReference.of(Objects.requireNonNull(actor))) : Optional.empty();
        target.identity(new SpiritIdentity(UUID.randomUUID(), owner, definition.key().identifier(), SpiritNames.EMPTY));
        SpiritGrowth growth = new SpiritGrowth(SpiritProgression.profile(level, target).manaLimit(1), 0);
        target.state(SpiritState.DEFAULT.assisting(definition.value().autoAssist()).withGrowth(growth));
        if (actor != null && assignOwner && target instanceof SpiritTarget.Carried) SpiritProgression.track(actor);
        return SpiritReplies.ok("psychic.reply.awakened", name(target));
    }

    static boolean canModify(ServerLevel level, SpiritTarget target, @Nullable LivingEntity actor, Identifier operation) {
        if (!level.getServer().isSameThread()
                || actor != null && (actor.level() != level || !actor.isAlive() || actor.isRemoved() || actor.isSpectator()))
            return false;
        Optional<BlockPos> position = Optional.empty();
        if (target instanceof SpiritTarget.Fixed(BlockEntity block)) {
            BlockPos pos = block.getBlockPos();
            if (block.isRemoved() || block.getLevel() != level || !level.hasChunkAt(pos)
                    || !level.getWorldBorder().isWithinBounds(pos) || level.getBlockEntity(pos) != block
                    || actor != null && !level.mayInteract(actor, pos)
                    || actor instanceof ServerPlayer player && !player.mayInteract(level, pos)) return false;
            position = Optional.of(pos);
        }
        return actor == null || !NeoForge.EVENT_BUS.post(new SpiritAccessEvent(
                new SpiritContext(actor, target, "", Optional.empty()), operation, position)).isCanceled();
    }

    public static List<SpiritTarget.Carried> carried(ServerPlayer player) {
        List<SpiritTarget.Carried> targets = new ArrayList<>(inventorySpirits(player));
        Set<UUID> seen = new HashSet<>();
        targets.forEach(target -> target.identity().ifPresent(state -> seen.add(state.id())));
        for (SpiritFlight flight : SpiritCompanions.flights(player)) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(flight.stack());
            target.identity().filter(state -> ownsEquipment(player, target, state) && seen.add(state.id()))
                    .ifPresent(_ -> targets.add(target));
        }
        return targets;
    }

    static List<SpiritTarget.Carried> equippedSpirits(LivingEntity owner) {
        if (owner instanceof ServerPlayer player) return carried(player);
        List<SpiritTarget.Carried> targets = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(owner.getItemBySlot(slot));
            if (target.identity().filter(state -> ownsEquipment(owner, target, state)).isPresent()) targets.add(target);
        }
        SpiritCompanions.existingFlights(owner).ifPresent(flights -> flights.forEach(flight -> {
            SpiritTarget.Carried target = new SpiritTarget.Carried(flight.stack());
            if (target.identity().filter(state -> ownsEquipment(owner, target, state)).isPresent()) targets.add(target);
        }));
        return targets;
    }

    private static boolean ownsEquipment(LivingEntity owner, SpiritTarget.Carried target, SpiritIdentity state) {
        return !owner.isSpectator() && state.ownedBy(owner) && target.stack().getCount() == 1;
    }

    private static boolean canUseEquipment(LivingEntity owner, SpiritTarget target, SpiritIdentity state) {
        return target instanceof SpiritTarget.Carried carried && !owner.isRemoved()
                && ownsEquipment(owner, carried, state) && (SpiritCompanions.inventorySlot(owner, carried.stack()) >= 0
                || SpiritCompanions.flight(owner, carried.stack()).isPresent());
    }

    /**
     * Explicitly awaken a creature's equipped item.
     */
    public static Result<Component> awakenEquipped(LivingEntity owner, EquipmentSlot slot) {
        if (!(owner.level() instanceof ServerLevel level))
            return SpiritReplies.error("psychic.reply.access");
        return awaken(level, new SpiritTarget.Carried(owner.getItemBySlot(slot)), owner, true);
    }

    static List<SpiritTarget.Carried> inventorySpirits(ServerPlayer player) {
        List<SpiritTarget.Carried> targets = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(inventory.getItem(slot));
            target.identity().filter(state -> ownsEquipment(player, target, state) && seen.add(state.id())).ifPresent(_ -> targets.add(target));
        }
        return targets;
    }

    public static List<SpiritTarget> nearby(ServerPlayer player) {
        List<SpiritTarget> result = new ArrayList<>(carried(player));
        ServerLevel level = player.level();
        int radius = (int) Math.ceil(Math.min(16, player.blockInteractionRange())) + 2;
        BlockPos center = player.blockPosition();
        for (int x = SectionPos.blockToSectionCoord(center.getX() - radius); x <= SectionPos.blockToSectionCoord(center.getX() + radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - radius); z <= SectionPos.blockToSectionCoord(center.getZ() + radius); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity block : chunk.getBlockEntities().values()) {
                    SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
                    target.identity().filter(state -> available(player, target, state)).ifPresent(_ -> result.add(target));
                }
            }
        }
        return result;
    }

    public static Optional<SpiritTarget.Fixed> lookedAt(ServerPlayer player) {
        if (!(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return Optional.empty();
        LevelChunk chunk = player.level().getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(hit.getBlockPos().getX()),
                SectionPos.blockToSectionCoord(hit.getBlockPos().getZ()));
        return chunk == null ? Optional.empty() : Optional.ofNullable(chunk.getBlockEntity(hit.getBlockPos()))
                .map(SpiritTarget.Fixed::new);
    }

    public static boolean available(ServerPlayer player, SpiritTarget target, SpiritIdentity state) {
        if (!player.isAlive() || player.isRemoved()) return false;
        return switch (target) {
            case SpiritTarget.Carried carried -> canUseEquipment(player, carried, state);
            case SpiritTarget.Fixed fixed -> state.ownedBy(player) && reachable(player, fixed.blockEntity());
        };
    }

    private static boolean reachable(ServerPlayer player, BlockEntity block) {
        BlockPos pos = block.getBlockPos();
        ServerLevel level = player.level();
        return !player.isSpectator() && block.getLevel() == level && !block.isRemoved()
                && player.isWithinBlockInteractionRange(pos, 0) && player.mayInteract(level, pos);
    }

    public static Component name(SpiritTarget target) {
        Optional<String> custom = target.names().primary();
        if (custom.isPresent()) return Component.literal(custom.get());
        return objectName(target);
    }

    public static Component objectName(SpiritTarget target) {
        return switch (target) {
            case SpiritTarget.Carried carried -> carried.stack().getHoverName();
            case SpiritTarget.Fixed fixed -> fixed.blockEntity() instanceof Nameable named
                    ? named.getDisplayName() : fixed.blockEntity().getBlockState().getBlock().getName();
        };
    }

    public static List<Holder.Reference<SpiritBehavior>> behaviors(ServerPlayer player, SpiritTarget target) {
        return SpiritTasks.definitions(player.level(), target);
    }

    public static Result<Component> execute(LivingEntity actor, SpiritTarget target, Identifier behavior, String arguments,
                                            Optional<LivingEntity> eventTarget) {
        return execute(actor, target, behavior, arguments, eventTarget, Optional.empty());
    }

    static Result<Component> executeFixedTrigger(ServerPlayer player, SpiritTarget.Fixed target, Identifier behavior, Identifier trigger,
                                                 String arguments) {
        return execute(player, target, behavior, arguments, Optional.empty(), Optional.of(trigger));
    }

    public static boolean availableForTask(SpiritContext context, SpiritIdentity state) {
        return taskAccess(context.actor(), context.target(), state, context.task().filter(SpiritContext.Task::automatic).isPresent());
    }

    private static boolean taskAccess(LivingEntity actor, SpiritTarget target, SpiritIdentity state, boolean automatic) {
        if (actor instanceof ServerPlayer player) {
            return automatic ? automaticAccess(player, target, state) : available(player, target, state);
        }
        return !automatic && canUseEquipment(actor, target, state);
    }

    private static boolean automaticAccess(ServerPlayer player, SpiritTarget target, SpiritIdentity state) {
        return target instanceof SpiritTarget.Fixed(
                BlockEntity blockEntity
        ) && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && state.ownedBy(player) && blockEntity.getLevel() == player.level()
                && !blockEntity.isRemoved() && player.mayInteract(player.level(), blockEntity.getBlockPos());
    }

    public static long cooldownEnd(LivingEntity actor, SpiritTarget target, Identifier id, SpiritBehavior behavior) {
        long now = actor.level().getGameTime();
        if (behavior.kind() == TaskPolicy.Kind.INSTANT) {
            return target.identity().flatMap(state -> LivingSpiritData.existing(actor)
                    .map(data -> data.instantCooldown(state.id(), id, now))).orElse(0L);
        }
        return target instanceof SpiritTarget.Carried carried
                ? SpiritCompanions.entity(actor, carried).map(entity -> entity.cooldownEnd(id, now)).orElse(0L) : 0L;
    }

    private static Result<Component> execute(LivingEntity actor, SpiritTarget target, Identifier behavior, String arguments,
                                             Optional<LivingEntity> eventTarget, Optional<Identifier> trigger) {
        return execute(actor, target, behavior, arguments, eventTarget, trigger, Optional.empty());
    }

    static Result<Component> executeTeam(ServerPlayer player, SpiritTarget.Carried target, TaskCall call, SpiritTeam.Work work) {
        return execute(player, target, call.id(), call.arguments(), Optional.empty(), Optional.empty(), Optional.of(work));
    }

    private static Result<Component> execute(LivingEntity actor, SpiritTarget target, Identifier behavior, String arguments,
                                             Optional<LivingEntity> eventTarget, Optional<Identifier> trigger, Optional<SpiritTeam.Work> work) {
        if (!(actor.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("Psychic actions run on the server thread");
        if (!actor.isAlive() || target.identity().filter(state -> taskAccess(actor, target, state, trigger.isPresent())).isEmpty())
            return SpiritReplies.error("psychic.reply.access");
        Optional<Holder.Reference<SpiritBehavior>> entry = SpiritTasks.definitions(level, target).stream()
                .filter(value -> value.key().identifier().equals(behavior)).findFirst();
        if (entry.isEmpty()) return SpiritReplies.error("psychic.reply.unsupported");
        if (arguments.length() > 256) return SpiritReplies.error("psychic.reply.unknown");
        SpiritBehavior definition = entry.get().value();
        if (!SpiritTasks.unlocked(level, target, definition))
            return SpiritReplies.error("psychic.growth.locked", definition.policy().minimumLevel());
        if (definition.kind() == TaskPolicy.Kind.PASSIVE || !definition.action().supportsActor(actor)
                || !SpiritTasks.requirements(level, target, definition))
            return SpiritReplies.error("psychic.reply.unsupported");
        if (trigger.isPresent() && (definition.kind() != TaskPolicy.Kind.TRIGGERED || !definition.trigger().equals(trigger)))
            return SpiritReplies.error("psychic.reply.unsupported");
        SpiritContext context = new SpiritContext(actor, target, arguments, eventTarget,
                Optional.of(new SpiritContext.Task(behavior, definition.kind(), definition.policy(), trigger.isPresent(),
                        SpiritModules.taskMana(level, target, behavior))), work);
        if (NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, behavior)).isCanceled())
            return SpiritReplies.error("psychic.reply.access");
        if (definition.kind() == TaskPolicy.Kind.INSTANT && cooldownEnd(actor, target, behavior, definition) > 0)
            return SpiritReplies.error("psychic.growth.cooldown");
        if (definition.kind() == TaskPolicy.Kind.INSTANT ? !SpiritProgression.payInstant(context)
                : !SpiritProgression.canStart(context))
            return SpiritReplies.error("psychic.growth.no_mana");
        try {
            Result<Component> result = definition.action().execute(context);
            if (definition.kind() == TaskPolicy.Kind.INSTANT && definition.policy().cooldownTicks() > 0
                    && result.getFailure().isEmpty())
                target.identity().ifPresent(state -> LivingSpiritData.of(actor).startInstantCooldown(
                        state.id(), behavior, level.getGameTime(), definition.policy().cooldownTicks()));
            return result;
        } catch (RuntimeException error) {
            Psychic.LOGGER.warn("Spirit behavior {} failed", behavior, error);
            return SpiritReplies.error("psychic.reply.failed");
        }
    }

    static List<Holder.Reference<SpiritBehavior>> callableTasks(ServerPlayer player, SpiritTarget target) {
        return behaviors(player, target).stream().filter(entry -> entry.value().callable()).toList();
    }

    static Optional<TaskCall> localTask(MinecraftServer server, String message, List<Holder.Reference<SpiritBehavior>> entries, MaterialWords words) {
        String lower = message.toLowerCase(Locale.ROOT);
        List<Command> matches = entries.stream().flatMap(entry -> entry.value().commands().stream()
                        .map(command -> command.toLowerCase(Locale.ROOT))
                        .map(command -> commandArguments(entry.value(), words, message, lower, command)
                                .map(args -> new Command(entry.key().identifier(), command.length(), args)))
                        .flatMap(Optional::stream))
                .sorted(Comparator.comparingInt(Command::length).reversed()).toList();
        if (!matches.isEmpty()) {
            Command best = matches.getFirst();
            if (matches.stream().anyMatch(match -> match.length == best.length && !match.id.equals(best.id)))
                return Optional.empty();
            return Optional.of(new TaskCall(best.id, best.arguments));
        }

        List<TaskCall> structured = entries.stream().filter(entry -> entry.value().arguments())
                .flatMap(entry -> entry.value().action().localArguments(message).flatMap(arguments -> entry.value().resolveArguments(words, arguments))
                        .map(arguments -> new TaskCall(entry.key().identifier(), arguments)).stream()).toList();
        if (!structured.isEmpty())
            return structured.size() == 1 ? Optional.of(structured.getFirst()) : Optional.empty();

        String normalized = LexicalIndex.normalize(message);
        String language = message.codePoints().anyMatch(point -> Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN) ? "zh" : "en";
        if (IntentRouter.guard(normalized, language, Set.of("zh", "en"), 160) != null)
            return Optional.empty();

        List<LexicalIndex.Example<Identifier>> examples = entries.stream().filter(entry -> !entry.value().arguments())
                .flatMap(entry -> entry.value().examples().getOrDefault(language, List.of()).stream()
                        .map(example -> new LexicalIndex.Example<>(entry.key().identifier(), language, example))).toList();
        List<Identifier> exact = examples.stream().filter(example -> LexicalIndex.normalize(example.text()).equals(normalized))
                .map(LexicalIndex.Example::value).distinct().toList();
        if (exact.size() == 1) return Optional.of(new TaskCall(exact.getFirst(), ""));
        if (exact.size() > 1 || examples.isEmpty()) return Optional.empty();
        RoutingLexicon.Vocabulary wordsForRouting = RoutingLexicon.forScope(server, Psychic.id("spirit_call"));
        LexicalIndex.Ranking<Identifier> ranking = new LexicalIndex<>(examples, wordsForRouting.concepts(), false,
                wordsForRouting.weights()).search(normalized, language);
        IntentRouter.Decision<Identifier> decision = IntentRouter.decide(ranking, normalized,
                new IntentRouter.Threshold(0.88, ranking.matches().size() < 2 ? 0 : 0.12, 0.95),
                false, _ -> true, (id, _) -> id);
        return Optional.ofNullable(decision.action()).map(id -> new TaskCall(id, ""));
    }

    private static Optional<String> commandArguments(SpiritBehavior behavior, MaterialWords words, String message, String lower, String command) {
        if (lower.equals(command)) return Optional.of("");
        if (!behavior.arguments()) return Optional.empty();
        int length = command.length();
        if (lower.startsWith(command) && Character.isWhitespace(message.charAt(length))) {
            String args = message.substring(length).strip();
            return Optional.of(behavior.resolveArguments(words, args).orElse(args));
        }
        if (!behavior.action().compactCommand() || command.codePoints().noneMatch(point ->
                Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN)) return Optional.empty();
        if (lower.startsWith(command)) {
            String args = message.substring(length).strip();
            return behavior.resolveArguments(words, args);
        }
        int offset = lower.lastIndexOf(command);
        if (offset <= 0 || offset + length == message.length()) return Optional.empty();
        String args = message.substring(offset + length).strip() + " " + message.substring(0, offset).strip();
        return behavior.resolveArguments(words, args);
    }

    record TaskCall(Identifier id, String arguments) {
        Result<Component> execute(ServerPlayer player, SpiritTarget target) {
            return SpiritService.execute(player, target, this.id, this.arguments, Optional.empty());
        }
    }

    public static void endAssist(ServerPlayer player, SpiritTarget.Carried target) {
        SpiritCompanions.entity(player, target).ifPresent(entity -> behaviors(player, target).stream()
                .filter(entry -> entry.value().kind() == TaskPolicy.Kind.TRIGGERED)
                .forEach(entry -> entity.cancel(entry.key().identifier())));
    }

    public static void triggered(LivingEntity owner, Identifier event, LivingEntity victim) {
        if (applyingAssist() || !canStartAssist(owner, victim)) return;
        if (!(owner instanceof ServerPlayer)) {
            triggerEquipment(owner, event, victim);
            return;
        }
        if (ATTACKS.getOrDefault(owner, Map.of()).containsKey(victim.getUUID())) return;
        List<SpiritTarget.Carried> companions = equippedSpirits(owner);
        for (SpiritTarget.Carried target : companions.stream().filter(value -> value.state().autoAssist() && canDeployAssist(owner, value))
                .filter(value -> !alreadyAssisting(owner, value, HIT) && !alreadyAssisting(owner, value, HURT))
                .sorted(Comparator.<SpiritTarget.Carried, Boolean>comparing(value -> SpiritCompanions.entity(owner, value)
                                .map(SpiritEntity::hasTasks).orElse(false))
                        .thenComparing(value -> SpiritCompanions.entity(owner, value)
                                .map(entity -> !entity.hasLineOfSight(victim)).orElse(false))
                        .thenComparingDouble(value -> SpiritCompanions.entity(owner, value)
                                .map(entity -> entity.distanceToSqr(victim)).orElseGet(() -> owner.distanceToSqr(victim)))
                        .thenComparing(value -> value.identity().orElseThrow().id()))
                .toList()) {
            if (SpiritTasks.trigger(new SpiritContext(owner, target, "", Optional.of(victim)), event).getFailure().isEmpty())
                return;
        }
    }

    private static void triggerEquipment(LivingEntity owner, Identifier event, LivingEntity victim) {
        List<SpiritTarget.Carried> companions = equippedSpirits(owner);
        if (companions.stream().anyMatch(target -> alreadyAssisting(owner, target, event))) return;
        for (SpiritTarget.Carried target : companions.stream().filter(value -> value.state().autoAssist())
                .sorted(Comparator.comparingDouble(value -> SpiritCompanions.entity(owner, value)
                        .map(entity -> entity.distanceToSqr(victim)).orElseGet(() -> owner.distanceToSqr(victim)))).toList()) {
            if (SpiritTasks.trigger(new SpiritContext(owner, target, "", Optional.of(victim)), event).getFailure().isEmpty())
                return;
        }
    }

    private static boolean alreadyAssisting(LivingEntity owner, SpiritTarget.Carried target, Identifier event) {
        SpiritEntity entity = SpiritCompanions.entity(owner, target).orElse(null);
        return entity != null && SpiritTasks.definitions((ServerLevel) owner.level(), target).stream().anyMatch(entry ->
                entry.value().action() instanceof AssistAction && entry.value().trigger().filter(event::equals).isPresent()
                        && entity.isWorkingOn(entry.key().identifier()));
    }

    public static Result<Component> assist(SpiritContext context, Holder<Ability> ability) {
        if (!(ability.value().type() instanceof StrikeAbility strike)
                || !SpiritModules.abilities(context.level(), context.target()).contains(ability))
            return SpiritReplies.error("psychic.reply.unsupported");
        return assist(context, strike, ability.value().condition());
    }

    private static Result<Component> assist(SpiritContext context, StrikeAbility strike, EntityCondition condition) {
        LivingEntity owner = context.actor();
        if (!(context.target() instanceof SpiritTarget.Carried carried) || !canDeployAssist(owner, carried)
                || context.eventTarget().filter(victim -> canStartAssist(owner, victim)).isEmpty())
            return SpiritReplies.error("psychic.reply.unsupported");
        LivingEntity victim = context.eventTarget().orElseThrow();
        if (owner instanceof ServerPlayer && ATTACKS.getOrDefault(owner, Map.of()).containsKey(victim.getUUID()))
            return SpiritReplies.error("psychic.reply.busy");
        SpiritEntity entity = SpiritCompanions.deploy(owner, carried);
        if (entity == null) return SpiritCompanions.deploymentError(owner);
        SpiritAttack attack = new SpiritAttack(context, entity, victim, strike, condition);
        if (!attack.allowsStrike(attack.formula())) return SpiritReplies.error("psychic.reply.unsupported");
        if (!SpiritTasks.submit(context, attack))
            return SpiritReplies.error("psychic.reply.busy");
        if (owner instanceof ServerPlayer)
            ATTACKS.computeIfAbsent(owner, ignored -> new HashMap<>()).put(victim.getUUID(), attack);
        return SpiritReplies.ok("psychic.reply.assist");
    }

    static void finishAttack(LivingEntity owner, LivingEntity victim, SpiritAttack attack) {
        Map<UUID, SpiritAttack> attacks = ATTACKS.get(owner);
        if (attacks != null && attacks.remove(victim.getUUID(), attack) && attacks.isEmpty()) ATTACKS.remove(owner);
    }

    public static boolean applyingAssist() {
        return APPLYING_ASSIST.get() != null;
    }

    private static boolean canDeployAssist(LivingEntity owner, SpiritTarget.Carried target) {
        return !(owner instanceof ServerPlayer player) || !target.heldBy(player) || SpiritCompanions.entity(owner, target).isPresent();
    }

    private static boolean canStartAssist(LivingEntity owner, LivingEntity victim) {
        return canContinueAssist(owner, victim, ASSIST_RANGE) && owner.hasLineOfSight(victim);
    }

    static boolean canContinueAssist(LivingEntity owner, LivingEntity victim, double pursuitRange) {
        if (!(owner.level() instanceof ServerLevel) || owner instanceof SpiritEntity || !owner.isAlive() || owner.isRemoved()
                || owner.isSpectator() || victim == owner || victim instanceof SpiritEntity || victim.isSpectator()
                || victim.level() != owner.level() || !victim.isAlive() || victim.isRemoved()
                || victim.distanceToSqr(owner) > pursuitRange * pursuitRange) return false;
        if (victim instanceof ServerPlayer opponent && opponent.isCreative()) return false;
        if (owner instanceof ServerPlayer player && victim instanceof ServerPlayer opponent)
            return player.canHarmPlayer(opponent) && opponent.canHarmPlayer(player) && player.hasLineOfSight(opponent);
        return !owner.isAlliedTo(victim);
    }

    static boolean strike(LivingEntity owner, SpiritEntity entity, LivingEntity victim, float damage,
                          BiEntityAction onHit, FormulaContext formula) {
        ServerLevel level = (ServerLevel) owner.level();
        DamageSource source = owner.damageSources().source(owner instanceof ServerPlayer ? DamageTypes.PLAYER_ATTACK : DamageTypes.MOB_ATTACK, entity, owner);
        LivingEntity previous = APPLYING_ASSIST.get();
        APPLYING_ASSIST.set(owner);
        try {
            if (victim.hurtServer(level, source, damage)) {
                level.playSound(null, entity.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, owner.getSoundSource(), 0.6f, 1.4f);
                try {
                    onHit.execute(new BiEntityActionContext(entity, victim, formula));
                } catch (RuntimeException exception) {
                    Psychic.LOGGER.warn("Spirit strike effect failed", exception);
                }
                return true;
            }
            return false;
        } finally {
            if (previous == null) APPLYING_ASSIST.remove();
            else APPLYING_ASSIST.set(previous);
        }
    }

    public static Result<Component> collect(SpiritContext context) {
        ServerPlayer player = context.player();
        if (!(context.target() instanceof SpiritTarget.Carried target))
            return SpiritReplies.error("psychic.reply.unsupported");
        ItemEntity item = context.teamWork().isPresent() ? context.teamWork().get().item().orElse(null)
                : collectTarget(player, context.origin());
        if (item == null || !canCollect(player, item)) return SpiritReplies.error("psychic.reply.no_items");
        SpiritEntity entity = SpiritCompanions.deploy(player, target);
        if (entity == null) return SpiritCompanions.deploymentError(player);
        if (!entity.flyTo(context, 8, () -> canCollect(player, item) ? item.position().add(0, 0.22, 0) : null,
                arrived -> reply(player, target, arrived ? collectAt(context, entity) : SpiritReplies.error("psychic.reply.no_items"))))
            return SpiritReplies.error("psychic.reply.busy");
        return SpiritReplies.ok("psychic.reply.working");
    }

    static @Nullable ItemEntity collectTarget(ServerPlayer player, Vec3 origin) {
        return player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(5),
                        candidate -> canCollect(player, candidate) && player.hasLineOfSight(candidate)).stream()
                .min(Comparator.<ItemEntity>comparingDouble(candidate -> candidate.distanceToSqr(origin))
                        .thenComparing(ItemEntity::getUUID)).orElse(null);
    }

    static boolean canCollect(ServerPlayer player, ItemEntity item) {
        return item.level() == player.level() && item.isAlive() && !item.hasPickUpDelay() && item.distanceToSqr(player) <= 25
                && (item.getTarget() == null || item.getTarget().equals(player.getUUID()));
    }

    private static Result<Component> collectAt(SpiritContext context, SpiritEntity entity) {
        ServerPlayer player = context.player();
        Vec3 origin = entity.position();
        Predicate<ItemEntity> reachable = item -> canCollect(player, item) && item.distanceToSqr(origin) <= 4
                && player.level().clip(new ClipContext(origin, item.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.MISS;
        List<ItemEntity> nearby = context.teamWork().isPresent()
                ? context.teamWork().get().item().filter(reachable).stream().toList()
                : player.level().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(origin, 4, 4, 4), reachable);
        int collected = 0;
        for (ItemEntity item : nearby.stream().limit(16).toList()) {
            int before = item.getItem().getCount();
            item.playerTouch(player);
            collected += before - (item.isRemoved() ? 0 : item.getItem().getCount());
        }
        SpiritProgression.award(context, collected);
        return collected > 0 ? SpiritReplies.ok("psychic.reply.collected", collected) : SpiritReplies.error("psychic.reply.no_items");
    }

    public static Result<Component> mine(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Carried target))
            return SpiritReplies.error("psychic.reply.unsupported");
        ServerPlayer player = context.player();
        BlockHitResult hit = context.aimedBlock().orElse(null);
        if (hit == null || !player.mayInteract(player.level(), hit.getBlockPos()))
            return SpiritReplies.error("psychic.reply.no_block");
        BlockPos position = hit.getBlockPos();
        BlockState block = player.level().getBlockState(position);
        if (block.getDestroySpeed(player.level(), position) < 0 || !target.stack().isCorrectToolForDrops(block))
            return SpiritReplies.error("psychic.reply.wrong_tool");
        SpiritEntity entity = SpiritCompanions.deploy(player, target);
        if (entity == null) return SpiritCompanions.deploymentError(player);
        Vec3 destination = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.48));
        if (!entity.flyTo(context, 8, () -> player.level().getBlockState(position).equals(block) ? destination : null,
                arrived -> {
                    Result<Component> result = arrived ? mineAt(player, entity, position, block) : SpiritReplies.error("psychic.reply.failed");
                    if (result.getFailure().isEmpty()) {
                        context.teamWork().ifPresent(SpiritTeam.Work::committed);
                        SpiritAchievements.result(context, SpiritAchievements.MINED, 1);
                        SpiritProgression.award(context, 1);
                    }
                    if (result.getFailure().isPresent() && !arrived
                            && context.teamWork().filter(SpiritTeam.Work::failedBeforeCommit).isPresent()) return;
                    reply(player, target, result);
                }))
            return SpiritReplies.error("psychic.reply.busy");
        return SpiritReplies.ok("psychic.reply.working");
    }

    public static Result<Component> mineAt(ServerPlayer player, SpiritEntity entity, BlockPos position, BlockState block) {
        if (!player.isWithinBlockInteractionRange(position, 0) || !player.mayInteract(player.level(), position)
                || !player.level().getBlockState(position).equals(block))
            return SpiritReplies.error("psychic.reply.access");
        if (!entity.stack().isCorrectToolForDrops(block)) return SpiritReplies.error("psychic.reply.wrong_tool");
        Inventory inventory = player.getInventory();
        int slot = inventory.getSelectedSlot();
        ItemStack held = inventory.getItem(slot);
        // The vanilla break pipeline consults the selected slot for drops, permissions and durability.
        inventory.setItem(slot, entity.stack());
        try {
            if (player.gameMode.destroyBlock(position) && !player.level().getBlockState(position).equals(block))
                return SpiritReplies.ok("psychic.reply.mined");
            return SpiritReplies.error("psychic.reply.access");
        } finally {
            ItemStack used = inventory.getItem(slot);
            inventory.setItem(slot, held);
            entity.setStack(used);
        }
    }

    public static void reply(ServerPlayer player, SpiritTarget target, Result<Component> result) {
        reply(player, target, SpiritReplies.message(result));
    }

    public static void reply(ServerPlayer player, SpiritTarget target, Component message) {
        reply(player, name(target), message);
    }

    public static void reply(ServerPlayer player, Component speaker, Component message) {
        player.sendSystemMessage(Component.translatable("psychic.reply.from", speaker, message));
    }

    private record Command(Identifier id, int length, String arguments) {
    }

}
