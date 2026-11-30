package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.entity.MaterialTransferEntity;
import com.iafenvoy.psychic.entity.SpiritEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber
public final class PsychicEntityTypes {
    public static final DeferredRegister.Entities REGISTRY = DeferredRegister.createEntities(Psychic.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<SpiritEntity>> SPIRIT_ENTITY = REGISTRY.registerEntityType("spirit", SpiritEntity::new, MobCategory.MISC, builder -> builder.sized(0.45f, 0.45f).noSave().noSummon().noLootTable().clientTrackingRange(8).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<MaterialTransferEntity>> MATERIAL_TRANSFER = REGISTRY.registerEntityType("material_transfer", MaterialTransferEntity::new, MobCategory.MISC, builder -> builder.sized(0.25f, 0.25f).noSave().noSummon().noLootTable().clientTrackingRange(8).updateInterval(1));

    @SubscribeEvent
    public static void createAttributes(EntityAttributeCreationEvent event) {
        event.put(SPIRIT_ENTITY.get(), SpiritEntity.createMobAttributes().build());
    }
}
