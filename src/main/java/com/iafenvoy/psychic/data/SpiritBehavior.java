package com.iafenvoy.psychic.data;

import com.iafenvoy.assistant.routing.DirectiveContract;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.spirit.MaterialWords;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public record SpiritBehavior(List<String> commands, Map<String, List<String>> examples,
                             Optional<Identifier> trigger, boolean arguments, SpiritAction action, TaskPolicy policy,
                             Optional<String> toolDescription, Optional<DirectiveContract> routing) {
    public static final Codec<SpiritBehavior> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MiscCodecs.NOT_BLANK_STRING.listOf().optionalFieldOf("commands", List.of()).forGetter(SpiritBehavior::commands),
            Codec.unboundedMap(Codec.STRING, MiscCodecs.NOT_BLANK_STRING.listOf()).optionalFieldOf("examples", Map.of()).forGetter(SpiritBehavior::examples),
            Identifier.CODEC.optionalFieldOf("trigger").forGetter(SpiritBehavior::trigger),
            Codec.BOOL.optionalFieldOf("arguments", false).forGetter(SpiritBehavior::arguments),
            SpiritAction.CODEC.fieldOf("action").forGetter(SpiritBehavior::action),
            TaskPolicy.CODEC.forGetter(SpiritBehavior::policy),
            MiscCodecs.NOT_BLANK_STRING.optionalFieldOf("tool_description").forGetter(SpiritBehavior::toolDescription),
            DirectiveContract.CODEC.optionalFieldOf("routing").forGetter(SpiritBehavior::routing)
    ).apply(instance, SpiritBehavior::new));

    public boolean callable() {
        return this.kind() == TaskPolicy.Kind.ACTIVE || this.kind() == TaskPolicy.Kind.INSTANT;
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
