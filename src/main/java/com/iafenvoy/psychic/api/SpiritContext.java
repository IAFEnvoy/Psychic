package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.psychic.runtime.SpiritTeam;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * The same execution context is used by chat, commands and gameplay triggers.
 */
public record SpiritContext(LivingEntity actor, SpiritTarget target, String arguments,
                            Optional<LivingEntity> eventTarget, Optional<Task> task,
                            Optional<SpiritTeam.Work> teamWork) {
    public SpiritContext(LivingEntity actor, SpiritTarget target, String arguments, Optional<LivingEntity> eventTarget) {
        this(actor, target, arguments, eventTarget, Optional.empty());
    }

    public SpiritContext(LivingEntity actor, SpiritTarget target, String arguments, Optional<LivingEntity> eventTarget, Optional<Task> task) {
        this(actor, target, arguments, eventTarget, task, Optional.empty());
    }

    public ServerPlayer player() {
        if (this.actor instanceof ServerPlayer player) return player;
        throw new IllegalStateException("This action requires a player");
    }

    public ServerLevel level() {
        return (ServerLevel) this.actor.level();
    }

    public record Task(Identifier id, TaskPolicy.Kind kind, TaskPolicy policy, boolean automatic, TaskMana mana) {
    }

    public Optional<SpiritEntity> entity() {
        return this.target instanceof SpiritTarget.Carried carried ? SpiritCompanions.entity(this.actor, carried) : Optional.empty();
    }

    public Vec3 origin() {
        if (this.target instanceof SpiritTarget.Fixed(BlockEntity blockEntity))
            return blockEntity.getBlockPos().getCenter();
        return this.entity().map(SpiritEntity::position).orElseGet(this.actor::position);
    }

    public Optional<BlockHitResult> aimedBlock() {
        if (this.teamWork.isPresent()) return this.teamWork.get().aimedBlock();
        HitResult hit = this.player().pick(this.player().blockInteractionRange(), 1, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? Optional.of(block) : Optional.empty();
    }
}
