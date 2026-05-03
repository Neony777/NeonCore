package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.skullmod.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Top-level help menu for SkullMod.
 *
 * Registered under our own namespaced literals only — we deliberately do NOT
 * register "/help" or "/?" because Brigadier's literal registration overrides
 * any same-named literal from other mods (or vanilla), which would silently
 * hijack their help menus. Players can still discover the SkullMod menu via
 * tab-completion on "/sk", and /skull help also routes here.
 *
 *   /skullhelp          — shows the SkullMod category list
 *   /skullhelp <cat>    — drills into a category
 *   /skhelp             — short alias
 *
 * Categories: skulls, shops, economy, tab, signs, top, admin
 *
 * Each line in the menu is clickable: clicking it auto-fills the
 * corresponding command in the chat box (SUGGEST_COMMAND).
 */
public class HelpCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Only namespaced literals — never "/help" or "/?" so we don't
        // shadow other mods' / vanilla's help command.
        registerNamed(dispatcher, "skullhelp");
        registerNamed(dispatcher, "skhelp");
    }

    private static void registerNamed(CommandDispatcher<CommandSourceStack> dispatcher, String name) {
        dispatcher.register(Commands.literal(name)
                .executes(ctx -> { sendRoot(ctx.getSource()); return 1; })
                .then(Commands.literal("skulls")
                        .executes(ctx -> { sendSkulls(ctx.getSource()); return 1; }))
                .then(Commands.literal("shops")
                        .executes(ctx -> { sendShops(ctx.getSource()); return 1; }))
                .then(Commands.literal("economy")
                        .executes(ctx -> { sendEconomy(ctx.getSource()); return 1; }))
                .then(Commands.literal("tab")
                        .executes(ctx -> { sendTab(ctx.getSource()); return 1; }))
                .then(Commands.literal("signs")
                        .executes(ctx -> { sendSigns(ctx.getSource()); return 1; }))
                .then(Commands.literal("top")
                        .executes(ctx -> { sendTop(ctx.getSource()); return 1; }))
                .then(Commands.literal("lives")
                        .executes(ctx -> { sendLives(ctx.getSource()); return 1; }))
                .then(Commands.literal("admin")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> { sendAdmin(ctx.getSource()); return 1; })));
    }

    // ---------- root menu ----------

    public static void sendRoot(CommandSourceStack src) {
        banner(src, "SkullMod Help");
        src.sendSuccess(() -> Component.literal("Click a category to learn more:")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> categoryLine("/skullhelp skulls",
                "Skull mechanic, kills/deaths, leaderboard"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp shops",
                "ChestShop creation, buying & selling"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp economy",
                "Balance, paying, item currency"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp tab",
                "Tab list layout & placeholders"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp signs",
                "PaySigns and ChestShop signs"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp top",
                "Leaderboards & playtime"), false);
        src.sendSuccess(() -> categoryLine("/skullhelp lives",
                "Limited lives, bans & life bottles"), false);
        if (src.hasPermission(2)) {
            src.sendSuccess(() -> categoryLine("/skullhelp admin",
                    "Op-only commands"), false);
        }
        footer(src);
    }

    public static void sendTop(CommandSourceStack src) {
        banner(src, "Leaderboards & Playtime");
        line(src, "/baltop",            "Top 10 players by money (offline-aware)");
        line(src, "/killstop",          "Top 10 players by PvP kills");
        line(src, "/deathstop",         "Top 10 players by deaths");
        line(src, "/playtime",          "Your total online time across sessions");
        line(src, "/playtime <player>", "Another player's total online time");
        src.sendSuccess(() -> Component.literal(
                "Top deaths and top money are also shown live in the tab list.")
                .withStyle(ChatFormatting.GRAY), false);
        footer(src);
    }

    // ---------- categories ----------

    public static void sendSkulls(CommandSourceStack src) {
        banner(src, "Skulls");
        line(src, "/skull help",     "All /skull subcommands");
        line(src, "/skull features", "List every feature in this mod");
        if (src.hasPermission(2)) {
            line(src, "/skull give <player>",  "Op: give a player their own skull");
            line(src, "/skull remove <player>","Op: take a skull from a player");
            line(src, "/skull info [player]",  "Op: show kills/deaths/balance for a player");
            line(src, "/skull list",           "Op: list all players in the data store");
            line(src, "/skull reload",         "Op: refresh tab suffixes after editing configs");
        }
        footer(src);
    }

    public static void sendShops(CommandSourceStack src) {
        banner(src, "Shops");
        line(src, "/shop create <amount> <buy> <sell>",
                "Look at chest+sign while holding the item.");
        line(src, "/shop remove", "Delete the shop you're looking at.");
        line(src, "/shop info",   "Show item, prices, owner.");
        line(src, "/shop list",   "List the shops you own.");
        if (src.hasPermission(2)) {
            line(src, "/shop admin create <amount> <buy> <sell>",
                    "Op: infinite-stock shop, money is burned.");
            line(src, "/shop admin remove", "Op: force-remove any shop.");
        }
        double cost = Config.SHOP_CREATION_COST.get();
        if (cost > 0) {
            src.sendSuccess(() -> Component.literal(
                    "  Creation cost: " + cost + " " + Config.CURRENCY_SYMBOL.get())
                    .withStyle(ChatFormatting.YELLOW), false);
        }
        double tax = Config.SHOP_TAX_PERCENT.get();
        if (tax > 0) {
            src.sendSuccess(() -> Component.literal(
                    "  Tax per transaction: " + tax + "%"
                            + (" (sink: " + Config.SHOP_TAX_SINK.get() + ")"))
                    .withStyle(ChatFormatting.YELLOW), false);
        }
        footer(src);
    }

    public static void sendEconomy(CommandSourceStack src) {
        banner(src, "Economy");
        line(src, "/balance", "See your balance");
        line(src, "/balance <player>", "Op: see another player's balance");
        line(src, "/pay <player> <amount>", "Send money to another player");
        line(src, "/withdraw <amount>", "Convert balance into currency items");
        line(src, "/deposit", "Deposit currency items in your hand");
        if (src.hasPermission(2)) {
            line(src, "/eco add <player> <amount>",    "Op: add money to a player");
            line(src, "/eco remove <player> <amount>", "Op: remove money from a player");
            line(src, "/eco set <player> <amount>",    "Op: set a player's balance");
            line(src, "/eco help",                     "Op: economy help menu");
        }
        // Activity reward
        if (Config.ACTIVITY_ENABLED.get()) {
            double mins = Config.ACTIVITY_INTERVAL_MINUTES.get();
            double rew  = Config.ACTIVITY_REWARD_AMOUNT.get();
            String sym  = Config.CURRENCY_SYMBOL.get();
            src.sendSuccess(() -> Component.literal(
                    "  Activity reward: " + rew + sym + " every " + mins + " min online")
                    .withStyle(ChatFormatting.GREEN), false);
        }
        // Combat economy
        double kr  = Config.COMBAT_KILL_REWARD.get();
        double dp  = Config.COMBAT_DEATH_PENALTY.get();
        double dpp = Config.COMBAT_DEATH_PENALTY_PERCENT.get();
        if (kr > 0 || dp > 0 || dpp > 0) {
            String sym = Config.CURRENCY_SYMBOL.get();
            StringBuilder sb = new StringBuilder("  Combat: ");
            if (kr > 0)  sb.append("+").append(kr).append(sym).append("/kill ");
            if (dp > 0)  sb.append("-").append(dp).append(sym).append("/death ");
            if (dpp > 0) sb.append("-").append(dpp).append("%/death ");
            if (Config.COMBAT_PVP_ONLY_PENALTY.get()) sb.append("(PvP only)");
            final String msg = sb.toString();
            src.sendSuccess(() -> Component.literal(msg).withStyle(ChatFormatting.YELLOW), false);
        }
        footer(src);
    }

    public static void sendTab(CommandSourceStack src) {
        banner(src, "Tab list");
        src.sendSuccess(() -> Component.literal(
                "Tab is fully driven from config (config/skullmod/tab.toml).")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(
                "Headers, footers, the 3-column layout, and per-player rows")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(
                "are all hot-reloadable. Available placeholders:")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(
                "  {player} {rank} {world} {time} {kills} {deaths} {kdr} {balance} {symbol}")
                .withStyle(ChatFormatting.AQUA), false);
        footer(src);
    }

    public static void sendSigns(CommandSourceStack src) {
        banner(src, "Signs");
        src.sendSuccess(() -> Component.literal(
                "Two sign types are recognised when placed:")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("  PaySign:")
                .withStyle(ChatFormatting.YELLOW), false);
        src.sendSuccess(() -> Component.literal("    line 1: [Pay]")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("    line 2: <amount>")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("  ChestShop:")
                .withStyle(ChatFormatting.YELLOW), false);
        src.sendSuccess(() -> Component.literal("    line 1: [Shop]")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("    line 2: <quantity>")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("    line 3: B <buy> S <sell>")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal("    line 4: <itemId>")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(
                "Or use /shop create — it builds the sign for you.")
                .withStyle(ChatFormatting.AQUA), false);
        footer(src);
    }

    public static void sendLives(CommandSourceStack src) {
        banner(src, "Lives");
        line(src, "/lives",                         "Show your current lives and ban status");
        if (src.hasPermission(2)) {
            line(src, "/lives get <player>",        "Op: view another player's lives");
            line(src, "/lives set <player> <n>",    "Op: set exact life count");
            line(src, "/lives add <player> <n>",    "Op: add lives");
            line(src, "/lives remove <player> <n>", "Op: remove lives");
            line(src, "/lives unban <player>",      "Op: clear a lives temp-ban");
            line(src, "/lives bottle <player> [n]", "Op: give life bottle item(s)");
            line(src, "/lives reload",              "Op: refresh tab hearts");
        }
        src.sendSuccess(() -> Component.literal(
                "  Losing all lives triggers a " +
                com.skullmod.config.Config.LIVES_BAN_DURATION_HOURS.get() +
                "h temp-ban.")
                .withStyle(ChatFormatting.GRAY), false);
        src.sendSuccess(() -> Component.literal(
                "  Life Bottles can be placed in admin chest shops for players to buy.")
                .withStyle(ChatFormatting.GRAY), false);
        footer(src);
    }

    public static void sendAdmin(CommandSourceStack src) {
        banner(src, "Admin");
        line(src, "/skull reload",              "Refresh tab suffixes after editing configs");
        line(src, "/skull give <player>",       "Give a player their own skull");
        line(src, "/skull remove <player>",     "Take a skull from a player");
        line(src, "/eco add/remove/set ...",    "Adjust balances");
        line(src, "/shop admin create ...",     "Make an admin (infinite) shop");
        line(src, "/shop admin remove",         "Force-remove any shop");
        line(src, "/lives set/add/remove ...",  "Manage a player's lives");
        line(src, "/lives unban <player>",      "Clear a lives temp-ban");
        line(src, "/lives bottle <player> [n]", "Give life bottle item(s)");
        footer(src);
    }

    // ---------- helpers ----------

    private static void banner(CommandSourceStack src, String title) {
        src.sendSuccess(() -> Component.literal("━━━━━━━ ")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(title).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append(Component.literal(" ━━━━━━━").withStyle(ChatFormatting.GOLD)),
                false);
    }

    private static void footer(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("Tip: ")
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal("/skullhelp").withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" returns to the menu.")
                        .withStyle(ChatFormatting.DARK_GRAY)), false);
    }

    /** Clickable command line for inside a category. */
    private static void line(CommandSourceStack src, String cmd, String desc) {
        src.sendSuccess(() -> Component.literal("  ")
                .append(clickable(cmd))
                .append(Component.literal("  " + desc).withStyle(ChatFormatting.GRAY)),
                false);
    }

    /** Big clickable category line for the root menu. */
    private static MutableComponent categoryLine(String cmd, String desc) {
        return Component.literal("  ")
                .append(clickable(cmd))
                .append(Component.literal("  " + desc).withStyle(ChatFormatting.GRAY));
    }

    /** A command shown in aqua, click to suggest in chat box. */
    private static MutableComponent clickable(String cmd) {
        Style s = Style.EMPTY
                .withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, cmd));
        return Component.literal(cmd).withStyle(s);
    }
}
