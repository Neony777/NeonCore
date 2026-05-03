package com.skullmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.skullmod.SkullMod;
import com.skullmod.manager.ItemCurrencyManager;
import com.skullmod.manager.LifeBottleManager;
import com.skullmod.manager.LivesManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * /lives — player-facing self view
 * /lives get|set|add|remove|unban|reload|bottle — admin (permission level 2)
 */
public class LivesCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

        // Player-facing: /lives
        dispatcher.register(Commands.literal("lives")
                .executes(ctx -> {
                    CommandSourceStack src = ctx.getSource();
                    ServerPlayer self = src.getPlayerOrException();
                    sendSelfView(src, self);
                    return 1;
                })

                // ---- admin subcommands ----
                .then(Commands.literal("get")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                    sendPlayerView(ctx.getSource(), t);
                                    return 1;
                                })))

                .then(Commands.literal("set")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            int n = IntegerArgumentType.getInteger(ctx, "amount");
                                            getLives().set(t.getUUID(), n);
                                            ctx.getSource().sendSuccess(() -> colorize(
                                                    "&aSet lives of &f" + t.getGameProfile().getName()
                                                            + " &ato &c" + getLives().getLives(t.getUUID())), true);
                                            return 1;
                                        }))))

                .then(Commands.literal("add")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            int n = IntegerArgumentType.getInteger(ctx, "amount");
                                            getLives().add(t.getUUID(), n);
                                            ctx.getSource().sendSuccess(() -> colorize(
                                                    "&aAdded &c" + n + " &alive(s) to &f"
                                                            + t.getGameProfile().getName()
                                                            + " &a(now &c" + getLives().getLives(t.getUUID()) + "&a)"), true);
                                            return 1;
                                        }))))

                .then(Commands.literal("remove")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                            int n = IntegerArgumentType.getInteger(ctx, "amount");
                                            getLives().remove(t.getUUID(), n);
                                            ctx.getSource().sendSuccess(() -> colorize(
                                                    "&aRemoved &c" + n + " &alive(s) from &f"
                                                            + t.getGameProfile().getName()
                                                            + " &a(now &c" + getLives().getLives(t.getUUID()) + "&a)"), true);
                                            return 1;
                                        }))))

                .then(Commands.literal("unban")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                                    getLives().unban(t.getUUID());
                                    ctx.getSource().sendSuccess(() -> colorize(
                                            "&aCleared lives-ban for &f" + t.getGameProfile().getName()), true);
                                    return 1;
                                }))
                        // Also support offline players by name
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    UUID uuid = SkullMod.getStorage() != null
                                            ? SkullMod.getStorage().findUuidByName(name) : null;
                                    if (uuid == null) {
                                        ctx.getSource().sendFailure(Component.literal(
                                                "Unknown player: " + name));
                                        return 0;
                                    }
                                    getLives().unban(uuid);
                                    ctx.getSource().sendSuccess(() -> colorize(
                                            "&aCleared lives-ban for &f" + name), true);
                                    return 1;
                                })))

                .then(Commands.literal("reload")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            // Config is auto-reloaded by NeoForge; re-apply tab suffixes.
                            if (SkullMod.getSkullManager() != null) {
                                for (ServerPlayer p : SkullMod.getSkullManager()
                                        .getServer().getPlayerList().getPlayers()) {
                                    getLives().applyHeartsSuffix(p);
                                }
                            }
                            ctx.getSource().sendSuccess(() -> colorize(
                                    "&aLives config refreshed. NeoForge picks up .toml changes automatically."), true);
                            return 1;
                        }))

                .then(Commands.literal("bottle")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> giveBottle(ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "target"), 1))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> giveBottle(ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "target"),
                                                IntegerArgumentType.getInteger(ctx, "count"))))))
        );
    }

    // =====================================================================
    //  Subcommand helpers
    // =====================================================================

    private static void sendSelfView(CommandSourceStack src, ServerPlayer player) {
        LivesManager lm = getLives();
        if (lm == null) {
            src.sendFailure(Component.literal("Lives system not available."));
            return;
        }
        int cur = lm.getLives(player.getUUID());
        int max = lm.getMax();
        boolean banned = lm.isBanned(player.getUUID());
        String hearts = LivesManager.buildHeartsString(cur, max);

        src.sendSuccess(() -> colorize("&6&lYour Lives"), false);
        src.sendSuccess(() -> colorize("  &7Lives: " + hearts + " &7(&c" + cur + "&7/&c" + max + "&7)"), false);
        if (banned) {
            long rem = lm.getRemainingBanMillis(player.getUUID());
            String timeStr = LivesManager.formatDuration(rem);
            src.sendSuccess(() -> colorize("  &cYou are banned. Unban in: &e" + timeStr), false);
        }
    }

    private static void sendPlayerView(CommandSourceStack src, ServerPlayer player) {
        LivesManager lm = getLives();
        if (lm == null) {
            src.sendFailure(Component.literal("Lives system not available."));
            return;
        }
        int cur = lm.getLives(player.getUUID());
        int max = lm.getMax();
        boolean banned = lm.isBanned(player.getUUID());

        src.sendSuccess(() -> colorize("&6" + player.getGameProfile().getName() + "'s Lives"), false);
        src.sendSuccess(() -> colorize("  &7Lives: &c" + cur + "&7/&c" + max), false);
        if (banned) {
            long rem = lm.getRemainingBanMillis(player.getUUID());
            String timeStr = LivesManager.formatDuration(rem);
            src.sendSuccess(() -> colorize("  &cBanned. Unban in: &e" + timeStr), false);
        } else {
            src.sendSuccess(() -> colorize("  &aActive"), false);
        }
    }

    private static int giveBottle(CommandSourceStack src, ServerPlayer target, int count) {
        for (int i = 0; i < count; i++) {
            ItemStack bottle = LifeBottleManager.createBottle();
            boolean added = target.getInventory().add(bottle);
            if (!added) {
                // Inventory full — drop at feet
                target.drop(bottle, false);
            }
        }
        String targetName = target.getGameProfile().getName();
        src.sendSuccess(() -> colorize("&aGave &c" + count + " &aLife Bottle(s) to &f" + targetName + "&a."), true);
        target.sendSystemMessage(colorize("&aYou received &c" + count + " &aLife Bottle(s)."));
        return 1;
    }

    // =====================================================================
    //  Utilities
    // =====================================================================

    private static LivesManager getLives() {
        if (SkullMod.getSkullManager() == null) return null;
        return SkullMod.getSkullManager().getLivesManager();
    }

    private static Component colorize(String msg) {
        return ItemCurrencyManager.colorize(msg);
    }
}
