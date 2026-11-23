package com.iafenvoy.psychic.network;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import com.iafenvoy.psychic.spirit.SpiritService;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;

@EventBusSubscriber(modid = Psychic.MOD_ID)
public final class SpiritGrowthNetwork {
    private static final Map<ServerPlayer, Update> LAST = new WeakHashMap<>();
    private static final Update EMPTY = new Update(Optional.empty(), List.of());

    private SpiritGrowthNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Update.TYPE, Update.CODEC);
    }

    public static void sync(ServerPlayer player) {
        if (!NetworkRegistry.hasChannel(player.connection, Update.TYPE.id())) return;
        Update update = player.isAlive() && !player.isSpectator() ? snapshot(player) : EMPTY;
        if (!update.equals(LAST.getOrDefault(player, EMPTY))) {
            LAST.put(player, update);
            PacketDistributor.sendToPlayer(player, update);
        }
    }

    private static Update snapshot(ServerPlayer player) {
        List<SpiritTarget> targets = SpiritService.nearby(player);
        Optional<SpiritTarget> selected = PsychicCommands.selected(player, targets);
        Optional<UUID> id = selected.flatMap(SpiritTarget::state).map(SpiritState::id);
        List<Entry> entries = targets.stream().filter(target -> target instanceof SpiritTarget.Carried || selected.filter(target::equals).isPresent())
                .map(target -> entry(player, target)).filter(Objects::nonNull).limit(64).toList();
        return new Update(id, entries);
    }

    private static @Nullable Entry entry(ServerPlayer player, SpiritTarget target) {
        SpiritProgression.View view = SpiritProgression.view(player.level(), target);
        return view == null ? null : new Entry(target.state().orElseThrow().id(), SpiritService.name(target),
                view.rank(), view.mana(), view.capacity(), view.experience(), view.next());
    }

    public record Entry(UUID id, Component name, int rank, int mana, int capacity, long experience, long next) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Entry::id,
                ComponentSerialization.STREAM_CODEC, Entry::name,
                ByteBufCodecs.VAR_INT, Entry::rank,
                ByteBufCodecs.VAR_INT, Entry::mana,
                ByteBufCodecs.VAR_INT, Entry::capacity,
                ByteBufCodecs.VAR_LONG, Entry::experience,
                ByteBufCodecs.VAR_LONG, Entry::next, Entry::new);

        public Component details() {
            return new SpiritProgression.View(this.rank, this.mana, this.capacity, this.experience, this.next).status();
        }
    }

    public record Update(Optional<UUID> selected, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(Psychic.id("spirit_growth"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Update::selected,
                Entry.CODEC.apply(ByteBufCodecs.list(64)), Update::entries, Update::new);

        @Override
        public @NonNull Type<Update> type() {
            return TYPE;
        }
    }
}
