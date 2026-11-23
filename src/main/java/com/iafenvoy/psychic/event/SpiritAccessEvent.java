package com.iafenvoy.psychic.event;

import com.iafenvoy.psychic.api.SpiritContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.Optional;

/**
 * Integrations can enforce claims or further limit an otherwise valid operation.
 */
public final class SpiritAccessEvent extends Event implements ICancellableEvent {
    private final SpiritContext context;
    private final Identifier operation;
    private final Optional<BlockPos> source;

    public SpiritAccessEvent(SpiritContext context, Identifier operation) {
        this(context, operation, Optional.empty());
    }

    public SpiritAccessEvent(SpiritContext context, Identifier operation, Optional<BlockPos> source) {
        this.context = context;
        this.operation = operation;
        this.source = source;
    }

    public SpiritContext context() {
        return this.context;
    }

    public Identifier operation() {
        return this.operation;
    }

    /**
     * The position of the container or loot source, when applicable.
     */
    public Optional<BlockPos> source() {
        return this.source;
    }
}
