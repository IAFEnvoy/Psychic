package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritAction.Result;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.data.SpiritDefinition;
import com.iafenvoy.psychic.data.SpiritFlight;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.data.SpiritState.Pose;
import com.iafenvoy.psychic.data.SpiritVisual;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import net.minecraft.core.Holder;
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public final class SpiritCompanions {
    static final int LIMIT = 4;
    private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();

    private SpiritCompanions() {
    }

    public static Result setPose(ServerPlayer player, Carried target, Pose pose) {
        SpiritState state = target.state().filter(value -> SpiritService.available(player, target, value)).orElse(null);
        if (state == null) return Result.error("psychic.reply.access");
        if (pose == Pose.BACK) {
            Optional<SpiritFlight> flight = flight(player, target.stack());
            if (flight.isPresent() && !recall(player, flight.get()))
                return Result.error("psychic.reply.inventory_full");
        } else {
            SpiritEntity entity = deploy(player, target);
            if (entity == null) return deploymentError(player);
            entity.setIdlePose(pose);
        }
        target.state(state.posed(pose));
        syncBack(player);
        return Result.ok("psychic.reply.pose." + pose.getSerializedName());
    }

    static Result deploymentError(LivingEntity player) {
        return Result.error(flights(player).size() >= LIMIT ? "psychic.reply.flight_limit" : "psychic.reply.failed");
    }

    public static Optional<SpiritEntity> entity(LivingEntity player, Carried target) {
        return flight(player, target.stack()).map(SpiritFlight::entity)
                .filter(entity -> !entity.isRemoved() && entity.level() == player.level());
    }

    static List<SpiritFlight> flights(LivingEntity player) {
        return player.getData(PsychicRegistries.FLYING_SPIRITS);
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
        return player.getExistingData(PsychicRegistries.FLYING_SPIRITS).stream().flatMap(List::stream)
                .filter(flight -> flight.stack() == stack).findFirst();
    }

    public static @Nullable SpiritEntity deploy(LivingEntity player, Carried target) {
        if (!(player.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || player.isRemoved() || !player.isAlive() || player.isSpectator() || controlledState(player, target).isEmpty())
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
        if (player instanceof ServerPlayer serverPlayer) serverPlayer.getInventory().setChanged();
        return entity;
    }

    private static @Nullable SpiritEntity spawn(LivingEntity player, SpiritFlight flight) {
        Carried target = new Carried(flight.stack());
        SpiritState state = controlledState(player, target).orElse(null);
        if (state == null) return null;
        SpiritEntity existing = flight.entity();
        if (existing != null && !existing.isRemoved() && existing.level() == player.level()) return existing;
        flight.suspend();
        ServerLevel level = (ServerLevel) player.level();
        Optional<Holder.Reference<SpiritDefinition>> definition = SpiritService.definition(level, target);
        if (definition.isEmpty()) return null;
        SpiritEntity entity = new SpiritEntity(PsychicRegistries.SPIRIT_ENTITY.get(), level);
        flight.bind(entity);
        entity.initialize(player, flights(player).indexOf(flight), definition.get().value().render(), state.pose());
        if (level.addFreshEntity(entity)) return entity;
        flight.suspend();
        return null;
    }

    private static Optional<SpiritState> controlledState(LivingEntity owner, Carried target) {
        return target.state().filter(state -> state.awakened() && state.ownedBy(owner) && target.stack().getCount() == 1);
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
            SpiritState state = controlledState(player, target).orElse(null);
            Optional<Holder.Reference<SpiritDefinition>> definition = SpiritService.definition(player.level(), target);
            if (state == null || definition.isEmpty()) {
                flight.suspend();
                recall(player, flight);
                continue;
            }
            SpiritEntity entity = flight.entity();
            if (state.pose() == Pose.BACK && (entity == null || entity.isRemoved() || !entity.hasTasks())) {
                if (recall(player, flight)) continue;
                state = state.posed(Pose.HOVER);
                target.state(state);
            }
            entity = spawn(player, flight);
            if (entity != null) {
                entity.setIdlePose(state.pose());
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
                if (target.state().orElseThrow().pose() != Pose.BACK) deploy(player, target);
            }
            syncBack(player);
        }
    }

    public static void tickEquippedOwner(LivingEntity owner) {
        List<SpiritFlight> active = owner.getExistingData(PsychicRegistries.FLYING_SPIRITS).orElse(List.of());
        for (SpiritFlight flight : List.copyOf(active)) {
            if (controlledState(owner, new Carried(flight.stack())).isEmpty()) {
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
        owner.getExistingData(PsychicRegistries.FLYING_SPIRITS).ifPresent(active -> {
            for (SpiritFlight flight : List.copyOf(active)) recall(owner, flight);
        });
    }

    public static void suspendEquipment(LivingEntity owner) {
        owner.getExistingData(PsychicRegistries.FLYING_SPIRITS).ifPresent(active -> active.forEach(SpiritFlight::suspend));
    }

    static void syncBack(ServerPlayer player) {
        List<SpiritVisual> previous = player.getData(PsychicRegistries.SPIRIT_VISUALS);
        List<SpiritVisual> current = new ArrayList<>();
        for (Carried target : SpiritService.inventorySpirits(player)) {
            if (current.size() == LIMIT) break;
            if (target.heldBy(player) || target.state().orElseThrow().pose() != Pose.BACK) continue;
            SpiritService.definition(player.level(), target).ifPresent(definition ->
                    current.add(new SpiritVisual(SpiritEntity.displayCopy(target.stack()), definition.value().render())));
        }
        if (current.size() == previous.size()) {
            boolean same = true;
            for (int index = 0; index < current.size(); index++)
                same &= current.get(index).sameVisual(previous.get(index));
            if (same) return;
        }
        player.setData(PsychicRegistries.SPIRIT_VISUALS, List.copyOf(current));
    }

    public static void suspend(ServerPlayer player) {
        flights(player).forEach(SpiritFlight::suspend);
        if (!player.getData(PsychicRegistries.SPIRIT_VISUALS).isEmpty())
            player.setData(PsychicRegistries.SPIRIT_VISUALS, List.of());
    }

    public static void drop(LivingEntity player, Collection<ItemEntity> drops) {
        List<SpiritFlight> active = player.getExistingData(PsychicRegistries.FLYING_SPIRITS).orElse(List.of());
        if (active.isEmpty()) return;
        for (SpiritFlight flight : active) {
            ItemStack stack = flight.take();
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP))
                continue;
            SpiritState state = stack.get(PsychicRegistries.ITEM_SPIRIT.get());
            if (state != null) stack.set(PsychicRegistries.ITEM_SPIRIT.get(), state.posed(Pose.BACK));
            ItemEntity drop = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), stack);
            drop.setDefaultPickUpDelay();
            drops.add(drop);
        }
        active.clear();
    }
}
