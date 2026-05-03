package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.manager.SkullManager;
import com.skullmod.storage.ModStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Server-wide leaderboards and playtime lookup.
 *
 *   /baltop          - top players by money (offline-aware)
 *   /killstop        - top players by PvP kills
 *   /deathstop       - top players by deaths
 *   /playtime        - your own total online time (across sessions)
 *   /playtime <name> - another player's playtime by cached username
 *
 * All commands work whether the listed players are currently online or not,
 * because ModStorage caches the username on every login.
 */
public final class LeaderboardCommand {

    private LeaderboardCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("baltop")
                .executes(LeaderboardCommand::doBalTop));

        dispatcher.register(Commands.literal("killstop")
                .executes(LeaderboardCommand::doKillsTop));

        dispatcher.register(Commands.literal("deathstop")
                .executes(LeaderboardCommand::doDeathsTop));

        dispatcher.register(Commands.literal("playtime")
                .executes(ctx -> showPlaytime(ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .executes(ctx -> showPlaytime(ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
    }

    private static int topN() {
        try { return Math.max(1, Config.TAB_LEADERBOARD_SIZE.get()); }
        catch (Throwable t) { return 10; }
    }

    // ---------- /baltop ----------

    private static int doBalTop(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        ModStorage st = SkullMod.getStorage();
        if (st == null) {
            ctx.getSource().sendFailure(Component.literal("Storage not initialised yet."));
            return 0;
        }
        List<Map.Entry<UUID, Double>> top = st.topBalances(topN());
        sendHeader(ctx.getSource(), "TOP MONEY", ChatFormatting.GOLD);
        if (top.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("  (no balances yet)")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        String sym = Config.CURRENCY_SYMBOL.get();
        for (int i = 0; i < top.size(); i++) {
            var e = top.get(i);
            String name = st.getName(e.getKey());
            String line = "  " + (i + 1) + ". " + name + " — "
                    + SkullManager.formatAmount(e.getValue()) + sym;
            final int rank = i + 1;
            ctx.getSource().sendSuccess(() -> Component.literal(line)
                    .withStyle(rank == 1 ? ChatFormatting.YELLOW : ChatFormatting.WHITE), false);
        }
        return 1;
    }

    // ---------- /killstop ----------

    private static int doKillsTop(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        ModStorage st = SkullMod.getStorage();
        if (st == null) {
            ctx.getSource().sendFailure(Component.literal("Storage not initialised yet."));
            return 0;
        }
        List<Map.Entry<UUID, Integer>> top = st.topKills(topN());
        sendHeader(ctx.getSource(), "TOP KILLS", ChatFormatting.RED);
        if (top.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("  (no kills yet)")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        for (int i = 0; i < top.size(); i++) {
            var e = top.get(i);
            String name = st.getName(e.getKey());
            String line = "  " + (i + 1) + ". " + name + " — " + e.getValue() + " kills";
            final int rank = i + 1;
            ctx.getSource().sendSuccess(() -> Component.literal(line)
                    .withStyle(rank == 1 ? ChatFormatting.YELLOW : ChatFormatting.WHITE), false);
        }
        return 1;
    }

    // ---------- /deathstop ----------

    private static int doDeathsTop(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        ModStorage st = SkullMod.getStorage();
        if (st == null) {
            ctx.getSource().sendFailure(Component.literal("Storage not initialised yet."));
            return 0;
        }
        List<Map.Entry<UUID, Integer>> top = st.topDeaths(topN());
        sendHeader(ctx.getSource(), "TOP DEATHS", ChatFormatting.DARK_RED);
        if (top.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("  (no deaths yet)")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        for (int i = 0; i < top.size(); i++) {
            var e = top.get(i);
            String name = st.getName(e.getKey());
            String line = "  " + (i + 1) + ". " + name + " — " + e.getValue() + " deaths";
            final int rank = i + 1;
            ctx.getSource().sendSuccess(() -> Component.literal(line)
                    .withStyle(rank == 1 ? ChatFormatting.YELLOW : ChatFormatting.WHITE), false);
        }
        return 1;
    }

    // ---------- /playtime ----------

    private static int showPlaytime(CommandSourceStack src, String targetName) {
        ModStorage st = SkullMod.getStorage();
        if (st == null) {
            src.sendFailure(Component.literal("Storage not initialised yet."));
            return 0;
        }
        UUID target;
        String displayName;
        if (targetName == null) {
            if (!(src.getEntity() instanceof net.minecraft.server.level.ServerPlayer self)) {
                src.sendFailure(Component.literal("Specify a player name from console."));
                return 0;
            }
            target = self.getUUID();
            displayName = self.getGameProfile().getName();
        } else {
            // Primary path: cached username index (works fully offline).
            UUID found = st.findUuidByName(targetName);
            // Fallback: a player who is online right now but never had their
            // name cached yet (extremely rare — name is cached on join).
            if (found == null && src.getServer() != null) {
                for (var op : src.getServer().getPlayerList().getPlayers()) {
                    if (op.getGameProfile().getName().equalsIgnoreCase(targetName)) {
                        found = op.getUUID(); break;
                    }
                }
            }
            if (found == null) {
                src.sendFailure(Component.literal("No data for player: " + targetName));
                return 0;
            }
            target = found;
            displayName = st.getName(target);
        }

        long ms = st.getPlayTimeMillis(target);
        // Add live session time if the player is online right now.
        if (src.getServer() != null) {
            for (var op : src.getServer().getPlayerList().getPlayers()) {
                if (op.getUUID().equals(target)) {
                    // Session time is tracked in PlayerJoinHandler; we don't
                    // have direct access. Leave the persisted value as-is —
                    // it'll get topped up on next logout.
                    break;
                }
            }
        }
        String pretty = formatPlayTime(ms);
        src.sendSuccess(() -> Component.literal("Playtime for " + displayName + ": " + pretty)
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static String formatPlayTime(long ms) {
        long totalSec = ms / 1000L;
        long days  = totalSec / 86400;
        long hours = (totalSec % 86400) / 3600;
        long mins  = (totalSec % 3600) / 60;
        if (days > 0)  return String.format(Locale.ROOT, "%dd %dh %dm", days, hours, mins);
        if (hours > 0) return String.format(Locale.ROOT, "%dh %dm", hours, mins);
        return mins + "m";
    }

    private static void sendHeader(CommandSourceStack src, String title, ChatFormatting color) {
        MutableComponent line = Component.literal("=== " + title + " ===")
                .withStyle(color, ChatFormatting.BOLD);
        src.sendSuccess(() -> line, false);
    }
}
