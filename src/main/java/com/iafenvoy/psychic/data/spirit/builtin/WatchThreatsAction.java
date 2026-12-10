package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.spirit.FlightAction;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public record WatchThreatsAction(int durationTicks, double range) implements FlightAction {
    public static final MapCodec<WatchThreatsAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1, 1200).fieldOf("duration_ticks").forGetter(WatchThreatsAction::durationTicks),
            Codec.doubleRange(1, 32).optionalFieldOf("range", 8.0).forGetter(WatchThreatsAction::range)
    ).apply(i, WatchThreatsAction::new));

    @Override
    public MapCodec<WatchThreatsAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        ServerPlayer player = context.player();
        SpiritEntity entity = SpiritCompanions.deploy(player, (SpiritTarget.Carried) context.target());
        if (entity == null) return SpiritCompanions.deploymentError(player);
        TaskExecution work = new TaskExecution() {
            private final Set<UUID> seen = new HashSet<>();
            private int elapsed;

            @Override
            public boolean tick() {
                if (this.elapsed++ % 20 == 0)
                    context.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(WatchThreatsAction.this.range),
                                    mob -> mob instanceof Enemy && mob.isAlive() && !player.isAlliedTo(mob)
                                            && mob.distanceToSqr(player) <= WatchThreatsAction.this.range * WatchThreatsAction.this.range && entity.hasLineOfSight(mob)
                                            && !this.seen.contains(mob.getUUID()))
                            .stream().min(Comparator.comparingDouble(player::distanceToSqr)).ifPresent(mob -> {
                                this.seen.add(mob.getUUID());
                                SpiritService.reply(player, context.target(),
                                        Component.translatable("psychic.growth.threat", mob.getDisplayName()));
                            });
                return this.elapsed >= WatchThreatsAction.this.durationTicks;
            }
        };
        return SpiritTasks.submit(context, work) ? SpiritReplies.ok("psychic.growth.watching") : SpiritReplies.error("psychic.reply.busy");
    }
}
