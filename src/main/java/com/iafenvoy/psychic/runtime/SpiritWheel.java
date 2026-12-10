package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritModules;
import com.iafenvoy.psychic.data.spirit.builtin.EquipSpiritAction;
import com.iafenvoy.psychic.network.payload.SpiritWheelS2CPayload;
import com.iafenvoy.psychic.network.payload.SpiritWheelS2CPayload.Entry;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.api.wheel.WheelEntryKind;
import com.iafenvoy.saturn.api.wheel.WheelSource;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.runtime.wheel.WheelEntryKinds;
import com.iafenvoy.saturn.runtime.wheel.WheelSourceTypes;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class SpiritWheel {
    public static final WheelSource SOURCE = new Source();
    public static final WheelEntryKind KIND = new Kind();
    private static final Map<ServerPlayer, Snapshot> SNAPSHOTS = new WeakHashMap<>();

    private SpiritWheel() {
    }

    public static void register() {
        WheelSourceTypes.register(SOURCE, false);
        WheelEntryKinds.register(KIND);
    }

    public static void invalidate(ServerPlayer player) {
        if (SNAPSHOTS.remove(player) != null && hasChannel(player))
            PacketDistributor.sendToPlayer(player, SpiritWheelS2CPayload.EMPTY);
    }

    private static boolean hasChannel(ServerPlayer player) {
        return NetworkRegistry.hasChannel(player.connection, SpiritWheelS2CPayload.TYPE.id());
    }

    public static void sync(ServerPlayer player, Optional<SpiritTarget> selection) {
        if (!hasChannel(player)) return;
        SpiritTarget.Carried target = selection.filter(SpiritTarget.Carried.class::isInstance)
                .map(SpiritTarget.Carried.class::cast).orElse(null);
        if (target == null) {
            invalidate(player);
            return;
        }
        List<Holder.Reference<SpiritBehavior>> behaviors = behaviors(player, target);
        if (behaviors.isEmpty()) {
            invalidate(player);
            return;
        }
        UUID spirit = target.identity().orElseThrow().id();
        Identifier dimension = player.level().dimension().identifier();
        List<Identifier> ids = behaviors.stream().map(entry -> entry.key().identifier()).toList();
        Snapshot previous = SNAPSHOTS.get(player);
        UUID revision = previous != null && previous.spirit.equals(spirit) && previous.dimension.equals(dimension)
                && previous.behaviors.equals(ids) ? previous.revision : UUID.randomUUID();
        SpiritWheelS2CPayload payload = new SpiritWheelS2CPayload(behaviors.stream()
                .map(behavior -> entry(player, target, spirit, revision, behavior)).toList());
        if (previous == null || !payload.equals(previous.payload)) {
            SNAPSHOTS.put(player, new Snapshot(spirit, dimension, ids, revision, payload));
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static List<Holder.Reference<SpiritBehavior>> behaviors(ServerPlayer player, SpiritTarget.Carried target) {
        return SpiritTasks.definitions(player.level(), target).stream()
                .filter(entry -> entry.value().onWheel() && entry.value().action().supportsActor(player))
                .sorted(Comparator.<Holder.Reference<SpiritBehavior>>comparingInt(entry -> entry.value().wheel().orElseThrow().order())
                        .thenComparing(entry -> entry.key().identifier()))
                .limit(SpiritWheelS2CPayload.MAX_ENTRIES).toList();
    }

    private static Entry entry(ServerPlayer player, SpiritTarget.Carried target, UUID spirit, UUID revision,
                               Holder.Reference<SpiritBehavior> holder) {
        SpiritBehavior behavior = holder.value();
        Identifier id = holder.key().identifier();
        SpiritBehavior.Wheel wheel = behavior.wheel().orElseThrow();
        long cooldown = SpiritService.cooldownEnd(player, target, id, behavior);
        return new Entry(Psychic.id(revision + "/" + spirit + "/" + id.getNamespace() + "/" + id.getPath()),
                Component.translatable("psychic.wheel.entry", Component.translatable(wheel.title()), SpiritService.name(target)),
                wheel.icon(), unavailable(player, target, id, behavior), cooldown, cooldown == 0 ? 0 : behavior.policy().cooldownTicks());
    }

    private static Optional<Component> unavailable(ServerPlayer player, SpiritTarget.Carried target,
                                                   Identifier id, SpiritBehavior behavior) {
        if (!SpiritTasks.unlocked(player.level(), target, behavior))
            return Optional.of(Component.translatable("psychic.growth.locked", behavior.policy().minimumLevel()));
        if (!SpiritTasks.requirements(player.level(), target, behavior))
            return Optional.of(Component.translatable("psychic.reply.unsupported"));
        if (behavior.action() instanceof EquipSpiritAction) return SpiritCompanions.equipUnavailable(player, target);
        SpiritContext context = new SpiritContext(player, target, "", Optional.empty(),
                Optional.of(new SpiritContext.Task(id, behavior.kind(), behavior.policy(), false,
                        SpiritModules.taskMana(player.level(), target, id))));
        return SpiritProgression.ready(context) ? Optional.empty()
                : Optional.of(Component.translatable("psychic.growth.no_mana"));
    }

    private static Optional<Identifier> behaviorId(Identifier id) {
        if (!id.getNamespace().equals(Psychic.MOD_ID)) return Optional.empty();
        String[] parts = id.getPath().split("/", 4);
        if (parts.length != 4 || parts[0].length() != 36 || parts[1].length() != 36) return Optional.empty();
        return Optional.ofNullable(Identifier.tryBuild(parts[2], parts[3]));
    }

    private static SpiritTarget.@Nullable Carried resolve(ServerPlayer player, Identifier id) {
        Snapshot snapshot = SNAPSHOTS.get(player);
        if (snapshot == null || !player.isAlive() || player.isSpectator()
                || !snapshot.dimension.equals(player.level().dimension().identifier())
                || snapshot.payload.entries().stream().noneMatch(entry -> entry.id().equals(id))) return null;
        Optional<SpiritTarget> selection = PsychicCommands.selected(player, SpiritService.nearby(player));
        if (selection.orElse(null) instanceof SpiritTarget.Carried target
                && target.identity().map(SpiritIdentity::id).filter(snapshot.spirit::equals).isPresent()
                && behaviors(player, target).stream().map(entry -> entry.key().identifier()).toList().equals(snapshot.behaviors))
            return target;
        return null;
    }

    private record Snapshot(UUID spirit, Identifier dimension, List<Identifier> behaviors, UUID revision,
                            SpiritWheelS2CPayload payload) {
    }

    private static final class Source implements WheelSource {
        @Override
        public Identifier id() {
            return Psychic.id("companion");
        }

        @Override
        public Component displayName() {
            return Component.translatable("psychic.wheel.page");
        }

        @Override
        public boolean configured() {
            return false;
        }

        @Override
        public List<Identifier> grantSources(LivingEntity entity) {
            return List.of();
        }

        @Override
        public List<ItemStack> equipment(LivingEntity entity) {
            return List.of();
        }

        @Override
        public boolean offers(LivingEntity entity, WheelEntryKind kind, Identifier id) {
            return kind.is(KIND) && entity instanceof ServerPlayer player && resolve(player, id) != null;
        }
    }

    private static final class Kind implements WheelEntryKind {
        @Override
        public Identifier id() {
            return Psychic.id("companion_behavior");
        }

        @Override
        public Component displayName() {
            return SOURCE.displayName();
        }

        @Override
        public boolean holdsEntry() {
            return true;
        }

        @Override
        public boolean exists(RegistryAccess access, Identifier id) {
            return behaviorId(id).flatMap(behavior -> access.lookupOrThrow(PsychicResourceKeys.BEHAVIOR).get(behavior))
                    .filter(entry -> entry.value().onWheel()).isPresent();
        }

        @Override
        public boolean trigger(ServerPlayer player, WheelSource source, Identifier id) {
            if (!source.is(SOURCE)) return false;
            SpiritTarget.Carried target = resolve(player, id);
            if (target == null) return false;
            Result<Component> result = SpiritService.execute(player, target, behaviorId(id).orElseThrow(), "", Optional.empty());
            SpiritService.reply(player, target, result);
            return result.getFailure().isEmpty();
        }
    }
}
