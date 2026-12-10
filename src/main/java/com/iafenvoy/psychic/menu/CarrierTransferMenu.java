package com.iafenvoy.psychic.menu;

import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.data.RecoveryToken;
import com.iafenvoy.psychic.network.payload.CarrierTransferPreview;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.registry.PsychicItems;
import com.iafenvoy.psychic.registry.PsychicMenus;
import com.iafenvoy.psychic.runtime.CarrierTransfer;
import com.iafenvoy.psychic.runtime.CarrierTransfer.Check;
import com.iafenvoy.psychic.runtime.CarrierTransfer.Prepared;
import com.iafenvoy.psychic.runtime.SpiritService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.stream.Stream;

public final class CarrierTransferMenu extends AbstractContainerMenu {
    private static final int SOURCE = 0, TARGET = 1, MEDIUM = 2, INPUTS = 3;
    private final SimpleContainer inputs = new SimpleContainer(INPUTS);
    private final Player owner;
    private List<ItemStack> previewInputs = List.of(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
    private @Nullable Check checked;
    private CarrierTransferPreview preview;
    private boolean confirming;

    public CarrierTransferMenu(int containerId, Inventory inventory) {
        super(PsychicMenus.CARRIER_TRANSFER.get(), containerId);
        this.owner = inventory.player;
        this.preview = new CarrierTransferPreview(containerId, 0, false, CarrierTransfer.message("missing_source"), List.of());

        this.addSlot(new Slot(this.inputs, SOURCE, 34, 37) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        this.addSlot(new Slot(this.inputs, TARGET, 88, 37) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        this.addSlot(new Slot(this.inputs, MEDIUM, 142, 37));
        this.addStandardInventorySlots(inventory, 16, 143);
    }

    public static int open(ServerPlayer player) {
        return open(player, "title");
    }

    public static int openRecovery(ServerPlayer player) {
        return open(player, "recovery_title");
    }

    private static int open(ServerPlayer player, String title) {
        if (!player.isAlive() || player.isSpectator()
                || !NetworkRegistry.hasChannel(player.connection, CarrierTransferPreview.TYPE.id())) {
            player.sendSystemMessage(CarrierTransfer.message("access"));
            return 0;
        }
        return player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new CarrierTransferMenu(id, inventory),
                CarrierTransfer.message(title))).isPresent() ? 1 : 0;
    }

    public CarrierTransferPreview preview() {
        return this.preview;
    }

    public List<ItemStack> copyUnreturnedInputs() {
        return Stream.of(this.inputs.getItem(SOURCE), this.inputs.getItem(TARGET),
                        this.inputs.getItem(MEDIUM), this.getCarried()).filter(stack -> !stack.isEmpty())
                .map(ItemStack::copy).toList();
    }

    public void acceptPreview(CarrierTransferPreview update) {
        if (this.owner.level().isClientSide() && this.containerId == update.container()
                && update.revision() > this.preview.revision()) this.preview = update;
    }

    @Override
    public boolean stillValid(@NonNull Player player) {
        return player == this.owner && player.isAlive() && !player.isRemoved() && !player.isSpectator();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (this.owner instanceof ServerPlayer player && player.containerMenu == this) this.refresh(player);
    }

    private void refresh(ServerPlayer player) {
        ItemStack source = this.inputs.getItem(SOURCE);
        ItemStack target = this.inputs.getItem(TARGET);
        ItemStack medium = this.inputs.getItem(MEDIUM);
        Check next = CarrierTransfer.check(player, source, target, medium);
        boolean sameInputs = this.inputsMatchPreview();
        if (sameInputs && this.checked != null && this.checked.message().equals(next.message())
                && this.checked.roles().equals(next.roles()) && samePlan(this.checked.prepared(), next.prepared()))
            return;
        this.previewInputs = List.of(source.copy(), target.copy(), medium.copy());
        this.checked = next;
        this.preview = new CarrierTransferPreview(this.containerId, this.preview.revision() + 1,
                next.prepared() != null, next.message(), next.roles());
        PacketDistributor.sendToPlayer(player, this.preview);
    }

    private boolean inputsMatchPreview() {
        for (int slot = 0; slot < INPUTS; slot++)
            if (!ItemStack.matches(this.inputs.getItem(slot), this.previewInputs.get(slot))) return false;
        return true;
    }

    private static boolean samePlan(@Nullable Prepared first, @Nullable Prepared second) {
        return first == null || second == null ? first == second : first.samePlan(second);
    }

    @Override
    public boolean clickMenuButton(@NonNull Player owner, int revision) {
        if (!(owner instanceof ServerPlayer player) || player.containerMenu != this || !this.stillValid(player)
                || this.confirming || !this.getCarried().isEmpty()) return false;
        this.refresh(player);
        if (revision != this.preview.revision() || this.checked == null || this.checked.prepared() == null)
            return false;
        this.confirming = true;
        try {
            return this.confirm(player, this.checked.prepared());
        } finally {
            this.confirming = false;
        }
    }

    private boolean confirm(ServerPlayer player, Prepared reviewed) {
        ItemStack source = this.inputs.getItem(SOURCE);
        ItemStack target = this.inputs.getItem(TARGET);
        ItemStack medium = this.inputs.getItem(MEDIUM);
        // Extensions receive a fresh staged replacement. A veto cannot alter this revision's preview.
        Prepared prepared = CarrierTransfer.check(player, source, target, medium).prepared();
        if (prepared == null || !reviewed.samePlan(prepared)) return false;
        Component denial = CarrierTransfer.approve(player, source, target, prepared);
        if (denial != null) {
            player.sendSystemMessage(denial);
            return false;
        }
        if (player.containerMenu != this || !this.getCarried().isEmpty() || !this.inputsMatchPreview()
                || !samePlan(reviewed, CarrierTransfer.check(player, source, target, medium).prepared())) return false;

        RecoveryToken proof = prepared.recovery();
        if (proof != null) {
            int slot = player.getInventory().getFreeSlot();
            if (slot < 0) return false;
            this.inputs.setItem(SOURCE, ItemStack.EMPTY);
            this.inputs.setItem(TARGET, ItemStack.EMPTY);
            player.getInventory().setItem(slot, prepared.replacement().stack());
            player.getInventory().setChanged();
            CarrierRecoveryData.of(player).consume(proof);
        } else {
            ItemStack oldCarrier = source.copy();
            oldCarrier.remove(PsychicDataComponents.SPIRIT_DATA);
            this.inputs.setItem(SOURCE, oldCarrier);
            this.inputs.setItem(TARGET, prepared.replacement().stack());
        }
        this.inputs.setItem(MEDIUM, medium.copyWithCount(medium.getCount() - prepared.mediumCount()));
        CarrierTransfer.committed(player.level(), prepared);
        player.closeContainer();
        SpiritService.reply(player, prepared.replacement(), CarrierTransfer.message(proof == null ? "success" : "recovered"));
        return true;
    }

    @Override
    public @NonNull ItemStack quickMoveStack(@NonNull Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < INPUTS) {
            if (!this.moveItemStackTo(stack, INPUTS, this.slots.size(), true)) return ItemStack.EMPTY;
        } else {
            int destination = stack.has(PsychicDataComponents.SPIRIT_DATA) || stack.is(PsychicItems.SPIRIT_FRAGMENT.get()) ? SOURCE
                    : stack.getMaxStackSize() == 1 ? TARGET : MEDIUM;
            if (!this.moveItemStackTo(stack, destination, destination + 1, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public void removed(@NonNull Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer) this.clearContainer(player, this.inputs);
    }
}
