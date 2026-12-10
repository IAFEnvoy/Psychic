package com.iafenvoy.psychictest;

import com.google.gson.JsonParser;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.api.TaskMana;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.attachment.CarrierRecoveryData;
import com.iafenvoy.psychic.data.RecoveryToken;
import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritNames;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.runtime.BlockSpiritTransfer;
import com.iafenvoy.psychic.runtime.CarrierRecovery;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@Mod("psychic_test")
public final class CodeSafetyTests {
    public CodeSafetyTests(IEventBus bus) {
        DeferredRegister<Consumer<GameTestHelper>> functions = DeferredRegister.create(Registries.TEST_FUNCTION, "psychic_test");
        functions.register("task_mana_bounds", () -> CodeSafetyTests::taskManaBounds);
        functions.register("block_spirit_component", () -> CodeSafetyTests::blockSpiritComponent);
        functions.register("cancel_before_charge", () -> CodeSafetyTests::cancelBeforeCharge);
        functions.register("fragment_delivery_retry", () -> CodeSafetyTests::fragmentDeliveryRetry);
        functions.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> functions.getEntries().forEach(function -> {
            Identifier id = function.getId();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id, new TestEnvironmentDefinition.AllOf(List.of()));
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id),
                    new TestData<>(environment, Identifier.parse("saturn:gametest/empty"), 100, 0, true)));
        }));
    }

    private static void taskManaBounds(GameTestHelper helper) {
        TaskMana oversized = TaskMana.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("""
                        {"mana_per_second": 1e100, "minimum_mana": 1e100, "instant_mana": 1e100, "transfer_mana": 1e100}
                        """)).getOrThrow();
        helper.assertTrue(oversized.manaPerTick() == Integer.MAX_VALUE && oversized.minimumUnits() == Integer.MAX_VALUE
                && oversized.instantUnits() == Integer.MAX_VALUE && oversized.transferUnits() == Integer.MAX_VALUE,
                "mana conversion saturates instead of wrapping into a negative credit");
        helper.succeed();
    }

    private static void blockSpiritComponent(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, Blocks.FURNACE);
        FurnaceBlockEntity furnace = helper.getBlockEntity(BlockPos.ZERO, FurnaceBlockEntity.class);
        SpiritTarget.Fixed original = new SpiritTarget.Fixed(furnace);
        UUID identity = UUID.randomUUID();
        original.identity(new SpiritIdentity(identity, Optional.empty(), Psychic.id("furnace"), SpiritNames.EMPTY));
        original.growth(new SpiritGrowth(2_000_000, 0));

        List<ItemStack> drops = BlockSpiritTransfer.drops(Blocks.FURNACE.defaultBlockState(), furnace,
                List.of(new ItemStack(Items.FURNACE)));
        ItemStack carrier = drops.getFirst();
        helper.assertTrue(carrier.has(PsychicDataComponents.SPIRIT_DATA), "furnace item carries spirit data");

        ServerLevel level = helper.getLevel();
        FurnaceBlockEntity placed = new FurnaceBlockEntity(furnace.getBlockPos(), furnace.getBlockState());
        placed.setLevel(level);
        placed.applyComponentsFromItemStack(carrier);
        SpiritTarget.Fixed restored = new SpiritTarget.Fixed(placed);
        helper.assertValueEqual(restored.identity().orElseThrow().id(), identity,
                "placing the item restores its spirit");
        helper.assertFalse(placed.components().has(PsychicDataComponents.SPIRIT_DATA.get()),
                "the placed block does not keep an extra serialized copy of its spirit");

        restored.growth(new SpiritGrowth(1_500_000, 500));
        placed.setComponents(DataComponentMap.builder().set(PsychicDataComponents.SPIRIT_DATA,
                carrier.get(PsychicDataComponents.SPIRIT_DATA)).build());
        placed.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(),
                placed.saveWithoutMetadata(level.registryAccess())));
        helper.assertFalse(placed.components().has(PsychicDataComponents.SPIRIT_DATA.get()), "legacy item snapshot removed");
        helper.assertValueEqual(restored.growth().orElseThrow(), new SpiritGrowth(1_500_000, 500), "live growth retained");
        helper.succeed();
    }

    private static void cancelBeforeCharge(GameTestHelper helper) {
        TaskScheduler scheduler = new TaskScheduler();
        Identifier id = Identifier.parse("psychic_test:cancel_before_charge");
        TaskPolicy policy = new TaskPolicy(TaskPolicy.Kind.ACTIVE, 0, List.of(), List.of(), true, true, 0, 0, 0, 1);
        SpiritContext.Task task = new SpiritContext.Task(id, policy.type(), policy, false, TaskMana.FREE);
        List<String> calls = new ArrayList<>();
        scheduler.submit(task, new TaskExecution() {
            @Override
            public boolean prepareTick(boolean starting) {
                scheduler.cancel(id);
                return true;
            }

            @Override
            public boolean manaForTick(boolean starting, boolean charge) {
                if (charge) calls.add("charged");
                return true;
            }

            @Override
            public boolean tick() {
                calls.add("ran");
                return true;
            }

            @Override
            public void stopped(End reason) {
                calls.add(reason.name());
            }
        }, 0);
        scheduler.tick(1);
        helper.assertValueEqual(calls, List.of("CANCELLED"), "callbacks after cancellation");
        helper.succeed();
    }

    private static void fragmentDeliveryRetry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "RecoveryTest"),
                ClientInformation.createDefault()) {
            @Override
            public void sendSystemMessage(@NonNull Component message) {
            }
        };
        owner.setPos(helper.absolutePos(BlockPos.ZERO).getCenter());
        owner.getAbilities().instabuild = true;
        Inventory inventory = owner.getInventory();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) inventory.setItem(slot, new ItemStack(Items.STONE, 64));
        RecoveryToken token = new RecoveryToken(UUID.randomUUID(), UUID.randomUUID());
        CarrierRecoveryData recovery = CarrierRecoveryData.of(owner);
        recovery.save(token.spirit(), new CarrierRecoveryData.Pending(token.fracture(), new ItemStack(Items.IRON_SWORD), false));
        Consumer<EntityJoinLevelEvent> denyDrop = event -> {
            if (event.getEntity() instanceof ItemEntity item && token.equals(item.getItem().get(PsychicDataComponents.RECOVERY_TOKEN)))
                event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(denyDrop);
        try {
            CarrierRecovery.deliverFragments(owner);
            helper.assertValueEqual(recovery.unissuedFragments(), List.of(token), "fragment is pending after rejected spawn");
        } finally {
            NeoForge.EVENT_BUS.unregister(denyDrop);
        }
        CarrierRecovery.deliverFragments(owner);
        CarrierRecovery.deliverFragments(owner);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(owner.position(), 4, 4, 4),
                item -> token.equals(item.getItem().get(PsychicDataComponents.RECOVERY_TOKEN)));
        try {
            helper.assertValueEqual(drops.size(), 1, "one live fragment after retry");
            helper.assertValueEqual(drops.getFirst().getTarget(), owner.getUUID(), "fragment owner");
            helper.assertTrue(recovery.unissuedFragments().isEmpty(), "successful delivery marked issued");
        } finally {
            drops.forEach(ItemEntity::discard);
        }
        helper.succeed();
    }
}
