package com.iafenvoy.psychic.runtime;

import com.google.common.collect.ListMultimap;
import com.google.common.collect.MultimapBuilder;
import com.iafenvoy.assistant.routing.DirectiveContract;
import com.iafenvoy.assistant.routing.DirectiveGrammar;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.api.TaskExecution.End;
import com.iafenvoy.psychic.api.TaskMana;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritModules;
import com.iafenvoy.psychic.data.spirit.builtin.CollectAction;
import com.iafenvoy.psychic.data.spirit.builtin.FetchAction;
import com.iafenvoy.psychic.data.spirit.builtin.MineAction;
import com.iafenvoy.psychic.data.spirit.builtin.MineVeinAction;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritService.TaskCall;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class SpiritTeam {
    private static final Map<ServerLevel, Map<Key, Work>> WORK = new WeakHashMap<>();
    private static final String AMBIGUOUS = "psychic.reply.directive_ambiguous";
    private static final String NEGATED = "psychic.reply.directive_negated";

    private SpiritTeam() {
    }

    /**
     * Resolves locally against the team's work catalog, then dispatches once.
     */
    public static boolean route(ServerPlayer player, String text, MaterialWords words) {
        List<Carried> targets = SpiritService.carried(player);
        Map<Map<Identifier, List<String>>, DirectiveGrammar.Parse> parses = new HashMap<>();
        ListMultimap<TaskCall, Option> calls = MultimapBuilder.linkedHashKeys().arrayListValues().build();
        String error = null;
        for (Carried target : targets) {
            List<Holder.Reference<SpiritBehavior>> tasks = SpiritService.callableTasks(player, target).stream()
                    .filter(entry -> entry.value().kind() == TaskPolicy.Kind.ACTIVE).toList();
            Map<Identifier, List<String>> concepts = SpiritDirectiveRouting.triggerConcepts(player, target, tasks);
            DirectiveGrammar.Parse parse = parses.computeIfAbsent(concepts, value -> SpiritDirectiveRouting.parse(player, text, words, value));
            SpiritDirectiveRouting.Decision decision = SpiritDirectiveRouting.bind(player, target, tasks, words, parse);
            if (decision.reply().filter(AMBIGUOUS::equals).isPresent() || decision.reply().filter(NEGATED::equals).isPresent()) {
                reply(player, decision.reply().orElseThrow());
                return true;
            }
            if (decision.reply().isPresent()) {
                error = decision.reply().get();
                continue;
            }
            Optional<TaskCall> call = decision.call().or(() ->
                    SpiritService.localTask(player.level().getServer(), text, tasks, words));
            if (call.isEmpty()) continue;
            option(target, tasks, call.get()).ifPresent(option -> calls.put(option.intent(), option));
        }
        if (calls.isEmpty()) {
            if (error == null) return false;
            reply(player, error);
        } else if (calls.keySet().size() != 1) {
            reply(player, AMBIGUOUS);
        } else {
            List<Option> options = calls.get(calls.keySet().iterator().next());
            dispatch(player, options);
        }
        return true;
    }

    public static void cancelPending(ServerPlayer player) {
        for (Map<Key, Work> active : List.copyOf(WORK.values())) {
            active.values().stream().filter(work -> work.player == player && work.retried && !work.submitted)
                    .toList().forEach(Work::release);
        }
    }

    public static void unload(ServerLevel level) {
        WORK.remove(level);
    }

    static Optional<Option> option(Carried target, List<Holder.Reference<SpiritBehavior>> tasks, TaskCall call) {
        return tasks.stream().filter(entry -> entry.key().identifier().equals(call.id())).findFirst().map(entry -> {
            SpiritBehavior behavior = entry.value();
            Identifier operation = behavior.routing().map(DirectiveContract::operation).orElse(call.id());
            return new Option(target, call, new TaskCall(operation, call.arguments()), behavior);
        });
    }

    static void dispatch(ServerPlayer player, List<Option> options) {
        dispatch(player, options, captureAim(player));
    }

    static Aim captureAim(ServerPlayer player) {
        HitResult hit = player.pick(player.blockInteractionRange(), 1, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? new Aim(block, player.level().getBlockState(block.getBlockPos())) : new Aim(null, null);
    }

    static void dispatch(ServerPlayer player, List<Option> options, Aim aim) {
        Option first = options.getFirst();
        boolean mining = first.behavior().action() instanceof MineAction || first.behavior().action() instanceof MineVeinAction;
        BlockHitResult aimed = mining ? aim.hit() : null;
        if (mining && (aimed == null || !player.mayInteract(player.level(), aimed.getBlockPos()))) {
            reply(player, "psychic.reply.no_block");
            return;
        }
        ItemEntity item = first.behavior().action() instanceof CollectAction
                ? SpiritService.collectTarget(player, player.position()) : null;
        if (first.behavior().action() instanceof CollectAction && item == null) {
            reply(player, "psychic.reply.no_items");
            return;
        }

        Object targetKey = aimed != null ? aimed.getBlockPos().immutable() : item != null ? item.getUUID() : first.intent();
        Key key = new Key(aimed == null && item == null ? player.getUUID() : null, targetKey);
        ServerLevel level = player.level();
        Map<Key, Work> active = WORK.computeIfAbsent(level, ignored -> new HashMap<>());
        if (active.containsKey(key)) {
            reply(player, "psychic.team.already_assigned");
            return;
        }

        Work work = new Work(player, level, key, aimed, mining ? aim.state() : null, item, options);
        active.put(key, work);
        work.assign();
    }

    private static void reply(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable(key));
    }

    private record Key(@Nullable UUID player, Object target) {
    }

    record Option(Carried target, TaskCall call, TaskCall intent, SpiritBehavior behavior) {
    }

    record Aim(@Nullable BlockHitResult hit, @Nullable BlockState state) {
    }

    private record Candidate(Option option, UUID spirit, double effort, int mana, int durability, boolean selected) {
    }

    public static final class Work {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final Key key;
        private final @Nullable BlockHitResult aimed;
        private final @Nullable BlockState block;
        private final @Nullable ItemEntity item;
        private final List<Option> options;
        private @Nullable UUID previous;
        private boolean submitted;
        private boolean committed;
        private boolean failedEarly;
        private boolean retried;

        private Work(ServerPlayer player, ServerLevel level, Key key, @Nullable BlockHitResult aimed,
                     @Nullable BlockState block, @Nullable ItemEntity item, List<Option> options) {
            this.player = player;
            this.level = level;
            this.key = key;
            this.aimed = aimed;
            this.block = block;
            this.item = item;
            this.options = List.copyOf(options);
        }

        public Optional<BlockHitResult> aimedBlock() {
            return Optional.ofNullable(this.aimed);
        }

        public Optional<ItemEntity> item() {
            return Optional.ofNullable(this.item);
        }

        public boolean ownsBlock(BlockPos position) {
            Work assigned = WORK.getOrDefault(this.level, Map.of()).get(new Key(null, position));
            return assigned == null || assigned == this;
        }

        public void submitted() {
            this.submitted = true;
        }

        public void committed() {
            this.committed = true;
        }

        public boolean failedBeforeCommit() {
            this.failedEarly = true;
            return this.willRetry();
        }

        public boolean willRetry() {
            return this.failedEarly && !this.committed && !this.retried;
        }

        public void stopped(End reason) {
            boolean supportsRetry = this.aimed != null || this.options.getFirst().behavior().action() instanceof FetchAction;
            if (supportsRetry && !this.retried && !this.committed
                    && (reason == End.INVALID || reason == End.TIMED_OUT || reason == End.COMPLETE && this.failedEarly)) {
                this.retried = true;
                this.submitted = false;
                this.level.getServer().schedule(new TickTask(this.level.getServer().getTickCount(), this::assign));
            } else this.release();
        }

        private void release() {
            Map<Key, Work> active = WORK.get(this.level);
            if (active == null) return;
            active.remove(this.key, this);
            if (active.isEmpty()) WORK.remove(this.level);
        }

        private void assign() {
            if (WORK.getOrDefault(this.level, Map.of()).get(this.key) != this) return;
            if (this.player.level() != this.level || !this.player.isAlive() || this.player.isSpectator()
                    || this.level.getServer().getPlayerList().getPlayer(this.player.getUUID()) != this.player) {
                this.release();
                return;
            }
            if (this.aimed != null && (!this.level.hasChunkAt(this.aimed.getBlockPos())
                    || !this.player.isWithinBlockInteractionRange(this.aimed.getBlockPos(), 0)
                    || !this.player.mayInteract(this.level, this.aimed.getBlockPos())
                    || !this.level.getBlockState(this.aimed.getBlockPos()).equals(this.block))) {
                this.release();
                if (this.retried) reply(this.player, "psychic.team.no_candidate");
                return;
            }
            if (this.item != null && !SpiritService.canCollect(this.player, this.item)) {
                this.release();
                return;
            }

            UUID selected = LivingSpiritData.existing(this.player).flatMap(LivingSpiritData::selection).orElse(null);
            ArrayList<Candidate> candidates = new ArrayList<>();
            Component blocked = Component.translatable("psychic.team.no_candidate");
            for (Option option : this.options) {
                Carried target = option.target();
                UUID spirit = target.identity().filter(identity -> SpiritService.available(this.player, target, identity))
                        .map(SpiritIdentity::id).orElse(null);
                if (spirit == null || spirit.equals(this.previous)) continue;
                SpiritBehavior behavior = option.behavior();
                if (!SpiritTasks.unlocked(this.level, target, behavior)) {
                    blocked = Component.translatable("psychic.growth.locked", behavior.policy().minimumLevel());
                    continue;
                }
                if (!behavior.action().supportsActor(this.player) || !SpiritTasks.requirements(this.level, target, behavior))
                    continue;
                SpiritEntity entity = SpiritCompanions.entity(this.player, target).orElse(null);
                if (entity != null && entity.hasTasks()) {
                    blocked = Component.translatable("psychic.team.busy");
                    continue;
                }
                if (entity == null && SpiritCompanions.flights(this.player).size() >= SpiritCompanions.LIMIT) {
                    blocked = Component.translatable("psychic.reply.flight_limit");
                    continue;
                }
                if (SpiritService.cooldownEnd(this.player, target, option.call().id(), behavior) > 0) {
                    blocked = Component.translatable("psychic.growth.cooldown");
                    continue;
                }
                TaskMana cost = SpiritModules.taskMana(this.level, target, option.call().id());
                int mana = SpiritProgression.availableMana(this.level, target);
                int reserve = Math.max(cost.minimumUnits(), cost.manaPerTick());
                if (mana < reserve) {
                    blocked = Component.translatable("psychic.growth.no_mana");
                    continue;
                }
                Vec3 start = entity == null ? this.player.position() : entity.position();
                double effort = this.item == null ? 0 : start.distanceTo(this.item.position());
                if (this.aimed != null && this.block != null) {
                    if (!target.stack().isCorrectToolForDrops(this.block)
                            || this.block.getDestroySpeed(this.level, this.aimed.getBlockPos()) < 0
                            || behavior.action() instanceof MineVeinAction vein && !this.block.is(vein.blockTag())) {
                        blocked = Component.translatable("psychic.reply.wrong_tool");
                        continue;
                    }
                    effort = start.distanceTo(this.aimed.getLocation())
                            + this.block.getDestroySpeed(this.level, this.aimed.getBlockPos())
                            / Math.max(0.01, target.stack().getDestroySpeed(this.block));
                }
                int durability = target.stack().isDamageableItem() ? target.stack().getMaxDamage() - target.stack().getDamageValue()
                        : Integer.MAX_VALUE;
                candidates.add(new Candidate(option, spirit, effort, mana - reserve, durability, spirit.equals(selected)));
            }
            candidates.sort(Comparator.comparingDouble(Candidate::effort)
                    .thenComparing(Comparator.comparingInt(Candidate::mana).reversed())
                    .thenComparing(Comparator.comparingInt(Candidate::durability).reversed())
                    .thenComparing(candidate -> !candidate.selected())
                    .thenComparing(Candidate::spirit).thenComparing(candidate -> candidate.option().call().id()));

            this.submitted = false;
            this.failedEarly = false;
            for (Candidate candidate : candidates) {
                Option option = candidate.option();
                Result<Component> result = SpiritService.executeTeam(this.player, option.target(), option.call(), this);
                if (this.submitted || result.getFailure().isEmpty()) {
                    this.previous = candidate.spirit();
                    if (this.retried && result.getFailure().isEmpty())
                        SpiritService.reply(this.player, option.target(), Component.translatable("psychic.team.takeover"));
                    else SpiritService.reply(this.player, option.target(), result);
                    if (!this.submitted) this.release();
                    return;
                }
                blocked = SpiritReplies.message(result);
                if (!(option.behavior().action() instanceof MineAction || option.behavior().action() instanceof MineVeinAction
                        || option.behavior().action() instanceof FetchAction)) break;
            }
            this.release();
            this.player.sendSystemMessage(blocked);
        }
    }
}
