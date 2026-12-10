package com.iafenvoy.psychic.command;

import com.iafenvoy.assistant.text.TextAnnotations;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.attachment.LivingSpiritData;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritNames;
import com.iafenvoy.psychic.menu.CarrierTransferMenu;
import com.iafenvoy.psychic.runtime.*;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;

@EventBusSubscriber
public final class PsychicCommands {
    private PsychicCommands() {
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(Psychic.MOD_ID)
                .executes(context -> list(context.getSource().getPlayerOrException()))
                .then(Commands.literal("list").executes(context -> list(context.getSource().getPlayerOrException())))
                .then(Commands.literal("awaken").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(context -> awaken(context.getSource().getPlayerOrException(), false))
                        .then(Commands.literal("block").executes(context -> awaken(context.getSource().getPlayerOrException(), true))))
                .then(Commands.literal("select").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(context -> select(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "name")))))
                .then(Commands.literal("achievements").executes(context -> achievements(context.getSource().getPlayerOrException())))
                .then(Commands.literal("transfer").executes(context -> CarrierTransferMenu.open(context.getSource().getPlayerOrException())))
                .then(Commands.literal("recover").executes(context -> CarrierTransferMenu.openRecovery(context.getSource().getPlayerOrException()))
                        .then(Commands.literal("list").executes(context -> CarrierRecovery.list(context.getSource().getPlayerOrException()))))
                .then(Commands.literal("equip").executes(context -> equip(context.getSource().getPlayerOrException())))
                .then(nameCommand("name", false, NameEdit.PRIMARY))
                .then(aliasCommands(false))
                .then(Commands.literal("block")
                        .then(nameCommand("name", true, NameEdit.PRIMARY))
                        .then(aliasCommands(true)))
                .then(Commands.literal("assist")
                        .then(Commands.literal("on").executes(context -> assist(context.getSource().getPlayerOrException(), true)))
                        .then(Commands.literal("off").executes(context -> assist(context.getSource().getPlayerOrException(), false)))));
    }

    private static int achievements(ServerPlayer player) {
        SpiritTarget target = selected(player, SpiritService.nearby(player)).orElse(null);
        if (target == null) return tell(player, "psychic.reply.no_target");
        List<Component> entries = SpiritAchievements.describe(player.level(), target);
        if (entries.isEmpty()) return tell(player, "psychic.achievement.empty");
        player.sendSystemMessage(Component.translatable("psychic.achievement.header", SpiritService.name(target))
                .withStyle(ChatFormatting.AQUA));
        entries.forEach(player::sendSystemMessage);
        return entries.size();
    }

    private static int equip(ServerPlayer player) {
        List<SpiritTarget> carried = new ArrayList<>(SpiritService.carried(player));
        SpiritTarget target = selected(player, carried).orElse(null);
        if (!(target instanceof SpiritTarget.Carried item)) {
            player.sendSystemMessage(Component.translatable(carried.isEmpty() ? "psychic.reply.no_target" : "psychic.reply.ambiguous"));
            return 0;
        }
        Result<Component> result = SpiritCompanions.equip(player, item);
        SpiritService.reply(player, item, result);
        return result.getFailure().isEmpty() ? 1 : 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> aliasCommands(boolean block) {
        return Commands.literal("alias")
                .then(nameCommand("add", block, NameEdit.ADD_ALIAS))
                .then(nameCommand("remove", block, NameEdit.REMOVE_ALIAS));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> nameCommand(String literal, boolean block, NameEdit edit) {
        return Commands.literal(literal).then(Commands.argument("name", StringArgumentType.greedyString())
                .executes(context -> editName(context.getSource().getPlayerOrException(),
                        StringArgumentType.getString(context, "name"), block, edit)));
    }

    public static void chat(ServerPlayer player, String input, TextAnnotations annotations) {
        String text = input.substring(1).strip();
        if (text.isBlank() || !player.isAlive() || player.isSpectator()) return;
        SpiritTaskRouter.clearChoices(player);
        int start = input.indexOf(text, 1);
        TextAnnotations mentions = annotations.slice(start, start + text.length());
        List<SpiritTarget> available = SpiritService.nearby(player);
        String lower = text.toLowerCase(Locale.ROOT);
        for (String prefix : List.of("这台 ", "this ")) {
            if (!lower.startsWith(prefix)) continue;
            SpiritService.lookedAt(player).filter(available::contains).ifPresentOrElse(
                    target -> route(player, List.of(target), text, prefix.length(), mentions),
                    () -> player.sendSystemMessage(Component.translatable("psychic.reply.no_target")));
            return;
        }
        for (String prefix : List.of("全队 ", "team ")) {
            if (!lower.startsWith(prefix)) continue;
            String command = lower.substring(prefix.length()).strip();
            if (command.equals("回背") || command.equals("back")) {
                SpiritTeam.cancelPending(player);
                List<SpiritTarget.Carried> team = SpiritService.carried(player);
                if (team.isEmpty()) player.sendSystemMessage(Component.translatable("psychic.reply.no_target"));
                team.forEach(target -> SpiritService.reply(player, target,
                        SpiritService.execute(player, target, Psychic.id("back"), "", Optional.empty())));
            } else {
                int offset = text.length() - command.length();
                String action = text.substring(offset);
                TextAnnotations hints = mentions.slice(offset, text.length());
                MaterialWords words = MaterialWords.fromAnnotations(action, hints);
                if (!SpiritTeam.route(player, action, words) && !SpiritTaskRouter.routeTeamWithModel(player, action, words, hints))
                    player.sendSystemMessage(Component.translatable("psychic.reply.team"));
            }
            return;
        }

        int longest = 0;
        List<SpiritTarget> matches = new ArrayList<>();
        for (SpiritTarget target : available) {
            Component name = SpiritService.objectName(target);
            int length = Math.max(target.names().matchingPrefixLength(text), addressAliases(player, target).matchingPrefixLength(text));
            if (name.getContents() instanceof PlainTextContents)
                length = Math.max(length, SpiritNames.matchingPrefixLength(text, name.getString()));
            length = Math.max(length, objectPrefixLength(text, mentions, target));
            if (length == 0 || length < longest) continue;
            if (length > longest) {
                longest = length;
                matches.clear();
            }
            matches.add(target);
        }
        if (!matches.isEmpty()) {
            route(player, matches, text, longest, mentions);
            return;
        }
        MaterialWords words = MaterialWords.fromAnnotations(text, mentions);
        if (SpiritTeam.route(player, text, words)) return;
        Optional<SpiritTarget> selected = selected(player, available);
        if (selected.isPresent()) SpiritTaskRouter.route(player, List.of(selected.get()), text, words, mentions);
        else if (!SpiritTaskRouter.routeTeamWithModel(player, text, words, mentions))
            player.sendSystemMessage(Component.translatable(available.isEmpty()
                    ? "psychic.reply.no_target" : "psychic.reply.ambiguous"));
    }

    private static SpiritNames addressAliases(ServerPlayer player, SpiritTarget target) {
        return SpiritService.definition(player.level(), target)
                .map(entry -> entry.value().addressAliases()).orElse(SpiritNames.EMPTY);
    }

    private static int objectPrefixLength(String text, TextAnnotations mentions, SpiritTarget target) {
        Identifier registry;
        Identifier id;
        if (target instanceof SpiritTarget.Carried(ItemStack stack)) {
            registry = Registries.ITEM.identifier();
            id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        } else {
            registry = Registries.BLOCK.identifier();
            id = BuiltInRegistries.BLOCK.getKey(((SpiritTarget.Fixed) target).blockEntity().getBlockState().getBlock());
        }
        int length = SpiritNames.matchingPrefixLength(text, id.toString());
        for (TextAnnotations.Reference ref : mentions.references()) {
            if (ref.span().start() == 0 && ref.span().end() < text.length() && Character.isWhitespace(text.charAt(ref.span().end()))
                    && ref.candidates().stream().anyMatch(candidate -> !candidate.tag()
                    && candidate.registry().equals(registry) && candidate.id().equals(id)))
                length = Math.max(length, ref.span().end());
        }
        return length;
    }

    private static void route(ServerPlayer player, List<? extends SpiritTarget> targets, String text, int start, TextAnnotations mentions) {
        String action = text.substring(start).strip();
        if (action.isEmpty()) return;
        int offset = text.indexOf(action, start);
        TextAnnotations annotations = mentions.slice(offset, offset + action.length());
        SpiritTaskRouter.route(player, targets, action, MaterialWords.fromAnnotations(action, annotations), annotations);
    }

    public static Optional<SpiritTarget> selected(ServerPlayer player, List<SpiritTarget> targets) {
        Optional<UUID> id = LivingSpiritData.existing(player).flatMap(LivingSpiritData::selection);
        Optional<SpiritTarget> selected = id.flatMap(value -> targets.stream().filter(target -> target.identity().orElseThrow().id().equals(value)).findFirst());
        return selected.isPresent() || targets.size() != 1 ? selected : Optional.of(targets.getFirst());
    }

    private static int list(ServerPlayer player) {
        List<SpiritTarget> targets = SpiritService.nearby(player);
        if (targets.isEmpty()) player.sendSystemMessage(Component.translatable("psychic.reply.no_target"));
        for (int index = 0; index < targets.size(); index++) {
            SpiritTarget target = targets.get(index);
            Component detail = switch (target) {
                case SpiritTarget.Carried carried ->
                        Component.translatable("psychic.reply.pose." + carried.state().pose().getSerializedName());
                case SpiritTarget.Fixed fixed -> Component.literal(fixed.blockEntity().getBlockPos().toShortString());
            };
            player.sendSystemMessage(Component.translatable("psychic.command.entry", index + 1, SpiritService.name(target), detail));
        }
        return targets.size();
    }

    private static int select(ServerPlayer player, String value) {
        List<SpiritTarget> targets = SpiritService.nearby(player);
        List<SpiritTarget> matches;
        try {
            int index = Integer.parseInt(value) - 1;
            matches = index >= 0 && index < targets.size() ? List.of(targets.get(index)) : List.of();
        } catch (NumberFormatException ignored) {
            matches = targets.stream().filter(target -> target.names().matches(value)).toList();
            if (matches.isEmpty())
                matches = targets.stream().filter(target -> addressAliases(player, target).matches(value)
                        || SpiritService.objectName(target).getString().equalsIgnoreCase(value)).toList();
        }
        if (matches.size() != 1)
            return tell(player, matches.isEmpty() ? "psychic.reply.no_target" : "psychic.reply.ambiguous");
        SpiritTarget target = matches.getFirst();
        LivingSpiritData.of(player).select(target.identity().orElseThrow().id());
        SpiritWheel.invalidate(player);
        return tell(player, "psychic.reply.selected", SpiritService.name(target));
    }

    private static int awaken(ServerPlayer player, boolean block) {
        SpiritTarget target = block ? SpiritService.lookedAt(player).orElse(null) : new SpiritTarget.Carried(player.getMainHandItem());
        if (target == null) return tell(player, "psychic.reply.no_target");
        Result<Component> result = SpiritService.forceAwaken(player, target);
        player.sendSystemMessage(SpiritReplies.message(result));
        return result.getFailure().isEmpty() ? 1 : 0;
    }

    private static int editName(ServerPlayer player, String input, boolean block, NameEdit edit) {
        String name = input.strip();
        if (!SpiritNames.isValid(name)) return tell(player, "psychic.command.invalid_name");
        SpiritTarget target = block
                ? SpiritService.lookedAt(player).orElse(null)
                : selected(player, SpiritService.nearby(player)).orElse(null);
        if (target == null) return tell(player, "psychic.reply.no_target");
        SpiritIdentity identity = target.identity().orElse(null);
        if (identity == null) return tell(player, "psychic.reply.no_target");
        if (!SpiritService.available(player, target, identity))
            return tell(player, "psychic.reply.access");
        if (edit == NameEdit.PRIMARY) {
            target.names(target.names().withPrimary(name));
            return tell(player, "psychic.command.renamed", SpiritService.name(target));
        }
        SpiritNames names = target.names();
        if (edit == NameEdit.ADD_ALIAS) {
            if (names.primary().isEmpty()) return tell(player, "psychic.command.primary_required");
            if (names.matches(name)) return tell(player, "psychic.command.name_exists", name);
            target.names(names.withAlias(name));
            return tell(player, "psychic.command.alias_added", name);
        }
        SpiritNames updated = names.withoutAlias(name);
        if (updated.equals(names)) return tell(player, "psychic.command.alias_missing", name);
        target.names(updated);
        return tell(player, "psychic.command.alias_removed", name);
    }

    private static int assist(ServerPlayer player, boolean enabled) {
        SpiritTarget target = selected(player, SpiritService.nearby(player)).orElse(null);
        if (!(target instanceof SpiritTarget.Carried carried)) return tell(player, "psychic.reply.no_target");
        target.state(target.state().assisting(enabled));
        if (!enabled) SpiritService.endAssist(player, carried);
        return tell(player, enabled ? "psychic.command.assist_on" : "psychic.command.assist_off");
    }

    private static int tell(ServerPlayer player, String message, Object... arguments) {
        player.sendSystemMessage(Component.translatable(message, arguments));
        return 1;
    }

    private enum NameEdit {
        PRIMARY, ADD_ALIAS, REMOVE_ALIAS
    }

}
