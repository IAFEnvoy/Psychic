package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.module.SpiritModules;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Optional;

final class AbilityAccess {
    private AbilityAccess() {
    }

    static boolean bound(SpiritContext context, Holder<Ability> ability) {
        return SpiritModules.abilities(context.level(), context.target()).contains(ability)
                && ability.value().condition().test(context.actor(), FormulaContext.of(context.actor()));
    }

    static boolean at(SpiritContext context, Identifier operation, BlockPos position) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        return player.isAlive() && !player.isSpectator() && level.hasChunkAt(position)
                && level.getWorldBorder().isWithinBounds(position)
                && level.mayInteract(player, position) && player.mayInteract(level, position)
                && !NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, operation, Optional.of(position))).isCanceled();
    }
}
