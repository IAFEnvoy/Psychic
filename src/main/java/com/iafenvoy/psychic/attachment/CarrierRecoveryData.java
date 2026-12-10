package com.iafenvoy.psychic.attachment;

import com.iafenvoy.psychic.data.RecoveryToken;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CarrierRecoveryData {
    public record Pending(UUID fracture, ItemStack carrier, boolean fragmentIssued) {
        private static final Codec<Pending> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("fracture").forGetter(Pending::fracture),
                ItemStack.CODEC.fieldOf("carrier").forGetter(Pending::carrier),
                Codec.BOOL.optionalFieldOf("fragment_issued", false).forGetter(Pending::fragmentIssued)
        ).apply(i, Pending::new));
    }

    public static final MapCodec<CarrierRecoveryData> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Pending.CODEC).optionalFieldOf("pending", Map.of()).forGetter(data -> data.pending),
            Codec.LONG.optionalFieldOf("guard_until", 0L).forGetter(CarrierRecoveryData::guardUntil)
    ).apply(i, CarrierRecoveryData::new));

    private final Map<UUID, Pending> pending;
    private long guardUntil;

    public CarrierRecoveryData() {
        this(Map.of(), 0L);
    }

    private CarrierRecoveryData(Map<UUID, Pending> pending, long guardUntil) {
        this.pending = new HashMap<>(pending);
        this.guardUntil = guardUntil;
    }

    public static CarrierRecoveryData of(ServerPlayer player) {
        return player.getData(PsychicAttachments.CARRIER_RECOVERY);
    }

    public boolean hasPending(UUID spirit) {
        return this.pending.containsKey(spirit);
    }

    public boolean save(UUID spirit, Pending entry) {
        return this.pending.putIfAbsent(spirit, entry) == null;
    }

    public ItemStack carrier(RecoveryToken token) {
        Pending entry = this.pending.get(token.spirit());
        return entry == null || !entry.fracture().equals(token.fracture()) ? ItemStack.EMPTY : entry.carrier().copy();
    }

    public void consume(RecoveryToken token) {
        this.pending.computeIfPresent(token.spirit(), (id, entry) -> entry.fracture().equals(token.fracture()) ? null : entry);
    }

    public List<ItemStack> carriers() {
        return this.pending.values().stream().map(entry -> entry.carrier().copy()).toList();
    }

    public List<RecoveryToken> unissuedFragments() {
        return this.pending.entrySet().stream().filter(entry -> !entry.getValue().fragmentIssued())
                .map(entry -> new RecoveryToken(entry.getKey(), entry.getValue().fracture())).toList();
    }

    public void issued(RecoveryToken token) {
        this.pending.computeIfPresent(token.spirit(), (id, entry) -> entry.fracture().equals(token.fracture())
                ? new Pending(entry.fracture(), entry.carrier(), true) : entry);
    }

    public long guardUntil() {
        return this.guardUntil;
    }

    public void guardUntil(long tick) {
        this.guardUntil = tick;
    }

    public boolean shouldSave() {
        return !this.pending.isEmpty() || this.guardUntil != 0L;
    }
}
