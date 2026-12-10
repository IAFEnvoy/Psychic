package com.iafenvoy.psychic.event;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget.Carried;
import com.iafenvoy.saturn.data.storage.DataStorage;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired before committing a transfer. Integrations can veto it or opt in to moving their own Psychic storage.
 */
public final class CarrierTransferEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    private final Carried source;
    private final Carried result;

    public CarrierTransferEvent(ServerPlayer player, Carried source, Carried result) {
        this.player = player;
        this.source = source;
        this.result = result;
    }

    public ServerPlayer player() {
        return this.player;
    }

    public ItemStack source() {
        return this.source.stack().copy();
    }

    public ItemStack result() {
        return this.result.stack().copy();
    }

    public <D extends DataStorage> void copyStorage(Identifier id, Class<D> type) {
        if (id.getNamespace().equals(Psychic.MOD_ID))
            throw new IllegalArgumentException("Psychic manages its own transfer storage");
        this.source.storage(id, type).ifPresent(value -> this.result.storage(id, value));
    }
}
