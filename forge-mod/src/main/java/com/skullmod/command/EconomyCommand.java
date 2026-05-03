package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.manager.EconomyManager;
import com.skullmod.manager.ItemCurrencyManager;
import com.skullmod.manager.SkullManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public class EconomyCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerBalance(dispatcher);
        registerPay(dispatcher);
        registerEcoAdmin(dispatcher);
        registerWithdraw(dispatcher);
        registerDeposit(dispatcher);
    }

    private static void registerBalance(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("balance")
                .executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    EconomyManager eco = SkullMod.getSkullManager().getEconomy();
                    double bal = eco.getBalance(p);
                    ctx.getSource().sendSuccess(() ->
                            Component.literal("Your balance: " + Config.CURRENCY_SYMBOL.get()
                                    + SkullManager.formatAmount(bal) + " " + Config.CURRENCY_NAME.get())
                                    .withStyle(ChatFormatting.GOLD), false);
                    ItemCurrencyManager icBal = SkullMod.getSkullManager().getItemCurrency();
                    if (icBal.isEnabled()) {
                        if (icBal.isBanknoteMode()) {
                            // Count banknotes in inventory and sum their values.
                            double bnTotal = 0;
                            int bnCount = 0;
                            for (ItemStack s : p.getInventory().items) {
                                if (icBal.isBanknote(s)) {
                                    bnCount += s.getCount();
                                    bnTotal += icBal.getBanknoteValue(s) * s.getCount();
                                }
                            }
                            for (ItemStack s : p.getInventory().offhand) {
                                if (icBal.isBanknote(s)) {
                                    bnCount += s.getCount();
                                    bnTotal += icBal.getBanknoteValue(s) * s.getCount();
                                }
                            }
                            if (bnCount > 0) {
                                final int fc = bnCount;
                                final double ft = bnTotal;
                                ctx.getSource().sendSuccess(() ->
                                        Component.literal("Banknotes in wallet: " + fc
                                                + " (worth " + Config.CURRENCY_SYMBOL.get()
                                                + SkullManager.formatAmount(ft) + ")")
                                                .withStyle(ChatFormatting.GRAY), false);
                            }
                        } else {
                            int items = icBal.countCurrencyItems(p);
                            double per = icBal.getValuePerItem();
                            if (items > 0) {
                                ctx.getSource().sendSuccess(() ->
                                        Component.literal("In wallet: " + items + " item(s) ("
                                                + SkullManager.formatAmount(items * per) + ")")
                                                .withStyle(ChatFormatting.GRAY), false);
                            }
                        }
                    }
                    return 1;
                })
                .then(Commands.argument("target", EntityArgument.player())
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                            double bal = SkullMod.getSkullManager().getEconomy().getBalance(t);
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(t.getGameProfile().getName() + "'s balance: "
                                            + Config.CURRENCY_SYMBOL.get() + SkullManager.formatAmount(bal))
                                            .withStyle(ChatFormatting.GOLD), false);
                            return 1;
                        })));

        // /bal alias
        dispatcher.register(Commands.literal("bal")
                .redirect(dispatcher.getRoot().getChild("balance")));
    }

    private static void registerPay(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("pay")
                .then(Commands.argument("target", EntityArgument.player())
                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                                .executes(ctx -> {
                                    ServerPlayer from = ctx.getSource().getPlayerOrException();
                                    ServerPlayer to = EntityArgument.getPlayer(ctx, "target");
                                    double amount = DoubleArgumentType.getDouble(ctx, "amount");
                                    if (from.getUUID().equals(to.getUUID())) {
                                        ctx.getSource().sendFailure(
                                                Component.literal("You can't pay yourself."));
                                        return 0;
                                    }
                                    EconomyManager eco = SkullMod.getSkullManager().getEconomy();
                                    if (!eco.transfer(from, to, amount)) {
                                        ctx.getSource().sendFailure(
                                                Component.literal("Insufficient funds."));
                                        return 0;
                                    }
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("Paid " + SkullManager.formatAmount(amount)
                                                    + " " + Config.CURRENCY_SYMBOL.get()
                                                    + " to " + to.getGameProfile().getName())
                                                    .withStyle(ChatFormatting.GREEN), false);
                                    to.sendSystemMessage(Component.literal("You received "
                                            + SkullManager.formatAmount(amount) + " "
                                            + Config.CURRENCY_SYMBOL.get() + " from "
                                            + from.getGameProfile().getName()).withStyle(ChatFormatting.GREEN));
                                    return 1;
                                }))));
    }

    private static void registerEcoAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("eco")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("add")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            double a = DoubleArgumentType.getDouble(ctx, "amount");
                                            SkullMod.getSkullManager().getEconomy().deposit(t, a);
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal("Added " + SkullManager.formatAmount(a)
                                                            + " to " + t.getGameProfile().getName())
                                                            .withStyle(ChatFormatting.GREEN), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            double a = DoubleArgumentType.getDouble(ctx, "amount");
                                            SkullMod.getSkullManager().getEconomy().withdraw(t, a);
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal("Removed " + SkullManager.formatAmount(a)
                                                            + " from " + t.getGameProfile().getName())
                                                            .withStyle(ChatFormatting.GREEN), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("set")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.0))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            double a = DoubleArgumentType.getDouble(ctx, "amount");
                                            SkullMod.getSkullManager().getEconomy().setBalance(t.getUUID(), a);
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal(t.getGameProfile().getName()
                                                            + "'s balance set to " + SkullManager.formatAmount(a))
                                                            .withStyle(ChatFormatting.GREEN), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("help")
                        .requires(src -> true)
                        .executes(ctx -> { sendEcoHelp(ctx.getSource()); return 1; }))
                .executes(ctx -> { sendEcoHelp(ctx.getSource()); return 1; }));
    }

    /**
     * Defer to {@link HelpCommand#sendEconomy(CommandSourceStack)} so /eco help,
     * /help economy and /shop help all share one renderer (single source of
     * truth as required by the help-system parity contract).
     */
    private static void sendEcoHelp(CommandSourceStack src) {
        HelpCommand.sendEconomy(src);
    }

    private static void line(CommandSourceStack src, String cmd, String desc) {
        src.sendSuccess(() -> Component.literal(cmd).withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(" - " + desc).withStyle(ChatFormatting.GRAY)), false);
    }

    private static void registerWithdraw(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("withdraw")
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ItemCurrencyManager ic = SkullMod.getSkullManager().getItemCurrency();
                            if (!ic.isEnabled()) {
                                ctx.getSource().sendFailure(
                                        Component.literal("Item currency is disabled."));
                                return 0;
                            }
                            double amount = DoubleArgumentType.getDouble(ctx, "amount");
                            double withdrawn = ic.withdraw(p, amount);
                            if (withdrawn < 0) {
                                ctx.getSource().sendFailure(
                                        Component.literal("Insufficient funds or invalid currency item."));
                                return 0;
                            }
                            if (withdrawn == 0) {
                                ctx.getSource().sendFailure(
                                        Component.literal("Amount too small to withdraw."));
                                return 0;
                            }
                            final double wAmt = withdrawn;
                            if (ic.isBanknoteMode()) {
                                ctx.getSource().sendSuccess(() ->
                                        Component.literal("Withdrew a banknote worth "
                                                + Config.CURRENCY_SYMBOL.get()
                                                + SkullManager.formatAmount(wAmt)
                                                + ". Right-click to deposit it.")
                                                .withStyle(ChatFormatting.GREEN), false);
                            } else {
                                ctx.getSource().sendSuccess(() ->
                                        Component.literal("Withdrew currency items worth "
                                                + Config.CURRENCY_SYMBOL.get()
                                                + SkullManager.formatAmount(wAmt))
                                                .withStyle(ChatFormatting.GREEN), false);
                            }
                            return 1;
                        })));
    }

    private static void registerDeposit(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("deposit")
                .executes(ctx -> doDeposit(ctx.getSource().getPlayerOrException(), -1))
                .then(Commands.literal("all")
                        .executes(ctx -> doDeposit(ctx.getSource().getPlayerOrException(), -1)))
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                        .executes(ctx -> doDeposit(
                                ctx.getSource().getPlayerOrException(),
                                DoubleArgumentType.getDouble(ctx, "amount")))));
    }

    private static int doDeposit(ServerPlayer p, double amount) {
        ItemCurrencyManager ic = SkullMod.getSkullManager().getItemCurrency();
        if (!ic.isEnabled()) {
            p.sendSystemMessage(Component.literal("Item currency is disabled.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        double credited = ic.deposit(p, amount);
        if (credited < 0) {
            p.sendSystemMessage(Component.literal("Invalid currency item config.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        if (credited == 0) {
            p.sendSystemMessage(Component.literal("No currency items to deposit.")
                    .withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        p.sendSystemMessage(Component.literal("Deposited " + SkullManager.formatAmount(credited)
                + " " + Config.CURRENCY_SYMBOL.get() + " into your balance.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }
}
