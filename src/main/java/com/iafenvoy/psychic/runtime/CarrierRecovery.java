package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.data.RecoveryToken;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.registry.PsychicItems;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public final class CarrierRecovery {
    public static final Identifier OPERATION = Psychic.id("carrier_recovery");

    private CarrierRecovery() {
    }

    public static boolean canFracture(ServerPlayer owner, Carried target) {
        return owner.level().getServer().isSameThread() && target.stack().getCount() == 1
                && target.identity().filter(identity -> identity.ownedBy(owner)
                && !CarrierRecoveryData.of(owner).hasPending(identity.id())).isPresent()
                && (SpiritCompanions.inventorySlot(owner, target.stack()) >= 0
                || SpiritCompanions.flight(owner, target.stack()).isPresent())
                && owner.level().registryAccess().lookupOrThrow(PsychicResourceKeys.CARRIER_TRANSFER)
                .listElements().anyMatch(entry -> entry.value().recovery().isPresent() && target.stack().is(entry.value().source()));
    }

    /**
     * Called while the old stack is still readable. Only explicitly supported spirit data is saved.
     */
    public static @Nullable Fracture capture(ServerPlayer owner, ItemStack stack) {
        Carried original = new Carried(stack);
        if (!canFracture(owner, original)) return null;
        SpiritIdentity identity = original.identity().orElseThrow();
        Carried saved = new Carried(new ItemStack(stack.typeHolder()));
        saved.identity(identity);
        original.growth().ifPresent(growth -> saved.state(SpiritState.DEFAULT.withGrowth(growth)));
        original.storage(SpiritStorages.ACHIEVEMENTS, SpiritStorages.Achievements.class)
                .ifPresent(data -> saved.storage(SpiritStorages.ACHIEVEMENTS, data));
        copyCargo(original, saved);
        return new Fracture(new RecoveryToken(identity.id(), UUID.randomUUID()), saved.stack());
    }

    public static void copyCargo(Carried original, Carried restored) {
        original.storage(SpiritStorages.CARGO, SpiritStorages.Cargo.class)
                .ifPresent(data -> restored.storage(SpiritStorages.CARGO, data));
        original.storage(SpiritStorages.INVENTORY, SpiritStorages.Inventory.class)
                .ifPresent(data -> restored.storage(SpiritStorages.INVENTORY, data));
    }

    /**
     * The stack has already been consumed by the actual break. Retire any deployed entity before issuing proof.
     */
    public static void fractured(ServerPlayer owner, ItemStack broken, Fracture fracture) {
        if (!broken.isEmpty()) return;
        SpiritCompanions.retireBroken(owner, broken);
        RecoveryToken token = fracture.token();
        CarrierRecoveryData.of(owner).save(token.spirit(),
                new CarrierRecoveryData.Pending(token.fracture(), fracture.carrier(), false));
    }

    /**
     * Defer delivery until vanilla finishes item use. The queue survives a save before that tick.
     */
    public static void deliverFragments(ServerPlayer owner) {
        if (!owner.isAlive() || owner.isSpectator()) return;
        CarrierRecoveryData saved = owner.getExistingData(PsychicAttachments.CARRIER_RECOVERY).orElse(null);
        if (saved == null) return;
        for (RecoveryToken token : saved.unissuedFragments()) {
            ItemStack carrier = saved.carrier(token);
            ItemStack fragment = new ItemStack(PsychicItems.SPIRIT_FRAGMENT.get());
            fragment.set(PsychicDataComponents.RECOVERY_TOKEN, token);
            Inventory inventory = owner.getInventory();
            int slot = inventory.getFreeSlot();
            if (slot >= 0) {
                inventory.setItem(slot, fragment);
                inventory.setChanged();
            } else {
                ServerLevel level = owner.level();
                ItemEntity drop = new ItemEntity(level, owner.getX(), owner.getEyeY() - 0.3, owner.getZ(), fragment);
                drop.setDefaultPickUpDelay();
                drop.setTarget(owner.getUUID());
                drop.setUnlimitedLifetime();
                ItemTossEvent event = new ItemTossEvent(drop, owner);
                if (NeoForge.EVENT_BUS.post(event).isCanceled() || owner.level() != level
                        || !level.addFreshEntity(drop)) continue;
            }
            saved.issued(token);
            SpiritService.reply(owner, new Carried(carrier), CarrierTransfer.message("fractured"));
        }
    }

    public static boolean hasLiveCarrier(ServerPlayer player, UUID spirit) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (hasIdentity(inventory.getItem(slot), spirit)) return true;
        }
        return SpiritCompanions.existingFlights(player).stream().flatMap(List::stream)
                .anyMatch(flight -> hasIdentity(flight.stack(), spirit));
    }

    private static boolean hasIdentity(ItemStack stack, UUID spirit) {
        return new Carried(stack).identity().filter(identity -> identity.id().equals(spirit)).isPresent();
    }

    public static int list(ServerPlayer player) {
        List<ItemStack> pending = CarrierRecoveryData.of(player).carriers();
        if (pending.isEmpty()) player.sendSystemMessage(CarrierTransfer.message("no_pending"));
        for (ItemStack carrier : pending)
            SpiritService.reply(player, new Carried(carrier), CarrierTransfer.message("pending"));
        return pending.size();
    }

    public record Fracture(RecoveryToken token, ItemStack carrier) {
    }
}
