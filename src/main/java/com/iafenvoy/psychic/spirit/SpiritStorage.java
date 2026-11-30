package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.module.SpiritModules;
import com.iafenvoy.psychic.module.builtin.StorageAbility;
import com.iafenvoy.saturn.data.storage.builtin.ContainerDataStorage;
import com.iafenvoy.saturn.data.trigger.TriggerPayload;
import com.iafenvoy.saturn.runtime.trigger.TriggerPublishing;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

public final class SpiritStorage {
    public static final Identifier LOOT_CAPTURED = Psychic.id("loot_captured");
    // Saturn's store is mutable. Keep its disk format and use Minecraft's immutable component value.
    public static final Codec<ItemContainerContents> CODEC = ContainerDataStorage.CODEC.codec()
            .validate(storage -> storage.contents().size() <= StorageAbility.MAX_SLOTS
                    ? DataResult.success(storage) : DataResult.error(() -> "Spirit storage exceeds " + StorageAbility.MAX_SLOTS + " slots"))
            .xmap(storage -> ItemContainerContents.fromItems(storage.contents()),
                    contents -> ContainerDataStorage.of(contents.getSlots(), contents.allItemsCopyStream().toList()));
    private static final Identifier CAPTURE_LOOT = Psychic.id("capture_loot");

    private SpiritStorage() {
    }

    public static void capture(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim instanceof Player || victim instanceof SpiritEntity || event.getDrops().isEmpty()
                || !(victim.level() instanceof ServerLevel level)
                || !(event.getSource().getDirectEntity() instanceof SpiritEntity spirit)
                || !(event.getSource().getEntity() instanceof LivingEntity owner)
                || !owner.isAlive() || owner.isRemoved() || owner.level() != level || spirit.level() != level) return;

        ItemStack carrier = spirit.stack();
        Carried target = new Carried(carrier);
        if (target.identity().filter(state -> state.ownedBy(owner)).isEmpty()
                || SpiritCompanions.entity(owner, target).filter(spirit::equals).isEmpty()) return;

        FormulaContext formula = FormulaContext.of(owner).withCaster(spirit).withTarget(victim);
        int slots = SpiritModules.abilities(level, target).stream().map(Holder::value)
                .filter(ability -> ability.type() instanceof StorageAbility && ability.condition().test(spirit, formula))
                .mapToInt(ability -> ((StorageAbility) ability.type()).slots()).findFirst().orElse(0);
        if (slots == 0 || owner instanceof ServerPlayer player && !player.mayInteract(level, victim.blockPosition()))
            return;
        SpiritContext context = new SpiritContext(owner, target, "", Optional.of(victim));
        if (NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, CAPTURE_LOOT, Optional.of(victim.blockPosition()))).isCanceled())
            return;

        List<ItemStack> stored = new ArrayList<>(contents(carrier));
        while (stored.size() < slots) stored.add(ItemStack.EMPTY);
        List<ItemStack> captured = new ArrayList<>();
        Iterator<ItemEntity> drops = event.getDrops().iterator();
        while (drops.hasNext()) {
            ItemEntity drop = drops.next();
            ItemStack item = drop.getItem();
            if (item.isEmpty() || new Carried(item).identity().isPresent() || hasItems(item)
                    || !item.canFitInsideContainerItems() || drop.getTarget() != null && !owner.getUUID().equals(drop.getTarget()))
                continue;
            int accepted = insert(stored, slots, item);
            if (accepted == 0) continue;
            captured.add(item.copyWithCount(accepted));
            if (accepted == item.getCount()) drops.remove();
            else drop.setItem(item.copyWithCount(item.getCount() - accepted));
        }
        if (captured.isEmpty()) return;
        save(carrier, stored);
        try {
            TriggerPublishing.publish(LOOT_CAPTURED, owner, formula, signal -> signal.target(victim)
                    .position(victim.blockPosition()).item(carrier.copy()).damageSource(event.getSource())
                    .payload(TriggerPayload.ITEMS, List.copyOf(captured)));
        } catch (RuntimeException exception) {
            Psychic.LOGGER.warn("Failed to publish spirit loot capture", exception);
        }
    }

    public static boolean hasItems(ItemStack carrier) {
        return new Carried(carrier).storage(SpiritStorages.INVENTORY, SpiritStorages.Inventory.class)
                .map(storage -> storage.value().getSlots() > 0).orElse(false);
    }

    static void deliver(LivingEntity owner, ItemStack carrier) {
        List<ItemStack> stored = contents(carrier);
        if (stored.isEmpty() || !(owner.level() instanceof ServerLevel level)) return;
        List<ItemStack> remaining = new ArrayList<>(stored.size());
        int delivered = 0;
        if (owner instanceof ServerPlayer player) {
            try (Transaction transaction = Transaction.openRoot()) {
                PlayerInventoryWrapper inventory = PlayerInventoryWrapper.of(player);
                for (ItemStack stack : stored) {
                    if (stack.isEmpty()) continue;
                    int count = inventory.insert(ItemResource.of(stack), stack.getCount(), transaction);
                    delivered += count;
                    if (count < stack.getCount()) remaining.add(stack.copyWithCount(stack.getCount() - count));
                }
                if (delivered == 0) return;
                transaction.commit();
            }
            save(carrier, remaining);
            player.getInventory().setChanged();
            SpiritService.reply(player, new Carried(carrier), Component.translatable("psychic.reply.loot_delivered", delivered));
        } else {
            for (ItemStack stack : stored) {
                if (stack.isEmpty()) continue;
                ItemEntity drop = new ItemEntity(level, owner.getX(), owner.getY() + 0.2, owner.getZ(), stack.copy());
                drop.setDefaultPickUpDelay();
                if (level.addFreshEntity(drop)) delivered += stack.getCount();
                else remaining.add(stack);
            }
            if (delivered > 0) save(carrier, remaining);
        }
    }

    private static List<ItemStack> contents(ItemStack carrier) {
        return new Carried(carrier).storage(SpiritStorages.INVENTORY, SpiritStorages.Inventory.class)
                .map(SpiritStorages.Inventory::value).orElse(ItemContainerContents.EMPTY).allItemsCopyStream().toList();
    }

    private static void save(ItemStack carrier, List<ItemStack> contents) {
        Carried target = new Carried(carrier);
        if (contents.isEmpty()) target.clearStorage(SpiritStorages.INVENTORY);
        else
            target.storage(SpiritStorages.INVENTORY, new SpiritStorages.Inventory(ItemContainerContents.fromItems(contents)));
    }

    private static int insert(List<ItemStack> stored, int slots, ItemStack item) {
        int remaining = item.getCount();
        for (int slot = 0; slot < slots && remaining > 0; slot++) {
            ItemStack current = stored.get(slot);
            if (current.isEmpty() || !ItemStack.isSameItemSameComponents(current, item)) continue;
            int count = Math.min(remaining, item.getMaxStackSize() - current.getCount());
            if (count <= 0) continue;
            stored.set(slot, current.copyWithCount(current.getCount() + count));
            remaining -= count;
        }
        for (int slot = 0; slot < slots && remaining > 0; slot++) {
            if (!stored.get(slot).isEmpty()) continue;
            int count = Math.min(remaining, item.getMaxStackSize());
            stored.set(slot, item.copyWithCount(count));
            remaining -= count;
        }
        return item.getCount() - remaining;
    }
}
