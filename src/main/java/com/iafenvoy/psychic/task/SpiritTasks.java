package com.iafenvoy.psychic.task;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.module.SpiritModules;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.psychic.spirit.SpiritService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

public final class SpiritTasks {
    private static final WeakHashMap<BlockEntity, Boolean> FIXED = new WeakHashMap<>();
    private static final Map<Identifier, BiPredicate<ServerLevel, SpiritTarget>> REQUIREMENTS = new ConcurrentHashMap<>();

    static {
        registerRequirement(Psychic.id("flight"), (level, target) -> target instanceof SpiritTarget.Carried);
        registerRequirement(Psychic.id("inventory"), (level, target) -> target instanceof SpiritTarget.Fixed(
                BlockEntity blockEntity
        )
                && level.getCapability(Capabilities.Item.BLOCK, blockEntity.getBlockPos(), null) != null);
    }

    private SpiritTasks() {
    }

    public static List<Holder.Reference<SpiritBehavior>> definitions(ServerLevel level, SpiritTarget target) {
        if (SpiritService.definition(level, target).isEmpty()) return List.of();
        Registry<SpiritBehavior> lookup = level.registryAccess().lookupOrThrow(PsychicResourceKeys.BEHAVIOR);
        return SpiritModules.forTarget(level, target).stream().flatMap(module -> module.value().tasks().stream())
                .distinct().map(lookup::get).flatMap(Optional::stream)
                .filter(entry -> entry.value().supports(TaskPolicy.Target.of(target)) && entry.value().action().supports(target))
                .toList();
    }

    public static boolean requirements(ServerLevel level, SpiritTarget target, SpiritBehavior behavior) {
        for (Identifier requirement : behavior.policy().requires()) {
            BiPredicate<ServerLevel, SpiritTarget> test = REQUIREMENTS.get(requirement);
            if (test == null || !test.test(level, target)) return false;
        }
        return true;
    }

    public static void registerRequirement(Identifier id, BiPredicate<ServerLevel, SpiritTarget> requirement) {
        if (REQUIREMENTS.putIfAbsent(id, requirement) != null)
            throw new IllegalArgumentException("Duplicate task requirement " + id);
    }

    public static Result trigger(SpiritContext event, Identifier trigger) {
        LivingEntity actor = event.actor();
        ServerLevel level = event.level();
        LivingSpiritData runtime = LivingSpiritData.of(actor);
        long now = level.getGameTime();
        runtime.expireCooldowns(now);
        for (Holder.Reference<SpiritBehavior> entry : definitions(level, event.target()).stream()
                .filter(candidate -> candidate.value().kind() == TaskPolicy.Kind.TRIGGERED
                        && candidate.value().trigger().filter(trigger::equals).isPresent())
                .sorted(Comparator.comparingInt(candidate -> candidate.value().policy().priority())).toList()) {
            Identifier id = entry.key().identifier();
            if (runtime.isCoolingDown(id)) continue;
            Result result = SpiritService.execute(actor, event.target(), id, event.arguments(), event.eventTarget());
            if (!result.success()) continue;
            if (entry.value().policy().cooldownTicks() > 0)
                runtime.startCooldown(id, now + entry.value().policy().cooldownTicks());
            return result;
        }
        return Result.error("psychic.reply.unsupported");
    }

    public static void validate(ServerLevel level) {
        SpiritModules.validate(level, level.registryAccess().lookupOrThrow(PsychicResourceKeys.BEHAVIOR));
    }

    /**
     * Submit a multi-tick operation from a task action after preparing its input.
     */
    public static boolean submit(SpiritContext context, TaskExecution execution) {
        LivingEntity actor = context.actor();
        ServerLevel level = context.level();
        if (!level.getServer().isSameThread() || !actor.isAlive()) return false;
        SpiritContext.Task task = context.task().orElse(null);
        SpiritIdentity state = context.target().identity().orElse(null);
        if (task == null || state == null || !SpiritService.availableForTask(context, state)
                || !task.mana().equals(SpiritModules.taskMana(level, context.target(), task.id()))
                || definitions(level, context.target()).stream().noneMatch(entry -> entry.key().identifier().equals(task.id())
                && entry.value().kind() == task.kind() && entry.value().policy().equals(task.policy())
                && entry.value().action().supportsActor(actor) && requirements(level, context.target(), entry.value())))
            return false;
        var guarded = new TaskExecution() {
            @Override
            public boolean prepareTick(boolean starting) {
                return execution.prepareTick(starting);
            }

            @Override
            public boolean manaForTick(boolean starting, boolean charge) {
                return execution.manaForTick(context, starting, charge);
            }

            @Override
            public boolean valid() {
                return context.target().identity().filter(current -> current.id().equals(state.id())
                        && current.ownedBy(actor)
                        && (!task.automatic() || SpiritService.availableForTask(context, current))).isPresent()
                        && definitions(level, context.target()).stream().anyMatch(entry -> entry.key().identifier().equals(task.id())
                        && entry.value().action().supportsActor(actor) && requirements(level, context.target(), entry.value()))
                        && execution.valid();
            }

            @Override
            public boolean tick() {
                return execution.tick();
            }

            @Override
            public void started(boolean resuming) {
                execution.started(resuming);
            }

            @Override
            public void paused() {
                execution.paused();
            }

            @Override
            public void waitingForMana() {
                execution.waitingForMana();
                if (actor instanceof ServerPlayer player && !player.isRemoved())
                    SpiritService.reply(player, context.target(), Result.ok("psychic.growth.waiting_for_mana"));
            }

            @Override
            public void stopped(End reason) {
                execution.stopped(reason);
            }

            @Override
            public boolean interruptible() {
                return execution.interruptible();
            }

            @Override
            public Identifier channel() {
                return execution.channel();
            }

            @Override
            public Optional<Component> progress() {
                return execution.progress();
            }

            @Override
            public Vec3 poseDirection() {
                return execution.poseDirection();
            }

            @Override
            public Vec3 departurePoseDirection() {
                return execution.departurePoseDirection();
            }
        };
        if (context.target() instanceof SpiritTarget.Fixed(BlockEntity block)) {
            TaskScheduler scheduler = BlockSpiritData.of(block).scheduler();
            if (!scheduler.submit(task, guarded, level.getGameTime())) return false;
            FIXED.put(block, true);
            return true;
        }
        return context.entity().filter(entity -> entity.submit(task, guarded)).isPresent();
    }

    public static Optional<TaskScheduler.Snapshot> foreground(SpiritContext context) {
        return switch (context.target()) {
            case SpiritTarget.Fixed fixed ->
                    BlockSpiritData.existing(fixed.blockEntity()).map(BlockSpiritData::scheduler)
                            .flatMap(TaskScheduler::foreground);
            case SpiritTarget.Carried ignored -> context.entity().flatMap(SpiritEntity::foregroundTask);
        };
    }

    public static void tick(ServerLevel level) {
        for (BlockEntity block : new ArrayList<>(FIXED.keySet())) {
            if (block.getLevel() != level) continue;
            TaskScheduler scheduler = BlockSpiritData.of(block).scheduler();
            BlockPos pos = block.getBlockPos();
            LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
            if (block.isRemoved() || chunk == null || chunk.getBlockEntities().get(pos) != block) scheduler.cancelAll();
            else if (level.shouldTickBlocksAt(pos)) {
                long now = level.getGameTime();
                scheduler.expire(now);
                scheduler.tick(now);
            }
            if (!scheduler.hasWork()) FIXED.remove(block);
        }
    }
}
