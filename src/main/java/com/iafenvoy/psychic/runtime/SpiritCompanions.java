package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritDefinition;
import com.iafenvoy.psychic.data.SpiritFlight;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritState.Pose;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.registry.PsychicEntityTypes;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public final class SpiritCompanions {
    static final int LIMIT = 4;
    private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();
    private static final Identifier HOVER_TASK = Psychic.id("hover");

    private SpiritCompanions() {
    }

    public static Result<Component> setPose(ServerPlayer player, Carried target, Pose pose) {
        if (target.identity().filter(value -> SpiritService.available(player, target, value)).isEmpty())
            return SpiritReplies.error("psychic.reply.access");
        SpiritEntity entity = deploy(player, target);
        if (entity == null) return deploymentError(player);
        if (pose == Pose.BACK) entity.cancelTasks();
        target.state(target.state().posed(pose));
        entity.setIdlePose(pose);
        return SpiritReplies.ok("psychic.reply.pose." + pose.getSerializedName());
    }

    public static boolean launchTossed(ServerPlayer player, ItemStack stack) {
        if (!player.isAlive() || player.isRemoved() || player.isSpectator()
                || controlledIdentity(player, new Carried(stack)).isEmpty()
                || inventorySlot(player, stack) >= 0 || flight(player, stack).isPresent()) return false;
        List<SpiritFlight> active = flights(player);
        if (active.size() >= LIMIT) return false;

        // The toss has already removed the item. Stage a copy so a failed launch can fall back to the intact drop.
        Carried target = new Carried(stack.copy());
        target.state(target.state().posed(Pose.HOVER));
        SpiritFlight flight = new SpiritFlight(target.stack(), player.getInventory().getSelectedSlot());
        active.add(flight);
        boolean launched = false;
        try {
            Result<Component> result = SpiritService.execute(player, target, HOVER_TASK, "", Optional.empty());
            launched = result.getFailure().isEmpty() && flight.entity() != null;
            if (launched) updateBackSlots(player);
            return launched;
        } finally {
            if (!launched) {
                active.remove(flight);
                flight.suspend();
            }
        }
    }

    public static Result<Component> equip(ServerPlayer player, Carried target) {
        if (target.identity().filter(value -> SpiritService.available(player, target, value)).isEmpty())
            return SpiritReplies.error("psychic.reply.access");
        Optional<Component> unavailable = equipUnavailable(player, target);
        if (unavailable.isPresent()) return SpiritReplies.error(unavailable.get());
        SpiritFlight flight = flight(player, target.stack()).orElseThrow();
        target.state(target.state().posed(Pose.BACK));
        player.getInventory().setItem(player.getInventory().getSelectedSlot(), flight.take());
        player.getInventory().setChanged();
        flights(player).remove(flight);
        updateBackSlots(player);
        return SpiritReplies.ok("psychic.reply.equipped");
    }

    public static Optional<Component> equipUnavailable(ServerPlayer player, Carried target) {
        if (entity(player, target).filter(SpiritEntity::isMounted).isEmpty())
            return Optional.of(Component.translatable("psychic.reply.equip_back"));
        if (!player.getMainHandItem().isEmpty())
            return Optional.of(Component.translatable("psychic.reply.equip_hand"));
        return Optional.empty();
    }

    public static Result<Component> deploymentError(LivingEntity player) {
        return SpiritReplies.error(flights(player).size() >= LIMIT ? "psychic.reply.flight_limit" : "psychic.reply.failed");
    }

    public static Optional<SpiritEntity> entity(LivingEntity player, Carried target) {
        return flight(player, target.stack()).map(SpiritFlight::entity)
                .filter(entity -> !entity.isRemoved() && entity.level() == player.level());
    }

    static List<SpiritFlight> flights(LivingEntity player) {
        return LivingSpiritData.of(player).flights();
    }

    public static Optional<List<SpiritFlight>> existingFlights(LivingEntity owner) {
        return LivingSpiritData.existing(owner).map(LivingSpiritData::flights);
    }

    static int inventorySlot(LivingEntity owner, ItemStack stack) {
        if (!(owner instanceof ServerPlayer player)) {
            for (EquipmentSlot slot : EQUIPMENT_SLOTS) if (owner.getItemBySlot(slot) == stack) return slot.ordinal();
            return -1;
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot) == stack) return slot;
        }
        return -1;
    }

    static Optional<SpiritFlight> flight(LivingEntity player, ItemStack stack) {
        return existingFlights(player).stream().flatMap(List::stream)
                .filter(flight -> flight.stack() == stack).findFirst();
    }

    static void retireBroken(ServerPlayer owner, ItemStack stack) {
        flight(owner, stack).ifPresent(flight -> {
            flight.take();
            flights(owner).remove(flight);
            updateBackSlots(owner);
        });
    }

    public static @Nullable SpiritEntity deploy(LivingEntity player, Carried target) {
        if (!(player.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || player.isRemoved() || !player.isAlive() || player.isSpectator() || controlledIdentity(player, target).isEmpty())
            return null;
        Optional<SpiritFlight> existing = flight(player, target.stack());
        if (existing.isPresent()) return spawn(player, existing.get());
        int slot = inventorySlot(player, target.stack());
        if (slot < 0 || flights(player).size() >= LIMIT) return null;
        SpiritFlight flight = new SpiritFlight(target.stack(), slot);
        if (player instanceof ServerPlayer serverPlayer) serverPlayer.getInventory().setItem(slot, ItemStack.EMPTY);
        else player.setItemSlot(EQUIPMENT_SLOTS[slot], ItemStack.EMPTY);
        flights(player).add(flight);
        SpiritEntity entity = spawn(player, flight);
        if (entity == null) recall(player, flight);
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.getInventory().setChanged();
            updateBackSlots(serverPlayer);
        }
        return entity;
    }

    private static @Nullable SpiritEntity spawn(LivingEntity player, SpiritFlight flight) {
        Carried target = new Carried(flight.stack());
        if (controlledIdentity(player, target).isEmpty()) return null;
        SpiritEntity existing = flight.entity();
        if (existing != null && !existing.isRemoved() && existing.level() == player.level()) return existing;
        flight.suspend();
        ServerLevel level = (ServerLevel) player.level();
        Optional<Holder.Reference<SpiritDefinition>> definition = SpiritService.definition(level, target);
        if (definition.isEmpty()) return null;
        SpiritEntity entity = new SpiritEntity(PsychicEntityTypes.SPIRIT_ENTITY.get(), level);
        flight.bind(entity);
        entity.initialize(player, flights(player).indexOf(flight), flights(player).size(), definition.get().value().render(), target.state().pose());
        if (level.addFreshEntity(entity)) return entity;
        flight.suspend();
        return null;
    }

    private static Optional<SpiritIdentity> controlledIdentity(LivingEntity owner, Carried target) {
        return target.identity().filter(state -> state.ownedBy(owner) && target.stack().getCount() == 1);
    }

    private static boolean recall(LivingEntity owner, SpiritFlight flight) {
        if (!(owner instanceof ServerPlayer player)) {
            int slot = flight.slot();
            if (slot < 0 || slot >= EQUIPMENT_SLOTS.length || !owner.getItemBySlot(EQUIPMENT_SLOTS[slot]).isEmpty())
                return false;
            owner.setItemSlot(EQUIPMENT_SLOTS[slot], flight.take());
            flights(owner).remove(flight);
            return true;
        }
        Inventory inventory = player.getInventory();
        int slot = flight.slot();
        if (slot < 0 || slot >= inventory.getContainerSize() || !inventory.getItem(slot).isEmpty())
            slot = inventory.getFreeSlot();
        if (slot < 0) return false;
        ItemStack stack = flight.take();
        inventory.setItem(slot, stack);
        inventory.setChanged();
        flights(player).remove(flight);
        return true;
    }

    public static void tick(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            suspend(player);
            return;
        }
        for (SpiritFlight flight : List.copyOf(flights(player))) {
            if (flight.stack().isEmpty()) {
                flight.suspend();
                flights(player).remove(flight);
                continue;
            }
            Carried target = new Carried(flight.stack());
            Optional<Holder.Reference<SpiritDefinition>> definition = SpiritService.definition(player.level(), target);
            if (controlledIdentity(player, target).isEmpty() || definition.isEmpty()) {
                flight.suspend();
                recall(player, flight);
                continue;
            }
            SpiritEntity entity = spawn(player, flight);
            if (entity != null) {
                entity.setIdlePose(target.state().pose());
                entity.updateDisplay(definition.get().value().render());
                if (player.tickCount % 5 == 0 && !entity.hasTasks() && entity.distanceToSqr(player) <= 9) {
                    MaterialFetch.deliver(player, target.stack());
                    SpiritStorage.deliver(player, target.stack());
                }
            }
        }
        if (player.tickCount % 5 == 0) {
            for (Carried target : SpiritService.inventorySpirits(player)) {
                MaterialFetch.deliver(player, target.stack());
                SpiritStorage.deliver(player, target.stack());
                if (target.state().pose() != Pose.BACK
                        || !target.heldBy(player) && inventorySlot(player, target.stack()) < Inventory.INVENTORY_SIZE)
                    deploy(player, target);
            }
        }
        updateBackSlots(player);
    }

    public static void tickEquippedOwner(LivingEntity owner) {
        List<SpiritFlight> active = existingFlights(owner).orElse(List.of());
        for (SpiritFlight flight : List.copyOf(active)) {
            if (controlledIdentity(owner, new Carried(flight.stack())).isEmpty()) {
                flight.suspend();
                recall(owner, flight);
                continue;
            }
            SpiritEntity entity = flight.entity();
            if (entity != null && !entity.isRemoved() && entity.hasTasks()) continue;
            if (entity != null && !entity.isRemoved() && entity.distanceToSqr(owner) <= 9)
                SpiritStorage.deliver(owner, flight.stack());
            recall(owner, flight);
        }
    }

    public static void recallEquipment(LivingEntity owner) {
        existingFlights(owner).ifPresent(active -> {
            for (SpiritFlight flight : List.copyOf(active)) recall(owner, flight);
        });
    }

    public static void suspendEquipment(LivingEntity owner) {
        existingFlights(owner).ifPresent(active -> active.forEach(SpiritFlight::suspend));
    }

    private static void updateBackSlots(ServerPlayer player) {
        List<SpiritFlight> active = flights(player);
        for (int index = 0; index < active.size(); index++) {
            SpiritEntity entity = active.get(index).entity();
            if (entity != null) entity.setBackSlot(index, active.size());
        }
    }

    public static void suspend(ServerPlayer player) {
        flights(player).forEach(SpiritFlight::suspend);
    }

    public static void drop(LivingEntity player, Collection<ItemEntity> drops) {
        List<SpiritFlight> active = existingFlights(player).orElse(List.of());
        if (active.isEmpty()) return;
        for (SpiritFlight flight : active) {
            ItemStack stack = flight.take();
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP))
                continue;
            Carried target = new Carried(stack);
            if (target.identity().isPresent()) target.state(target.state().posed(Pose.BACK));
            ItemEntity drop = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), stack);
            drop.setDefaultPickUpDelay();
            drops.add(drop);
        }
        active.clear();
    }
}
