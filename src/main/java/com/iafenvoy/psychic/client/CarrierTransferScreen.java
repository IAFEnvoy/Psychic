package com.iafenvoy.psychic.client;

import com.iafenvoy.psychic.menu.CarrierTransferMenu;
import com.iafenvoy.psychic.network.payload.CarrierTransferPreview;
import com.iafenvoy.psychic.registry.PsychicItems;
import com.iafenvoy.psychic.registry.PsychicMenus;
import com.iafenvoy.psychic.runtime.CarrierTransfer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import org.jspecify.annotations.NonNull;

import java.util.List;

@EventBusSubscriber(Dist.CLIENT)
public final class CarrierTransferScreen extends AbstractContainerScreen<CarrierTransferMenu> {
    private Button confirm;

    public CarrierTransferScreen(CarrierTransferMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 192, 224);
        this.titleLabelX = 14;
        this.titleLabelY = 8;
        this.inventoryLabelX = 16;
        this.inventoryLabelY = 131;
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(PsychicMenus.CARRIER_TRANSFER.get(), CarrierTransferScreen::new);
    }

    @Override
    protected void init() {
        super.init();
        this.confirm = this.addRenderableWidget(Button.builder(CarrierTransfer.message("confirm"), button -> {
            CarrierTransferPreview preview = this.menu.preview();
            if (preview.ready() && this.menu.getCarried().isEmpty() && this.minecraft.gameMode != null)
                this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, preview.revision());
        }).bounds(this.leftPos + 43, this.topPos + 107, 106, 20).build());
        this.confirm.active = false;
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.confirm.active = this.menu.preview().ready() && this.menu.getCarried().isEmpty();
        this.confirm.setMessage(CarrierTransfer.message(this.menu.getSlot(0).getItem().is(PsychicItems.SPIRIT_FRAGMENT.get())
                ? "confirm_recovery" : "confirm"));
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xffc6c6c6);
        graphics.outline(x, y, this.imageWidth, this.imageHeight, 0xff222222);
        graphics.fill(x + 1, y + 1, x + this.imageWidth - 1, y + 2, 0xffffffff);
        graphics.fill(x + 1, y + 2, x + 2, y + this.imageHeight - 1, 0xffffffff);
        this.menu.slots.forEach(slot -> {
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xff373737);
            graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xff8b8b8b);
            graphics.fill(sx, sy + 17, sx + 18, sy + 18, 0xffffffff);
            graphics.fill(sx + 17, sy, sx + 18, sy + 17, 0xffffffff);
        });
        super.extractContents(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected void extractLabels(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractLabels(graphics, mouseX, mouseY);
        this.label(graphics, "fragment_slot", 42);
        this.label(graphics, "target_slot", 96);
        this.label(graphics, "medium_slot", 150);
        graphics.fill(13, 59, 179, 103, 0xffeeeeee);
        CarrierTransferPreview preview = this.menu.preview();
        graphics.textWithWordWrap(this.font, preview.message(), 18, 64, 156, 0xff333333, false);
        List<Component> roles = preview.roles();
        if (roles.isEmpty()) return;
        graphics.text(this.font, this.font.substrByWidth(roles.getFirst(), 126).getString(), 18, 91, 0xff333333, false);
        if (roles.size() > 1) graphics.text(this.font, "+" + (roles.size() - 1), 152, 91, 0xff333333, false);
    }

    @Override
    protected void extractTooltip(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        List<Component> roles = this.menu.preview().roles();
        if (!roles.isEmpty() && this.menu.getCarried().isEmpty()
                && mouseX >= this.leftPos + 13 && mouseX < this.leftPos + 179
                && mouseY >= this.topPos + 86 && mouseY < this.topPos + 103)
            graphics.setComponentTooltipForNextFrame(this.font, roles, mouseX, mouseY);
    }

    private void label(GuiGraphicsExtractor graphics, String key, int centre) {
        Component label = CarrierTransfer.message(key);
        graphics.text(this.font, label, centre - this.font.width(label) / 2, 25, 0xff404040, false);
    }
}
