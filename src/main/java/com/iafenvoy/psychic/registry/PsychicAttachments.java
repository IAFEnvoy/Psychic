package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritIdentity;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class PsychicAttachments {
    public static final DeferredRegister<AttachmentType<?>> REGISTRY = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Psychic.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpiritIdentity>> IDENTITY = REGISTRY.register("identity", () -> AttachmentType.<SpiritIdentity>builder(PsychicAttachments::exception).serialize(SpiritIdentity.CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<LivingSpiritData>> LIVING = REGISTRY.register("living", () -> AttachmentType.builder(LivingSpiritData::new).serialize(LivingSpiritData.CODEC, LivingSpiritData::hasFlights).copyOnDeath().build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<BlockSpiritData>> BLOCK = REGISTRY.register("block", () -> AttachmentType.builder(() -> new BlockSpiritData()).serialize(BlockSpiritData.CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<CarrierRecoveryData>> CARRIER_RECOVERY =
            REGISTRY.register("carrier_recovery", () -> AttachmentType.builder(CarrierRecoveryData::new)
                    .serialize(CarrierRecoveryData.CODEC, CarrierRecoveryData::shouldSave).copyOnDeath().build());

    private static <T> T exception() {
        throw new IllegalStateException("Read attachment with getExistingData");
    }
}
