package com.iafenvoy.psychic.data.material;

import com.iafenvoy.assistant.text.TextAnnotationProcessor;
import com.iafenvoy.assistant.text.TextAnnotationProcessors;
import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.assistant.text.TextAnnotator;
import com.iafenvoy.psychic.network.payload.SpiritCallC2SPayload;
import com.iafenvoy.psychic.network.payload.StructureReferencesS2CPayload;
import com.iafenvoy.psychic.runtime.MaterialWords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.locale.Language;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientResourceLoadFinishedEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

@EventBusSubscriber(Dist.CLIENT)
public enum MaterialAnnotationProcessor implements TextAnnotationProcessor {
    INSTANCE;
    private static @Nullable ClientPacketListener connection;
    private static @Nullable StructureReferencesS2CPayload syncedStructures;
    private static @Nullable Preprocessing preprocessing;
    private static long requestId;

    @Override
    public TextAnnotations annotate(Input input) {
        if (!input.scope().equals(SpiritCallC2SPayload.TYPE.id())) return TextAnnotations.EMPTY;
        Preprocessing index = preprocessing(input.locale());
        return index.annotator().annotate(input.text(), index.words()::quantityMentions);
    }

    public static void syncStructures(ClientPacketListener listener, StructureReferencesS2CPayload structures) {
        useConnection(listener);
        syncedStructures = structures;
        preprocessing = null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chat(ClientChatEvent event) {
        String text = event.getMessage();
        if (!SpiritCallC2SPayload.isCall(text)) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener listener = minecraft.getConnection();
        if (listener == null) return;
        event.setCanceled(true);
        if (text.length() > TextAnnotations.MAX_TEXT_LENGTH || text.substring(1).isBlank()) return;
        useConnection(listener);
        TextAnnotations annotations = TextAnnotationProcessors.annotate(new TextAnnotationProcessor.Input(SpiritCallC2SPayload.TYPE.id(), text, minecraft.getLanguageManager().getSelected()));
        listener.send(new SpiritCallC2SPayload(++requestId, text, annotations));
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
        syncedStructures = null;
        preprocessing = null;
        requestId = 0;
    }

    private static Preprocessing preprocessing(String locale) {
        Language language = Language.getInstance();
        if (preprocessing != null && preprocessing.language() == language && preprocessing.locale().equals(locale))
            return preprocessing;
        MaterialWords words = MaterialWords.forLanguage(locale, MaterialLanguageReloader.INSTANCE.entries());
        List<TextAnnotator.Name> names = words.aliasNames();
        ClientPacketListener listener = connection;
        SpiritCallRegistries.collect(names, listener == null ? RegistryAccess.EMPTY : listener.registryAccess(), language,
                listener == null ? Set.of() : listener.levels(),
                syncedStructures == null ? List.of() : syncedStructures.structures(),
                syncedStructures == null ? List.of() : syncedStructures.structureTags());
        return preprocessing = new Preprocessing(language, locale, words, new TextAnnotator(names));
    }

    private record Preprocessing(Language language, String locale, MaterialWords words, TextAnnotator annotator) {
    }
}
