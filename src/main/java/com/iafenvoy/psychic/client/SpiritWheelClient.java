package com.iafenvoy.psychic.client;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.network.payload.SpiritWheelS2CPayload;
import com.iafenvoy.psychic.runtime.SpiritWheel;
import com.iafenvoy.saturn.api.wheel.WheelDefinition;
import com.iafenvoy.saturn.api.wheel.WheelEntryKind;
import com.iafenvoy.saturn.api.wheel.WheelMenuEntry;
import com.iafenvoy.saturn.api.wheel.WheelMode;
import com.iafenvoy.saturn.data.IconReference;
import com.iafenvoy.saturn.runtime.keybind.KeyMappingHolder;
import com.iafenvoy.saturn.runtime.wheel.WheelDefinitions;
import com.iafenvoy.saturn.screen.wheel.WheelMenuContent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

import java.util.List;
import java.util.Optional;

@EventBusSubscriber(Dist.CLIENT)
public final class SpiritWheelClient {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Psychic.id("controls"));
    private static final KeyMapping OPEN = new KeyMapping("key.psychic.companion_wheel",
            InputConstants.Type.KEYSYM, InputConstants.KEY_G, CATEGORY);
    private static List<WheelMenuEntry> entries = List.of();

    private SpiritWheelClient() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(OPEN);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        WheelMenuContent.register(SpiritWheel.SOURCE, (player, source) -> entries);
        WheelDefinitions.register(new WheelDefinition(Psychic.id("companion"), List.of(SpiritWheel.SOURCE.id()), WheelMode.TRIGGER, false, KeyMappingHolder.standalone(OPEN), null));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        entries = List.of();
    }

    public static void update(SpiritWheelS2CPayload update) {
        entries = update.entries().stream().<WheelMenuEntry>map(Entry::new).toList();
    }

    private record Entry(SpiritWheelS2CPayload.Entry data) implements WheelMenuEntry {
        @Override
        public WheelEntryKind kind() {
            return SpiritWheel.KIND;
        }

        @Override
        public Identifier id() {
            return this.data.id();
        }

        @Override
        public Component title() {
            return this.data.title();
        }

        @Override
        public Optional<IconReference> icon() {
            return this.data.icon();
        }

        @Override
        public long cooldownTicks(Player player) {
            return Math.max(0L, this.data.cooldownEnd() - player.level().getGameTime());
        }

        @Override
        public long cooldownLength(Player player) {
            return this.data.cooldownLength();
        }

        @Override
        public boolean usable(Player player) {
            return this.data.unavailable().isEmpty() && this.cooldownTicks(player) == 0;
        }

        @Override
        public List<Component> tooltip(Player player) {
            return this.data.unavailable().map(reason -> List.of(this.title(), reason)).orElseGet(() -> WheelMenuEntry.super.tooltip(player));
        }
    }
}
