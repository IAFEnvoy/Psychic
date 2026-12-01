package com.iafenvoy.psychic.network;

import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.material.SpiritCallRegistries;
import com.iafenvoy.psychic.network.payload.SpiritCallC2SPayload;
import com.iafenvoy.psychic.network.payload.StructureReferencesS2CPayload;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber
public final class ServerNetworkHandler {
    private static final Map<ServerGamePacketListenerImpl, Calls> CALLS = new WeakHashMap<>();

    private ServerNetworkHandler() {
    }

    @SubscribeEvent
    public static void syncStructures(OnDatapackSyncEvent event) {
        List<ServerPlayer> players = event.getRelevantPlayers()
                .filter(player -> NetworkRegistry.hasChannel(player.connection, StructureReferencesS2CPayload.TYPE.id())).toList();
        if (players.isEmpty()) return;
        RegistryAccess.Frozen access = event.getPlayerList().getServer().registryAccess();
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
        StructureReferencesS2CPayload references = new StructureReferencesS2CPayload(structures.keySet().stream().sorted().toList(),
                structures.getTags().filter(tag -> tag.size() > 0).map(tag -> tag.key().location()).sorted().toList());
        players.forEach(player -> PacketDistributor.sendToPlayer(player, references));
    }

    static void accept(SpiritCallC2SPayload request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        String text = request.text();
        if (!player.isAlive() || player.isSpectator() || player.getChatVisibility() == ChatVisiblity.HIDDEN
                || !SpiritCallC2SPayload.isCall(text) || text.substring(1).isBlank()
                || !text.chars().allMatch(value -> StringUtil.isAllowedChatCharacter((char) value)))
            return;
        Calls calls = CALLS.computeIfAbsent(player.connection, ignored -> new Calls());
        if (!calls.accept(request.id(), player.level().getServer().getTickCount())) return;
        if (!request.annotations().validFor(text)) return;
        TextAnnotations annotations = new TextAnnotations(request.annotations().values().stream()
                .<TextAnnotations.AnnotationInstance>mapMulti((value, accepted) -> {
                    switch (value) {
                        case TextAnnotations.Reference reference -> {
                            List<TextAnnotations.Candidate> candidates = reference.candidates().stream()
                                    .filter(candidate -> SpiritCallRegistries.exists(player.level(), candidate)).toList();
                            if (!candidates.isEmpty())
                                accepted.accept(new TextAnnotations.Reference(reference.span(), candidates));
                        }
                        case TextAnnotations.Quantity quantity -> {
                            if (quantity.value() <= 64) accepted.accept(quantity);
                        }
                        default -> accepted.accept(value);
                    }
                }).toList());
        player.resetLastActionTime();
        CommonHooks.getServerChatSubmittedDecorator().decorate(player, Component.literal(text));
        PsychicCommands.chat(player, text, annotations);
    }

    private static final class Calls {
        private static final int BURST_BUDGET = 20;
        private static final int CALL_COST = 5;
        private long lastId;
        private int lastTick;
        private int budget = BURST_BUDGET;

        private boolean accept(long id, int tick) {
            if (id <= this.lastId) return false;
            this.lastId = id;
            this.budget = Math.min(BURST_BUDGET, this.budget + Math.min(BURST_BUDGET, tick - this.lastTick));
            this.lastTick = tick;
            if (this.budget < CALL_COST) return false;
            this.budget -= CALL_COST;
            return true;
        }
    }
}
