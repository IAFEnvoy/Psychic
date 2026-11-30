package com.iafenvoy.psychic.module.builtin;

import com.google.common.math.LongMath;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.entity.MaterialTransferEntity;
import com.iafenvoy.psychic.spirit.MaterialSources;
import com.iafenvoy.psychic.spirit.MaterialWords;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;

public record ContainerAbility(Optional<Direction> side) implements AbilityType {
    public static final MapCodec<ContainerAbility> CODEC =
            Direction.CODEC.optionalFieldOf("side").xmap(ContainerAbility::new, ContainerAbility::side);

    @Override
    public MapCodec<ContainerAbility> codec() {
        return CODEC;
    }

    public record Action(Holder<Ability> ability, Mode mode) implements SpiritAction {
        public static final MapCodec<Action> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Ability.CODEC.fieldOf("ability").forGetter(Action::ability),
                StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(Action::mode)
        ).apply(instance, Action::new));

        @Override
        public MapCodec<Action> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Target> targets() {
            return Set.of(TaskPolicy.Target.FIXED);
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.INSTANT);
        }

        @Override
        public boolean compactCommand() {
            return true;
        }

        @Override
        public boolean parsesArguments(String arguments) {
            return this.resolveArguments(MaterialWords.defaults(), arguments).isPresent();
        }

        @Override
        public Optional<String> resolveArguments(MaterialWords words, String arguments) {
            if (this.mode == Mode.COUNT && arguments.isBlank()) return Optional.of("");
            return Optional.ofNullable(words.fetchRequest(arguments)).map(MaterialSources.FetchRequest::arguments);
        }

        @Override
        public Result execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity block))
                    || !(this.ability.value().type() instanceof ContainerAbility(Optional<Direction> side1)))
                return Result.error("psychic.reply.unsupported");
            ServerPlayer player = context.player();
            BlockPos pos = block.getBlockPos();
            if (!AbilityAccess.bound(context, this.ability) || !AbilityAccess.at(context, this.mode.operation, pos)
                    || context.level().getBlockEntity(pos) != block || !MaterialSources.canReadInventory(block, player))
                return Result.error("psychic.reply.access");
            BlockState state = block.getBlockState();
            if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
                if (!AbilityAccess.at(context, this.mode.operation, other))
                    return Result.error("psychic.reply.access");
                BlockEntity partner = context.level().getBlockEntity(other);
                if (partner == null || !MaterialSources.canReadInventory(partner, player)
                        || new SpiritTarget.Fixed(partner).identity()
                        .filter(spirit -> !spirit.ownedBy(player)).isPresent())
                    return Result.error("psychic.reply.access");
            }
            ResourceHandler<ItemResource> container = context.level().getCapability(Capabilities.Item.BLOCK,
                    pos, side1.orElse(null));
            if (container == null) return Result.error("psychic.reply.unsupported");

            MaterialSources.FetchRequest request = MaterialWords.forPlayer(player).fetchRequest(context.arguments());
            if (request == null && (this.mode != Mode.COUNT || !context.arguments().isBlank()))
                return Result.error("psychic.reply.unknown");
            if (this.mode == Mode.COUNT) return count(container, request);

            if (!SpiritProgression.transfer(context, false)) return Result.error("psychic.growth.no_mana");
            ResourceHandler<ItemResource> backpack = PlayerInventoryWrapper.of(player).getMainSlots();
            boolean giving = this.mode == Mode.GIVE;
            Map<ItemResource, Integer> moved = move(context, giving ? container : backpack,
                    giving ? backpack : container, request);
            if (moved.isEmpty())
                return Result.error("psychic.ability.container.cannot_move", request.amount(), request.name());
            Vec3 playerPosition = player.getEyePosition();
            Vec3 boxPosition = pos.getCenter();
            ServerLevel level = context.level();
            moved.forEach((item, amount) -> MaterialTransferEntity.spawn(level, item.toStack(amount),
                    giving ? boxPosition : playerPosition, giving ? playerPosition : boxPosition));
            SpiritProgression.award(context, 1);
            return Result.ok(giving ? "psychic.ability.container.given" : "psychic.ability.container.received",
                    request.amount(), request.name());
        }
    }

    private static SpiritAction.Result count(ResourceHandler<ItemResource> container,
                                             MaterialSources.@Nullable FetchRequest request) {
        int occupied = 0;
        long count = 0;
        for (int slot = 0; slot < container.size(); slot++) {
            ItemResource item = container.getResource(slot);
            if (item.isEmpty() || request != null && !request.matches(item)) continue;
            occupied++;
            count = LongMath.saturatedAdd(count, container.getAmountAsLong(slot));
        }
        return request == null ? SpiritAction.Result.ok("psychic.ability.container.summary", occupied, container.size())
                : SpiritAction.Result.ok("psychic.ability.container.count", request.name(), count);
    }

    private static Map<ItemResource, Integer> move(SpiritContext context, ResourceHandler<ItemResource> source,
                                                   ResourceHandler<ItemResource> destination,
                                                   MaterialSources.FetchRequest request) {
        Set<ItemResource> variants = new LinkedHashSet<>();
        for (int slot = 0; slot < source.size(); slot++) {
            ItemResource item = source.getResource(slot);
            if (!item.isEmpty() && request.matches(item) && !MaterialSources.carriesSpirit(item)) variants.add(item);
        }
        int remaining = request.amount();
        Map<ItemResource, Integer> moved = new LinkedHashMap<>();
        try (Transaction transaction = Transaction.openRoot()) {
            for (ItemResource item : variants) {
                int amount;
                try (Transaction probe = Transaction.open(transaction)) {
                    int available = source.extract(item, remaining, probe);
                    amount = available == 0 ? 0 : destination.insert(item, available, probe);
                }
                if (amount == 0) continue;
                if (source.extract(item, amount, transaction) != amount
                        || destination.insert(item, amount, transaction) != amount) return Map.of();
                moved.put(item, amount);
                remaining -= amount;
                if (remaining == 0) {
                    if (!SpiritProgression.transfer(context, true)) return Map.of();
                    transaction.commit();
                    return moved;
                }
            }
        }
        return Map.of();
    }

    public enum Mode implements StringRepresentable {
        COUNT("count", "count_inventory"), GIVE("give", "give_inventory"), RECEIVE("receive", "receive_inventory");

        private final String name;
        private final Identifier operation;

        Mode(String name, String operation) {
            this.name = name;
            this.operation = Psychic.id(operation);
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.name;
        }
    }
}
