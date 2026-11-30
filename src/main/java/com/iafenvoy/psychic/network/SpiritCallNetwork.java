package com.iafenvoy.psychic.network;

import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.MaterialLanguage;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.psychic.spirit.MaterialWords;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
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
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber
public final class SpiritCallNetwork {
    private static final Map<ServerGamePacketListenerImpl, Calls> CALLS = new WeakHashMap<>();

    private SpiritCallNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("4").optional()
                .playToClient(Words.TYPE, Words.CODEC)
                .playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
                    if (context.player() instanceof ServerPlayer player) accept(player, request);
                });
    }

    @SubscribeEvent
    public static void syncWords(OnDatapackSyncEvent event) {
        List<ServerPlayer> players = event.getRelevantPlayers()
                .filter(player -> NetworkRegistry.hasChannel(player.connection, Words.TYPE.id())).toList();
        if (players.isEmpty()) return;
        RegistryAccess.Frozen access = event.getPlayerList().getServer().registryAccess();
        Registry<MaterialLanguage> registry = access.lookupOrThrow(PsychicResourceKeys.MATERIAL_LANGUAGE);
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
        Words words = new Words(MaterialWords.snapshot(registry), structures.keySet().stream().sorted().toList(),
                structures.getTags().filter(tag -> tag.size() > 0).map(tag -> tag.key().location()).sorted().toList());
        players.forEach(player -> PacketDistributor.sendToPlayer(player, words));
    }

    static boolean isCall(String text) {
        return text.startsWith("!") || text.startsWith("！");
    }

    private static void accept(ServerPlayer player, Request request) {
        String text = request.text();
        if (!player.isAlive() || player.isSpectator() || player.getChatVisibility() == ChatVisiblity.HIDDEN
                || !isCall(text) || text.substring(1).isBlank() || !text.chars().allMatch(value -> StringUtil.isAllowedChatCharacter((char) value)))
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

    record Request(long id, String text, TextAnnotations annotations) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(Psychic.id("spirit_call"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Request::id,
                ByteBufCodecs.stringUtf8(TextAnnotations.MAX_TEXT_LENGTH), Request::text,
                TextAnnotations.STREAM_CODEC, Request::annotations, Request::new);

        @Override
        public @NonNull Type<Request> type() {
            return TYPE;
        }
    }

    record Words(Map<Identifier, MaterialLanguage> entries, List<Identifier> structures,
                 List<Identifier> structureTags) implements CustomPacketPayload {
        static final Type<Words> TYPE = new Type<>(Psychic.id("material_words"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Words> CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodec(Codec.unboundedMap(Identifier.CODEC, MaterialLanguage.CODEC)), Words::entries,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), Words::structures,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), Words::structureTags,
                Words::new);

        @Override
        public @NonNull Type<Words> type() {
            return TYPE;
        }
    }
}
