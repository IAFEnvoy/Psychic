package com.iafenvoy.psychic.compat.jade;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.SpiritService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.*;

@WailaPlugin(Psychic.MOD_ID)
public final class PsychicJade implements IWailaPlugin {
    static final Identifier ID = Psychic.id("growth");
    static final String DATA = "psychic_growth";

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(BlockDataProvider.INSTANCE, BlockEntity.class);
        registration.registerEntityDataProvider(EntityDataProvider.INSTANCE, SpiritEntity.class);
    }

    @Override
    public void registerClient(@NonNull IWailaClientRegistration registration) {
        PsychicJadeClient.register(registration);
    }

    private static void append(CompoundTag data, Accessor<?> accessor, SpiritTarget target) {
        if (!(accessor.getPlayer() instanceof ServerPlayer player) || target.identity().filter(state -> SpiritService.available(player, target, state)).isEmpty())
            return;
        SpiritProgression.View growth = SpiritProgression.view(player.level(), target);
        if (growth == null) return;
        CompoundTag details = new CompoundTag();
        details.put("name", accessor.encodeAsNbt(ComponentSerialization.STREAM_CODEC, SpiritService.name(target)));
        details.putInt("mana", growth.mana());
        details.putInt("capacity", growth.capacity());
        data.put(DATA, details);
    }

    private enum BlockDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public @NonNull Identifier getUid() {
            return ID;
        }

        @Override
        public void appendServerData(@NonNull CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() != null)
                append(data, accessor, new SpiritTarget.Fixed(accessor.getBlockEntity()));
        }
    }

    private enum EntityDataProvider implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public @NonNull Identifier getUid() {
            return ID;
        }

        @Override
        public void appendServerData(@NonNull CompoundTag data, EntityAccessor accessor) {
            if (accessor.getEntity() instanceof SpiritEntity spirit)
                append(data, accessor, new SpiritTarget.Carried(spirit.stack()));
        }
    }
}
