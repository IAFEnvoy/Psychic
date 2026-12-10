package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.iafenvoy.psychic.runtime.SpiritAchievements;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.psychic.runtime.SpiritTeam;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

public record MineVeinAction(TagKey<Block> blockTag, int maximum, int radius) implements FlightAction {
    public static final MapCodec<MineVeinAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            TagKey.codec(Registries.BLOCK).optionalFieldOf("block_tag", TagKey.create(Registries.BLOCK, Identifier.parse("c:ores")))
                    .forGetter(MineVeinAction::blockTag),
            Codec.intRange(1, 32).optionalFieldOf("max_blocks", 8).forGetter(MineVeinAction::maximum),
            Codec.intRange(1, 8).optionalFieldOf("radius", 4).forGetter(MineVeinAction::radius)
    ).apply(i, MineVeinAction::new));

    @Override
    public MapCodec<MineVeinAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        ServerPlayer player = context.player();
        BlockHitResult hit = context.aimedBlock().orElse(null);
        if (hit == null || !player.mayInteract(player.level(), hit.getBlockPos()))
            return SpiritReplies.error("psychic.reply.no_block");
        BlockState first = context.level().getBlockState(hit.getBlockPos());
        SpiritTarget.Carried target = (SpiritTarget.Carried) context.target();
        if (!first.is(this.blockTag) || first.getDestroySpeed(context.level(), hit.getBlockPos()) < 0
                || !target.stack().isCorrectToolForDrops(first))
            return SpiritReplies.error("psychic.reply.wrong_tool");
        SpiritEntity entity = SpiritCompanions.deploy(player, target);
        if (entity == null) return SpiritCompanions.deploymentError(player);
        return SpiritTasks.submit(context, new Mining(context, entity, hit, first.getBlock()))
                ? SpiritReplies.ok("psychic.reply.working") : SpiritReplies.error("psychic.reply.busy");
    }

    private final class Mining implements TaskExecution {
        private final SpiritContext context;
        private final ServerPlayer player;
        private final ServerLevel level;
        private final SpiritEntity entity;
        private final BlockPos origin;
        private final Block block;
        private final Queue<BlockPos> neighbors = new ArrayDeque<>();
        private final Set<BlockPos> seen = new HashSet<>();
        private BlockPos current;
        private @Nullable SpiritEntity.FlightLeg leg;
        private int mined;

        private Mining(SpiritContext context, SpiritEntity entity, BlockHitResult hit, Block block) {
            this.context = context;
            this.player = context.player();
            this.level = context.level();
            this.entity = entity;
            this.origin = hit.getBlockPos();
            this.block = block;
            this.current = this.origin;
            this.seen.add(this.origin);
            Vec3 point = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.48));
            this.leg = entity.flightLeg(radius + 8, () -> this.mayMine(this.origin) ? point : null);
        }

        @Override
        public boolean tick() {
            if (this.leg == null) {
                while (!this.neighbors.isEmpty()) {
                    this.current = this.neighbors.remove();
                    if (!this.mayMine(this.current)) continue;
                    Vec3 point = this.approach(this.current);
                    if (point == null) continue;
                    BlockPos position = this.current;
                    this.leg = this.entity.flightLeg(radius + 8, () -> this.mayMine(position) ? point : null);
                    break;
                }
                if (this.leg == null) return true;
            }
            SpiritEntity.FlightProgress progress = this.leg.tick();
            if (progress == SpiritEntity.FlightProgress.MOVING) return false;
            this.leg = null;
            if (progress != SpiritEntity.FlightProgress.ARRIVED || !this.mayMine(this.current)) {
                if (progress == SpiritEntity.FlightProgress.FAILED && this.mined == 0)
                    this.context.teamWork().ifPresent(SpiritTeam.Work::failedBeforeCommit);
                return this.neighbors.isEmpty();
            }
            if (NeoForge.EVENT_BUS.post(new SpiritAccessEvent(this.context, Psychic.id("mine"), Optional.of(this.current))).isCanceled())
                return this.neighbors.isEmpty();
            BlockState state = this.level.getBlockState(this.current);
            if (SpiritService.mineAt(this.player, this.entity, this.current, state).getFailure().isPresent())
                return this.neighbors.isEmpty();
            this.mined++;
            this.context.teamWork().ifPresent(SpiritTeam.Work::committed);
            SpiritAchievements.result(this.context, SpiritAchievements.MINED, 1);
            SpiritProgression.award(this.context, 1);
            if (this.mined >= maximum || this.entity.stack().isEmpty()) return true;
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = this.current.relative(direction);
                if (neighbor.distSqr(this.origin) <= radius * radius && this.seen.add(neighbor))
                    this.neighbors.add(neighbor);
            }
            return this.neighbors.isEmpty();
        }

        private boolean mayMine(BlockPos position) {
            if (!this.level.hasChunkAt(position) || !this.player.isWithinBlockInteractionRange(position, 0)
                    || !this.player.mayInteract(this.level, position)
                    || this.context.teamWork().filter(work -> !work.ownsBlock(position)).isPresent()) return false;
            BlockState state = this.level.getBlockState(position);
            return state.is(this.block) && state.getDestroySpeed(this.level, position) >= 0
                    && this.entity.stack().isCorrectToolForDrops(state);
        }

        private @Nullable Vec3 approach(BlockPos position) {
            Vec3 center = Vec3.atCenterOf(position);
            for (Direction direction : Direction.values()) {
                Vec3 point = center.add(direction.getUnitVec3().scale(0.98));
                if (this.entity.canOccupy(point) && this.level.clip(new ClipContext(point, center,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.entity)).getBlockPos().equals(position))
                    return point;
            }
            return null;
        }

        @Override
        public void stopped(End reason) {
            if (this.mined == 0 && this.context.teamWork().filter(SpiritTeam.Work::willRetry).isPresent()) return;
            if (this.mined > 0 || reason == End.COMPLETE)
                SpiritService.reply(this.player, this.context.target(), Component.translatable("psychic.growth.vein_result", this.mined));
        }
    }
}
