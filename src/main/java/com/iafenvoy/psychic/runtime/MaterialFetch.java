package com.iafenvoy.psychic.runtime;

import com.google.common.collect.ImmutableListMultimap;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.TaskCargo;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightLeg;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightProgress;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class MaterialFetch {
    private MaterialFetch() {
    }

    public static Result<Component> start(SpiritContext context) {
        if (!(context.target() instanceof Carried target)) return SpiritReplies.error("psychic.reply.unsupported");
        if (target.storage(SpiritStorages.CARGO, SpiritStorages.Cargo.class).isPresent())
            return SpiritReplies.error("psychic.fetch.carrying");
        MaterialSources.FetchRequest request = MaterialWords.defaults().fetchRequest(context.arguments());
        if (request == null) return SpiritReplies.error("psychic.fetch.usage");
        int range = MaterialSources.range(context);
        if (range == 0) return SpiritReplies.error("psychic.reply.unsupported");
        Vec3 origin = context.player().getEyePosition();
        List<MaterialSources.Source> sources = MaterialSources.nearby(context, origin, range, null);
        List<MaterialSources.Pickup> plan = MaterialSources.fetchPlan(request, sources);
        if (plan.isEmpty()) return SpiritReplies.error("psychic.fetch.missing");
        try (Transaction transaction = Transaction.openRoot()) {
            PlayerInventoryWrapper inventory = PlayerInventoryWrapper.of(context.player());
            for (MaterialSources.Pickup pickup : plan) {
                if (inventory.insert(pickup.resource(), pickup.amount(), transaction) != pickup.amount())
                    return SpiritReplies.error("psychic.reply.inventory_full");
            }
        }
        SpiritEntity entity = SpiritCompanions.deploy(context.player(), target);
        if (entity == null) return SpiritCompanions.deploymentError(context.player());
        if (!SpiritTasks.submit(context, new FetchRun(context, entity, request, plan, range + 2.0)))
            return SpiritReplies.error("psychic.reply.busy");
        return SpiritReplies.ok("psychic.reply.working");
    }

    private static @Nullable Vec3 approach(SpiritEntity entity, MaterialSources.Source source) {
        Vec3 center = source.position();
        double offset = source.block().isPresent() ? 0.95 : 1.05;
        return Arrays.stream(Direction.values())
                .map(direction -> center.add(direction.getUnitVec3().scale(offset)))
                .filter(entity::canOccupy)
                .min(Comparator.<Vec3, Boolean>comparing(point -> !entity.canFlyDirectly(point))
                        .thenComparingDouble(entity.position()::distanceToSqr))
                .orElse(null);
    }

    static int deliver(ServerPlayer player, ItemStack stack) {
        Carried target = new Carried(stack);
        List<TaskCargo> cargo = target.storage(SpiritStorages.CARGO, SpiritStorages.Cargo.class).map(SpiritStorages.Cargo::value).orElse(null);
        if (cargo == null) return 0;
        List<TaskCargo> remaining = new ArrayList<>();
        Object2IntLinkedOpenHashMap<Identifier> deliveredByBehavior = new Object2IntLinkedOpenHashMap<>();
        int delivered = 0;
        long experience = 0;
        try (Transaction transaction = Transaction.openRoot()) {
            PlayerInventoryWrapper inventory = PlayerInventoryWrapper.of(player);
            for (TaskCargo batch : cargo) {
                int inserted = inventory.insert(batch.resource(), batch.amount(), transaction);
                delivered += inserted;
                if (inserted > 0) deliveredByBehavior.addTo(batch.behavior(), inserted);
                experience += (long) inserted * batch.experiencePerItem();
                if (inserted < batch.amount())
                    remaining.add(new TaskCargo(batch.resource(), batch.amount() - inserted, batch.experiencePerItem(), batch.behavior()));
            }
            if (delivered == 0) return 0;
            transaction.commit();
        }
        if (remaining.isEmpty()) target.clearStorage(SpiritStorages.CARGO);
        else target.storage(SpiritStorages.CARGO, new SpiritStorages.Cargo(remaining));
        for (Object2IntMap.Entry<Identifier> entry : deliveredByBehavior.object2IntEntrySet())
            SpiritAchievements.result(player.level(), target, entry.getKey(), SpiritAchievements.DELIVERED, entry.getIntValue());
        SpiritProgression.award(player.level(), target, experience);
        player.getInventory().setChanged();
        return delivered;
    }

    private static final class FetchRun implements TaskExecution {
        private final SpiritContext context;
        private final SpiritEntity entity;
        private final MaterialSources.FetchRequest request;
        private final Component materialName;
        private final ImmutableListMultimap<MaterialSources.Source, MaterialSources.Pickup> pickupsBySource;
        private final List<MaterialSources.Source> stops;
        private final double range;
        private FlightLeg leg;
        private int index;
        private int collected;
        private boolean returning;
        private boolean incomplete;

        private FetchRun(SpiritContext context, SpiritEntity entity, MaterialSources.FetchRequest request,
                         List<MaterialSources.Pickup> pickups, double range) {
            this.context = context;
            this.entity = entity;
            this.request = request;
            this.materialName = request.name(pickups.getFirst().resource());
            ImmutableListMultimap.Builder<MaterialSources.Source, MaterialSources.Pickup> grouped = ImmutableListMultimap.builder();
            for (MaterialSources.Pickup pickup : pickups)
                grouped.put(pickup.source(), pickup);
            this.pickupsBySource = grouped.build();
            this.stops = this.pickupsBySource.keySet().asList();
            this.range = range;
            this.leg = this.outboundLeg();
        }

        private FlightLeg outboundLeg() {
            MaterialSources.Source source = this.stops.get(this.index);
            return this.entity.flightLeg(this.range, () -> approach(this.entity, source));
        }

        @Override
        public boolean tick() {
            FlightProgress progress = this.leg.tick();
            if (progress == FlightProgress.MOVING) return false;
            if (this.returning) {
                int delivered = progress == FlightProgress.ARRIVED ? deliver(this.context.player(), this.entity.stack()) : 0;
                if (delivered == 0 || delivered < this.collected) {
                    this.reply(SpiritReplies.error("psychic.fetch.carrying"));
                } else {
                    this.reply(this.incomplete ? SpiritReplies.error("psychic.fetch.partial", delivered, this.materialName)
                            : SpiritReplies.ok("psychic.fetch.done", delivered, this.materialName));
                }
                return true;
            }
            if (progress == FlightProgress.ARRIVED && this.withdraw()) {
                if (++this.index < this.stops.size()) {
                    this.leg = this.outboundLeg();
                    return false;
                }
            } else {
                this.incomplete = true;
            }
            if (this.collected == 0) {
                if (this.context.teamWork().filter(SpiritTeam.Work::failedBeforeCommit).isEmpty())
                    this.reply(SpiritReplies.error("psychic.fetch.failed"));
                return true;
            }
            this.returning = true;
            this.leg = this.entity.returnToOwner(this.range);
            return false;
        }

        private boolean withdraw() {
            List<MaterialSources.Pickup> pickups = this.pickupsBySource.get(this.stops.get(this.index));
            try (Transaction transaction = Transaction.openRoot()) {
                for (MaterialSources.Pickup pickup : pickups) {
                    if (!this.request.matches(pickup.resource()) || !pickup.extract(transaction)) return false;
                }
                transaction.commit();
            }
            ItemStack stack = this.entity.stack();
            Carried target = new Carried(stack);
            List<TaskCargo> cargo = new ArrayList<>(target.storage(SpiritStorages.CARGO, SpiritStorages.Cargo.class).map(SpiritStorages.Cargo::value).orElse(List.of()));
            int experience = this.context.task().orElseThrow().policy().experienceUnits();
            for (MaterialSources.Pickup pickup : pickups) {
                this.collected += pickup.amount();
                cargo.add(new TaskCargo(pickup.resource(), pickup.amount(), experience, this.context.task().orElseThrow().id()));
            }
            target.storage(SpiritStorages.CARGO, new SpiritStorages.Cargo(cargo));
            this.context.teamWork().ifPresent(SpiritTeam.Work::committed);
            return true;
        }

        @Override
        public void stopped(End reason) {
            if (reason == End.COMPLETE || reason == End.CANCELLED) return;
            if ((reason == End.INVALID || reason == End.TIMED_OUT)
                    && this.context.teamWork().filter(SpiritTeam.Work::failedBeforeCommit).isPresent()) return;
            this.reply(SpiritReplies.error(this.collected == 0 ? "psychic.fetch.failed" : "psychic.fetch.carrying"));
        }

        @Override
        public Optional<Component> progress() {
            return Optional.of(Component.translatable(this.returning ? "psychic.task.fetch.returning" : "psychic.task.fetch.collecting",
                    this.collected, this.materialName));
        }

        private void reply(Result<Component> result) {
            SpiritService.reply(this.context.player(), this.context.target(), result);
        }
    }
}
