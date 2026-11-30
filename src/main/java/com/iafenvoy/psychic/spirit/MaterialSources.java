package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.event.SpiritAccessEvent;
import com.mojang.datafixers.util.Either;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;

/**
 * Finds and plans withdrawals from inventory capabilities on the server thread.
 */
public final class MaterialSources {
    private static final Identifier EXTRACT = Psychic.id("extract_material");
    private static final List<Direction> FACES = List.of(Direction.DOWN, Direction.UP,
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

    private MaterialSources() {
    }

    public static @Nullable Request parse(String arguments) {
        return MaterialWords.defaults().request(arguments);
    }

    public static @Nullable Request parse(SpiritContext context) {
        return MaterialWords.forPlayer(context.player()).request(context.arguments());
    }

    static int range(SpiritContext context) {
        return SpiritService.definition(context.player().level(), context.target())
                .map(definition -> definition.value().materialSearchRange()).orElse(0);
    }

    static List<Source> nearby(SpiritContext context, Vec3 origin, int range, @Nullable BlockPos excluded) {
        return nearby(context, origin, range, excluded, null);
    }

    private static List<Source> nearby(SpiritContext context, Vec3 origin, int range, @Nullable BlockPos excluded,
                                       @Nullable Block container) {
        if (range == 0) return List.of();
        ServerLevel level = context.player().level();
        double limit = range * range;
        ArrayList<Source> sources = new ArrayList<>();
        int minX = SectionPos.posToSectionCoord(origin.x - range);
        int maxX = SectionPos.posToSectionCoord(origin.x + range);
        int minZ = SectionPos.posToSectionCoord(origin.z - range);
        int maxZ = SectionPos.posToSectionCoord(origin.z + range);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos pos = entry.getKey();
                    BlockEntity block = entry.getValue();
                    if (pos.equals(excluded) || block.isRemoved() || pos.getCenter().distanceToSqr(origin) > limit
                            || container != null && !block.getBlockState().is(container))
                        continue;
                    sources.add(new Source(pos::getCenter, Optional.of(pos),
                            () -> openBlock(context, level, block, origin, limit)));
                }
            }
        }
        List<Entity> moving = container == null ? level.getEntities((Entity) null, AABB.ofSize(origin, range * 2, range * 2, range * 2),
                candidate -> candidate.isAlive() && candidate.distanceToSqr(origin) <= limit
                        && candidate.getCapability(Capabilities.Item.ENTITY_AUTOMATION, Direction.DOWN) != null) : List.of();
        for (Entity entity : moving) {
            sources.add(new Source(() -> entity.getBoundingBox().getCenter(), Optional.empty(), () -> {
                if (!entity.isAlive() || entity.level() != level || entity.distanceToSqr(origin) > limit
                        || !allowed(context, entity.blockPosition())) return List.of();
                ResourceHandler<ItemResource> handler = entity.getCapability(Capabilities.Item.ENTITY_AUTOMATION, Direction.DOWN);
                return handler == null ? List.of() : List.of(handler);
            }));
        }
        sources.sort(Comparator.comparingDouble(source -> source.position().distanceToSqr(origin)));
        return sources;
    }

    static Source backpack(SpiritContext context) {
        return new Source(context.player()::getEyePosition, Optional.empty(),
                () -> List.of(PlayerInventoryWrapper.of(context.player()).getMainSlots()), true);
    }

    private static List<ResourceHandler<ItemResource>> openBlock(SpiritContext context, ServerLevel level,
                                                                 BlockEntity block, Vec3 origin, double limit) {
        BlockPos pos = block.getBlockPos();
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null || chunk.getBlockEntities().get(pos) != block || block.isRemoved()) return List.of();
        ServerPlayer player = context.player();
        if (blockedForPull(block, player)) return List.of();
        BlockState state = chunk.getBlockState(pos);
        BlockPos other = null;
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (other.getCenter().distanceToSqr(origin) > limit || !level.hasChunkAt(other)
                    || blockedForPull(level.getBlockEntity(other), player)) return List.of();
        }
        List<ResourceHandler<ItemResource>> handlers = blockHandlers(level, pos);
        if (handlers.isEmpty() || !allowed(context, pos) || other != null && !allowed(context, other)) return List.of();
        return handlers;
    }

    private static boolean blockedForPull(@Nullable BlockEntity block, ServerPlayer player) {
        if (block != null && new SpiritTarget.Fixed(block).identity().isPresent())
            return true;
        return !canReadInventory(block, player);
    }

    public static boolean canReadInventory(@Nullable BlockEntity block, ServerPlayer player) {
        // Reading slots must not create loot from an unopened loot table.
        return !(block instanceof RandomizableContainerBlockEntity random && random.getLootTable() != null)
                && !(block instanceof BaseContainerBlockEntity container && !container.canOpen(player));
    }

    private static boolean allowed(SpiritContext context, BlockPos pos) {
        ServerPlayer player = context.player();
        return player.isAlive() && !player.isSpectator() && player.mayInteract(player.level(), pos)
                && !NeoForge.EVENT_BUS.post(new SpiritAccessEvent(context, EXTRACT, Optional.of(pos))).isCanceled();
    }

    private static List<ResourceHandler<ItemResource>> blockHandlers(ServerLevel level, BlockPos pos) {
        ArrayList<ResourceHandler<ItemResource>> handlers = new ArrayList<>();
        for (Direction face : FACES) {
            ResourceHandler<ItemResource> handler = level.getCapability(Capabilities.Item.BLOCK, pos, face);
            if (handler != null && !handlers.contains(handler)) handlers.add(handler);
        }
        if (handlers.isEmpty()) {
            ResourceHandler<ItemResource> handler = level.getCapability(Capabilities.Item.BLOCK, pos, null);
            if (handler != null) handlers.add(handler);
        }
        return handlers;
    }

    /**
     * Plan a fixed companion's load, trying nearby containers before the requester's main inventory.
     */
    public static Optional<Plan> forMachine(SpiritContext context, Request request) {
        if (!(context.target() instanceof SpiritTarget.Fixed)) return Optional.empty();
        List<Source> nearby = nearMachine(context);
        Plan plan = plan(request, nearby);
        if (plan != null) return Optional.of(plan);
        ArrayList<Source> sources = new ArrayList<>(nearby);
        sources.add(backpack(context));
        return Optional.ofNullable(plan(request, sources));
    }

    static List<Source> nearMachine(SpiritContext context) {
        return nearMachine(context, null);
    }

    static List<Source> nearMachine(SpiritContext context, @Nullable Block container) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity))) return List.of();
        return nearby(context, context.origin(), range(context), blockEntity.getBlockPos(), container);
    }

    static @Nullable Plan plan(Request request, List<Source> sources) {
        return plan(sources, (resource, source) -> resource.is(request.item()) ? request.amount() : 0, null);
    }

    static List<Pickup> fetchPlan(FetchRequest request, List<Source> sources) {
        Item item = request.material().left().orElse(null);
        if (item != null) {
            Plan plan = plan(new Request(item, request.amount()), sources);
            return plan == null ? List.of() : plan.withdrawals().stream()
                    .map(stop -> new Pickup(stop.source(), plan.resource(), stop.amount())).toList();
        }
        List<Pickup> pickups = new ArrayList<>();
        int remaining = request.amount();
        try (Transaction simulate = Transaction.openRoot()) {
            for (Source source : sources) {
                List<ResourceHandler<ItemResource>> handlers = source.open().get();
                Set<ItemResource> variants = new LinkedHashSet<>();
                for (ResourceHandler<ItemResource> handler : handlers) {
                    for (int slot = 0; slot < handler.size(); slot++) {
                        ItemResource resource = handler.getResource(slot);
                        if (!resource.isEmpty() && request.matches(resource) && !carriesSpirit(resource))
                            variants.add(resource);
                    }
                }
                for (ItemResource resource : variants) {
                    int count = extract(handlers, resource, remaining, simulate);
                    if (count == 0) continue;
                    pickups.add(new Pickup(source, resource, count));
                    remaining -= count;
                    if (remaining == 0) return List.copyOf(pickups);
                }
            }
        }
        return List.of();
    }

    static @Nullable Plan fromSource(Source source, Item item) {
        List<ResourceHandler<ItemResource>> handlers = source.open().get();
        Set<ItemResource> variants = new LinkedHashSet<>();
        for (ResourceHandler<ItemResource> handler : handlers) {
            for (int slot = 0; slot < handler.size(); slot++) {
                ItemResource resource = handler.getResource(slot);
                if (resource.is(item) && !carriesSpirit(resource)) variants.add(resource);
            }
        }
        try (Transaction simulate = Transaction.openRoot()) {
            for (ItemResource resource : variants) {
                int count = extract(handlers, resource, Math.min(64, resource.getMaxStackSize()), simulate);
                if (count > 0) return new Plan(resource, count, List.of(new Withdrawal(source, count)));
            }
        }
        return null;
    }

    static boolean returnTo(Source source, ItemResource resource, int amount, TransactionContext transaction) {
        for (ResourceHandler<ItemResource> handler : source.open().get()) {
            amount -= handler.insert(resource, amount, transaction);
            if (amount == 0) return true;
        }
        return false;
    }

    /**
     * The requested amount may increase if the plan includes a farther source.
     */
    static @Nullable Plan plan(List<Source> sources, ToIntBiFunction<ItemResource, Source> amountFor,
                               @Nullable TransactionContext parent) {
        ArrayList<OpenedSource> opened = new ArrayList<>();
        LinkedHashSet<ItemResource> variants = new LinkedHashSet<>();
        for (Source source : sources) {
            List<ResourceHandler<ItemResource>> handlers = source.open().get();
            if (handlers.isEmpty()) continue;
            opened.add(new OpenedSource(source, handlers));
            for (ResourceHandler<ItemResource> handler : handlers) {
                for (int slot = 0; slot < handler.size(); slot++) {
                    ItemResource resource = handler.getResource(slot);
                    if (!resource.isEmpty() && amountFor.applyAsInt(resource, source) > 0 && !carriesSpirit(resource))
                        variants.add(resource);
                }
            }
        }
        for (ItemResource resource : variants) {
            try (Transaction simulate = Transaction.open(parent)) {
                ArrayList<Withdrawal> stops = new ArrayList<>();
                int collected = 0;
                int required = 0;
                for (OpenedSource source : opened) {
                    int amount = amountFor.applyAsInt(resource, source.source());
                    if (amount <= 0) continue;
                    int target = Math.max(required, amount);
                    int extracted = extract(source.handlers(), resource, target - collected, simulate);
                    if (extracted == 0) continue;
                    stops.add(new Withdrawal(source.source(), extracted));
                    required = target;
                    collected += extracted;
                    if (collected == required) return new Plan(resource, required, List.copyOf(stops));
                }
            }
        }
        return null;
    }

    private static int extract(List<ResourceHandler<ItemResource>> handlers, ItemResource resource, int amount,
                               TransactionContext transaction) {
        int extracted = 0;
        for (ResourceHandler<ItemResource> handler : handlers) {
            extracted += handler.extract(resource, amount - extracted, transaction);
            if (extracted == amount) break;
        }
        return extracted;
    }

    public static boolean carriesSpirit(ItemResource resource) {
        ItemStack stack = resource.toStack();
        SpiritTarget.Carried target = new SpiritTarget.Carried(stack);
        return target.identity().isPresent() || target.data().blockType().isPresent();
    }

    public record Request(Item item, int amount) {
        public Request {
            if (item == Items.AIR || amount < 1 || amount > 64)
                throw new IllegalArgumentException("Invalid material request");
        }

        public String arguments() {
            return this.amount + " " + BuiltInRegistries.ITEM.getKey(this.item);
        }
    }

    public record FetchRequest(Either<Item, TagKey<Item>> material, int amount) {
        public FetchRequest {
            if (material.left().filter(item -> item == Items.AIR).isPresent() || amount < 1 || amount > 64)
                throw new IllegalArgumentException("Invalid material request");
        }

        public String arguments() {
            return this.amount + " " + this.material.map(item -> BuiltInRegistries.ITEM.getKey(item).toString(),
                    tag -> "#" + tag.location());
        }

        public boolean matches(ItemResource resource) {
            return this.material.map(resource::is, tag -> resource.value().builtInRegistryHolder().is(tag));
        }

        public Component name() {
            return this.material.map(item -> item.getDefaultInstance().getHoverName(), tag ->
                    Component.translatableWithFallback(Tags.getTagTranslationKey(tag), "#" + tag.location()));
        }

        Component name(ItemResource item) {
            return this.material.left().isPresent() ? item.toStack().getHoverName() : this.name();
        }
    }

    record Pickup(Source source, ItemResource resource, int amount) {
        boolean extract(TransactionContext transaction) {
            return MaterialSources.extract(this.source.open().get(), this.resource, this.amount, transaction) == this.amount;
        }
    }

    record Source(Supplier<Vec3> location, Optional<BlockPos> block, Supplier<List<ResourceHandler<ItemResource>>> open,
                  boolean backpack) {
        Source(Supplier<Vec3> location, Optional<BlockPos> block, Supplier<List<ResourceHandler<ItemResource>>> open) {
            this(location, block, open, false);
        }

        Vec3 position() {
            return this.location.get();
        }
    }

    record Withdrawal(Source source, int amount) {
        boolean extract(ItemResource resource, TransactionContext transaction) {
            return this.extract(resource, this.amount, transaction);
        }

        boolean extract(ItemResource resource, int amount, TransactionContext transaction) {
            return MaterialSources.extract(this.source.open().get(), resource, amount, transaction) == amount;
        }
    }

    public static final class Plan {
        private final ItemResource resource;
        private final int amount;
        private final List<Withdrawal> withdrawals;

        private Plan(ItemResource resource, int amount, List<Withdrawal> withdrawals) {
            this.resource = resource;
            this.amount = amount;
            this.withdrawals = withdrawals;
        }

        public ItemResource resource() {
            return this.resource;
        }

        int amount() {
            return this.amount;
        }

        List<Withdrawal> withdrawals() {
            return this.withdrawals;
        }

        /**
         * Extract all planned amounts. The caller commits only after inserting into its destination.
         */
        public boolean extract(TransactionContext transaction) {
            return this.extract(this.amount, transaction);
        }

        boolean extract(int amount, TransactionContext transaction) {
            if (amount < 0 || amount > this.amount) return false;
            for (Withdrawal withdrawal : this.withdrawals) {
                if (amount == 0) break;
                int count = Math.min(amount, withdrawal.amount());
                if (!withdrawal.extract(this.resource, count, transaction)) return false;
                amount -= count;
            }
            return true;
        }
    }

    private record OpenedSource(Source source, List<ResourceHandler<ItemResource>> handlers) {
    }
}
