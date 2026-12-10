package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.data.CarrierTransferRule;
import com.iafenvoy.psychic.data.RecoveryToken;
import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.event.CarrierTransferEvent;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.registry.PsychicItems;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class CarrierTransfer {
    public static final int MAX_ROLES = 12;
    public static final Identifier OPERATION = Psychic.id("carrier_transfer");

    private CarrierTransfer() {
    }

    /** Validate the current three inputs and stage the replacement without changing any live stack. */
    public static Check check(ServerPlayer player, ItemStack source, ItemStack target, ItemStack medium) {
        ServerLevel level = player.level();
        if (!level.getServer().isSameThread() || !player.isAlive() || player.isRemoved() || player.isSpectator())
            return error("access");
        if (source.isEmpty()) return error("missing_source");
        boolean recovering = source.is(PsychicItems.SPIRIT_FRAGMENT.get());
        RecoveryToken token = recovering ? source.get(PsychicDataComponents.RECOVERY_TOKEN) : null;
        if (recovering && (token == null || source.getCount() != 1)) return error("invalid_fragment");
        Carried previous = new Carried(token == null ? source : CarrierRecoveryData.of(player).carrier(token));
        SpiritIdentity identity = previous.identity().orElse(null);
        if (token != null && (identity == null || !token.spirit().equals(identity.id()) || !identity.ownedBy(player)))
            return error("invalid_fragment");
        if (source.getCount() != 1 || identity == null || !identity.ownedBy(player)) return error("source");
        UUID id = identity.id();
        if (recovering && CarrierRecovery.hasLiveCarrier(player, id)) return error("existing_carrier");
        if (!recovering && SpiritCompanions.existingFlights(player).stream().flatMap(List::stream)
                .anyMatch(flight -> new Carried(flight.stack()).identity().filter(value -> value.id().equals(id)).isPresent()))
            return error("recall");
        if (SpiritProgression.chatPending(level.getServer(), id)) return error("busy");
        if (!recovering && (SpiritStorage.hasItems(source) || previous.storage(SpiritStorages.CARGO, SpiritStorages.Cargo.class)
                .filter(cargo -> !cargo.value().isEmpty()).isPresent())) return error("cargo");
        if (target.isEmpty()) return error("missing_target");
        if (target.getCount() != 1 || target.has(PsychicDataComponents.SPIRIT_DATA)
                || target.is(PsychicItems.SPIRIT_FRAGMENT.get())) return error("target");
        Carried replacement = new Carried(target.copy());
        var definition = SpiritService.definition(level, replacement).orElse(null);
        if (definition == null) return error("target");

        var rule = level.registryAccess().lookupOrThrow(PsychicResourceKeys.CARRIER_TRANSFER).listElements()
                .filter(entry -> (!recovering || entry.value().recovery().isPresent())
                        && previous.stack().is(entry.value().source()) && target.is(entry.value().target()))
                .min(Comparator.<Holder.Reference<CarrierTransferRule>>comparingInt(entry -> entry.value().priority())
                        .thenComparing(entry -> entry.key().identifier())).orElse(null);
        if (rule == null) return error("no_rule");

        CarrierTransferRule.Material cost = recovering ? rule.value().recovery().orElseThrow() : rule.value().medium();
        if (medium.has(PsychicDataComponents.SPIRIT_DATA) || medium.is(PsychicItems.SPIRIT_FRAGMENT.get()) || !cost.ingredient().test(medium)
                || medium.getCount() < cost.count()) {
            List<Component> materials = cost.ingredient().items().limit(4)
                    .map(item -> item.value().getDefaultInstance().getHoverName()).toList();
            return new Check(null, message("medium", cost.count(), names(materials)), List.of());
        }
        if (recovering && player.getInventory().getFreeSlot() < 0) return error("inventory_full");

        replacement.identity(new SpiritIdentity(id, identity.owner(), definition.key().identifier(), identity.names()));
        SpiritGrowthProfile profile = SpiritProgression.profile(level, replacement);
        SpiritGrowth old = previous.growth().orElse(new SpiritGrowth(profile.manaLimit(1), 0));
        int rank = profile.level(old.experience());
        int limit = profile.manaLimit(rank);
        int mana = recovering ? limit / 10 : Math.min(limit, old.mana());
        replacement.state(SpiritState.DEFAULT.assisting(definition.value().autoAssist())
                .withGrowth(new SpiritGrowth(mana, old.experience())));
        previous.storage(SpiritStorages.ACHIEVEMENTS, SpiritStorages.Achievements.class)
                .ifPresent(progress -> replacement.storage(SpiritStorages.ACHIEVEMENTS, progress));
        if (recovering) CarrierRecovery.copyCargo(previous, replacement);

        List<Component> roles = SpiritService.behaviors(player, replacement).stream()
                .filter(entry -> entry.value().callable())
                .sorted(Comparator.comparing(entry -> entry.value().wheel().isEmpty()))
                .limit(MAX_ROLES)
                .map(entry -> {
                    var behavior = entry.value();
                    Component title = behavior.wheel().<Component>map(wheel -> Component.translatable(wheel.title()))
                            .orElseGet(() -> Component.literal(behavior.commands().isEmpty()
                                    ? entry.key().identifier().toString() : behavior.commands().getFirst()));
                    return rank >= behavior.policy().minimumLevel() ? title
                            : message("locked_role", title, behavior.policy().minimumLevel());
                }).toList();
        return new Check(new Prepared(rule.key().identifier(), cost.count(), replacement, token),
                message(recovering ? "recovery_preview" : "preview", rank, manaText(mana), manaText(limit), cost.count()), roles);
    }

    /** Called by the owning menu after it has matched the request to its current preview. */
    public static @Nullable Component approve(ServerPlayer player, ItemStack source, ItemStack target, Prepared prepared) {
        ServerLevel level = player.level();
        Identifier operation = prepared.recovery() == null ? OPERATION : CarrierRecovery.OPERATION;
        if (!SpiritService.canModify(level, new Carried(source.copy()), player, operation)
                || !SpiritService.canModify(level, new Carried(target.copy()), player, operation))
            return message("access");

        ItemStack previous = prepared.recovery() == null ? source.copy() : CarrierRecoveryData.of(player).carrier(prepared.recovery());
        var event = new CarrierTransferEvent(player, new Carried(previous), prepared.replacement());
        return NeoForge.EVENT_BUS.post(event).isCanceled() ? message("access") : null;
    }

    public static void committed(ServerLevel level, Prepared prepared) {
        Carried target = prepared.replacement();
        int rank = SpiritProgression.rank(level, target);
        SpiritAchievements.levelChanged(level, target, rank, rank);
        SpiritAchievements.event(level, target, prepared.recovery() == null ? OPERATION : CarrierRecovery.OPERATION, 1);
    }

    private static String manaText(int amount) {
        return String.format(Locale.ROOT, "%.2f", (double) amount / SpiritGrowthProfile.MANA_SCALE);
    }

    private static Component names(List<Component> names) {
        var text = Component.empty();
        for (Component name : names) {
            if (!text.getSiblings().isEmpty()) text.append(", ");
            text.append(name);
        }
        return text;
    }

    private static Check error(String key) {
        return new Check(null, message(key), List.of());
    }

    public static Component message(String key, Object... args) {
        return Component.translatable("psychic.transfer." + key, args);
    }

    public record Check(@Nullable Prepared prepared, Component message, List<Component> roles) {
    }

    public record Prepared(Identifier rule, int mediumCount, Carried replacement, @Nullable RecoveryToken recovery) {
        public boolean samePlan(Prepared other) {
            return Objects.equals(this.rule, other.rule) && this.mediumCount == other.mediumCount
                    && Objects.equals(this.recovery, other.recovery)
                    && ItemStack.matches(this.replacement.stack(), other.replacement.stack());
        }
    }
}
