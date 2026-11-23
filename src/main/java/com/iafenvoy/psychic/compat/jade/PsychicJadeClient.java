package com.iafenvoy.psychic.compat.jade;

import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.psychic.entity.SpiritEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.api.ui.ProgressStyle;
import snownee.jade.api.view.ProgressView;

import java.util.Locale;

final class PsychicJadeClient {
    private PsychicJadeClient() {
    }

    static void register(IWailaClientRegistration registration) {
        registration.registerBlockComponent(new GrowthComponent<>(), Block.class);
        registration.registerEntityComponent(new GrowthComponent<>(), SpiritEntity.class);
        registration.addRayTraceCallback((hit, accessor, original) -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return accessor;
            Vec3 eye = player.getEyePosition();
            double range = player.entityInteractionRange();
            if (hit.getType() != HitResult.Type.MISS)
                range = Math.min(range, eye.distanceTo(hit.getLocation()));
            if (range <= 0) return accessor;
            Vec3 end = eye.add(player.getLookAngle().scale(range));
            EntityHitResult spirit = ProjectileUtil.getEntityHitResult(player, eye, end,
                    player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                    entity -> entity instanceof SpiritEntity && !entity.isRemoved(), range * range);
            if (spirit == null) return accessor;
            return registration.entityAccessor().level(player.level()).player(player)
                    .hit(spirit).entity(spirit.getEntity()).serverConnected(registration.isServerConnected())
                    .showDetails(registration.isShowDetailsPressed()).requireVerification().build();
        });
    }

    private static final class GrowthComponent<T extends Accessor<?>> implements IComponentProvider<T> {
        @Override
        public @NonNull Identifier getUid() {
            return PsychicJade.ID;
        }

        @Override
        public void appendTooltip(@NonNull ITooltip tooltip, T accessor, @NonNull IPluginConfig config) {
            CompoundTag data = accessor.getServerData().getCompound(PsychicJade.DATA).orElse(null);
            if (data == null) return;
            int capacity = data.getIntOr("capacity", 0);
            int mana = data.getIntOr("mana", 0);
            if (capacity <= 0 || mana < 0 || mana > capacity) return;
            Tag name = data.get("name");
            if (name != null) accessor.decodeFromNbt(ComponentSerialization.STREAM_CODEC, name).ifPresent(component -> {
                if (!tooltip.replace(JadeIds.CORE_OBJECT_NAME, component)) tooltip.add(component);
            });
            MutableComponent label = Component.translatable("psychic.growth.mana",
                    String.format(Locale.ROOT, "%.1f", (double) mana / SpiritGrowthProfile.MANA_SCALE),
                    capacity / SpiritGrowthProfile.MANA_SCALE);
            ProgressStyle style = JadeUI.progressStyle().canDecrease(true).fitContentX(true);
            tooltip.add(JadeUI.progress(new ProgressView(ProgressView.Part.of((float) mana / capacity, 0xFF4BA9F4),
                    label, style, BoxStyle.nestedBox()), 94, 12));
        }
    }
}
