package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritAchievement;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.action.SpiritMessageAction;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.data.storage.SpiritStorages.AchievementProgress;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.saturn.data.context.action.BiEntityActionContext;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SpiritAchievements {
    public static final Identifier MINED = Psychic.id("mined");
    public static final Identifier DELIVERED = Psychic.id("delivered");
    private static final AchievementProgress EMPTY = new AchievementProgress(0, false);

    private SpiritAchievements() {
    }

    private static List<Holder<SpiritAchievement>> definitions(ServerLevel level, SpiritTarget target) {
        if (!(target instanceof SpiritTarget.Carried) || target.identity().isEmpty()) return List.of();
        Registry<SpiritAchievement> achievements = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT_ACHIEVEMENT);
        return SpiritService.definition(level, target).stream()
                .flatMap(entry -> entry.value().achievementTags().stream())
                .map(achievements::get).flatMap(java.util.Optional::stream)
                .flatMap(HolderSet.Named::stream).distinct().toList();
    }

    public static void validate(ServerLevel level) {
        var access = level.registryAccess();
        var achievements = access.lookupOrThrow(PsychicResourceKeys.SPIRIT_ACHIEVEMENT);
        var behaviors = access.lookupOrThrow(PsychicResourceKeys.BEHAVIOR);
        access.lookupOrThrow(PsychicResourceKeys.SPIRIT).listElements().forEach(definition ->
                definition.value().achievementTags().forEach(tag -> {
                    if (achievements.get(tag).isEmpty())
                        Psychic.LOGGER.warn("Spirit {} references missing achievement tag {}", definition.key().identifier(), tag.location());
                }));
        achievements.listElements().forEach(entry -> {
            if (entry.value().criterion() instanceof SpiritAchievement.TaskResult task && behaviors.get(task.behavior()).isEmpty())
                Psychic.LOGGER.warn("Spirit achievement {} references missing behavior {}", entry.key().identifier(), task.behavior());
        });
    }

    private static Map<Identifier, AchievementProgress> progress(SpiritTarget target) {
        return target.storage(SpiritStorages.ACHIEVEMENTS, SpiritStorages.Achievements.class)
                .map(SpiritStorages.Achievements::value).orElse(Map.of());
    }

    /** Report a committed result from a task. Call once per result, including tasks that award no XP. */
    public static void result(SpiritContext context, Identifier result, int count) {
        context.task().ifPresent(task -> result(context.level(), context.target(), task.id(), result, count));
    }

    public static void result(ServerLevel level, SpiritTarget target, Identifier behavior, Identifier result, int count) {
        if (count <= 0 || !level.getServer().isSameThread()) return;
        update(level, target, (criterion, current) -> {
            if (!(criterion instanceof SpiritAchievement.TaskResult task)
                    || !task.behavior().equals(behavior) || !task.result().equals(result)) return current;
            return count(current, count, task.count());
        }, 0);
    }

    public static void event(ServerLevel level, SpiritTarget target, Identifier event, int count) {
        if (count <= 0 || !level.getServer().isSameThread()) return;
        update(level, target, (criterion, current) -> criterion instanceof SpiritAchievement.Event goal
                && goal.event().equals(event) ? count(current, count, goal.count()) : current, 0);
    }

    private static AchievementProgress count(AchievementProgress current, int amount, int required) {
        int total = (int) Math.min(Integer.MAX_VALUE, (long) current.count() + amount);
        return new AchievementProgress(total, total >= required);
    }

    static void levelChanged(ServerLevel level, SpiritTarget target, int before, int after) {
        update(level, target, (criterion, current) -> {
            if (!(criterion instanceof SpiritAchievement.Level rank) || rank.level() > after) return current;
            return new AchievementProgress(rank.level(), true);
        }, before);
    }

    public static List<Component> describe(ServerLevel level, SpiritTarget target) {
        int rank = SpiritProgression.rank(level, target);
        levelChanged(level, target, rank, rank);
        Map<Identifier, AchievementProgress> saved = progress(target);
        return definitions(level, target).stream().map(entry -> {
            SpiritAchievement achievement = entry.value();
            AchievementProgress current = saved.getOrDefault(entry.unwrapKey().orElseThrow().identifier(), EMPTY);
            int requirement = switch (achievement.criterion()) {
                case SpiritAchievement.TaskResult task -> task.count();
                case SpiritAchievement.Level goal -> goal.level();
                case SpiritAchievement.Event event -> event.count();
            };
            int count = achievement.criterion() instanceof SpiritAchievement.Level ? rank : current.count();
            return (Component) Component.translatable(current.completed() ? "psychic.achievement.complete" : "psychic.achievement.progress",
                    Component.translatable(achievement.title()), Component.translatable(achievement.description()),
                    Math.min(count, requirement), requirement);
        }).toList();
    }

    private static void update(ServerLevel level, SpiritTarget target,
                               java.util.function.BiFunction<SpiritAchievement.Criterion, AchievementProgress, AchievementProgress> advance,
                               int silentThroughLevel) {
        List<Holder<SpiritAchievement>> entries = definitions(level, target);
        if (entries.isEmpty()) return;
        Map<Identifier, AchievementProgress> saved = progress(target);
        Map<Identifier, AchievementProgress> changes = new HashMap<>();
        List<Holder<SpiritAchievement>> earned = new ArrayList<>();
        for (Holder<SpiritAchievement> entry : entries) {
            Identifier id = entry.unwrapKey().orElseThrow().identifier();
            AchievementProgress current = saved.getOrDefault(id, EMPTY);
            if (current.completed()) continue;
            SpiritAchievement.Criterion criterion = entry.value().criterion();
            AchievementProgress next = advance.apply(criterion, current);
            if (next.equals(current)) continue;
            changes.put(id, next);
            if (next.completed() && !(criterion instanceof SpiritAchievement.Level rank && rank.level() <= silentThroughLevel))
                earned.add(entry);
        }
        if (changes.isEmpty()) return;
        Map<Identifier, AchievementProgress> updated = new HashMap<>(saved);
        updated.putAll(changes);
        target.storage(SpiritStorages.ACHIEVEMENTS, new SpiritStorages.Achievements(updated));
        for (Holder<SpiritAchievement> entry : earned) runActions(level, target, entry);
    }

    private static void runActions(ServerLevel level, SpiritTarget target, Holder<SpiritAchievement> entry) {
        ServerPlayer owner = target.identity().flatMap(SpiritIdentity::owner).map(EntityReference::getUUID)
                .map(level.getServer().getPlayerList()::getPlayer).orElse(null);
        if (owner == null || owner.isRemoved()) return;
        SpiritAchievement achievement = entry.value();
        FormulaContext formula = FormulaContext.of(owner);
        Component name = SpiritService.name(target);
        achievement.entityAction().ifPresent(action -> run(entry, () -> {
            var context = new EntityActionContext(owner, formula);
            context.set(SpiritMessageAction.SPIRIT_NAME, name);
            action.execute(context);
        }));
        if (achievement.biEntityAction().isEmpty() || !(target instanceof SpiritTarget.Carried carried) || owner.level() != level) return;
        SpiritCompanions.entity(owner, carried).filter(entity -> !entity.isRemoved() && entity.level() == level)
                .ifPresent(entity -> run(entry, () -> {
                    var context = new BiEntityActionContext(entity, owner, formula.withCaster(entity).withTarget(owner));
                    context.set(SpiritMessageAction.SPIRIT_NAME, name);
                    achievement.biEntityAction().orElseThrow().execute(context);
                }));
    }

    private static void run(Holder<SpiritAchievement> entry, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            Psychic.LOGGER.warn("Spirit achievement action failed for {}", entry.unwrapKey().orElseThrow().identifier(), error);
        }
    }
}
