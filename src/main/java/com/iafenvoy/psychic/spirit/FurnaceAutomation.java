package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.data.FurnaceTrigger;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.saturn.runtime.resulting.Result;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.WeakHashMap;

public final class FurnaceAutomation {
    private static final Identifier TASK = Psychic.id("smelt_when_available");
    private static final Identifier MATERIAL_AVAILABLE = Psychic.id("material_available");
    private static final WeakHashMap<FurnaceBlockEntity, Component> LAST_FAILURE = new WeakHashMap<>();

    private FurnaceAutomation() {
    }

    public static boolean parsesArguments(String arguments) {
        return inputs(MaterialWords.defaults(), arguments) != null;
    }

    public static Optional<String> resolveArguments(MaterialWords words, String arguments) {
        return Optional.ofNullable(inputs(words, arguments)).map(input -> BuiltInRegistries.BLOCK.getKey(input.container())
                + " " + BuiltInRegistries.ITEM.getKey(input.item()));
    }

    private static @Nullable Inputs inputs(MaterialWords words, String arguments) {
        String text = MaterialWords.normalize(arguments);
        Inputs found = null;
        for (int separator = text.indexOf(' '); separator >= 0; separator = text.indexOf(' ', separator + 1)) {
            Block container = words.block(text.substring(0, separator));
            if (!(container instanceof EntityBlock)) continue;
            Item item = words.item(text.substring(separator + 1));
            if (item == null) continue;
            Inputs candidate = new Inputs(container, item);
            if (found != null && !found.equals(candidate)) return null;
            found = candidate;
        }
        return found;
    }

    public static Result<Component> install(SpiritContext context, FurnaceBlockEntity furnace) {
        Inputs input = inputs(MaterialWords.forPlayer(context.player()), context.arguments());
        if (input == null) return SpiritReplies.error("psychic.furnace.rule_usage");
        ServerLevel level = context.player().level();
        SingleRecipeInput recipeInput = new SingleRecipeInput(new ItemStack(input.item()));
        Optional<RecipeHolder<SmeltingRecipe>> recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, recipeInput, level);
        if (recipe.isEmpty()) return SpiritReplies.error("psychic.furnace.recipe");
        ItemStack product = recipe.get().value().assemble(recipeInput);
        if (product.isEmpty() || product.is(input.item())) return SpiritReplies.error("psychic.furnace.recipe");
        if (SpiritService.behaviors(context.player(), context.target()).stream().noneMatch(entry ->
                entry.key().identifier().equals(TASK) && entry.value().trigger().filter(MATERIAL_AVAILABLE::equals).isPresent()))
            return SpiritReplies.error("psychic.reply.unsupported");
        new SpiritTarget.Fixed(furnace).storage(SpiritStorages.FURNACE_TRIGGER, new SpiritStorages.Trigger(new FurnaceTrigger(context.player().getUUID(),
                BuiltInRegistries.BLOCK.getKey(input.container()), BuiltInRegistries.ITEM.getKey(input.item()))));
        LAST_FAILURE.remove(furnace);
        return SpiritReplies.ok("psychic.furnace.rule_set", input.container().getName(), new ItemStack(input.item()).getHoverName());
    }

    public static Result<Component> remove(FurnaceBlockEntity furnace) {
        if (trigger(furnace).isEmpty()) return SpiritReplies.error("psychic.furnace.rule_missing");
        new SpiritTarget.Fixed(furnace).clearStorage(SpiritStorages.FURNACE_TRIGGER);
        LAST_FAILURE.remove(furnace);
        return SpiritReplies.ok("psychic.furnace.rule_removed");
    }

    public static Result<Component> run(SpiritContext context, FurnaceBlockEntity furnace) {
        if (context.task().filter(SpiritContext.Task::automatic).isEmpty())
            return SpiritReplies.error("psychic.reply.unsupported");
        Inputs input = inputs(MaterialWords.defaults(), context.arguments());
        return input == null ? SpiritReplies.error("psychic.furnace.rule_usage")
                : BulkSmelting.start(context, furnace, input.item(), input.container());
    }

    private static Optional<FurnaceTrigger> trigger(FurnaceBlockEntity furnace) {
        return new SpiritTarget.Fixed(furnace).storage(SpiritStorages.FURNACE_TRIGGER, SpiritStorages.Trigger.class)
                .map(SpiritStorages.Trigger::value);
    }

    static boolean stillMatches(SpiritContext context, FurnaceBlockEntity furnace) {
        return trigger(furnace).filter(rule ->
                rule.requester().equals(context.player().getUUID()) && rule.arguments().equals(context.arguments())).isPresent();
    }

    public static void tick(ServerLevel level, FurnaceBlockEntity furnace) {
        if ((level.getGameTime() + furnace.getBlockPos().hashCode()) % 20 != 0 || furnace.isRemoved()) return;
        FurnaceTrigger rule = trigger(furnace).orElse(null);
        if (rule == null || BlockSpiritData.existing(furnace).filter(BlockSpiritData::hasSmeltingTask).isPresent())
            return;
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(furnace);
        SpiritIdentity state = target.identity().orElse(null);
        if (state == null || FurnaceWork.busy(furnace)) return;
        if (!state.ownedBy(rule.requester()) || !(level.getPlayerByUUID(rule.requester()) instanceof ServerPlayer player))
            return;
        Result<Component> result = SpiritService.executeFixedTrigger(player, target, TASK, MATERIAL_AVAILABLE, rule.arguments());
        if (result.getFailure().isPresent())
            report(new SpiritContext(player, target, rule.arguments(), Optional.empty()), furnace, result);
    }

    static void report(SpiritContext context, FurnaceBlockEntity furnace, Result<Component> result) {
        Component message = SpiritReplies.message(result);
        if (result.getFailure().isEmpty()) LAST_FAILURE.remove(furnace);
        else if (message.equals(LAST_FAILURE.put(furnace, message))) return;
        SpiritService.reply(context.player(), context.target(), message);
    }

    private record Inputs(Block container, Item item) {
    }
}
