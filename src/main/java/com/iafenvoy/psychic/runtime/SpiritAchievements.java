package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritAchievement;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.action.SpiritMessageAction;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.data.storage.SpiritStorages.AchievementProgress;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.saturn.data.context.action.BiEntityActionContext;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityReference;

import java.util.*;
import java.util.function.BiFunction;

public final class SpiritAchievements {
    public static final Identifier MINED = Psychic.id("mined");
    public static final Identifier DELIVERED = Psychic.id("delivered");
    public static final Identifier TOOL_USED = Psychic.id("tool_used");
    public static final Identifier SHEARED = Psychic.id("sheared");
    private static final AchievementProgress EMPTY = new AchievementProgress(0, false);

    private SpiritAchievements() {
    }

    private static List<Holder<SpiritAchievement>> definitions(ServerLevel level, SpiritTarget target) {
        if (!(target instanceof SpiritTarget.Carried) || target.identity().isEmpty()) return List.of();
        Registry<SpiritAchievement> achievements = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT_ACHIEVEMENT);
        return SpiritService.definition(level, target).stream()
                .flatMap(entry -> entry.value().achievementTags().stream())
                .map(achievements::get).flatMap(Optional::stream)
                .flatMap(HolderSet.Named::stream).distinct().toList();
    }

    public static void validate(ServerLevel level) {
        RegistryAccess access = level.registryAccess();
        Registry<SpiritAchievement> achievements = access.lookupOrThrow(PsychicResourceKeys.SPIRIT_ACHIEVEMENT);
        Registry<SpiritBehavior> behaviors = access.lookupOrThrow(PsychicResourceKeys.BEHAVIOR);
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

    /**
     * Report a committed result from a task. Call once per result, including tasks that award no XP.
     */
    public static void result(SpiritContext context, Identifier result, int count) {
        context.task().ifPresent(task -> result(context.level(), context.target(), task.id(), result, count));
    }

    public static void result(ServerLevel level, SpiritTarget target, Identifier behavior, Identifier result, int count) {
        if (count <= 0 || !level.getServer().isSameThread()) return;
        update(level, target, (criterion, current) -> {
            if (!(criterion instanceof SpiritAchievement.TaskResult(
                    Identifier behavior1, Identifier result1, int count1
            ))
                    || !behavior1.equals(behavior) || !result1.equals(result)) return current;
            return count(current, count, count1);
        }, 0);
    }

    public static void event(ServerLevel level, SpiritTarget target, Identifier event, int count) {
        if (count <= 0 || !level.getServer().isSameThread()) return;
        update(level, target, (criterion, current) -> criterion instanceof SpiritAchievement.Event(
                Identifier event1, int count1
        )
                && event1.equals(event) ? count(current, count, count1) : current, 0);
    }

    private static AchievementProgress count(AchievementProgress current, int amount, int required) {
        int total = (int) Math.min(Integer.MAX_VALUE, (long) current.count() + amount);
        return new AchievementProgress(total, total >= required);
    }

    static void levelChanged(ServerLevel level, SpiritTarget target, int before, int after) {
        update(level, target, (criterion, current) -> {
            if (!(criterion instanceof SpiritAchievement.Level(int level1)) || level1 > after) return current;
            return new AchievementProgress(level1, true);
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
                            titleWithDescription(achievement).withStyle(current.completed() ? ChatFormatting.GREEN : ChatFormatting.WHITE),
                            Component.translatable(achievement.description()), Math.min(count, requirement), requirement)
                    .withStyle(ChatFormatting.GRAY);
        }).toList();
    }

    private static MutableComponent titleWithDescription(SpiritAchievement achievement) {
        return Component.translatable(achievement.title()).withStyle(style ->
                style.withHoverEvent(new HoverEvent.ShowText(Component.translatable(achievement.description()))));
    }

    private static void update(ServerLevel level, SpiritTarget target,
                               BiFunction<SpiritAchievement.Criterion, AchievementProgress, AchievementProgress> advance,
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
            if (next.completed() && !(criterion instanceof SpiritAchievement.Level(
                    int level1
            ) && level1 <= silentThroughLevel))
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
        Component title = titleWithDescription(achievement);
        achievement.entityAction().ifPresent(action -> run(entry, () -> {
            EntityActionContext context = new EntityActionContext(owner, formula);
            context.set(SpiritMessageAction.SPIRIT_NAME, name);
            context.set(SpiritMessageAction.ACHIEVEMENT_TITLE, title);
            action.execute(context);
        }));
        if (achievement.biEntityAction().isEmpty() || !(target instanceof SpiritTarget.Carried carried) || owner.level() != level)
            return;
        SpiritCompanions.entity(owner, carried).filter(entity -> !entity.isRemoved() && entity.level() == level)
                .ifPresent(entity -> run(entry, () -> {
                    BiEntityActionContext context = new BiEntityActionContext(entity, owner, formula.withCaster(entity).withTarget(owner));
                    context.set(SpiritMessageAction.SPIRIT_NAME, name);
                    context.set(SpiritMessageAction.ACHIEVEMENT_TITLE, title);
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
