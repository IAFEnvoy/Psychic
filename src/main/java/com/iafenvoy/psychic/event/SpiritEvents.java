package com.iafenvoy.psychic.event;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.config.PsychicServerConfig;
import com.iafenvoy.psychic.runtime.*;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber
public final class SpiritEvents {
    private static final int PLAYER_HIT_WINDOW = 100;
    private static final Map<ServerPlayer, Object2LongOpenHashMap<UUID>> PLAYER_HITS = new WeakHashMap<>();

    private SpiritEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chooseTask(ServerChatEvent event) {
        if (SpiritTaskRouter.choose(event.getPlayer(), event.getRawText().strip())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void awakenInAnvil(AnvilUpdateEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)
                || !PsychicServerConfig.INSTANCE.gameplay.anvilAwakening.getValue()
                || !event.getOutput().isEmpty() || !event.getRight().is(Items.NETHER_STAR)) return;

        ItemStack output = event.getLeft();
        if (SpiritService.awaken(player.level(), new SpiritTarget.Carried(output), player, true).getFailure().isPresent())
            return;

        String name = event.getName();
        if (name != null && !name.equals(output.getHoverName().getString())) {
            if (StringUtil.isBlank(name)) output.remove(DataComponents.CUSTOM_NAME);
            else output.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        }
        event.setOutput(output);
        event.setMaterialCost(1);
        event.setXpCost(1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void launchTossedSpirit(ItemTossEvent event) {
        if (!PsychicServerConfig.INSTANCE.gameplay.launchOnToss.getValue()
                || !(event.getPlayer() instanceof ServerPlayer player)
                || !SpiritCompanions.launchTossed(player, event.getEntity().getItem())) return;
        event.getEntity().setItem(ItemStack.EMPTY);
        event.setCanceled(true);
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
        Object2LongOpenHashMap<UUID> hits = PLAYER_HITS.computeIfAbsent(attacker, ignored -> new Object2LongOpenHashMap<>());
        hits.values().removeIf(time -> now - time > PLAYER_HIT_WINDOW);
        UUID targetId = target.getUUID();
        boolean previouslyHit = hits.containsKey(targetId);
        long previous = hits.put(targetId, now);
        return previouslyHit && previous < now;
    }

    private static void clearPlayerHits(ServerPlayer player) {
        PLAYER_HITS.remove(player);
        PLAYER_HITS.values().forEach(hits -> hits.removeLong(player.getUUID()));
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
        if (event.getLevel() instanceof ServerLevel level) {
            SpiritProgression.unload(level);
            SpiritTeam.unload(level);
        }
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer)
                && (SpiritCompanions.existingFlights(living).filter(flights -> !flights.isEmpty()).isPresent() || Arrays.stream(EquipmentSlot.values())
                .anyMatch(slot -> new SpiritTarget.Carried(living.getItemBySlot(slot)).identity().isPresent())))
            SpiritProgression.track(living);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SpiritCompanions.tick(player);
            CarrierRecovery.deliverFragments(player);
        }
    }

    @SubscribeEvent
    public static void equippedOwnerTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer) && living.isAlive()
                && living.level() instanceof ServerLevel && SpiritCompanions.existingFlights(living).filter(flights -> !flights.isEmpty()).isPresent())
            SpiritCompanions.tickEquippedOwner(living);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof LivingEntity living)
                || living instanceof ServerPlayer || SpiritCompanions.existingFlights(living).filter(flights -> !flights.isEmpty()).isEmpty())
            return;
        // Tracking can end while the chunk manager is iterating the owner's entity section.
        MinecraftServer server = level.getServer();
        server.schedule(new TickTask(server.getTickCount(), () -> SpiritCompanions.suspendEquipment(living)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void recallOnDeath(LivingDeathEvent event) {
        LivingEntity living = event.getEntity();
        if (!(living instanceof ServerPlayer) && living.level() instanceof ServerLevel && SpiritCompanions.existingFlights(living).filter(flights -> !flights.isEmpty()).isPresent())
            SpiritCompanions.recallEquipment(living);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerHits(player);
            SpiritTeam.cancelPending(player);
            SpiritTaskRouter.invalidate(player);
            SpiritWheel.invalidate(player);
            SpiritCompanions.suspend(player);
        }
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerHits(player);
            SpiritTeam.cancelPending(player);
            SpiritTaskRouter.invalidate(player);
            SpiritWheel.invalidate(player);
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
