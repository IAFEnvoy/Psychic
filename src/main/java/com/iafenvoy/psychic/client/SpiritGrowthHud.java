package com.iafenvoy.psychic.client;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.network.SpiritGrowthNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;
import java.util.Optional;

@EventBusSubscriber(Dist.CLIENT)
public final class SpiritGrowthHud {
    private static final SpiritGrowthNetwork.Update EMPTY = new SpiritGrowthNetwork.Update(Optional.empty(), List.of());
    private static SpiritGrowthNetwork.Update state = EMPTY;

    private SpiritGrowthHud() {
    }

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(SpiritGrowthNetwork.Update.TYPE, (update, context) -> context.enqueueWork(() -> {
            if (Minecraft.getInstance().getConnection() == context.listener()) state = update;
        }));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = EMPTY;
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || state.selected().isEmpty()) return;
        SpiritGrowthNetwork.Entry entry = state.entries().stream().filter(candidate -> candidate.id().equals(state.selected().get())).findFirst().orElse(null);
        if (entry == null || entry.capacity() <= 0) return;
        GuiGraphicsExtractor graphics = event.getGuiGraphics();
        int center = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() - 58;
        int width = 100;
        int x = center - width / 2;
        int fill = (int) Math.round(width * (double) entry.mana() / entry.capacity());
        Component title = Component.translatable("psychic.growth.hud", entry.name(), entry.rank());
        graphics.text(minecraft.font, title, center - minecraft.font.width(title) / 2, y - 10, 0xFFE3F2FF);
        graphics.fill(x - 1, y - 1, x + width + 1, y + 6, 0xDB111926);
        graphics.fill(x, y, x + width, y + 5, 0xFF273D58);
        if (fill > 0) graphics.fill(x, y, x + fill, y + 5, 0xFF4BA9F4);
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        SpiritTarget.Carried target = new SpiritTarget.Carried(stack);
        SpiritIdentity spirit = target.data().get(SpiritStorages.IDENTITY, SpiritStorages.Identity.class)
                .map(SpiritStorages.Identity::value).orElse(null);
        if (spirit == null) return;

        Component label = spirit.names().primary()
                .map(name -> Component.translatable("psychic.tooltip.awakened_named", Component.literal(name)))
                .orElseGet(() -> Component.translatable("psychic.tooltip.awakened"))
                .withStyle(ChatFormatting.AQUA);
        List<Component> lines = event.getToolTip();
        lines.add(Math.min(1, lines.size()), label);

        for (SpiritGrowthNetwork.Entry entry : state.entries()) {
            if (!entry.id().equals(spirit.id())) continue;
            lines.add(entry.details());
            break;
        }
    }
}
