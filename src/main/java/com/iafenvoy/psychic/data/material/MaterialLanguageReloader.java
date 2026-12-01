package com.iafenvoy.psychic.data.material;

import com.iafenvoy.psychic.Psychic;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import org.jspecify.annotations.NonNull;

import java.util.Map;

@EventBusSubscriber(Dist.CLIENT)
public final class MaterialLanguageReloader extends SimpleJsonResourceReloadListener<MaterialLanguage> {
    public static final MaterialLanguageReloader INSTANCE = new MaterialLanguageReloader();
    private Map<Identifier, MaterialLanguage> entries = Map.of();

    private MaterialLanguageReloader() {
        super(MaterialLanguage.CODEC, FileToIdConverter.json("psychic/material_language"));
    }

    @Override
    protected void apply(@NonNull Map<Identifier, MaterialLanguage> prepared, @NonNull ResourceManager manager, @NonNull ProfilerFiller profiler) {
        this.entries = Map.copyOf(prepared);
    }

    public Map<Identifier, MaterialLanguage> entries() {
        return this.entries;
    }

    @SubscribeEvent
    public static void resources(AddClientReloadListenersEvent event) {
        event.addListener(Psychic.id("material_language"), MaterialLanguageReloader.INSTANCE);
    }
}
