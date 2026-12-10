package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.Context;
import com.iafenvoy.saturn.data.context.action.BiEntityActionContext;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;

public record SpiritMessageAction(Component message) implements EntityAction, BiEntityAction {
    public static final String SPIRIT_NAME = "psychic:spirit_name";
    public static final String ACHIEVEMENT_TITLE = "psychic:achievement_title";
    public static final MapCodec<SpiritMessageAction> CODEC = MiscCodecs.TRANSLATABLE_COMPONENT.fieldOf("message").xmap(SpiritMessageAction::new, SpiritMessageAction::message);

    @Override
    public @NonNull MapCodec<SpiritMessageAction> codec() {
        return CODEC;
    }

    @Override
    public void execute(@NonNull EntityActionContext context) {
        this.send(context, context.entity());
    }

    @Override
    public void execute(@NonNull BiEntityActionContext context) {
        this.send(context, context.target());
    }

    private void send(Context context, Entity recipient) {
        if (!(recipient instanceof ServerPlayer player)) return;
        context.<Component>get(SPIRIT_NAME).ifPresent(name -> SpiritService.reply(player, name, context.<Component>get(ACHIEVEMENT_TITLE).<Component>map(title -> Component.empty().append(this.message).append(Component.translatable("psychic.achievement.unlocked", title).withStyle(ChatFormatting.GOLD))).orElse(this.message)));
    }
}
