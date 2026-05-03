package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.skullmod.SkullMod;
import com.skullmod.data.SkullData;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;
import java.util.Optional;

public class SkullCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("skull")
                .requires(src -> src.hasPermission(2))

                .then(Commands.literal("give")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    SkullMod.getSkullManager().giveSkull(target);
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("Skull given to " + target.getGameProfile().getName())
                                                    .withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                })))

                .then(Commands.literal("remove")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    SkullMod.getSkullManager().removeSkull(target.getUUID());
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("Skull removed from " + target.getGameProfile().getName())
                                                    .withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                })))

                .then(Commands.literal("info")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    String name = target.getGameProfile().getName();
                                    Optional<SkullData> data = SkullMod.getSkullManager()
                                            .getSkullData(target.getUUID());
                                    if (data.isPresent()) {
                                        SkullData d = data.get();
                                        long now = Instant.now().getEpochSecond();
                                        long remaining = d.getRemainingSeconds(now);
                                        ctx.getSource().sendSuccess(() ->
                                                Component.literal(name + " has a skull (kills: " + d.getKillCount() + ")")
                                                        .withStyle(ChatFormatting.YELLOW), false);
                                        if (remaining >= 0) {
                                            long hours = remaining / 3600;
                                            long minutes = (remaining % 3600) / 60;
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal("Expires in: " + hours + "h " + minutes + "m")
                                                            .withStyle(ChatFormatting.GRAY), false);
                                        } else {
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal("Skull does not expire.")
                                                            .withStyle(ChatFormatting.GRAY), false);
                                        }
                                    } else {
                                        ctx.getSource().sendSuccess(() ->
                                                Component.literal(name + " does not have a skull.")
                                                        .withStyle(ChatFormatting.GRAY), false);
                                    }
                                    return 1;
                                })))

                .then(Commands.literal("list")
                        .executes(ctx -> {
                            int count = SkullMod.getSkullManager().getAllSkulls().size();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal("Skulled players: " + count)
                                            .withStyle(ChatFormatting.YELLOW), false);
                            for (SkullData d : SkullMod.getSkullManager().getAllSkulls()) {
                                ctx.getSource().sendSuccess(() ->
                                        Component.literal(" - " + d.getPlayerUuid() + " (kills: " + d.getKillCount() + ")")
                                                .withStyle(ChatFormatting.GRAY), false);
                            }
                            return 1;
                        }))

                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            // NeoForge auto-reloads the .toml files when they change on disk.
                            // This command re-applies the visual tab suffixes AND force-redraws
                            // every online player's tab so config edits are visible immediately.
                            SkullMod.getSkullManager().removeAllTabSuffixes();
                            SkullMod.getSkullManager().reapplyAllSuffixes();
                            if (SkullMod.getSkullManager().getTabManager() != null) {
                                SkullMod.getSkullManager().getTabManager().forceRefreshAll();
                            }
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal("SkullMod reloaded — tab redrawn for all players. "
                                            + "Edit files in config/skullmod/ — NeoForge picks up changes automatically.")
                                            .withStyle(ChatFormatting.GREEN), true);
                            return 1;
                        }))

                .then(Commands.literal("tabreload")
                        .executes(ctx -> {
                            // Lighter-weight than /skull reload — just force every player's
                            // tab to redraw from current config. Use this after editing
                            // tab.toml header/footer/animation strings.
                            if (SkullMod.getSkullManager().getTabManager() != null) {
                                SkullMod.getSkullManager().getTabManager().forceRefreshAll();
                            }
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal("Tab redrawn for all online players.")
                                            .withStyle(ChatFormatting.GREEN), true);
                            return 1;
                        }))

                .then(Commands.literal("features")
                        .executes(ctx -> { sendFeatures(ctx.getSource()); return 1; }))

                .then(Commands.literal("help")
                        .executes(ctx -> { sendHelp(ctx.getSource()); return 1; }))

                .executes(ctx -> { sendHelp(ctx.getSource()); return 1; })
        );
    }

    /**
     * Defer to {@link HelpCommand#sendSkulls(CommandSourceStack)} so /skull help,
     * /help skulls and /shop help all use the same renderer (single source of
     * truth as required by the help-system parity contract).
     */
    private static void sendHelp(CommandSourceStack src) {
        HelpCommand.sendSkulls(src);
    }

    private static void sendFeatures(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("=========== SkullMod Features ===========")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        featureLine(src, "Skulls",
                "Players who get killed wear a visible [SKULL] tag for a configurable time.");
        featureLine(src, "Item Currency",
                "Use any item (default: gold ingot) as the server's currency.");
        featureLine(src, "Pay Signs",
                "Right-click a [Pay] sign to send money to a player. Optionally emits a redstone pulse for automations.");
        featureLine(src, "Chest Shops",
                "Sign on top of a chest to sell items. The item floats above the chest like a hologram.");
        featureLine(src, "Big Tab List",
                "Multi-line header/footer plus optional sidebar slots showing rank, world, time, kills, deaths, K/D, etc.");
        featureLine(src, "Lightning on Death",
                "When a player dies, a harmless visual lightning bolt strikes them. Toggle in general.toml.");
        src.sendSuccess(() -> Component.literal("Edit config/skullmod/*.toml to tweak any feature.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
    }

    private static void helpLine(CommandSourceStack src, String cmd, String desc) {
        src.sendSuccess(() -> Component.literal(cmd).withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(" - " + desc).withStyle(ChatFormatting.GRAY)), false);
    }

    private static void featureLine(CommandSourceStack src, String name, String desc) {
        src.sendSuccess(() -> Component.literal("• " + name).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                .append(Component.literal(": " + desc).withStyle(ChatFormatting.GRAY)), false);
    }
}
