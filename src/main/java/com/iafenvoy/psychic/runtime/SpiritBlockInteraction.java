package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.data.SpiritModules;
import com.iafenvoy.psychic.data.ability.BlockInteractionAbility;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.action.BlockAction;
import com.iafenvoy.saturn.data.context.action.BlockActionContext;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.advancements.CriteriaTriggers;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class SpiritBlockInteraction {
    private static final Identifier CHANNEL = Psychic.id("block_interaction");
    private static final Identifier USE = Psychic.id("use_block");
    private static final Identifier RELEASE = Psychic.id("release_block");

    private SpiritBlockInteraction() {
    }

    public static Result<Component> press(SpiritContext context) {
        Use use = findUse(context);
        if (use == null) return SpiritReplies.error("psychic.reply.unsupported");
        try {
            return use.click(use.settings.onPress(), 0, 0);
        } finally {
            use.release(0, 0);
        }
    }

    public static Result<Component> hold(SpiritContext context, int ticks) {
        Use use = findUse(context);
        if (use == null || use.settings.maxHoldTicks() == 0) return SpiritReplies.error("psychic.reply.unsupported");
        if (ticks == 0) ticks = Math.min(40, use.settings.maxHoldTicks());
        if (ticks < 0 || ticks > use.settings.maxHoldTicks())
            return SpiritReplies.error("psychic.interaction.duration", use.settings.maxHoldTicks());
        if (!use.available()) return SpiritReplies.error("psychic.reply.access");
        if (!SpiritTasks.submit(context, new Hold(use, ticks))) return SpiritReplies.error("psychic.reply.busy");
        return SpiritReplies.ok("psychic.interaction.hold_started");
    }

    public static Result<Component> release(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block)))
            return SpiritReplies.error("psychic.reply.unsupported");
        return BlockSpiritData.existing(block).map(BlockSpiritData::scheduler).filter(scheduler -> scheduler.cancelChannel(CHANNEL)).isPresent()
                ? SpiritReplies.ok("psychic.interaction.released") : SpiritReplies.error("psychic.interaction.not_holding");
    }

    private static @Nullable Use findUse(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block))) return null;
        return SpiritModules.abilities(context.level(), context.target()).stream()
                .filter(ability -> ability.value().type() instanceof BlockInteractionAbility)
                .findFirst().map(ability -> new Use(context, block, ability)).orElse(null);
    }

    /**
     * A command-originated empty-hand block interaction.
     */
    public static final class RightClick extends PlayerInteractEvent.RightClickBlock {
        private RightClick(ServerPlayer player, BlockHitResult hit) {
            super(player, InteractionHand.MAIN_HAND, hit.getBlockPos(), hit);
            this.setUseItem(TriState.FALSE);
        }

        @Override
        public @NonNull ItemStack getItemStack() {
            return ItemStack.EMPTY;
        }
    }

    private static final class Use {
        private final SpiritContext context;
        private final BlockEntity block;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final Holder<Ability> ability;
        private final BlockInteractionAbility settings;
        private final UUID spirit;
        private @Nullable BlockHitResult pressedAt;

        private Use(SpiritContext context, BlockEntity block, Holder<Ability> ability) {
            this.context = context;
            this.block = block;
            this.level = context.level();
            this.player = context.player();
            this.ability = ability;
            this.settings = (BlockInteractionAbility) ability.value().type();
            this.spirit = context.target().identity().orElseThrow().id();
        }

        private boolean sameTarget() {
            BlockPos pos = this.block.getBlockPos();
            return this.player.level() == this.level && !this.player.isRemoved() && this.player.isAlive()
                    && !this.player.isSpectator() && !this.block.isRemoved() && this.level.hasChunkAt(pos)
                    && this.level.getBlockEntity(pos) == this.block && this.level.mayInteract(this.player, pos)
                    && this.player.mayInteract(this.level, pos)
                    && this.context.target().identity().filter(state -> state.id().equals(this.spirit)
                    && state.ownedBy(this.player)).isPresent();
        }

        private boolean available() {
            return this.sameTarget() && this.player.containerMenu == this.player.inventoryMenu
                    && this.player.isWithinBlockInteractionRange(this.block.getBlockPos(), 0)
                    && SpiritModules.abilities(this.level, this.context.target()).contains(this.ability);
        }

        private Result<Component> click(Optional<BlockAction> action, int duration, int elapsed) {
            if (!this.available()) return SpiritReplies.error("psychic.reply.access");
            BlockPos pos = this.block.getBlockPos();
            BlockHitResult hit = this.hit(pos);
            if (hit == null) return SpiritReplies.error("psychic.interaction.obstructed");
            FormulaContext formula = this.formula(duration, elapsed);
            if (!this.ability.value().condition().test(this.player, formula)
                    || NeoForge.EVENT_BUS.post(new SpiritAccessEvent(this.context, USE, Optional.of(pos))).isCanceled())
                return SpiritReplies.error("psychic.reply.access");
            RightClick event = NeoForge.EVENT_BUS.post(new RightClick(this.player, hit));
            if (event.isCanceled() || event.getUseBlock().isFalse() || !this.sameTarget())
                return SpiritReplies.error("psychic.reply.access");
            if (action.isPresent()) {
                this.pressedAt = hit;
                action.get().execute(new BlockActionContext(this.level, pos, Optional.of(hit.getDirection()), formula));
            } else {
                BlockState state = this.level.getBlockState(pos);
                if (!state.getBlock().isEnabled(this.level.enabledFeatures()))
                    return SpiritReplies.error("psychic.reply.unsupported");
                InteractionResult result = state.useItemOn(ItemStack.EMPTY, this.level, this.player, InteractionHand.MAIN_HAND, hit);
                if (result instanceof InteractionResult.TryEmptyHandInteraction) {
                    result = state.useWithoutItem(this.level, this.player, hit);
                    if (result.consumesAction()) CriteriaTriggers.DEFAULT_BLOCK_USE.trigger(this.player, pos);
                }
                if (!result.consumesAction()) return SpiritReplies.error("psychic.interaction.no_response");
                this.pressedAt = hit;
                CriteriaTriggers.ANY_BLOCK_USE.trigger(this.player, pos, ItemStack.EMPTY);
                if (result instanceof InteractionResult.Success success && success.swingSource() != InteractionResult.SwingSource.NONE)
                    this.player.swing(InteractionHand.MAIN_HAND, true);
            }
            return SpiritReplies.ok("psychic.interaction.pressed");
        }

        private @Nullable BlockHitResult hit(BlockPos pos) {
            if (this.player.pick(this.player.blockInteractionRange(), 1, false) instanceof BlockHitResult aimed
                    && aimed.getType() == HitResult.Type.BLOCK && aimed.getBlockPos().equals(pos) && !aimed.isWorldBorderHit())
                return aimed;
            BlockHitResult center = this.level.clip(new ClipContext(this.player.getEyePosition(), pos.getCenter(),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this.player));
            return center.getType() == HitResult.Type.BLOCK && center.getBlockPos().equals(pos) && !center.isWorldBorderHit()
                    ? center : null;
        }

        private FormulaContext formula(int duration, int elapsed) {
            return FormulaContext.of(this.player, Map.of("hold_ticks", (double) duration, "elapsed_ticks", (double) elapsed));
        }

        private void release(int duration, int elapsed) {
            BlockHitResult hit = this.pressedAt;
            this.pressedAt = null;
            if (hit == null || this.settings.onRelease().isEmpty() || !this.sameTarget()
                    || NeoForge.EVENT_BUS.post(new SpiritAccessEvent(this.context, RELEASE, Optional.of(hit.getBlockPos()))).isCanceled())
                return;
            this.settings.onRelease().get().execute(new BlockActionContext(this.level, hit.getBlockPos(),
                    Optional.of(hit.getDirection()), this.formula(duration, elapsed)));
        }
    }

    private static final class Hold implements TaskExecution {
        private final Use use;
        private final int duration;
        private int elapsed;
        private boolean failed;

        private Hold(Use use, int duration) {
            this.use = use;
            this.duration = duration;
        }

        @Override
        public boolean valid() {
            return this.use.available();
        }

        @Override
        public Identifier channel() {
            return CHANNEL;
        }

        @Override
        public boolean tick() {
            boolean pressing = this.use.pressedAt == null;
            boolean repeating = this.elapsed % this.use.settings.repeatIntervalTicks() == 0
                    && (this.use.settings.onHold().isPresent() || this.use.settings.onPress().isEmpty());
            if (pressing || repeating) {
                Result<Component> result = this.use.click(pressing ? this.use.settings.onPress() : this.use.settings.onHold(),
                        this.duration, this.elapsed);
                if (result.getFailure().isPresent()) {
                    this.failed = true;
                    SpiritService.reply(this.use.player, this.use.context.target(), result);
                    return true;
                }
            }
            this.elapsed++;
            return this.elapsed >= this.duration || this.use.player.containerMenu != this.use.player.inventoryMenu;
        }

        @Override
        public void paused() {
            this.use.release(this.duration, this.elapsed);
        }

        @Override
        public void stopped(End reason) {
            this.use.release(this.duration, this.elapsed);
            if (reason == End.COMPLETE && !this.failed)
                SpiritService.reply(this.use.player, this.use.context.target(), SpiritReplies.ok("psychic.interaction.hold_done"));
        }

        @Override
        public Optional<Component> progress() {
            return Optional.of(Component.translatable("psychic.interaction.hold_progress", this.elapsed, this.duration));
        }
    }
}
