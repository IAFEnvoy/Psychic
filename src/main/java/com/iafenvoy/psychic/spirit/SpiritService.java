package com.iafenvoy.psychic.spirit;

import com.iafenvoy.assistant.routing.IntentRouter;
import com.iafenvoy.assistant.routing.LexicalIndex;
import com.iafenvoy.assistant.routing.RoutingLexicon;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritDefinition;
import com.iafenvoy.psychic.data.SpiritFlight;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.module.SpiritModules;
import com.iafenvoy.psychic.module.builtin.BasicActions;
import com.iafenvoy.psychic.module.builtin.StrikeAbility;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.psychic.task.SpiritTasks;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.context.action.BiEntityActionContext;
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

import java.util.*;

public final class SpiritService {
    private static final double ASSIST_RANGE = 6;
    public static final Identifier KILL = Psychic.id("kill");
    public static final Identifier MINE = Psychic.id("mine");
    public static final Identifier SMELT = Psychic.id("smelt");
    public static final Identifier HIT = Psychic.id("hit");
    public static final Identifier HURT = Psychic.id("hurt");
    private static final Identifier AWAKEN = Psychic.id("awaken");
    private static final ThreadLocal<LivingEntity> APPLYING_ASSIST = new ThreadLocal<>();

    private SpiritService() {
    }

    public static Optional<Holder.Reference<SpiritDefinition>> definition(ServerLevel level, SpiritTarget target) {
        Registry<SpiritDefinition> definitions = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT);
        Optional<Identifier> bound = target.state().flatMap(SpiritState::definition);
        return bound.map(identifier -> definitions.get(identifier).filter(entry -> entry.value().matches(target))).orElseGet(() -> definitions.listElements().filter(entry -> entry.value().matches(target))
                .min(Comparator.<Holder.Reference<SpiritDefinition>>comparingInt(entry -> entry.value().priority())
                        .reversed().thenComparing(entry -> entry.key().identifier().toString())));
    }

    public static void progress(ServerLevel level, SpiritTarget target, LivingEntity actor, Identifier event) {
        progress(level, target, Optional.of(EntityReference.of(actor)), event);
    }

    static void progress(ServerLevel level, SpiritTarget target, Optional<EntityReference<LivingEntity>> owner, Identifier event) {
        SpiritState current = target.state().orElse(null);
        if (current != null && (current.awakened() || target instanceof SpiritTarget.Fixed && !current.owner().equals(owner)))
            return;
        if (definition(level, target).flatMap(entry -> entry.value().progressEvent()).filter(event::equals).isEmpty())
            return;
        if (current == null || !current.owner().equals(owner)) current = SpiritState.dormant().withOwner(owner);
        target.state(current.advance());
    }

    public static Result awaken(ServerPlayer player, SpiritTarget target) {
        Holder.Reference<SpiritDefinition> definition = definition(player.level(), target).orElse(null);
        if (!player.isAlive() || player.isSpectator()) return Result.error("psychic.reply.access");
        if (definition == null) return Result.error("psychic.reply.unsupported");
        SpiritState previous = target.state().orElse(null);
        if (previous != null && previous.awakened()) {
            if (!available(player, target, previous)) return Result.error("psychic.reply.access");
            player.setData(PsychicRegistries.SELECTION, Optional.of(previous.id()));
            return Result.ok("psychic.reply.selected", name(target));
        }
        SpiritContext context = new SpiritContext(player, target, "", Optional.empty());
        if (target instanceof SpiritTarget.Fixed(BlockEntity blockEntity) && !reachable(player, blockEntity)
                || target instanceof SpiritTarget.Carried carried && !carried.heldBy(player)
                || NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, AWAKEN)).isCanceled()) {
            return Result.error("psychic.reply.access");
        }
        if (previous != null && previous.owner().isPresent() && !previous.ownedBy(player)
                || !definition.value().condition().test(context)) return Result.error("psychic.reply.condition");
        if (target instanceof SpiritTarget.Carried(ItemStack stack) && stack.getCount() != 1)
            return Result.error("psychic.reply.single_item");
        SpiritState awakened = (previous == null ? SpiritState.dormant() : previous)
                .withOwner(Optional.of(EntityReference.of(player)))
                .awaken(definition.key().identifier(), definition.value().autoAssist());
        SpiritProgression.initialize(player.level(), target);
        target.state(awakened);
        player.setData(PsychicRegistries.SELECTION, Optional.of(awakened.id()));
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6f, 1.15f);
        return Result.ok("psychic.reply.awakened", name(target));
    }

    public static List<SpiritTarget.Carried> carried(ServerPlayer player) {
        List<SpiritTarget.Carried> targets = new ArrayList<>(inventorySpirits(player));
        Set<UUID> seen = new HashSet<>();
        targets.forEach(target -> target.state().ifPresent(state -> seen.add(state.id())));
        for (SpiritFlight flight : SpiritCompanions.flights(player)) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(flight.stack());
            target.state().filter(state -> ownsEquipment(player, target, state) && seen.add(state.id()))
                    .ifPresent(_ -> targets.add(target));
        }
        return targets;
    }

    static List<SpiritTarget.Carried> equippedSpirits(LivingEntity owner) {
        if (owner instanceof ServerPlayer player) return carried(player);
        List<SpiritTarget.Carried> targets = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(owner.getItemBySlot(slot));
            if (target.state().filter(state -> ownsEquipment(owner, target, state)).isPresent()) targets.add(target);
        }
        owner.getExistingData(PsychicRegistries.FLYING_SPIRITS).ifPresent(flights -> flights.forEach(flight -> {
            SpiritTarget.Carried target = new SpiritTarget.Carried(flight.stack());
            if (target.state().filter(state -> ownsEquipment(owner, target, state)).isPresent()) targets.add(target);
        }));
        return targets;
    }

    private static boolean ownsEquipment(LivingEntity owner, SpiritTarget.Carried target, SpiritState state) {
        return !owner.isSpectator() && state.awakened() && state.ownedBy(owner) && target.stack().getCount() == 1;
    }

    private static boolean canUseEquipment(LivingEntity owner, SpiritTarget target, SpiritState state) {
        return target instanceof SpiritTarget.Carried carried && !owner.isRemoved()
                && ownsEquipment(owner, carried, state) && (SpiritCompanions.inventorySlot(owner, carried.stack()) >= 0
                || SpiritCompanions.flight(owner, carried.stack()).isPresent());
    }

    /**
     * Attune a creature's equipped item through its configured condition.
     */
    public static Result awakenEquipped(LivingEntity owner, EquipmentSlot slot) {
        SpiritTarget.Carried target = new SpiritTarget.Carried(owner.getItemBySlot(slot));
        if (owner instanceof ServerPlayer player) return awaken(player, target);
        if (!(owner.level() instanceof ServerLevel level) || !level.getServer().isSameThread() || !owner.isAlive() || owner.isRemoved())
            return Result.error("psychic.reply.access");
        Holder.Reference<SpiritDefinition> definition = definition(level, target).orElse(null);
        if (definition == null) return Result.error("psychic.reply.unsupported");
        if (target.stack().getCount() != 1) return Result.error("psychic.reply.single_item");
        SpiritState state = target.state().orElseGet(SpiritState::dormant);
        if (state.awakened())
            return state.ownedBy(owner) ? Result.ok("psychic.reply.awake") : Result.error("psychic.reply.access");
        if (state.owner().isPresent() && !state.ownedBy(owner)) return Result.error("psychic.reply.access");
        SpiritContext context = new SpiritContext(owner, target, "", Optional.empty());
        if (NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, AWAKEN)).isCanceled())
            return Result.error("psychic.reply.access");
        try {
            if (!definition.value().condition().test(context)) return Result.error("psychic.reply.condition");
        } catch (RuntimeException error) {
            Psychic.LOGGER.warn("Spirit condition for {} failed", definition.key().identifier(), error);
            return Result.error("psychic.reply.failed");
        }
        SpiritProgression.initialize(level, target);
        target.state(state.withOwner(Optional.of(EntityReference.of(owner)))
                .awaken(definition.key().identifier(), definition.value().autoAssist()));
        SpiritProgression.track(owner);
        return Result.ok("psychic.reply.awakened", name(target));
    }

    static List<SpiritTarget.Carried> inventorySpirits(ServerPlayer player) {
        List<SpiritTarget.Carried> targets = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            SpiritTarget.Carried target = new SpiritTarget.Carried(inventory.getItem(slot));
            target.state().filter(state -> ownsEquipment(player, target, state) && seen.add(state.id())).ifPresent(_ -> targets.add(target));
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
                    target.state().filter(state -> available(player, target, state)).ifPresent(_ -> result.add(target));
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

    public static boolean available(ServerPlayer player, SpiritTarget target, SpiritState state) {
        if (!player.isAlive() || player.isRemoved()) return false;
        return switch (target) {
            case SpiritTarget.Carried carried -> canUseEquipment(player, carried, state);
            case SpiritTarget.Fixed fixed -> state.awakened() && state.ownedBy(player) && reachable(player, fixed.blockEntity());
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

    public static Result execute(LivingEntity actor, SpiritTarget target, Identifier behavior, String arguments,
                                 Optional<LivingEntity> eventTarget) {
        return execute(actor, target, behavior, arguments, eventTarget, Optional.empty());
    }

    static Result executeFixedTrigger(ServerPlayer player, SpiritTarget.Fixed target, Identifier behavior, Identifier trigger,
                                      String arguments) {
        return execute(player, target, behavior, arguments, Optional.empty(), Optional.of(trigger));
    }

    public static boolean availableForTask(SpiritContext context, SpiritState state) {
        return taskAccess(context.actor(), context.target(), state, context.task().filter(SpiritContext.Task::automatic).isPresent());
    }

    private static boolean taskAccess(LivingEntity actor, SpiritTarget target, SpiritState state, boolean automatic) {
        if (actor instanceof ServerPlayer player) {
            return automatic ? automaticAccess(player, target, state) : available(player, target, state);
        }
        return !automatic && canUseEquipment(actor, target, state);
    }

    private static boolean automaticAccess(ServerPlayer player, SpiritTarget target, SpiritState state) {
        return target instanceof SpiritTarget.Fixed(
                BlockEntity blockEntity
        ) && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && state.awakened() && state.ownedBy(player) && blockEntity.getLevel() == player.level()
                && !blockEntity.isRemoved() && player.mayInteract(player.level(), blockEntity.getBlockPos());
    }

    private static Result execute(LivingEntity actor, SpiritTarget target, Identifier behavior, String arguments,
                                  Optional<LivingEntity> eventTarget, Optional<Identifier> trigger) {
        if (!(actor.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("Psychic actions run on the server thread");
        if (!actor.isAlive() || target.state().filter(state -> taskAccess(actor, target, state, trigger.isPresent())).isEmpty())
            return Result.error("psychic.reply.access");
        Optional<Holder.Reference<SpiritBehavior>> entry = SpiritTasks.definitions(level, target).stream()
                .filter(value -> value.key().identifier().equals(behavior)).findFirst();
        if (entry.isEmpty()) return Result.error("psychic.reply.unsupported");
        if (arguments.length() > 256) return Result.error("psychic.reply.unknown");
        SpiritBehavior definition = entry.get().value();
        if (definition.kind() == TaskPolicy.Kind.PASSIVE || !definition.action().supportsActor(actor)
                || !SpiritTasks.requirements(level, target, definition))
            return Result.error("psychic.reply.unsupported");
        if (trigger.isPresent() && (definition.kind() != TaskPolicy.Kind.TRIGGERED || !definition.trigger().equals(trigger)))
            return Result.error("psychic.reply.unsupported");
        SpiritContext context = new SpiritContext(actor, target, arguments, eventTarget,
                Optional.of(new SpiritContext.Task(behavior, definition.kind(), definition.policy(), trigger.isPresent(),
                        SpiritModules.taskMana(level, target, behavior))));
        if (NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, behavior)).isCanceled())
            return Result.error("psychic.reply.access");
        if (definition.kind() == TaskPolicy.Kind.INSTANT ? !SpiritProgression.payInstant(context)
                : !SpiritProgression.canStart(context))
            return Result.error("psychic.growth.no_mana");
        try {
            return definition.action().execute(context);
        } catch (RuntimeException error) {
            Psychic.LOGGER.warn("Spirit behavior {} failed", behavior, error);
            return Result.error("psychic.reply.failed");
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
        Result execute(ServerPlayer player, SpiritTarget target) {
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
        List<SpiritTarget.Carried> companions = equippedSpirits(owner);
        if (companions.stream().anyMatch(target -> alreadyAssisting(owner, target, event))) return;
        for (SpiritTarget.Carried target : companions.stream().filter(value -> canDeployAssist(owner, value))
                .sorted(Comparator.comparingDouble(value -> SpiritCompanions.entity(owner, value)
                        .map(entity -> entity.distanceToSqr(victim)).orElseGet(() -> owner.distanceToSqr(victim))))
                .toList()) {
            if (!target.state().orElseThrow().autoAssist()) continue;
            if (SpiritTasks.trigger(new SpiritContext(owner, target, "", Optional.of(victim)), event).success())
                return;
        }
    }

    private static boolean alreadyAssisting(LivingEntity owner, SpiritTarget.Carried target, Identifier event) {
        SpiritEntity entity = SpiritCompanions.entity(owner, target).orElse(null);
        return entity != null && SpiritTasks.definitions((ServerLevel) owner.level(), target).stream().anyMatch(entry ->
                entry.value().action() instanceof BasicActions.Assist && entry.value().trigger().filter(event::equals).isPresent()
                        && entity.isWorkingOn(entry.key().identifier()));
    }

    public static Result assist(SpiritContext context, Holder<Ability> ability) {
        if (!(ability.value().type() instanceof StrikeAbility strike)
                || !SpiritModules.abilities(context.level(), context.target()).contains(ability))
            return Result.error("psychic.reply.unsupported");
        return assist(context, strike, ability.value().condition());
    }

    private static Result assist(SpiritContext context, StrikeAbility strike, EntityCondition condition) {
        LivingEntity owner = context.actor();
        if (!(context.target() instanceof SpiritTarget.Carried carried) || !canDeployAssist(owner, carried)
                || context.eventTarget().filter(victim -> canStartAssist(owner, victim)).isEmpty())
            return Result.error("psychic.reply.unsupported");
        LivingEntity victim = context.eventTarget().orElseThrow();
        SpiritEntity entity = SpiritCompanions.deploy(owner, carried);
        if (entity == null) return SpiritCompanions.deploymentError(owner);
        SpiritAttack attack = new SpiritAttack(owner, entity, victim, strike, condition);
        if (!attack.allowsStrike(attack.formula())) return Result.error("psychic.reply.unsupported");
        if (!SpiritTasks.submit(context, attack))
            return Result.error("psychic.reply.busy");
        if (owner instanceof ServerPlayer player) SpiritCompanions.syncBack(player);
        return Result.ok("psychic.reply.assist");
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

    static void strike(LivingEntity owner, SpiritEntity entity, LivingEntity victim, float damage,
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
            }
        } finally {
            if (previous == null) APPLYING_ASSIST.remove();
            else APPLYING_ASSIST.set(previous);
        }
    }

    public static Result collect(SpiritContext context) {
        ServerPlayer player = context.player();
        if (!(context.target() instanceof SpiritTarget.Carried target))
            return Result.error("psychic.reply.unsupported");
        Vec3 origin = context.origin();
        ItemEntity item = player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(5),
                        candidate -> canCollect(player, candidate) && player.hasLineOfSight(candidate)).stream()
                .min(Comparator.comparingDouble(candidate -> candidate.distanceToSqr(origin))).orElse(null);
        if (item == null) return Result.error("psychic.reply.no_items");
        SpiritEntity entity = SpiritCompanions.deploy(player, target);
        if (entity == null) return SpiritCompanions.deploymentError(player);
        if (!entity.flyTo(context, 8, () -> canCollect(player, item) ? item.position().add(0, 0.22, 0) : null,
                arrived -> reply(player, target, arrived ? collectAt(context, entity) : Result.error("psychic.reply.no_items"))))
            return Result.error("psychic.reply.busy");
        SpiritCompanions.syncBack(player);
        return Result.ok("psychic.reply.working");
    }

    private static boolean canCollect(ServerPlayer player, ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && item.distanceToSqr(player) <= 25;
    }

    private static Result collectAt(SpiritContext context, SpiritEntity entity) {
        ServerPlayer player = context.player();
        Vec3 origin = entity.position();
        List<ItemEntity> nearby = player.level().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(origin, 4, 4, 4),
                item -> canCollect(player, item) && item.distanceToSqr(origin) <= 4
                        && player.level().clip(new ClipContext(origin, item.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.MISS);
        int collected = 0;
        for (ItemEntity item : nearby.stream().limit(16).toList()) {
            int before = item.getItem().getCount();
            item.playerTouch(player);
            collected += before - (item.isRemoved() ? 0 : item.getItem().getCount());
        }
        SpiritProgression.award(context, collected);
        return collected > 0 ? Result.ok("psychic.reply.collected", collected) : Result.error("psychic.reply.no_items");
    }

    public static Result mine(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Carried target))
            return Result.error("psychic.reply.unsupported");
        ServerPlayer player = context.player();
        if (!(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !player.mayInteract(player.level(), hit.getBlockPos()))
            return Result.error("psychic.reply.no_block");
        BlockPos position = hit.getBlockPos();
        BlockState block = player.level().getBlockState(position);
        if (block.getDestroySpeed(player.level(), position) < 0 || !target.stack().isCorrectToolForDrops(block))
            return Result.error("psychic.reply.wrong_tool");
        SpiritEntity entity = SpiritCompanions.deploy(player, target);
        if (entity == null) return SpiritCompanions.deploymentError(player);
        Vec3 destination = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.48));
        if (!entity.flyTo(context, 8, () -> player.level().getBlockState(position).equals(block) ? destination : null,
                arrived -> {
                    Result result = arrived ? mineAt(player, entity, position, block) : Result.error("psychic.reply.failed");
                    if (result.success()) SpiritProgression.award(context, 1);
                    reply(player, target, result);
                }))
            return Result.error("psychic.reply.busy");
        SpiritCompanions.syncBack(player);
        return Result.ok("psychic.reply.working");
    }

    private static Result mineAt(ServerPlayer player, SpiritEntity entity, BlockPos position, BlockState block) {
        if (!player.isWithinBlockInteractionRange(position, 0) || !player.mayInteract(player.level(), position)
                || !player.level().getBlockState(position).equals(block)) return Result.error("psychic.reply.access");
        if (!entity.stack().isCorrectToolForDrops(block)) return Result.error("psychic.reply.wrong_tool");
        Inventory inventory = player.getInventory();
        int slot = inventory.getSelectedSlot();
        ItemStack held = inventory.getItem(slot);
        // The vanilla break pipeline consults the selected slot for drops, permissions and durability.
        inventory.setItem(slot, entity.stack());
        try {
            if (player.gameMode.destroyBlock(position) && !player.level().getBlockState(position).equals(block))
                return Result.ok("psychic.reply.mined");
            return Result.error("psychic.reply.access");
        } finally {
            ItemStack used = inventory.getItem(slot);
            inventory.setItem(slot, held);
            entity.setStack(used);
        }
    }

    public static void reply(ServerPlayer player, SpiritTarget target, Result result) {
        reply(player, target, result.message());
    }

    public static void reply(ServerPlayer player, SpiritTarget target, Component message) {
        player.sendSystemMessage(Component.translatable("psychic.reply.from", name(target), message));
    }

    private record Command(Identifier id, int length, String arguments) {
    }

}
