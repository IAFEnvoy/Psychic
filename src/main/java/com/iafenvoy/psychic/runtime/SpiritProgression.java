package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskMana;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritModules;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class SpiritProgression {
    private static final Identifier RESTORE_MANA = Psychic.id("restore_spirit_mana");
    private static final Map<ServerLevel, LevelGrowth> LEVELS = new WeakHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Reservation>> CHATS = new WeakHashMap<>();

    private SpiritProgression() {
    }

    private static LevelGrowth runtime(ServerLevel level) {
        LevelGrowth state = LEVELS.computeIfAbsent(level, unused -> new LevelGrowth());
        if (state.tick != level.getGameTime()) {
            state.tick = level.getGameTime();
            state.working.clear();
            state.recovered.clear();
        }
        return state;
    }

    public static void track(BlockEntity block) {
        if (block.getLevel() instanceof ServerLevel level && level.getServer().isSameThread())
            runtime(level).blocks.add(block);
    }

    public static void track(LivingEntity owner) {
        if (!(owner instanceof ServerPlayer) && owner.level() instanceof ServerLevel level)
            runtime(level).owners.add(owner);
    }

    public static void unload(ServerLevel level) {
        LEVELS.remove(level);
    }

    public static void tick(ServerLevel level) {
        LevelGrowth runtime = runtime(level);
        for (BlockEntity block : List.copyOf(runtime.blocks)) {
            BlockPos pos = block.getBlockPos();
            LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
            if (block.isRemoved() || block.getLevel() != level || chunk == null || chunk.getBlockEntities().get(pos) != block) {
                runtime.blocks.remove(block);
            } else {
                recover(level, new SpiritTarget.Fixed(block), runtime);
            }
        }
        for (ServerPlayer player : level.players())
            if (player.isAlive() && !player.isSpectator())
                SpiritService.carried(player).forEach(target -> recover(level, target, runtime));
        for (LivingEntity owner : List.copyOf(runtime.owners)) {
            if (!owner.isAlive() || owner.isRemoved() || owner.level() != level) runtime.owners.remove(owner);
            else SpiritService.equippedSpirits(owner).forEach(target -> recover(level, target, runtime));
        }
    }

    private static void recover(ServerLevel level, SpiritTarget target, LevelGrowth runtime) {
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null || runtime.working.contains(state.id()) || !runtime.recovered.add(state.id())) return;
        SpiritGrowthProfile profile = profile(level, target);
        SpiritGrowth growth = readGrowth(target, profile);
        if (growth == null) return;
        int rank = profile.level(growth.experience());
        int next = growth.mana() + Math.min(profile.manaLimit(rank) - growth.mana(), profile.recoveryPerTick(rank));
        writeMana(target, growth, next);
    }

    public static int rank(ServerLevel level, SpiritTarget target) {
        return target.growth().map(growth -> profile(level, target).level(growth.experience())).orElse(1);
    }

    public static SpiritGrowthProfile profile(ServerLevel level, SpiritTarget target) {
        Registry<SpiritGrowthProfile> profiles = level.registryAccess().lookupOrThrow(PsychicResourceKeys.GROWTH_PROFILE);
        return SpiritService.definition(level, target).flatMap(entry -> profiles.get(entry.value().growthProfile()))
                .or(() -> profiles.get(Psychic.id("default"))).map(Holder.Reference::value).orElse(SpiritGrowthProfile.DEFAULT);
    }

    public static void restoreMana(ServerLevel level, SpiritTarget target, @Nullable LivingEntity actor, double amount) {
        if (!Double.isFinite(amount) || amount <= 0 || target.identity().isEmpty()
                || !SpiritService.canModify(level, target, actor, RESTORE_MANA)) return;
        SpiritGrowthProfile profile = profile(level, target);
        SpiritGrowth growth = readGrowth(target, profile);
        if (growth == null) return;
        int missing = profile.manaLimit(profile.level(growth.experience())) - growth.mana();
        int restored = (int) Math.min(missing, Math.round(amount * SpiritGrowthProfile.MANA_SCALE));
        writeMana(target, growth, growth.mana() + restored);
    }

    private static @Nullable SpiritGrowth readGrowth(SpiritTarget target, SpiritGrowthProfile profile) {
        SpiritGrowth existing = target.growth().orElse(null);
        if (existing == null) return null;
        int capped = Math.min(existing.mana(), profile.manaLimit(profile.level(existing.experience())));
        if (capped == existing.mana()) return existing;
        SpiritGrowth adjusted = new SpiritGrowth(capped, existing.experience());
        target.growth(adjusted);
        return adjusted;
    }

    private static void writeMana(SpiritTarget target, SpiritGrowth growth, int mana) {
        if (mana != growth.mana()) target.growth(new SpiritGrowth(mana, growth.experience()));
    }

    public static boolean canStart(SpiritContext context) {
        TaskMana cost = context.task().orElseThrow().mana();
        return canPay(context.level(), context.target(), cost.minimumUnits(), 0);
    }

    public static boolean ready(SpiritContext context) {
        TaskMana cost = context.task().orElseThrow().mana();
        int instant = context.task().orElseThrow().kind() == TaskPolicy.Kind.INSTANT
                ? cost.instantUnits() : 0;
        return canPay(context.level(), context.target(), cost.minimumUnits(), instant, false);
    }

    public static boolean payInstant(SpiritContext context) {
        TaskMana cost = context.task().orElseThrow().mana();
        return canPay(context.level(), context.target(), cost.minimumUnits(), cost.instantUnits());
    }

    public static boolean work(SpiritContext context, boolean starting, boolean advancing, boolean charge) {
        TaskMana cost = context.task().orElseThrow().mana();
        return payWork(context.level(), context.target(), starting ? cost.minimumUnits() : 0,
                advancing ? cost.manaPerTick() : 0, advancing, charge);
    }

    public static boolean maintainFlight(ServerLevel level, SpiritTarget.Carried target, Identifier task,
                                         boolean starting, boolean airborne) {
        TaskMana cost = SpiritModules.taskMana(level, target, task);
        int perTick = cost.manaPerTick();
        return payWork(level, target, starting ? cost.minimumUnits() : 0, perTick, perTick > 0, airborne);
    }

    private static boolean payWork(ServerLevel level, SpiritTarget target, int minimum, int cost, boolean advancing, boolean charge) {
        if (!canPay(level, target, minimum, cost, charge)) return false;
        if (charge && advancing)
            target.identity().ifPresent(state -> runtime(level).working.add(state.id()));
        return true;
    }

    public static boolean transfer(SpiritContext context, boolean charge) {
        int cost = context.task().orElseThrow().mana().transferUnits();
        if (!canPay(context.level(), context.target(), 0, cost, charge)) return false;
        if (charge && cost > 0)
            context.target().identity().ifPresent(state -> runtime(context.level()).working.add(state.id()));
        return true;
    }

    private static boolean canPay(ServerLevel level, SpiritTarget target, int minimum, int cost) {
        return canPay(level, target, minimum, cost, true);
    }

    static boolean canPay(ServerLevel level, SpiritTarget target, int minimum, int cost, boolean charge) {
        if (minimum == 0 && cost == 0) return true;
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null) return false;
        if (availableMana(level, target) < Math.max(minimum, cost))
            return false;
        if (charge) {
            SpiritGrowth growth = readGrowth(target, profile(level, target));
            if (growth == null) return false;
            writeMana(target, growth, growth.mana() - cost);
        }
        return true;
    }

    static int availableMana(ServerLevel level, SpiritTarget target) {
        SpiritGrowth growth = target.growth().orElse(null);
        if (growth == null) return 0;
        SpiritGrowthProfile profile = profile(level, target);
        int mana = Math.min(growth.mana(), profile.manaLimit(profile.level(growth.experience())));
        return Math.max(0, mana - target.identity().map(state -> reserved(level.getServer(), state.id())).orElse(0));
    }

    public static void award(SpiritContext context, int results) {
        context.task().ifPresent(task -> award(context.level(), context.target(), (long) task.policy().experienceUnits() * results));
    }

    static void award(ServerLevel level, SpiritTarget target, long amount) {
        if (amount <= 0) return;
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null) return;
        SpiritGrowthProfile profile = profile(level, target);
        SpiritGrowth growth = readGrowth(target, profile);
        if (growth == null) return;
        long updated = growth.experience() + Math.min(amount, Long.MAX_VALUE - growth.experience());
        int before = profile.level(growth.experience());
        int after = profile.level(updated);
        if (updated != growth.experience()) target.growth(new SpiritGrowth(growth.mana(), updated));
        if (after > before) {
            SpiritAchievements.levelChanged(level, target, before, after);
            state.owner().map(EntityReference::getUUID).map(level.getServer().getPlayerList()::getPlayer)
                    .ifPresent(owner -> SpiritService.reply(owner, target, Component.translatable("psychic.growth.level_up", after)));
        }
    }

    public static @Nullable View view(ServerLevel level, SpiritTarget target) {
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null) return null;
        SpiritGrowthProfile profile = profile(level, target);
        SpiritGrowth growth = readGrowth(target, profile);
        if (growth == null) return null;
        int rank = profile.level(growth.experience());
        int charged = reserved(level.getServer(), state.id());
        long from = profile.experienceAt(rank);
        return new View(rank, Math.max(0, growth.mana() - charged), profile.manaLimit(rank),
                rank == profile.maxLevel() ? 0 : growth.experience() - from,
                rank == profile.maxLevel() ? 0 : profile.experienceAt(rank + 1) - from);
    }

    public static Optional<Reservation> reserveChat(ServerLevel level, SpiritTarget target) {
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null) return Optional.empty();
        Map<UUID, Reservation> pending = CHATS.computeIfAbsent(level.getServer(), unused -> new HashMap<>());
        if (pending.containsKey(state.id())) return Optional.empty();
        SpiritGrowthProfile profile = profile(level, target);
        int cost = profile.chatCost() * SpiritGrowthProfile.MANA_SCALE;
        SpiritGrowth growth = readGrowth(target, profile);
        if (growth == null || growth.mana() < cost) return Optional.empty();
        Reservation reservation = new Reservation(state.id(), cost);
        pending.put(state.id(), reservation);
        return Optional.of(reservation);
    }

    static boolean chatPending(MinecraftServer server, UUID spirit) {
        return CHATS.getOrDefault(server, Map.of()).containsKey(spirit);
    }

    public static boolean releaseChat(MinecraftServer server, Reservation reservation) {
        Map<UUID, Reservation> pending = CHATS.get(server);
        return pending != null && pending.remove(reservation.spirit, reservation);
    }

    public static boolean commitChat(ServerLevel level, SpiritTarget target, Reservation reservation) {
        return target.identity().filter(state -> state.id().equals(reservation.spirit)).isPresent()
                && releaseChat(level.getServer(), reservation) && canPay(level, target, 0, reservation.cost);
    }

    private static int reserved(MinecraftServer server, UUID spirit) {
        Reservation reservation = CHATS.getOrDefault(server, Map.of()).get(spirit);
        return reservation == null ? 0 : reservation.cost;
    }

    public record View(int rank, int mana, int capacity, long experience, long next) {
        public Component status() {
            Component xp = this.next == 0 ? Component.translatable("psychic.growth.max_level")
                    : Component.translatable("psychic.growth.experience", decimal(this.experience, SpiritGrowthProfile.XP_SCALE),
                    decimal(this.next, SpiritGrowthProfile.XP_SCALE));
            return Component.translatable("psychic.growth.status", this.rank, decimal(this.mana, SpiritGrowthProfile.MANA_SCALE),
                    this.capacity / SpiritGrowthProfile.MANA_SCALE, xp);
        }

        private static String decimal(long value, int scale) {
            return String.format(Locale.ROOT, "%.2f", (double) value / scale);
        }
    }

    public static final class Reservation {
        private final UUID spirit;
        private final int cost;

        private Reservation(UUID spirit, int cost) {
            this.spirit = spirit;
            this.cost = cost;
        }
    }

    private static final class LevelGrowth {
        private long tick = Long.MIN_VALUE;
        private final Set<BlockEntity> blocks = Collections.newSetFromMap(new WeakHashMap<>());
        private final Set<LivingEntity> owners = Collections.newSetFromMap(new WeakHashMap<>());
        private final Set<UUID> working = new HashSet<>();
        private final Set<UUID> recovered = new HashSet<>();
    }
}
