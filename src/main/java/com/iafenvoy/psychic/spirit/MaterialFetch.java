package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.TaskCargo;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightLeg;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightProgress;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.task.SpiritTasks;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class MaterialFetch {
    private MaterialFetch() {
    }

    public static Result start(SpiritContext context) {
        if (!(context.target() instanceof Carried target)) return Result.error("psychic.reply.unsupported");
        if (target.stack().has(PsychicRegistries.TASK_CARGO.get())) return Result.error("psychic.fetch.carrying");
        MaterialSources.Request request = MaterialSources.parse(context);
        if (request == null) return Result.error("psychic.fetch.usage");
        int range = MaterialSources.range(context);
        if (range == 0) return Result.error("psychic.reply.unsupported");
        Vec3 origin = context.player().getEyePosition();
        List<MaterialSources.Source> sources = MaterialSources.nearby(context, origin, range, null);
        MaterialSources.Plan plan = MaterialSources.plan(request, sources);
        if (plan == null) return Result.error("psychic.fetch.missing");
        try (Transaction transaction = Transaction.openRoot()) {
            if (PlayerInventoryWrapper.of(context.player()).insert(plan.resource(), request.amount(), transaction) != request.amount())
                return Result.error("psychic.reply.inventory_full");
        }
        SpiritEntity entity = SpiritCompanions.deploy(context.player(), target);
        if (entity == null) return SpiritCompanions.deploymentError(context.player());
        if (!SpiritTasks.submit(context, new FetchRun(context, entity, plan, range + 2.0)))
            return Result.error("psychic.reply.busy");
        SpiritCompanions.syncBack(context.player());
        return Result.ok("psychic.reply.working");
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
        TaskCargo cargo = stack.get(PsychicRegistries.TASK_CARGO.get());
        if (cargo == null) return 0;
        int inserted;
        try (Transaction transaction = Transaction.openRoot()) {
            inserted = PlayerInventoryWrapper.of(player).insert(cargo.resource(), cargo.amount(), transaction);
            if (inserted == 0) return 0;
            transaction.commit();
        }
        if (inserted == cargo.amount()) stack.remove(PsychicRegistries.TASK_CARGO.get());
        else
            stack.set(PsychicRegistries.TASK_CARGO.get(), new TaskCargo(cargo.resource(), cargo.amount() - inserted, cargo.experiencePerItem()));
        SpiritProgression.award(player.level(), new Carried(stack), (long) inserted * cargo.experiencePerItem());
        player.getInventory().setChanged();
        return inserted;
    }

    private static final class FetchRun implements TaskExecution {
        private final SpiritContext context;
        private final SpiritEntity entity;
        private final MaterialSources.Plan plan;
        private final double range;
        private FlightLeg leg;
        private int index;
        private int collected;
        private boolean returning;
        private boolean incomplete;

        private FetchRun(SpiritContext context, SpiritEntity entity, MaterialSources.Plan plan, double range) {
            this.context = context;
            this.entity = entity;
            this.plan = plan;
            this.range = range;
            this.leg = this.outboundLeg();
        }

        private FlightLeg outboundLeg() {
            MaterialSources.Withdrawal stop = this.plan.withdrawals().get(this.index);
            return this.entity.flightLeg(this.range, () -> approach(this.entity, stop.source()));
        }

        @Override
        public boolean tick() {
            FlightProgress progress = this.leg.tick();
            if (progress == FlightProgress.MOVING) return false;
            if (this.returning) {
                int delivered = progress == FlightProgress.ARRIVED ? deliver(this.context.player(), this.entity.stack()) : 0;
                if (delivered == 0 || delivered < this.collected) {
                    this.reply(Result.error("psychic.fetch.carrying"));
                } else {
                    Component name = this.plan.resource().toStack().getHoverName();
                    this.reply(this.incomplete ? Result.error("psychic.fetch.partial", delivered, name)
                            : Result.ok("psychic.fetch.done", delivered, name));
                }
                return true;
            }
            if (progress == FlightProgress.ARRIVED && this.withdraw()) {
                if (++this.index < this.plan.withdrawals().size()) {
                    this.leg = this.outboundLeg();
                    return false;
                }
            } else {
                this.incomplete = true;
            }
            if (this.collected == 0) {
                this.reply(Result.error("psychic.fetch.failed"));
                return true;
            }
            this.returning = true;
            this.leg = this.entity.flightLeg(this.range, () -> this.context.player().getEyePosition().add(0, -0.55, 0));
            return false;
        }

        private boolean withdraw() {
            MaterialSources.Withdrawal withdrawal = this.plan.withdrawals().get(this.index);
            try (Transaction transaction = Transaction.openRoot()) {
                if (!withdrawal.extract(this.plan.resource(), transaction)) return false;
                transaction.commit();
            }
            this.collected += withdrawal.amount();
            this.entity.stack().set(PsychicRegistries.TASK_CARGO.get(), new TaskCargo(this.plan.resource(), this.collected,
                    this.context.task().orElseThrow().policy().experienceUnits()));
            return true;
        }

        @Override
        public void stopped(End reason) {
            if (reason == End.COMPLETE || reason == End.CANCELLED) return;
            this.reply(Result.error(this.collected == 0 ? "psychic.fetch.failed" : "psychic.fetch.carrying"));
        }

        @Override
        public Optional<Component> progress() {
            return Optional.of(Component.translatable(this.returning ? "psychic.task.fetch.returning" : "psychic.task.fetch.collecting",
                    this.collected, this.plan.resource().toStack().getHoverName()));
        }

        private void reply(Result result) {
            SpiritService.reply(this.context.player(), this.context.target(), result);
        }
    }
}
