package com.iafenvoy.psychic.event;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.network.payload.SpiritGrowthS2CPayload;
import com.iafenvoy.psychic.network.payload.SpiritGrowthS2CPayload.Entry;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.psychic.runtime.SpiritWheel;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.*;

public final class SpiritGrowthNetwork {
    private static final Map<ServerPlayer, SpiritGrowthS2CPayload> LAST = new WeakHashMap<>();

    private SpiritGrowthNetwork() {
    }

    public static void sync(ServerPlayer player) {
        SpiritGrowthS2CPayload update = player.isAlive() && !player.isSpectator() ? snapshot(player) : SpiritGrowthS2CPayload.EMPTY;
        if (!update.equals(LAST.getOrDefault(player, SpiritGrowthS2CPayload.EMPTY))) {
            LAST.put(player, update);
            if (NetworkRegistry.hasChannel(player.connection, SpiritGrowthS2CPayload.TYPE.id()))
                PacketDistributor.sendToPlayer(player, update);
        }
        if (!player.isAlive() || player.isSpectator()) SpiritWheel.invalidate(player);
    }

    private static SpiritGrowthS2CPayload snapshot(ServerPlayer player) {
        List<SpiritTarget> targets = SpiritService.nearby(player);
        Optional<SpiritTarget> selected = PsychicCommands.selected(player, targets);
        SpiritWheel.sync(player, selected);
        Optional<UUID> id = selected.flatMap(SpiritTarget::identity).map(SpiritIdentity::id);
        List<Entry> entries = targets.stream().filter(target -> target instanceof SpiritTarget.Carried || selected.filter(target::equals).isPresent())
                .map(target -> entry(player, target)).filter(Objects::nonNull).limit(SpiritGrowthS2CPayload.MAX_ENTRIES).toList();
        return new SpiritGrowthS2CPayload(id, entries);
    }

    private static @Nullable Entry entry(ServerPlayer player, SpiritTarget target) {
        SpiritProgression.View view = SpiritProgression.view(player.level(), target);
        return view == null ? null : new Entry(target.identity().orElseThrow().id(), SpiritService.name(target),
                view.rank(), view.mana(), view.capacity(), view.experience(), view.next());
    }
}
