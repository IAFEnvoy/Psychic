package com.iafenvoy.psychic.event;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.command.PsychicCommands;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.network.SpiritGrowthNetwork;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.*;
import com.iafenvoy.psychic.task.SpiritTasks;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.*;

@EventBusSubscriber(modid = Psychic.MOD_ID)
public final class SpiritEvents {
    private static final TagKey<Block> ATTUNEMENT_ORES =
            TagKey.create(Registries.BLOCK, Psychic.id("attunement_ores"));
    private static final int PLAYER_HIT_WINDOW = 100;
    private static final Map<ServerPlayer, Map<UUID, Long>> PLAYER_HITS = new WeakHashMap<>();

    private SpiritEvents() {
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        PsychicCommands.register(event.getDispatcher());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chooseTask(ServerChatEvent event) {
        if (SpiritTaskRouter.choose(event.getPlayer(), event.getRawText().strip())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        BlockEntity block = player.level().getBlockEntity(event.getPos());
        if (block != null) {
            SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
            if (target.state().isEmpty() && SpiritService.definition(player.level(), target).isPresent())
                target.state(SpiritState.dormant().withOwner(Optional.of(EntityReference.of(player))));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interactBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event instanceof SpiritBlockInteraction.RightClick || !(event.getEntity() instanceof ServerPlayer player)
                || event.getHand() != InteractionHand.MAIN_HAND
                || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) return;
        BlockEntity block = player.level().getBlockEntity(event.getPos());
        if (block == null) return;
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
        if (SpiritService.definition(player.level(), target).isEmpty()) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        player.sendSystemMessage(SpiritService.awaken(player, target).message());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interactItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !player.isShiftKeyDown()) return;
        SpiritTarget.Carried target = new SpiritTarget.Carried(event.getItemStack());
        if (SpiritService.definition(player.level(), target).isEmpty()) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        player.sendSystemMessage(SpiritService.awaken(player, target).message());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void kill(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Enemy) || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || !(attacker.level() instanceof ServerLevel level) || SpiritService.applyingAssist()
                || event.getSource().getDirectEntity() != attacker
                || !event.getSource().is(attacker instanceof ServerPlayer ? DamageTypes.PLAYER_ATTACK : DamageTypes.MOB_ATTACK))
            return;
        SpiritTarget.Carried target = new SpiritTarget.Carried(attacker.getMainHandItem());
        if (target.stack().isEmpty()) return;
        SpiritService.progress(level, target, attacker, SpiritService.KILL);
        if (!(attacker instanceof ServerPlayer) && target.state().filter(state -> !state.awakened()).isPresent())
            SpiritService.awakenEquipped(attacker, EquipmentSlot.MAINHAND);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void mine(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player) || player.isCreative()
                || !event.getState().is(ATTUNEMENT_ORES)) return;
        ItemStack stack = player.getMainHandItem();
        if (event.getTool().is(stack.getItem()) && stack.isCorrectToolForDrops(event.getState()))
            SpiritService.progress(player.level(), new SpiritTarget.Carried(stack), player, SpiritService.MINE);
    }

    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post event) {
        if (event.getHealthDamage() <= 0 || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || !(attacker.level() instanceof ServerLevel)
                || SpiritService.applyingAssist()) return;
        LivingEntity victim = event.getEntity();
        if (attacker == victim) return;
        if (attacker instanceof ServerPlayer player && victim instanceof ServerPlayer target && !repeatedPlayerHit(player, target))
            return;
        SpiritService.triggered(victim, SpiritService.HURT, attacker);
        if (!(attacker instanceof ServerPlayer) || event.getSource().getDirectEntity() == attacker
                && event.getSource().is(DamageTypes.PLAYER_ATTACK))
            SpiritService.triggered(attacker, SpiritService.HIT, victim);
    }

    private static boolean repeatedPlayerHit(ServerPlayer attacker, ServerPlayer target) {
        if (attacker.level() != target.level() || !attacker.canHarmPlayer(target) || !target.canHarmPlayer(attacker))
            return false;
        long now = attacker.level().getGameTime();
        Map<UUID, Long> hits = PLAYER_HITS.computeIfAbsent(attacker, ignored -> new HashMap<>());
        hits.values().removeIf(time -> now - time > PLAYER_HIT_WINDOW);
        Long previous = hits.put(target.getUUID(), now);
        return previous != null && previous < now;
    }

    private static void clearPlayerHits(ServerPlayer player) {
        PLAYER_HITS.remove(player);
        PLAYER_HITS.values().forEach(hits -> hits.remove(player.getUUID()));
    }

    @SubscribeEvent
    public static void serverStarted(ServerStartedEvent event) {
        SpiritTasks.validate(event.getServer().overworld());
        SpiritTaskRouter.start(event.getServer());
    }

    @SubscribeEvent
    public static void serverStopping(ServerStoppingEvent event) {
        SpiritTaskRouter.stop(event.getServer());
    }

    @SubscribeEvent
    public static void levelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            SpiritTasks.tick(level);
            SpiritProgression.tick(level);
            if (level.getGameTime() % 5 == 0) level.players().forEach(SpiritGrowthNetwork::sync);
        }
    }

    @SubscribeEvent
    public static void unloadLevel(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SpiritProgression.unload(level);
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer)
                && (living.hasData(PsychicRegistries.FLYING_SPIRITS) || Arrays.stream(EquipmentSlot.values())
                .anyMatch(slot -> living.getItemBySlot(slot).has(PsychicRegistries.ITEM_SPIRIT))))
            SpiritProgression.track(living);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SpiritCompanions.tick(player);
        }
    }

    @SubscribeEvent
    public static void equippedOwnerTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer) && living.isAlive()
                && living.level() instanceof ServerLevel && living.hasData(PsychicRegistries.FLYING_SPIRITS))
            SpiritCompanions.tickEquippedOwner(living);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof LivingEntity living)
                || living instanceof ServerPlayer || !living.hasData(PsychicRegistries.FLYING_SPIRITS)) return;
        // Tracking can end while the chunk manager is iterating the owner's entity section.
        MinecraftServer server = level.getServer();
        server.schedule(new TickTask(server.getTickCount(), () -> SpiritCompanions.suspendEquipment(living)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void recallOnDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer) && living.level() instanceof ServerLevel
                && living.hasData(PsychicRegistries.FLYING_SPIRITS)) SpiritCompanions.recallEquipment(living);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerHits(player);
            SpiritTaskRouter.invalidate(player);
            SpiritCompanions.suspend(player);
        }
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerHits(player);
            SpiritTaskRouter.invalidate(player);
            SpiritCompanions.suspend(player);
        }
    }

    @SubscribeEvent
    public static void dropSpirits(LivingDropsEvent event) {
        LivingEntity living = event.getEntity();
        if (living.level() instanceof ServerLevel level
                && (!(living instanceof ServerPlayer) || !level.getGameRules().get(GameRules.KEEP_INVENTORY)))
            SpiritCompanions.drop(living, event.getDrops());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void captureSpiritLoot(LivingDropsEvent event) {
        SpiritStorage.capture(event);
    }
}
