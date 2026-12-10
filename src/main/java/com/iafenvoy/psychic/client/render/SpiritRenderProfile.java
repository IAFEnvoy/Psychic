package com.iafenvoy.psychic.client.render;

import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public record SpiritRenderProfile(Optional<Identifier> model, Transform back, Optional<Transform> backOpposite,
                                  Transform hover, Transform free, Optional<Transform> work, boolean alignAttack) {
    public static final SpiritRenderProfile DEFAULT = new SpiritRenderProfile(Optional.empty(), Transform.BACK_DEFAULT, Optional.empty(), Transform.FREE_DEFAULT, Transform.FREE_DEFAULT, Optional.empty(), false);
    public static final Codec<SpiritRenderProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.optionalFieldOf("item_model").forGetter(SpiritRenderProfile::model),
            Transform.CODEC.optionalFieldOf("back", DEFAULT.back()).forGetter(SpiritRenderProfile::back),
            Transform.CODEC.optionalFieldOf("back_opposite").forGetter(SpiritRenderProfile::backOpposite),
            Transform.CODEC.optionalFieldOf("hover", DEFAULT.hover()).forGetter(SpiritRenderProfile::hover),
            Transform.CODEC.optionalFieldOf("free", DEFAULT.free()).forGetter(SpiritRenderProfile::free),
            Transform.CODEC.optionalFieldOf("work").forGetter(SpiritRenderProfile::work),
            Codec.BOOL.optionalFieldOf("align_attack", false).forGetter(SpiritRenderProfile::alignAttack)
    ).apply(i, SpiritRenderProfile::new));

    Transform backForSlot(int slot) {
        return slot % 2 == 0 ? this.back : this.backOpposite.orElse(this.back);
    }

    ItemStack displayStack(ItemStack item) {
        if (item.isEmpty() || this.model.isEmpty()) return item;
        Identifier alternate = this.model.get();
        if (Minecraft.getInstance().getResourceManager().getResource(alternate.withPath(path -> "items/" + path + ".json")).isEmpty())
            return item;
        ItemStack display = item.copy();
        display.set(DataComponents.ITEM_MODEL, alternate);
        return display;
    }

    public record Transform(Vec3 offset, Vec3 rotation, Vec3 pivot, double scale) {
        public static final Transform BACK_DEFAULT = new Transform(new Vec3(0, 0.34, 0.2), new Vec3(0, 180, 38), Vec3.ZERO, 0.75);
        public static final Transform FREE_DEFAULT = new Transform(Vec3.ZERO, new Vec3(0, 180, 40), Vec3.ZERO, 0.75);
        public static final Codec<Transform> CODEC = RecordCodecBuilder.create(i -> i.group(
                Vec3.CODEC.optionalFieldOf("offset", Vec3.ZERO).forGetter(Transform::offset),
                Vec3.CODEC.optionalFieldOf("rotation", Vec3.ZERO).forGetter(Transform::rotation),
                Vec3.CODEC.optionalFieldOf("pivot", Vec3.ZERO).forGetter(Transform::pivot),
                MiscCodecs.checked(Codec.doubleRange(0.05, 4), Double::isFinite).optionalFieldOf("scale", 0.75).forGetter(Transform::scale)
        ).apply(i, Transform::new));

        void apply(PoseStack poses) {
            poses.translate(this.offset.x, this.offset.y, this.offset.z);
            poses.translate(this.pivot.x, this.pivot.y, this.pivot.z);
            poses.mulPose(Axis.ZP.rotationDegrees((float) this.rotation.z));
            poses.mulPose(Axis.YP.rotationDegrees((float) this.rotation.y));
            poses.mulPose(Axis.XP.rotationDegrees((float) this.rotation.x));
            float scale = (float) this.scale;
            poses.scale(scale, scale, scale);
            poses.translate(-this.pivot.x, -this.pivot.y, -this.pivot.z);
        }
    }
}
