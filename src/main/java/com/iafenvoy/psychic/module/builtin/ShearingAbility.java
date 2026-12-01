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
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.NonNull;

import java.util.Optional;
import java.util.Set;

public record ShearingAbility(Optional<TagKey<EntityType<?>>> entityTag) implements AbilityType {
    public static final MapCodec<ShearingAbility> CODEC = TagKey.codec(Registries.ENTITY_TYPE)
            .optionalFieldOf("entity_tag").xmap(ShearingAbility::new, ShearingAbility::entityTag);
    private static final Identifier SHEAR = Psychic.id("shear_entity");

    @Override
    public MapCodec<ShearingAbility> codec() {
        return CODEC;
    }

    public record Action(Holder<Ability> ability) implements SpiritAction {
        public static final MapCodec<Action> CODEC = Ability.CODEC.fieldOf("ability").xmap(Action::new, Action::ability);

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
            if (!(context.target() instanceof SpiritTarget.Carried carried)
                    || !(this.ability.value().type() instanceof ShearingAbility(Optional<TagKey<EntityType<?>>> tag))
                    || !carried.stack().canPerformAction(ItemAbilities.SHEARS_HARVEST))
                return SpiritReplies.error("psychic.reply.unsupported");
            if (!AbilityAccess.bound(context, this.ability)) return SpiritReplies.error("psychic.reply.access");
            ServerPlayer player = context.player();
            Vec3 from = player.getEyePosition();
            Vec3 to = player.pick(player.entityInteractionRange(), 1, false).getLocation();
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, from, to, new AABB(from, to).inflate(1),
                    candidate -> candidate.isPickable() && !candidate.isSpectator() && !(candidate instanceof SpiritEntity),
                    from.distanceToSqr(to));
            if (hit == null || !(hit.getEntity() instanceof LivingEntity target)
                    || !(target instanceof IShearable shearable)
                    || tag.isPresent() && !target.getType().builtInRegistryHolder().is(tag.get())
                    || !shearable.isShearable(player, carried.stack(), context.level(), target.blockPosition()))
                return SpiritReplies.error("psychic.ability.shearing.no_target");
            if (!AbilityAccess.at(context, SHEAR, target.blockPosition()))
                return SpiritReplies.error("psychic.reply.access");

            SpiritEntity spirit = SpiritCompanions.deploy(player, carried);
            if (spirit == null) return SpiritCompanions.deploymentError(player);
            if (!spirit.flyTo(context, player.entityInteractionRange() + 2,
                    () -> target.isAlive() && target.level() == spirit.level()
                            ? approach(target, spirit.position(), player.getLookAngle()) : null,
                    arrived -> {
                        Result<Component> result = arrived ? this.shear(context, spirit, target)
                                : SpiritReplies.error("psychic.reply.failed");
                        if (result.getFailure().isEmpty()) SpiritProgression.award(context, 1);
                        SpiritService.reply(player, carried, result);
                    }))
                return SpiritReplies.error("psychic.reply.busy");
            return SpiritReplies.ok("psychic.reply.working");
        }

        private Result<Component> shear(SpiritContext context, SpiritEntity spirit, LivingEntity target) {
            ServerPlayer player = context.player();
            if (!target.isAlive() || target.level() != context.level() || !player.isWithinEntityInteractionRange(target, 0)
                    || !player.hasLineOfSight(target) || !AbilityAccess.bound(context, this.ability)
                    || !AbilityAccess.at(context, SHEAR, target.blockPosition()))
                return SpiritReplies.error("psychic.reply.access");
            ItemStack stack = spirit.stack();
            if (!stack.canPerformAction(ItemAbilities.SHEARS_HARVEST) || player.getCooldowns().isOnCooldown(stack))
                return SpiritReplies.error("psychic.ability.shearing.no_target");
            PlayerInteractEvent.EntityInteract event = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(
                    player, InteractionHand.MAIN_HAND, target) {
                @Override
                public @NonNull ItemStack getItemStack() {
                    return stack;
                }
            });
            if (event.isCanceled()) return SpiritReplies.error("psychic.reply.access");
            return stack.interactLivingEntity(player, target, InteractionHand.MAIN_HAND).consumesAction()
                    ? SpiritReplies.ok("psychic.ability.shearing.done", target.getDisplayName())
                    : SpiritReplies.error("psychic.ability.shearing.no_target");
        }

        private static Vec3 approach(Entity target, Vec3 spirit, Vec3 look) {
            Vec3 horizontal = spirit.subtract(target.position()).multiply(1, 0, 1);
            if (horizontal.lengthSqr() < 0.001) horizontal = look.reverse().multiply(1, 0, 1);
            return target.position().add(0, target.getBbHeight() * 0.5, 0)
                    .add(horizontal.normalize().scale(target.getBbWidth() * 0.75 + 0.3));
        }
    }
}
