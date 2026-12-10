package com.iafenvoy.psychic.data;

import com.iafenvoy.assistant.routing.DirectiveContract;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.saturn.data.IconReference;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public record SpiritBehavior(List<String> commands, Map<String, List<String>> examples,
                             Optional<Identifier> trigger, boolean arguments, SpiritAction action, TaskPolicy policy,
                             Optional<String> toolDescription, Optional<DirectiveContract> routing,
                             Optional<Wheel> wheel) {
    public static final Codec<SpiritBehavior> CODEC = RecordCodecBuilder.create(i -> i.group(
            MiscCodecs.NOT_BLANK_STRING.listOf().optionalFieldOf("commands", List.of()).forGetter(SpiritBehavior::commands),
            Codec.unboundedMap(Codec.STRING, MiscCodecs.NOT_BLANK_STRING.listOf()).optionalFieldOf("examples", Map.of()).forGetter(SpiritBehavior::examples),
            Identifier.CODEC.optionalFieldOf("trigger").forGetter(SpiritBehavior::trigger),
            Codec.BOOL.optionalFieldOf("arguments", false).forGetter(SpiritBehavior::arguments),
            SpiritAction.CODEC.fieldOf("action").forGetter(SpiritBehavior::action),
            TaskPolicy.CODEC.forGetter(SpiritBehavior::policy),
            MiscCodecs.NOT_BLANK_STRING.optionalFieldOf("tool_description").forGetter(SpiritBehavior::toolDescription),
            DirectiveContract.CODEC.optionalFieldOf("routing").forGetter(SpiritBehavior::routing),
            Wheel.CODEC.optionalFieldOf("wheel").forGetter(SpiritBehavior::wheel)
    ).apply(i, SpiritBehavior::new));

    public boolean callable() {
        return this.kind() == TaskPolicy.Kind.ACTIVE || this.kind() == TaskPolicy.Kind.INSTANT;
    }

    public boolean onWheel() {
        return this.wheel.isPresent() && this.callable() && this.acceptsArguments("");
    }

    public record Wheel(String title, int order, Optional<IconReference> icon) {
        public static final Codec<Wheel> CODEC = RecordCodecBuilder.create(i -> i.group(
                MiscCodecs.NOT_BLANK_STRING.fieldOf("title").forGetter(Wheel::title),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Wheel::order),
                IconReference.CODEC.optionalFieldOf("icon").forGetter(Wheel::icon)
        ).apply(i, Wheel::new));
    }

    public boolean acceptsArguments(String text) {
        return this.resolveArguments(MaterialWords.defaults(), text).isPresent();
    }

    public Optional<String> resolveArguments(MaterialWords words, String text) {
        if (text.length() > 256) return Optional.empty();
        if (this.arguments) return this.action.resolveArguments(words, text);
        return text.isEmpty() ? Optional.of(text) : Optional.empty();
    }

    public TaskPolicy.Kind kind() {
        return this.policy.type();
    }

    public boolean supports(TaskPolicy.Target target) {
        return this.action.targets().contains(target) && this.action.kinds().contains(this.kind())
                && (this.policy.targetTypes().isEmpty() || this.policy.targetTypes().contains(target));
    }
}
