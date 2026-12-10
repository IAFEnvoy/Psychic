package com.iafenvoy.psychic.attachment;

import com.iafenvoy.psychic.data.SpiritFlight;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class LivingSpiritData {
    public static final MapCodec<LivingSpiritData> CODEC = SpiritFlight.FLIGHTS_CODEC.xmap(LivingSpiritData::new, LivingSpiritData::flights);
    private final List<SpiritFlight> flights;
    private @Nullable UUID selection;
    private final List<TaskCooldown> cooldowns = new ArrayList<>();

    private final Map<InstantTask, Long> instantCooldowns = new HashMap<>();

    public LivingSpiritData() {
        this(new ArrayList<>());
    }

    private LivingSpiritData(List<SpiritFlight> flights) {
        this.flights = flights;
    }

    public static LivingSpiritData of(LivingEntity entity) {
        return entity.getData(PsychicAttachments.LIVING);
    }

    public static Optional<LivingSpiritData> existing(LivingEntity entity) {
        return entity.getExistingData(PsychicAttachments.LIVING);
    }

    public List<SpiritFlight> flights() {
        return this.flights;
    }

    public boolean hasFlights() {
        return this.flights.stream().anyMatch(flight -> !flight.stack().isEmpty());
    }

    public Optional<UUID> selection() {
        return Optional.ofNullable(this.selection);
    }

    public void select(UUID id) {
        this.selection = id;
    }

    public void expireCooldowns(long now) {
        this.cooldowns.removeIf(cooldown -> cooldown.deadline() <= now);
        this.instantCooldowns.values().removeIf(deadline -> deadline <= now);
    }

    public boolean isCoolingDown(Identifier task) {
        return this.isCoolingDown(task, null);
    }

    public void startCooldown(Identifier task, long deadline) {
        this.startCooldown(task, null, deadline);
    }

    public boolean isCoolingDown(Identifier task, @Nullable UUID threat) {
        return this.cooldowns.stream().anyMatch(cooldown -> cooldown.task().equals(task)
                && java.util.Objects.equals(cooldown.threat(), threat));
    }

    public void startCooldown(Identifier task, @Nullable UUID threat, long deadline) {
        this.cooldowns.removeIf(cooldown -> cooldown.task().equals(task) && java.util.Objects.equals(cooldown.threat(), threat));
        this.cooldowns.add(new TaskCooldown(task, threat, deadline));
    }

    public long instantCooldown(UUID spirit, Identifier behavior, long now) {
        long deadline = this.instantCooldowns.getOrDefault(new InstantTask(spirit, behavior), 0L);
        return deadline > now ? deadline : 0;
    }

    public void startInstantCooldown(UUID spirit, Identifier behavior, long now, int length) {
        this.expireCooldowns(now);
        this.instantCooldowns.put(new InstantTask(spirit, behavior), now + length);
    }

    private record InstantTask(UUID spirit, Identifier behavior) {
    }

    private record TaskCooldown(Identifier task, @Nullable UUID threat, long deadline) {
    }
}
