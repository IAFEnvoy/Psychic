package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.MaterialTransferEntity;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.FurnaceWork.PendingLoad;
import com.iafenvoy.psychic.spirit.MaterialSources.Plan;
import com.iafenvoy.psychic.task.SpiritTasks;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class BulkSmelting implements TaskExecution {
    private final SpiritContext context;
    private final SpiritTarget.Fixed target;
    private final FurnaceBlockEntity furnace;
    private final Identifier id;
    private final Item item;
    private final @Nullable Block container;
    private final Vec3 furnacePosition;
    private @Nullable Batch batch;
    private @Nullable PendingLoad loading;
    private @Nullable MaterialTransferEntity returning;
    private long returnAt;
    private long returned;

    private BulkSmelting(SpiritContext context, FurnaceBlockEntity furnace, Identifier id, Item item, @Nullable Block container) {
        this.context = context;
        this.target = new SpiritTarget.Fixed(furnace);
        this.furnace = furnace;
        this.id = id;
        this.item = item;
        this.container = container;
        this.furnacePosition = furnace.getBlockPos().getCenter();
    }

    public static @Nullable Item parseItem(String arguments) {
        return MaterialWords.defaults().item(arguments);
    }

    public static Result start(SpiritContext context, FurnaceBlockEntity furnace) {
        Item item = MaterialWords.forPlayer(context.player()).item(context.arguments());
        if (item == null) return Result.error("psychic.furnace.bulk_usage");
        return start(context, furnace, item, null);
    }

    static Result start(SpiritContext context, FurnaceBlockEntity furnace, Item item, @Nullable Block container) {
        if (FurnaceWork.busy(furnace, context.target().state().orElseThrow())
                || furnace.hasData(PsychicRegistries.FURNACE_LOAD) || furnace.hasData(PsychicRegistries.FURNACE_BULK_TASK))
            return Result.error("psychic.furnace.busy");

        Identifier id = context.task().orElseThrow().id();
        BulkSmelting work = new BulkSmelting(context, furnace, id, item, container);
        if (container != null && work.planIngredients() == null) return Result.ok("psychic.reply.awake");
        if (!furnace.getItem(FurnaceWork.OUTPUT).isEmpty()) return Result.error("psychic.furnace.output");
        if (!SpiritTasks.submit(context, work)) return Result.error("psychic.furnace.busy");
        furnace.setData(PsychicRegistries.FURNACE_BULK_TASK, id);
        return Result.ok("psychic.furnace.bulk_started");
    }

    public static boolean cancel(BlockEntity block) {
        Optional<Identifier> id = block.getExistingData(PsychicRegistries.FURNACE_BULK_TASK);
        id.ifPresent(task -> block.getData(PsychicRegistries.BLOCK_TASKS).cancel(task));
        return id.isPresent();
    }

    @Override
    public boolean valid() {
        ServerPlayer player = this.context.player();
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && this.furnace.getLevel() == player.level()
                && player.mayInteract(player.level(), this.furnace.getBlockPos());
    }

    @Override
    public boolean interruptible() {
        return this.batch == null;
    }

    @Override
    public boolean manaForTick(SpiritContext context, boolean starting, boolean charge) {
        if (charge) return true;
        long now = context.level().getGameTime();
        boolean loadDue = this.loading != null && now >= this.loading.due();
        boolean returnDue = this.returnAt != 0 && now >= this.returnAt;
        return !(loadDue || returnDue) || SpiritProgression.transfer(context, false);
    }

    @Override
    public boolean tick() {
        Batch current = this.batch;
        if (current == null) return this.prepare();
        long now = this.context.player().level().getGameTime();
        if (this.loading != null) {
            if (now < this.loading.due()) return false;
            this.loading.animations().forEach(MaterialTransferEntity::discard);
            this.loading = null;
            Result result = FurnaceWork.load(this.context, this.furnace, this.target, current.ingredients(), current.fuel(),
                    current.count());
            return !result.success() && this.finish(result);
        }
        SpiritState state = this.target.state().orElseThrow();
        if (state.order().isPresent()) {
            if (FurnaceWork.hasHeat(this.context.player().level(), this.furnace)) return false;
            this.target.state(state.ordered(null));
            return this.finish(Result.error("psychic.furnace.fuel"));
        }
        if (!this.hasExpectedOutput(current.output())) return this.finish(Result.error("psychic.furnace.changed"));
        if (this.returnAt == 0) {
            Vec3 destination = current.source().position();
            this.returning = MaterialTransferEntity.spawn(this.context.player().level(), current.output(), this.furnacePosition, destination);
            this.returnAt = now + MaterialTransferEntity.duration(this.furnacePosition, destination);
            return false;
        }
        if (now < this.returnAt) return false;
        if (!this.returnOutput(current)) return this.finish(Result.error("psychic.furnace.bulk_return_blocked"));
        this.returned += current.output().getCount();
        this.batch = null;
        this.returning = null;
        this.returnAt = 0;
        return false;
    }

    private boolean prepare() {
        if (this.container != null && !FurnaceAutomation.stillMatches(this.context, this.furnace)) return true;
        if (FurnaceWork.busy(this.furnace, this.target.state().orElseThrow()))
            return this.finish(Result.error("psychic.furnace.busy"));
        if (!this.furnace.getItem(FurnaceWork.OUTPUT).isEmpty())
            return this.finish(Result.error("psychic.furnace.output"));
        ServerLevel level = this.context.player().level();
        Plan ingredients = this.planIngredients();
        if (ingredients != null) {
            MaterialSources.Source source = ingredients.withdrawals().getFirst().source();
            ItemStack material = ingredients.resource().toStack();
            FurnaceWork.LoadCheck check = FurnaceWork.validate(level, this.furnace, material, 1);
            if (!check.result().success()) return this.finish(check.result());
            ItemStack result = check.output();
            if (result.is(this.item)) return this.finish(Result.error("psychic.furnace.recipe"));
            int count = Math.min(ingredients.amount(), Math.min(this.furnace.getMaxStackSize(material),
                    this.furnace.getMaxStackSize(result) / result.getCount()));
            FurnaceWork.FuelCheck fuel = FurnaceWork.fuelPlan(this.context, this.furnace, ingredients, count,
                    check.burnTicks() * count, this.furnacePosition);
            if (fuel.error() != null) return this.finish(fuel.error());
            this.batch = new Batch(source, ingredients, fuel.plan(), count, result.copyWithCount(result.getCount() * count));
            this.loading = FurnaceWork.animateLoad(level, this.id, ingredients, fuel.plan(), this.furnacePosition);
            return false;
        }
        if (this.container != null && this.returned == 0) return true;
        return this.finish(Result.ok("psychic.furnace.bulk_done", this.returned));
    }

    private @Nullable Plan planIngredients() {
        for (MaterialSources.Source source : MaterialSources.nearMachine(this.context, this.container)) {
            Plan ingredients = MaterialSources.fromSource(source, this.item);
            if (ingredients != null) return ingredients;
        }
        return null;
    }

    private boolean hasExpectedOutput(ItemStack expected) {
        return this.furnace.getItem(FurnaceWork.INPUT).isEmpty()
                && ItemStack.matches(this.furnace.getItem(FurnaceWork.OUTPUT), expected);
    }

    private boolean returnOutput(Batch current) {
        ServerLevel level = this.context.player().level();
        ResourceHandler<ItemResource> output = level.getCapability(Capabilities.Item.BLOCK, this.furnace.getBlockPos(), Direction.DOWN);
        if (output == null) return false;
        ItemResource resource = ItemResource.of(current.output());
        int count = current.output().getCount();
        try (Transaction transaction = Transaction.openRoot()) {
            if (output.extract(resource, count, transaction) != count
                    || !MaterialSources.returnTo(current.source(), resource, count, transaction)
                    || !SpiritProgression.transfer(this.context, true)) return false;
            transaction.commit();
            return true;
        }
    }

    private boolean finish(Result result) {
        if (this.container == null) SpiritService.reply(this.context.player(), this.context.target(), result);
        else FurnaceAutomation.report(this.context, this.furnace, result);
        return true;
    }

    @Override
    public void stopped(End reason) {
        this.furnace.removeData(PsychicRegistries.FURNACE_BULK_TASK);
        if (this.loading != null) this.loading.animations().forEach(MaterialTransferEntity::discard);
        if (this.returning != null) this.returning.discard();
        if (reason != End.COMPLETE && this.batch != null && this.loading == null)
            this.target.state().filter(state -> state.order().isPresent()).ifPresent(state -> this.target.state(state.ordered(null)));
        if (reason == End.TIMED_OUT) this.finish(Result.error("psychic.task.timed_out"));
    }

    @Override
    public Optional<Component> progress() {
        if (this.returnAt != 0)
            return Optional.of(Component.translatable("psychic.task.smelt.returning", this.returned));
        if (this.loading != null) return Optional.of(Component.translatable("psychic.task.smelt.loading"));
        return this.target.state().flatMap(SpiritState::order)
                .map(order -> Component.translatable("psychic.task.smelt.cooking", order.produced(), order.remaining()));
    }

    private record Batch(MaterialSources.Source source, Plan ingredients, @Nullable Plan fuel,
                         int count, ItemStack output) {
    }
}
