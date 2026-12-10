package com.iafenvoy.psychic.data;

import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Optional;

public record SpiritAchievement(String title, String description, Criterion criterion,
                                Optional<EntityAction> entityAction, Optional<BiEntityAction> biEntityAction) {
    public static final Codec<SpiritAchievement> CODEC = RecordCodecBuilder.create(i -> i.group(
            MiscCodecs.NOT_BLANK_STRING.fieldOf("title").forGetter(SpiritAchievement::title),
            MiscCodecs.NOT_BLANK_STRING.fieldOf("description").forGetter(SpiritAchievement::description),
            Criterion.CODEC.fieldOf("criterion").forGetter(SpiritAchievement::criterion),
            EntityAction.CODEC.optionalFieldOf("entity_action").forGetter(SpiritAchievement::entityAction),
            BiEntityAction.CODEC.optionalFieldOf("bi_entity_action").forGetter(SpiritAchievement::biEntityAction)
    ).apply(i, SpiritAchievement::new));

    public sealed interface Criterion {
        Codec<Criterion> CODEC = StringRepresentable.fromEnum(Type::values).dispatch("type", criterion -> switch (criterion) {
            case TaskResult ignored -> Type.TASK_RESULT;
            case Level ignored -> Type.LEVEL;
            case Event ignored -> Type.EVENT;
        }, type -> switch (type) {
            case TASK_RESULT -> TaskResult.CODEC;
            case LEVEL -> Level.CODEC;
            case EVENT -> Event.CODEC;
        });
    }

    private enum Type implements StringRepresentable {
        TASK_RESULT("psychic:task_result"), LEVEL("psychic:level"), EVENT("psychic:event");

        private final String id;

        Type(String id) {
            this.id = id;
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.id;
        }
    }

    public record TaskResult(Identifier behavior, Identifier result, int count) implements Criterion {
        public static final MapCodec<TaskResult> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("behavior").forGetter(TaskResult::behavior),
                Identifier.CODEC.fieldOf("result").forGetter(TaskResult::result),
                Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("count", 1).forGetter(TaskResult::count)
        ).apply(i, TaskResult::new));
    }

    public record Level(int level) implements Criterion {
        public static final MapCodec<Level> CODEC = Codec.intRange(1, Integer.MAX_VALUE).fieldOf("level")
                .xmap(Level::new, Level::level);
    }

    public record Event(Identifier event, int count) implements Criterion {
        public static final MapCodec<Event> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("event").forGetter(Event::event),
                Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("count", 1).forGetter(Event::count)
        ).apply(i, Event::new));
    }
}
