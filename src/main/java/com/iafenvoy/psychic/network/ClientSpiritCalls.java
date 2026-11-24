package com.iafenvoy.psychic.network;

import com.iafenvoy.assistant.client.RegistryTextNames;
import com.iafenvoy.assistant.registry.AssistantResourceKeys;
import com.iafenvoy.assistant.text.TextAnnotationProcessor;
import com.iafenvoy.assistant.text.TextAnnotationProcessors;
import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.assistant.text.TextAnnotator;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.network.SpiritCallNetwork.Words;
import com.iafenvoy.psychic.spirit.MaterialWords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientResourceLoadFinishedEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;

@EventBusSubscriber(modid = Psychic.MOD_ID, value = Dist.CLIENT)
public final class ClientSpiritCalls {
    private static @Nullable ClientPacketListener connection;
    private static @Nullable Words syncedWords;
    private static @Nullable Preprocessing preprocessing;
    private static long requestId;

    private ClientSpiritCalls() {
    }

    @SubscribeEvent
    public static void registerProcessors(RegisterEvent event) {
        event.register(AssistantResourceKeys.ANNOTATION_PROCESSOR, entries ->
                entries.register(Psychic.id("materials"), input -> {
                    if (!input.scope().equals(SpiritCallNetwork.Request.TYPE.id())) return TextAnnotations.EMPTY;
                    Preprocessing index = preprocessing(input.locale());
                    return index.annotator().annotate(input.text(), index.words()::quantityMentions);
                }));
    }

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(SpiritCallNetwork.Words.TYPE, (words, context) -> context.enqueueWork(() -> {
            if (!(context.listener() instanceof ClientPacketListener listener)) return;
            useConnection(listener);
            syncedWords = words;
            preprocessing = null;
        }));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chat(ClientChatEvent event) {
        String text = event.getMessage();
        if (!SpiritCallNetwork.isCall(text)) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener listener = minecraft.getConnection();
        if (listener == null || !NetworkRegistry.hasChannel(listener, SpiritCallNetwork.Request.TYPE.id())) return;
        event.setCanceled(true);
        if (text.length() > TextAnnotations.MAX_TEXT_LENGTH || text.substring(1).isBlank()) return;
        useConnection(listener);
        TextAnnotations annotations = TextAnnotationProcessors.annotate(new TextAnnotationProcessor.Input(
                SpiritCallNetwork.Request.TYPE.id(), text, minecraft.getLanguageManager().getSelected()));
        listener.send(new SpiritCallNetwork.Request(++requestId, text, annotations));
    }

    @SubscribeEvent
    public static void reloaded(ClientResourceLoadFinishedEvent event) {
        preprocessing = null;
    }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent.ClientPacketReceived event) {
        preprocessing = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        useConnection(null);
    }

    private static void useConnection(@Nullable ClientPacketListener listener) {
        if (connection == listener) return;
        connection = listener;
        syncedWords = null;
        preprocessing = null;
        requestId = 0;
    }

    private static Preprocessing preprocessing(String locale) {
        Language language = Language.getInstance();
        if (preprocessing != null && preprocessing.language() == language) return preprocessing;
        MaterialWords words = syncedWords == null ? MaterialWords.defaults()
                : MaterialWords.forLanguage(locale, syncedWords.entries());
        List<TextAnnotator.Name> names = words.aliasNames();
        names.addAll(RegistryTextNames.collect(BuiltInRegistries.ITEM, language, item -> true, Item::getDescriptionId));
        names.addAll(RegistryTextNames.collect(BuiltInRegistries.BLOCK, language, block -> block instanceof EntityBlock, Block::getDescriptionId));
        names.addAll(RegistryTextNames.collectTags(BuiltInRegistries.ITEM, language));
        names.addAll(RegistryTextNames.collectTags(BuiltInRegistries.BLOCK, language));
        return preprocessing = new Preprocessing(language, words, new TextAnnotator(names));
    }

    private record Preprocessing(Language language, MaterialWords words, TextAnnotator annotator) {
    }
}
