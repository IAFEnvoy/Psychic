package com.iafenvoy.psychic.registry;

import com.iafenvoy.assistant.registry.AssistantResourceKeys;
import com.iafenvoy.assistant.text.TextAnnotationProcessor;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.material.MaterialAnnotationProcessor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicAnnotationProcessors {
    public static final DeferredRegister<TextAnnotationProcessor> REGISTRY = DeferredRegister.create(AssistantResourceKeys.ANNOTATION_PROCESSOR, Psychic.MOD_ID);

    public static final DeferredHolder<TextAnnotationProcessor, TextAnnotationProcessor> MATERIALS = REGISTRY.register("materials", () -> MaterialAnnotationProcessor.INSTANCE);
}
