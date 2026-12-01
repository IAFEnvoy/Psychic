package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.*;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.spirit.SpiritCompanions;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import com.iafenvoy.psychic.spirit.SpiritService;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public record ToolUseAbility(List<ItemAbility> itemAbilities) implements AbilityType {
    private static final Codec<ItemAbility> ITEM_ABILITY = Codec.STRING.xmap(ItemAbility::get, ItemAbility::name);
    public static final MapCodec<ToolUseAbility> CODEC = ITEM_ABILITY
            .listOf(1, 32).fieldOf("item_abilities").xmap(ToolUseAbility::new, ToolUseAbility::itemAbilities);
    private static final Identifier USE = Psychic.id("tool_use");

    @Override
    public MapCodec<ToolUseAbility> codec() {
        return CODEC;
    }

    private boolean matches(BlockState state, UseOnContext use, Optional<ItemAbility> operation) {
        ItemStack stack = use.getItemInHand();
        return this.itemAbilities.stream().filter(ability -> stack.canPerformAction(ability) && state.getToolModifiedState(use, ability, true) != null)
                .findFirst().filter(ability -> operation.isEmpty() || ability == operation.get()).isPresent();
    }

    public record Action(Holder<Ability> ability, Optional<ItemAbility> operation) implements SpiritAction {
        public static final MapCodec<Action> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ability.CODEC.fieldOf("ability").forGetter(Action::ability),
                ITEM_ABILITY.optionalFieldOf("item_ability").forGetter(Action::operation)
        ).apply(i, Action::new));

        @Override
        public MapCodec<Action> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Target> targets() {
            return Set.of(TaskPolicy.Target.CARRIED);
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.ACTIVE);
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Carried target)
                    || !(this.ability.value().type() instanceof ToolUseAbility settings))
                return SpiritReplies.error("psychic.reply.unsupported");
            if (!AbilityAccess.bound(context, this.ability)) return SpiritReplies.error("psychic.reply.access");
            ServerPlayer player = context.player();
            ServerLevel level = context.level();
            if (!(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit)
                    || hit.getType() != HitResult.Type.BLOCK || hit.isWorldBorderHit())
                return SpiritReplies.error("psychic.reply.no_block");
            BlockPos pos = hit.getBlockPos();
            if (!AbilityAccess.at(context, USE, pos)) return SpiritReplies.error("psychic.reply.access");
            BlockState state = level.getBlockState(pos);
            if (!settings.matches(state, new UseOnContext(level, player, InteractionHand.MAIN_HAND, target.stack(), hit),
                    this.operation))
                return SpiritReplies.error("psychic.ability.tool.no_effect");
            SpiritEntity spirit = SpiritCompanions.deploy(player, target);
            if (spirit == null) return SpiritCompanions.deploymentError(player);
            Vec3 destination = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.55));
            if (!spirit.flyTo(context, player.blockInteractionRange() + 2,
                    () -> level.hasChunkAt(pos) && level.getBlockState(pos) == state ? destination : null,
                    arrived -> {
                        Result<Component> result = arrived ? this.use(context, settings, spirit, hit, state) : SpiritReplies.error("psychic.reply.failed");
                        if (result.getFailure().isEmpty()) SpiritProgression.award(context, 1);
                        SpiritService.reply(player, target, result);
                    }))
                return SpiritReplies.error("psychic.reply.busy");
            return SpiritReplies.ok("psychic.reply.working");
        }

        private Result<Component> use(SpiritContext context, ToolUseAbility settings, SpiritEntity spirit, BlockHitResult hit, BlockState expected) {
            ServerPlayer player = context.player();
            ServerLevel level = context.level();
            BlockPos pos = hit.getBlockPos();
            if (spirit.level() != level || !player.isWithinBlockInteractionRange(pos, 0)
                    || !AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, USE, pos)
                    || level.getBlockState(pos) != expected)
                return SpiritReplies.error("psychic.reply.access");
            Vec3 inside = hit.getLocation().subtract(hit.getDirection().getUnitVec3().scale(0.02));
            BlockHitResult visible = level.clip(new ClipContext(player.getEyePosition(), inside,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (visible.getType() != HitResult.Type.BLOCK || !visible.getBlockPos().equals(pos))
                return SpiritReplies.error("psychic.interaction.obstructed");
            if (expected.getBlock() instanceof ChestBlock && expected.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && !AbilityAccess.at(context, USE, pos.relative(ChestBlock.getConnectedDirection(expected))))
                return SpiritReplies.error("psychic.reply.access");

            ItemStack stack = spirit.stack();
            UseOnContext use = new UseOnContext(level, player, InteractionHand.MAIN_HAND, stack, hit);
            if (!settings.matches(expected, use, this.operation))
                return SpiritReplies.error("psychic.ability.tool.no_effect");
            PlayerInteractEvent.RightClickBlock event = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(
                    player, InteractionHand.MAIN_HAND, pos, hit) {
                @Override
                public @NonNull ItemStack getItemStack() {
                    return stack;
                }
            });
            if (event.isCanceled() || event.getUseItem() == TriState.FALSE || level.getBlockState(pos) != expected
                    || player.getCooldowns().isOnCooldown(stack) || !expected.getBlock().isEnabled(level.enabledFeatures()))
                return SpiritReplies.error("psychic.reply.access");
            InteractionResult result = stack.useOn(use);
            return result.consumesAction() ? SpiritReplies.ok("psychic.ability.tool.done")
                    : SpiritReplies.error("psychic.ability.tool.no_effect");
        }
    }
}
