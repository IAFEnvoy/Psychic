package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.ability.BlockInteractionAbility;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.psychic.runtime.SpiritBlockInteraction;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record BlockInteractionAction(Mode mode) implements SpiritAction {
    public static final MapCodec<BlockInteractionAction> CODEC = StringRepresentable.fromEnum(Mode::values)
            .optionalFieldOf("mode", Mode.PRESS).xmap(BlockInteractionAction::new, BlockInteractionAction::mode);
    private static final Pattern DURATION = Pattern.compile("([0-9]{1,3}) *(t|ticks?|s|seconds?|刻|秒)?");

    @Override
    public MapCodec<BlockInteractionAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.FIXED);
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(this.mode == Mode.HOLD ? TaskPolicy.Kind.ACTIVE : TaskPolicy.Kind.INSTANT);
    }

    @Override
    public boolean compactCommand() {
        return this.mode == Mode.HOLD;
    }

    @Override
    public boolean parsesArguments(String arguments) {
        return this.mode == Mode.HOLD ? ticks(arguments) >= 0 : arguments.isBlank();
    }

    @Override
    public Optional<String> resolveArguments(MaterialWords words, String arguments) {
        if (this.mode != Mode.HOLD) return SpiritAction.super.resolveArguments(words, arguments);
        int ticks = ticks(arguments);
        return ticks < 0 ? Optional.empty() : Optional.of(ticks == 0 ? "" : ticks + "t");
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return switch (this.mode) {
            case PRESS -> SpiritBlockInteraction.press(context);
            case HOLD -> SpiritBlockInteraction.hold(context, ticks(context.arguments()));
            case RELEASE -> SpiritBlockInteraction.release(context);
        };
    }

    private static int ticks(String arguments) {
        if (arguments.isBlank()) return 0;
        Matcher matcher = DURATION.matcher(MaterialWords.normalize(arguments));
        if (!matcher.matches()) return -1;
        int amount = Integer.parseInt(matcher.group(1));
        String unit = matcher.group(2);
        int ticks = unit == null || unit.startsWith("s") || unit.equals("秒") ? 20 * amount : amount;
        return ticks > 0 && ticks <= BlockInteractionAbility.MAX_HOLD_TICKS ? ticks : -1;
    }

    public enum Mode implements StringRepresentable {
        PRESS, HOLD, RELEASE;

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
