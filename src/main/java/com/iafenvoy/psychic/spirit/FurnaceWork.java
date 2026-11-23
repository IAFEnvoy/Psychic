package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.FurnaceOrder;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.MaterialTransferEntity;
import com.iafenvoy.psychic.mixin.FurnaceAccessor;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.MaterialSources.Plan;
import com.iafenvoy.psychic.task.SpiritTasks;
import com.iafenvoy.psychic.task.TaskScheduler;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class FurnaceWork {
    static final int INPUT = 0;
    private static final int FUEL = 1;
    static final int OUTPUT = 2;
    private static final Direction FUEL_SIDE = Direction.NORTH;

    private FurnaceWork() {
    }

    public static Result start(SpiritContext context, FurnaceBlockEntity furnace) {
        ServerPlayer player = context.player();
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(furnace);
        if (busy(furnace, target.state().orElseThrow()) || furnace.hasData(PsychicRegistries.FURNACE_LOAD)
                || furnace.hasData(PsychicRegistries.FURNACE_BULK_TASK))
            return Result.error("psychic.furnace.busy");
        SpiritContext.Task task = context.task().orElseThrow();
        furnace.getExistingData(PsychicRegistries.BLOCK_TASKS).ifPresent(scheduler -> scheduler.cancel(task.id()));
        MaterialSources.Request request = MaterialSources.parse(context);
        if (request == null) return Result.error("psychic.furnace.usage");

        IngredientCheck input = ingredients(context, request);
        Plan plan = input.plan();
        if (plan == null)
            return Result.error(input.missingRecipe() ? "psychic.furnace.recipe" : "psychic.furnace.materials");
        int amount = input.count();
        LoadCheck check = validate(player.level(), furnace, plan.resource().toStack(), amount);
        if (!check.result().success()) return check.result();

        Vec3 destination = furnace.getBlockPos().getCenter();
        FuelCheck fuelCheck = fuelPlan(context, furnace, plan, amount, check.burnTicks(), destination);
        if (fuelCheck.error() != null) return fuelCheck.error();

        Plan fuel = fuelCheck.plan();
        Smelting work = new Smelting(context, furnace, plan, fuel, amount);
        if (!SpiritTasks.submit(context, work)) return Result.error("psychic.furnace.busy");
        PendingLoad pending = animateLoad(player.level(), task.id(), plan, fuel, destination);
        furnace.setData(PsychicRegistries.FURNACE_LOAD, pending);
        TaskScheduler scheduler = furnace.getData(PsychicRegistries.BLOCK_TASKS);
        if (pending.due() == player.level().getGameTime() && scheduler.readyToRun(work.channel(), task.id())) {
            work.replyOnLoad = false;
            scheduler.tick(work.channel(), player.level().getGameTime());
            if (work.loadResult != null) return work.loadResult;
            work.replyOnLoad = true;
        }
        return Result.ok("psychic.furnace.loading", amount, plan.resource().toStack().getHoverName());
    }

    private static IngredientCheck ingredients(SpiritContext context, MaterialSources.Request request) {
        ServerLevel level = context.player().level();
        SingleRecipeInput input = new SingleRecipeInput(new ItemStack(request.item()));
        if (level.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, level).isPresent())
            return new IngredientCheck(MaterialSources.forMachine(context, request).orElse(null), request.amount(), false);

        List<Item> candidates = level.getServer().getRecipeManager().recipeMap().byType(RecipeType.SMELTING).stream()
                .flatMap(recipe -> recipe.value().input().items()).map(Holder::value)
                .distinct().sorted(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
        List<MaterialSources.Request> possibilities = new ArrayList<>();
        for (Item item : candidates) {
            SingleRecipeInput candidate = new SingleRecipeInput(new ItemStack(item));
            RecipeHolder<SmeltingRecipe> recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, candidate, level).orElse(null);
            if (recipe == null) continue;
            ItemStack output = recipe.value().assemble(candidate);
            if (!output.is(request.item()) || request.amount() % output.getCount() != 0) continue;
            possibilities.add(new MaterialSources.Request(item, request.amount() / output.getCount()));
        }
        if (possibilities.isEmpty()) return new IngredientCheck(null, 0, true);
        ArrayList<MaterialSources.Source> sources = new ArrayList<>(MaterialSources.nearMachine(context));
        for (MaterialSources.Request candidate : possibilities) {
            Plan plan = MaterialSources.plan(candidate, sources);
            if (plan != null) return new IngredientCheck(plan, candidate.amount(), false);
        }
        sources.add(MaterialSources.backpack(context));
        for (MaterialSources.Request candidate : possibilities) {
            Plan plan = MaterialSources.plan(candidate, sources);
            if (plan != null) return new IngredientCheck(plan, candidate.amount(), false);
        }
        return new IngredientCheck(null, 0, false);
    }

    static FuelCheck fuelPlan(SpiritContext context, FurnaceBlockEntity furnace, Plan ingredients, int amount,
                              long burnTicks, Vec3 destination) {
        ServerLevel level = context.player().level();
        int ingredientDelay = ingredients.withdrawals().stream().filter(withdrawal -> !withdrawal.source().backpack())
                .mapToInt(withdrawal -> travelTime(withdrawal.source(), destination)).max().orElse(0);
        if (fuelShortfall(level, furnace, burnTicks, ingredientDelay) == 0) return new FuelCheck(null, null);
        List<MaterialSources.Source> sources = MaterialSources.nearMachine(context);
        try (Transaction simulate = Transaction.openRoot()) {
            if (!ingredients.extract(amount, simulate))
                return new FuelCheck(null, Result.error("psychic.furnace.materials"));
            Plan fuel = MaterialSources.plan(sources, (resource, source) -> {
                int travelTicks = Math.max(ingredientDelay, travelTime(source, destination));
                return fuelAmount(level, furnace, resource, fuelShortfall(level, furnace, burnTicks, travelTicks));
            }, simulate);
            return fuel == null ? new FuelCheck(null, Result.error("psychic.furnace.fuel")) : new FuelCheck(fuel, null);
        }
    }

    static PendingLoad animateLoad(ServerLevel level, Identifier task, Plan plan, @Nullable Plan fuel, Vec3 destination) {
        int duration = 0;
        ArrayList<MaterialTransferEntity> animations = new ArrayList<>();
        for (Plan transfer : fuel == null ? List.of(plan) : List.of(plan, fuel)) {
            for (MaterialSources.Withdrawal withdrawal : transfer.withdrawals()) {
                if (withdrawal.source().backpack()) continue;
                Vec3 start = withdrawal.source().position();
                MaterialTransferEntity animation = MaterialTransferEntity.spawn(level, transfer.resource().toStack(), start, destination);
                if (animation != null) animations.add(animation);
                duration = Math.max(duration, MaterialTransferEntity.duration(start, destination));
            }
        }
        return new PendingLoad(task, level.getGameTime() + duration, List.copyOf(animations));
    }

    private static int travelTime(MaterialSources.Source source, Vec3 destination) {
        return MaterialTransferEntity.duration(source.position(), destination);
    }

    static boolean busy(AbstractFurnaceBlockEntity furnace, SpiritState state) {
        return state.order().isPresent() || !furnace.getItem(INPUT).isEmpty();
    }

    static LoadCheck validate(ServerLevel level, AbstractFurnaceBlockEntity furnace, ItemStack material, int amount) {
        if (amount > Math.min(material.getMaxStackSize(), furnace.getMaxStackSize()))
            return LoadCheck.error("psychic.furnace.usage");

        SingleRecipeInput input = new SingleRecipeInput(material.copyWithCount(amount));
        Optional<RecipeHolder<SmeltingRecipe>> recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, level);
        if (recipe.isEmpty()) return LoadCheck.error("psychic.furnace.recipe");
        ItemStack result = recipe.get().value().assemble(input);
        if (result.isEmpty()) return LoadCheck.error("psychic.furnace.recipe");
        ItemStack output = furnace.getItem(OUTPUT);
        int room = Math.min(furnace.getMaxStackSize(), result.getMaxStackSize()) - output.getCount();
        if ((!output.isEmpty() && !ItemStack.isSameItemSameComponents(output, result)) || (long) result.getCount() * amount > room)
            return LoadCheck.error("psychic.furnace.output");

        return new LoadCheck(Result.ok("psychic.furnace.started", amount, material.getHoverName()), result,
                (long) recipe.get().value().cookingTime() * amount);
    }

    private static long fuelShortfall(ServerLevel level, AbstractFurnaceBlockEntity furnace, long required, int travelTicks) {
        ItemStack fuel = furnace.getItem(FUEL);
        long burnTime = (long) fuel.getBurnTime(RecipeType.SMELTING, level.fuelValues()) * fuel.getCount()
                + Math.max(0L, (long) ((FurnaceAccessor) furnace).psychic$remainingBurnTime() - 1 - travelTicks);
        return Math.max(0L, required - burnTime);
    }

    static boolean hasHeat(ServerLevel level, AbstractFurnaceBlockEntity furnace) {
        return ((FurnaceAccessor) furnace).psychic$remainingBurnTime() > 0
                || furnace.getItem(FUEL).getBurnTime(RecipeType.SMELTING, level.fuelValues()) > 0;
    }

    private static int fuelAmount(ServerLevel level, AbstractFurnaceBlockEntity furnace, ItemResource resource, long shortfall) {
        ItemStack candidate = resource.toStack();
        ItemStack existing = furnace.getItem(FUEL);
        if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, candidate)) return 0;
        int burnTime = candidate.getBurnTime(RecipeType.SMELTING, level.fuelValues());
        if (burnTime <= 0 || !furnace.canPlaceItemThroughFace(FUEL, candidate, FUEL_SIDE)) return 0;
        int space = furnace.getMaxStackSize(candidate) - existing.getCount();
        long amount = Math.ceilDiv(shortfall, burnTime);
        return amount <= space ? (int) amount : 0;
    }

    static Result load(SpiritContext context, AbstractFurnaceBlockEntity furnace, SpiritTarget.Fixed target,
                       Plan plan, @Nullable Plan fuel, int amount) {
        SpiritState state = target.state().orElseThrow();
        if (busy(furnace, state)) return Result.error("psychic.furnace.busy");
        ItemStack material = plan.resource().toStack();
        ServerLevel level = context.level();
        LoadCheck check = validate(level, furnace, material, amount);
        if (!check.result().success()) return check.result();
        ResourceHandler<ItemResource> handler = level.getCapability(Capabilities.Item.BLOCK, furnace.getBlockPos(), Direction.UP);
        if (handler == null) return Result.error("psychic.reply.failed");
        int outputCount = furnace.getItem(OUTPUT).getCount();
        try (Transaction transaction = Transaction.openRoot()) {
            long shortfall = fuelShortfall(level, furnace, check.burnTicks(), 0);
            if (!plan.extract(amount, transaction)) return Result.error("psychic.furnace.materials");
            if (shortfall > 0) {
                if (fuel == null) return Result.error("psychic.furnace.fuel");
                int count = fuelAmount(level, furnace, fuel.resource(), shortfall);
                ResourceHandler<ItemResource> side = level.getCapability(Capabilities.Item.BLOCK, furnace.getBlockPos(), FUEL_SIDE);
                if (count == 0 || side == null || !fuel.extract(count, transaction)
                        || side.insert(fuel.resource(), count, transaction) != count)
                    return Result.error("psychic.furnace.fuel");
            }
            if (handler.insert(plan.resource(), amount, transaction) != amount)
                return Result.error("psychic.furnace.busy");
            if (!SpiritProgression.transfer(context, true)) return Result.error("psychic.growth.no_mana");
            transaction.commit();
        }
        target.state(state.ordered(new FurnaceOrder(context.actor().getUUID(), material, check.output().copy(), amount, 0, outputCount,
                context.task().orElseThrow().policy().experienceUnits())));
        return check.result();
    }

    public static boolean cancelLoad(AbstractFurnaceBlockEntity furnace) {
        PendingLoad pending = furnace.getExistingData(PsychicRegistries.FURNACE_LOAD).orElse(null);
        if (pending == null) return false;
        furnace.getData(PsychicRegistries.BLOCK_TASKS).cancel(pending.task());
        return true;
    }

    public static void beforeTick(ServerLevel level, AbstractFurnaceBlockEntity furnace) {
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(furnace);
        target.state().filter(state -> state.order().isPresent()).ifPresent(state -> {
            FurnaceOrder order = state.order().orElseThrow();
            if (!state.ownedBy(order.requester())) {
                target.state(state.ordered(null));
                return;
            }
            ItemStack input = furnace.getItem(INPUT);
            ItemStack output = furnace.getItem(OUTPUT);
            if (input.getCount() != order.remaining() || !ItemStack.isSameItemSameComponents(input, order.ingredient())
                    || output.getCount() != order.outputCount() || (!output.isEmpty() && !ItemStack.isSameItemSameComponents(output, order.result()))) {
                target.state(state.ordered(null));
                reply(level, target, order, Component.translatable("psychic.furnace.changed"));
            }
        });
    }

    public static void cooked(ServerLevel level, AbstractFurnaceBlockEntity furnace) {
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(furnace);
        target.state().ifPresent(state -> {
            if (!state.awakened()) {
                SpiritService.progress(level, target, state.owner(), SpiritService.SMELT);
                return;
            }
            state.order().filter(order -> state.ownedBy(order.requester())).ifPresent(order -> {
                ItemStack output = furnace.getItem(OUTPUT);
                if (output.getCount() != order.outputCount() + order.result().getCount()
                        || !ItemStack.isSameItemSameComponents(output, order.result())) {
                    target.state(state.ordered(null));
                    reply(level, target, order, Component.translatable("psychic.furnace.changed"));
                } else if (order.remaining() == 1) {
                    target.state(state.ordered(null));
                    SpiritProgression.award(level, target, (long) order.experiencePerItem() * order.result().getCount());
                    reply(level, target, order, Component.translatable("psychic.furnace.done",
                            order.produced() + order.result().getCount(), order.result().getHoverName()));
                } else {
                    target.state(state.ordered(order.cooked(output.getCount())));
                    SpiritProgression.award(level, target, (long) order.experiencePerItem() * order.result().getCount());
                }
            });
        });
    }

    private static void reply(ServerLevel level, SpiritTarget.Fixed target, FurnaceOrder order, Component message) {
        if (target.blockEntity().hasData(PsychicRegistries.FURNACE_BULK_TASK)
                || target.state().filter(state -> state.ownedBy(order.requester())).isEmpty()) return;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(order.requester());
        if (player != null) SpiritService.reply(player, target, message);
    }

    public record PendingLoad(Identifier task, long due,
                              List<MaterialTransferEntity> animations) {
    }

    private static final class Smelting implements TaskExecution {
        private final SpiritContext context;
        private final FurnaceBlockEntity furnace;
        private final Plan plan;
        private final @Nullable Plan fuel;
        private final int amount;
        private final UUID spiritId;
        private boolean replyOnLoad = true;
        private @Nullable Result loadResult;

        private Smelting(SpiritContext context, FurnaceBlockEntity furnace, Plan plan, @Nullable Plan fuel, int amount) {
            this.context = context;
            this.furnace = furnace;
            this.plan = plan;
            this.fuel = fuel;
            this.amount = amount;
            this.spiritId = context.target().state().orElseThrow().id();
        }

        private boolean loaded() {
            return this.loadResult != null && this.loadResult.success();
        }

        @Override
        public boolean manaForTick(SpiritContext context, boolean starting, boolean charge) {
            if (charge || this.loaded()) return true;
            PendingLoad pending = this.furnace.getExistingData(PsychicRegistries.FURNACE_LOAD).orElse(null);
            return pending == null || context.level().getGameTime() < pending.due() || SpiritProgression.transfer(context, false);
        }

        @Override
        public boolean valid() {
            ServerPlayer player = this.context.player();
            return this.loaded() || player.isAlive() && !player.isRemoved() && !player.isSpectator()
                    && player.level() == this.furnace.getLevel() && player.mayInteract(player.level(), this.furnace.getBlockPos());
        }

        @Override
        public boolean interruptible() {
            return !this.loaded();
        }

        @Override
        public boolean tick() {
            if (this.loaded()) return this.context.target().state().flatMap(SpiritState::order).isEmpty();
            PendingLoad pending = this.furnace.getExistingData(PsychicRegistries.FURNACE_LOAD).orElseThrow();
            if (this.context.player().level().getGameTime() < pending.due()) return false;
            this.furnace.removeData(PsychicRegistries.FURNACE_LOAD);
            this.loadResult = load(this.context, this.furnace, new SpiritTarget.Fixed(this.furnace),
                    this.plan, this.fuel, this.amount);
            if (this.replyOnLoad) SpiritService.reply(this.context.player(), this.context.target(), this.loadResult);
            return !this.loadResult.success();
        }

        @Override
        public void stopped(End reason) {
            this.furnace.getExistingData(PsychicRegistries.FURNACE_LOAD).ifPresent(pending -> {
                this.furnace.removeData(PsychicRegistries.FURNACE_LOAD);
                pending.animations().forEach(MaterialTransferEntity::discard);
            });
            if (reason != End.TIMED_OUT) return;
            SpiritTarget.Fixed target = new SpiritTarget.Fixed(this.furnace);
            SpiritState state = target.state().filter(current -> current.id().equals(this.spiritId)).orElse(null);
            if (state == null) return;
            if (this.loaded()) {
                state.order().ifPresent(order -> {
                    target.state(state.ordered(null));
                    if (this.furnace.getLevel() instanceof ServerLevel level)
                        reply(level, target, order, Component.translatable("psychic.task.timed_out"));
                });
            } else if (this.context.player().isAlive() && !this.context.player().isRemoved()) {
                SpiritService.reply(this.context.player(), target, Result.error("psychic.task.timed_out"));
            }
        }

        @Override
        public Optional<Component> progress() {
            if (!this.loaded()) return Optional.of(Component.translatable("psychic.task.smelt.loading"));
            return this.context.target().state().flatMap(SpiritState::order)
                    .map(order -> Component.translatable("psychic.task.smelt.cooking", order.produced(), order.remaining()));
        }
    }

    record FuelCheck(@Nullable Plan plan, @Nullable Result error) {
    }

    private record IngredientCheck(@Nullable Plan plan, int count, boolean missingRecipe) {
    }

    record LoadCheck(Result result, ItemStack output, long burnTicks) {
        static LoadCheck error(String key) {
            return new LoadCheck(Result.error(key), ItemStack.EMPTY, 0);
        }
    }
}
