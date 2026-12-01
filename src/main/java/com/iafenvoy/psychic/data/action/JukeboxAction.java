package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.ability.JukeboxAbility;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Set;

public record JukeboxAction(Holder<Ability> ability, Mode mode) implements SpiritAction {
    private static final Identifier PLAYBACK = Psychic.id("jukebox_playback");
    public static final MapCodec<JukeboxAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Ability.CODEC.fieldOf("ability").forGetter(JukeboxAction::ability),
            StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(JukeboxAction::mode)
    ).apply(i, JukeboxAction::new));

    @Override
    public MapCodec<JukeboxAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.FIXED);
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.INSTANT);
    }

    @Override
    public boolean supports(SpiritTarget target) {
        return target instanceof SpiritTarget.Fixed(BlockEntity block) && block instanceof JukeboxBlockEntity;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block))
                || !(block instanceof JukeboxBlockEntity jukebox)
                || !(this.ability.value().type() instanceof JukeboxAbility))
            return SpiritReplies.error("psychic.reply.unsupported");
        ServerLevel level = context.level();
        BlockPos pos = jukebox.getBlockPos();
        if (!AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, PLAYBACK, pos)
                || level.getBlockEntity(pos) != jukebox) return SpiritReplies.error("psychic.reply.access");
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        return switch (this.mode) {
            case STATUS -> player.getSong() == null
                    ? SpiritReplies.ok("psychic.ability.jukebox.stopped")
                    : SpiritReplies.ok("psychic.ability.jukebox.playing", player.getSong().description());
            case PLAY -> JukeboxSong.fromStack(jukebox.getTheItem()).map(song -> {
                player.play(level, song);
                return SpiritReplies.ok("psychic.ability.jukebox.playing", song.value().description());
            }).orElseGet(() -> SpiritReplies.error("psychic.ability.jukebox.empty"));
            case STOP -> {
                player.stop(level, jukebox.getBlockState());
                yield SpiritReplies.ok("psychic.ability.jukebox.stopped");
            }
            case EJECT -> {
                if (jukebox.getTheItem().isEmpty()) yield SpiritReplies.error("psychic.ability.jukebox.empty");
                jukebox.popOutTheItem();
                yield SpiritReplies.ok("psychic.ability.jukebox.ejected");
            }
        };
    }

    public enum Mode implements StringRepresentable {
        STATUS, PLAY, STOP, EJECT;

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
