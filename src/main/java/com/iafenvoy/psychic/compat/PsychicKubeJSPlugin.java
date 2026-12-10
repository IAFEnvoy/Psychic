package com.iafenvoy.psychic.compat;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.action.ScriptCallbacks;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.SpiritAchievements;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.runtime.resulting.Result;
import dev.latvian.mods.kubejs.event.*;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PsychicKubeJSPlugin implements KubeJSPlugin {
    private static final EventGroup GROUP = EventGroup.of("PsychicEvents");
    private static final TargetedEventHandler<Identifier> ACTION = GROUP.server("action", () -> SpiritEvent.class)
            .requiredTarget(EventTargetType.ID).hasResult();
    private static final TargetedEventHandler<Identifier> TASK = GROUP.server("task", () -> SpiritEvent.class)
            .requiredTarget(EventTargetType.ID).hasResult();
    private static final TargetedEventHandler<Identifier> SLOT = GROUP.server("routingSlot", () -> RoutingSlotEvent.class)
            .requiredTarget(EventTargetType.ID);

    @Override
    public void init() {
        ScriptCallbacks.install(PsychicKubeJSPlugin::action,
                TASK::hasListeners,
                PsychicKubeJSPlugin::task);
        ScriptCallbacks.installSlots(PsychicKubeJSPlugin::slot);
    }

    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(GROUP);
    }

    private static Result<Component> action(Identifier id, SpiritContext context) {
        SpiritEvent event = new SpiritEvent(context);
        EventResult result = ACTION.post(event, id);
        if (result.interruptTrue()) {
            event.commitResults();
            return Result.success(event.message == null ? Component.translatable("psychic.reply.done") : event.message);
        }
        if (result.interruptFalse() && event.message != null) return SpiritReplies.error(event.message);
        return SpiritReplies.error("psychic.reply.script_unavailable");
    }

    private static boolean task(Identifier id, SpiritContext context, int tick) {
        SpiritEvent event = new SpiritEvent(context, tick);
        EventResult result = TASK.post(event, id);
        if (!result.interruptFalse()) event.commitResults();
        if (event.message != null) SpiritService.reply(context.player(), context.target(), event.message);
        return result.interruptTrue() || result.interruptFalse();
    }

    private static List<String> slot(Identifier id, ServerPlayer player, String text) {
        if (!SLOT.hasListeners(id)) return List.of();
        RoutingSlotEvent event = new RoutingSlotEvent(player, text);
        SLOT.post(event, id);
        return List.copyOf(event.candidates);
    }

    public static final class RoutingSlotEvent implements KubeEvent {
        private final ServerPlayer player;
        private final String text;
        private final List<String> candidates = new ArrayList<>();

        private RoutingSlotEvent(ServerPlayer player, String text) {
            this.player = player;
            this.text = text;
        }

        public ServerPlayer getPlayer() {
            return this.player;
        }

        public String getText() {
            return this.text;
        }

        public void addCandidate(String value) {
            if (value.length() <= 128 && !value.isBlank() && !this.candidates.contains(value) && this.candidates.size() < 17)
                this.candidates.add(value);
        }
    }

    public static final class SpiritEvent implements KubeEvent {
        private final SpiritContext context;
        private final int tick;
        private @Nullable Component message;
        private int results;
        private final Map<Identifier, Integer> achievementResults = new LinkedHashMap<>();

        private SpiritEvent(SpiritContext context) {
            this(context, 0);
        }

        private SpiritEvent(SpiritContext context, int tick) {
            this.context = context;
            this.tick = tick;
        }

        public int getTick() {
            return this.tick;
        }

        public ServerPlayer getPlayer() {
            return this.context.player();
        }

        public String getArguments() {
            return this.context.arguments();
        }

        public ItemStack getItem() {
            return this.context.target() instanceof SpiritTarget.Carried(
                    ItemStack stack
            ) ? stack.copy() : ItemStack.EMPTY;
        }

        public @Nullable BlockEntity getBlockEntity() {
            return this.context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity) ? blockEntity : null;
        }

        public @Nullable SpiritEntity getEntity() {
            return this.context.entity().orElse(null);
        }

        public Vec3 getOrigin() {
            return this.context.origin();
        }

        public void setReply(String text) {
            this.message = Component.literal(text.substring(0, Math.min(text.length(), 160)));
        }

        public void reportAchievementResult(Identifier result, int count) {
            if (count > 0) this.achievementResults.merge(result, count,
                    (left, right) -> (int) Math.min(Integer.MAX_VALUE, (long) left + right));
        }

        private void commitResults() {
            this.achievementResults.forEach((result, count) -> SpiritAchievements.result(this.context, result, count));
            SpiritProgression.award(this.context, this.results);
        }

        public void addResults(int count) {
            if (count > 0) this.results += Math.min(count, Integer.MAX_VALUE - this.results);
        }
    }
}
