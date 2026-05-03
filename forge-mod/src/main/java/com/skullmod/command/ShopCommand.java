package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.data.SignData;
import com.skullmod.manager.SignManager;
import com.skullmod.manager.SignManager.CreateResult;
import com.skullmod.manager.SkullManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * /shop user-facing commands. Implementation is intentionally thin —
 * heavy lifting (raytrace, charging, persistence) lives in SignManager.
 *
 *   /shop create <amount> <buy> <sell>      — create a shop while looking at a chest+sign
 *   /shop remove                             — delete the shop you're looking at (owner/op only)
 *   /shop info                               — show details of the shop you're looking at
 *   /shop list                               — list all shops you own
 *   /shop admin create <amount> <buy> <sell> — op-only admin shop with infinite stock
 *   /shop admin remove                       — same as remove, but always allowed
 *   /shop help                               — defers to /help shops (single source of truth)
 *
 * <p>Price arguments accept either a non-negative number (e.g. {@code 100} or
 * {@code 12.5}) <em>or</em> the literal string {@code none} / {@code 0} to
 * disable that side of the trade.
 */
public class ShopCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("shop")
                // /shop  → defer to /help shops
                .executes(ShopCommand::sendHelp)
                // /shop help → defer to /help shops
                .then(Commands.literal("help").executes(ShopCommand::sendHelp))
                // /shop list
                .then(Commands.literal("list").executes(ShopCommand::doList))
                // /shop info
                .then(Commands.literal("info").executes(ShopCommand::doInfo))
                // /shop remove
                .then(Commands.literal("remove").executes(ShopCommand::doRemove))
                // /shop create <amount> <buy> <sell> — buy/sell are word args so
                // they accept "none" or "0" as well as a number.
                .then(Commands.literal("create")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64 * 27))
                                .then(Commands.argument("buy", StringArgumentType.word())
                                        .then(Commands.argument("sell", StringArgumentType.word())
                                                .executes(ctx -> doCreate(ctx, false))))))
                // /shop admin ...
                .then(Commands.literal("admin")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("create")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64 * 27))
                                        .then(Commands.argument("buy", StringArgumentType.word())
                                                .then(Commands.argument("sell", StringArgumentType.word())
                                                        .executes(ctx -> doCreate(ctx, true))))))
                        .then(Commands.literal("remove").executes(ShopCommand::doRemove))));
    }

    // ---------- create / remove ----------

    private static int doCreate(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx,
                                boolean admin) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        int amount = IntegerArgumentType.getInteger(ctx, "amount");
        String buyArg = StringArgumentType.getString(ctx, "buy");
        String sellArg = StringArgumentType.getString(ctx, "sell");

        Double buy = parsePrice(buyArg);
        if (buy == null) {
            ctx.getSource().sendFailure(clickableError(
                    "buy must be a number >= 0, or \"none\".",
                    "/shop help"));
            return 0;
        }
        Double sell = parsePrice(sellArg);
        if (sell == null) {
            ctx.getSource().sendFailure(clickableError(
                    "sell must be a number >= 0, or \"none\".",
                    "/shop help"));
            return 0;
        }
        if (buy <= 0 && sell <= 0) {
            ctx.getSource().sendFailure(clickableError(
                    "At least one of buy/sell must be > 0 (or you'd have a useless shop).",
                    "/shop create " + amount + " 100 50"));
            return 0;
        }

        SignManager mgr = SkullMod.getSkullManager().getSignManager();
        // New flow: register a pending creation request. The shop is actually
        // created when the player right-clicks a chest within the TTL.
        // No sign is required.
        CreateResult r = mgr.requestPendingShopCreation(p, amount, buy, sell, admin);
        if (!r.ok) {
            ctx.getSource().sendFailure(clickableError(r.message,
                    "/shop create " + amount + " " + buyArg + " " + sellArg));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                (admin ? "[ADMIN] " : "") + r.message)
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    /**
     * Parse a CLI price arg. Accepts:
     * <ul>
     *   <li>any non-negative number ({@code 100}, {@code 12.5})</li>
     *   <li>{@code "none"} / {@code "no"} / {@code "off"} / {@code "x"} → 0</li>
     * </ul>
     * Returns {@code null} on invalid input.
     */
    private static Double parsePrice(String s) {
        if (s == null) return null;
        String t = s.trim().toLowerCase();
        if (t.equals("none") || t.equals("no") || t.equals("off") || t.equals("x")) {
            return 0.0;
        }
        try {
            double v = Double.parseDouble(t);
            return v < 0 ? null : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int doRemove(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        SignManager mgr = SkullMod.getSkullManager().getSignManager();
        // Admin override is implicit through the requires() permission gate
        // on /shop admin remove; the manager already permits ops to remove
        // any shop, so a single code path covers both.
        CreateResult r = mgr.removeShopFromCommand(p);
        if (!r.ok) {
            ctx.getSource().sendFailure(clickableError(r.message, "/shop help"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Shop removed.")
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    // ---------- info / list ----------

    private static int doInfo(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        SignManager mgr = SkullMod.getSkullManager().getSignManager();
        var hit = mgr.pickBlockInFront(p, 6.0);
        if (hit == null) {
            ctx.getSource().sendFailure(clickableError(
                    "Look at a shop sign or chest first.", "/shop help"));
            return 0;
        }
        SignData d = mgr.getSignAt(p.serverLevel(), hit);
        if (d == null) d = mgr.findShopForChest(p.serverLevel(), hit);
        if (d == null || d.getType() != SignData.Type.SHOP) {
            ctx.getSource().sendFailure(clickableError(
                    "That isn't a shop.", "/shop help"));
            return 0;
        }
        SignData fd = d;
        ctx.getSource().sendSuccess(() -> Component.literal("=== Shop Info ===")
                .withStyle(ChatFormatting.GOLD), false);
        ctx.getSource().sendSuccess(() -> Component.literal("Owner: " + fd.getDisplayOwner()
                + (fd.isAdminShop() ? " (admin)" : "")), false);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Item:  " + fd.getQuantity() + "x " + fd.getItemId()), false);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Buy:   " + (fd.getBuyPrice() > 0
                        ? SkullManager.formatAmount(fd.getBuyPrice()) + " "
                                + Config.CURRENCY_SYMBOL.get()
                        : "(disabled)")), false);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Sell:  " + (fd.getSellPrice() > 0
                        ? SkullManager.formatAmount(fd.getSellPrice()) + " "
                                + Config.CURRENCY_SYMBOL.get()
                        : "(disabled)")), false);
        double pct = Config.SHOP_TAX_PERCENT.get();
        if (pct > 0 && !fd.isAdminShop()) {
            ctx.getSource().sendSuccess(() -> Component.literal("Tax:   " + pct + "%"), false);
        }
        return 1;
    }

    private static int doList(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        SignManager mgr = SkullMod.getSkullManager().getSignManager();
        boolean isOp = p.hasPermissions(2);

        List<SignData> all = mgr.listSigns();
        int shown = 0;
        ctx.getSource().sendSuccess(() -> Component.literal("=== Your Shops ===")
                .withStyle(ChatFormatting.GOLD), false);
        for (SignData d : all) {
            if (d.getType() != SignData.Type.SHOP) continue;
            boolean mine = d.getOwnerUuid().equals(p.getUUID());
            if (!mine && !isOp) continue;
            shown++;
            String prefix = d.isAdminShop() ? "[ADMIN] " : "";
            String pos = "(" + d.getPos().pos().getX() + "," + d.getPos().pos().getY()
                    + "," + d.getPos().pos().getZ() + ")";
            String line = prefix + d.getQuantity() + "x " + d.getItemId().getPath()
                    + " B" + SkullManager.formatAmount(d.getBuyPrice())
                    + " S" + SkullManager.formatAmount(d.getSellPrice())
                    + " " + pos;
            String finalLine = line;
            ctx.getSource().sendSuccess(() -> Component.literal(finalLine)
                    .withStyle(ChatFormatting.GRAY), false);
            if (shown >= 30) break;
        }
        if (shown == 0) {
            ctx.getSource().sendSuccess(() -> Component.literal("(none)")
                    .withStyle(ChatFormatting.DARK_GRAY), false);
        }
        return 1;
    }

    // ---------- help ----------

    /**
     * Defer to {@link HelpCommand#sendShops(CommandSourceStack)} so /shop help
     * and /help shops show the same content (single source of truth).
     */
    private static int sendHelp(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        HelpCommand.sendShops(ctx.getSource());
        return 1;
    }

    /**
     * Build a red error component whose body is click-to-suggest the given
     * follow-up command. Hover text shows the suggestion explicitly so users
     * understand what clicking will do.
     */
    private static MutableComponent clickableError(String message, String suggest) {
        Style s = Style.EMPTY
                .withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, suggest));
        return Component.literal(message + "  [click → " + suggest + "]").withStyle(s);
    }
}
