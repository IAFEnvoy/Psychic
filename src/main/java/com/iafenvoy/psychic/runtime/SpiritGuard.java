package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritModules;
import com.iafenvoy.psychic.data.ability.GuardAbility;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.condition.AlwaysCondition;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

public final class SpiritGuard {
    public static final Identifier EVENT = Psychic.id("guard");
    private static final double GUARD_RANGE = 16;

    private SpiritGuard() {
    }

    public static boolean protect(ServerPlayer player, DamageSource source, float damage) {
        ServerLevel level = player.level();
        if (!level.getServer().isSameThread() || player.isRemoved() || player.isSpectator()
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;

        CarrierRecoveryData recovery = CarrierRecoveryData.of(player);
        long now = level.getServer().overworld().getGameTime();
        if (recovery.guardUntil() > now) return false;
        UUID selected = LivingSpiritData.existing(player).flatMap(LivingSpiritData::selection).orElse(null);
        Entity attacker = source.getEntity();
        boolean pvp = attacker instanceof Player && attacker != player
                || attacker instanceof TamableAnimal pet && pet.getOwner() instanceof Player owner && owner != player;

        ArrayList<Candidate> candidates = new ArrayList<>();
        for (Carried target : SpiritService.carried(player)) {
            SpiritEntity spirit = SpiritCompanions.entity(player, target).orElse(null);
            if (!target.heldBy(player)
                    && (spirit == null || !spirit.isAlive() || spirit.distanceToSqr(player) > GUARD_RANGE * GUARD_RANGE))
                continue;
            if (SpiritService.definition(level, target).isEmpty()) continue;
            int rank = SpiritProgression.rank(level, target);
            UUID spiritId = target.identity().orElseThrow().id();
            for (Holder<Ability> entry : SpiritModules.abilities(level, target)) {
                Ability ability = entry.value();
                if (!(ability.type() instanceof GuardAbility guard) || rank < guard.minimumLevel()
                        || pvp && !guard.allowPvp() || !canWear(player, target, guard)
                        || !SpiritProgression.canPay(level, target, 0, guard.manaUnits(), false)) continue;
                Entity caster = spirit == null ? player : spirit;
                FormulaContext formula = FormulaContext.of(player).withCaster(caster).withTarget(attacker);
                if (!ability.condition().test(caster, formula) || !guard.damageCondition().test(source, damage, formula))
                    continue;
                int remaining = remainingAfterGuard(target.stack(), guard);
                candidates.add(new Candidate(target, spiritId, entry.unwrapKey().map(ResourceKey::identifier).orElse(EVENT),
                        guard, remaining == 0, guard.damageCondition() != AlwaysCondition.INSTANCE,
                        spirit != null && spirit.hasTasks(),
                        target.stack().isDamageableItem() ? target.stack().getMaxDamage() - target.stack().getDamageValue() - remaining : 0,
                        caster.distanceToSqr(player)));
            }
        }
        candidates.sort(Comparator.comparing(Candidate::breaks)
                .thenComparingInt(candidate -> candidate.guard().priority())
                .thenComparing(candidate -> !candidate.specialized())
                .thenComparing(Candidate::busy)
                .thenComparingInt(candidate -> candidate.guard().manaUnits())
                .thenComparingInt(Candidate::wear).thenComparingDouble(Candidate::distance)
                .thenComparing(candidate -> !candidate.spiritId().equals(selected))
                .thenComparing(Candidate::spiritId).thenComparing(Candidate::ability));
        for (Candidate candidate : candidates) {
            GuardAbility guard = candidate.guard();
            Carried target = candidate.target();
            if (target.identity().filter(identity -> identity.id().equals(candidate.spiritId()) && identity.ownedBy(player)).isEmpty()
                    || !present(player, target) || !canWear(player, target, guard)
                    || !SpiritProgression.canPay(level, target, 0, guard.manaUnits(), true)) continue;

            recovery.guardUntil(now + guard.cooldownTicks());
            player.setHealth(1.0F);
            Component name = SpiritService.name(target);
            SpiritAchievements.event(level, target, EVENT, 1);
            wear(player, target, guard);
            level.playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.85F, 0.8F);
            SpiritService.reply(player, name, CarrierTransfer.message("guarded"));
            return true;
        }
        return false;
    }

    private static boolean present(ServerPlayer player, Carried target) {
        return target.heldBy(player) || SpiritCompanions.entity(player, target)
                .filter(spirit -> spirit.isAlive() && spirit.distanceToSqr(player) <= GUARD_RANGE * GUARD_RANGE).isPresent();
    }

    private static boolean canWear(ServerPlayer player, Carried target, GuardAbility guard) {
        ItemStack stack = target.stack();
        if (stack.isEmpty()) return false;
        if (guard.durability() == 0 && guard.survivingDurability().isEmpty()) return true;
        return stack.isDamageableItem() && (guard.durability() < stack.getMaxDamage() - stack.getDamageValue()
                || guard.allowBreak() && CarrierRecovery.canFracture(player, target));
    }

    private static void wear(ServerPlayer player, Carried target, GuardAbility guard) {
        ItemStack stack = target.stack();
        if (!stack.isDamageableItem()) return;
        int surviving = remainingAfterGuard(stack, guard);
        if (surviving > 0) {
            stack.setDamageValue(stack.getMaxDamage() - surviving);
            return;
        }
        CarrierRecovery.Fracture fracture = CarrierRecovery.capture(player, stack);
        if (fracture == null) return;
        Item item = stack.getItem();
        EquipmentSlot slot = stack == player.getMainHandItem() ? EquipmentSlot.MAINHAND
                : stack == player.getOffhandItem() ? EquipmentSlot.OFFHAND : null;
        stack.shrink(1);
        CarrierRecovery.fractured(player, stack, fracture);
        if (slot != null) player.onEquippedItemBroken(item, slot);
    }

    private static int remainingAfterGuard(ItemStack stack, GuardAbility guard) {
        if (!stack.isDamageableItem()) return Integer.MAX_VALUE;
        int afterCost = Math.max(0, stack.getMaxDamage() - stack.getDamageValue() - guard.durability());
        return Math.min(afterCost, guard.survivingDurability().orElse(afterCost));
    }

    private record Candidate(Carried target, UUID spiritId, Identifier ability, GuardAbility guard,
                             boolean breaks, boolean specialized, boolean busy, int wear, double distance) {
    }
}
