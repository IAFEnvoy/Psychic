package com.iafenvoy.psychic.client.render;

import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.NonNull;

import java.util.Map;

public final class SpiritRenderProfiles extends SimpleJsonResourceReloadListener<SpiritRenderProfile> {
    static final SpiritRenderProfiles INSTANCE = new SpiritRenderProfiles();
    private Map<Identifier, SpiritRenderProfile> profiles = Map.of();

    private SpiritRenderProfiles() {
        super(SpiritRenderProfile.CODEC, FileToIdConverter.json("psychic/spirit_render"));
    }

    @Override
    protected void apply(@NonNull Map<Identifier, SpiritRenderProfile> prepared, @NonNull ResourceManager manager, @NonNull ProfilerFiller profiler) {
        this.profiles = Map.copyOf(prepared);
    }

    public SpiritRenderProfile get(Identifier id) {
        return this.profiles.getOrDefault(id, SpiritRenderProfile.DEFAULT);
    }
}
