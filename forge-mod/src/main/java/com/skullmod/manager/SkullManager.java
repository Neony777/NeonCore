package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.data.SkullData;
import com.skullmod.storage.ModStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Core skull system. Handles assignment, removal, drop chances, and the
 * vanilla scoreboard team that visually puts the skull symbol after the
 * player's name in the tab list and above their head.
 */
public class SkullManager {

    private static final String TEAM_PREFIX = "sk_";

    private final MinecraftServer server;
    private final ModStorage storage;
    private final EconomyManager economy;
    private final ItemCurrencyManager itemCurrency;
    private final SignManager signManager;
    private final TabManager tabManager;
    private final ActivityRewardManager activityRewards;
    private final LivesManager livesManager;
    private ScheduledExecutorService expiryExecutor;
    private ScheduledFuture<?> expiryTask;

    public SkullManager(MinecraftServer server, ModStorage storage) {
        this.server = server;
        this.storage = storage;
        this.economy = new EconomyManager(server, storage);
        this.itemCurrency = new ItemCurrencyManager(this.economy);
        this.signManager = new SignManager(server, storage, this.economy);
        this.tabManager = new TabManager(server, this);
        this.activityRewards = new ActivityRewardManager(server, this.economy, storage);
        this.livesManager = new LivesManager(server, storage);
    }

    public MinecraftServer getServer() { return server; }
    public EconomyManager getEconomy() { return economy; }
    public ItemCurrencyManager getItemCurrency() { return itemCurrency; }
    public SignManager getSignManager() { return signManager; }
    public TabManager getTabManager() { return tabManager; }
    public ActivityRewardManager getActivityRewards() { return activityRewards; }
    public LivesManager getLivesManager() { return livesManager; }

    public boolean hasSkull(UUID uuid) {
        return storage.getSkulls().containsKey(uuid);
    }

    public Optional<SkullData> getSkullData(UUID uuid) {
        return Optional.ofNullable(storage.getSkulls().get(uuid));
    }

    public Collection<SkullData> getAllSkulls() {
        return Collections.unmodifiableCollection(storage.getSkulls().values());
    }

    public void giveSkull(ServerPlayer player) {
        giveSkull(player, null);
    }

    public void giveSkull(ServerPlayer player, ServerPlayer victim) {
        UUID uuid = player.getUUID();
        SkullData existing = storage.getSkulls().get(uuid);
        long now = Instant.now().getEpochSecond();
        long durationSec = Config.STANDARD_DURATION_SECONDS.get();
        long expiry = durationSec > 0 ? now + durationSec : -1L;
        int killCount = existing != null ? existing.getKillCount() + 1 : 1;
        UUID victimUuid = victim != null ? victim.getUUID() : null;

        SkullData data = new SkullData(uuid, now, expiry, killCount, victimUuid);
        storage.getSkulls().put(uuid, data);

        double punish = Config.STANDARD_PUNISH_VALUE.get();
        if (punish > 0) {
            economy.withdraw(player, punish);
        }

        applyTabSuffix(player);
        showSkullTitle(player, punish);

        String currency = Config.CURRENCY_SYMBOL.get();
        sendMessage(player, Config.MSG_SKULL_GAINED.get()
                .replace("{punish}", formatAmount(punish))
                .replace("{symbol}", currency), ChatFormatting.RED);

        if (Config.BROADCAST_ON_GAIN.get()) {
            broadcast(Config.MSG_BROADCAST_GAIN.get()
                    .replace("{player}", player.getGameProfile().getName()), ChatFormatting.RED);
        }

        FeedbackManager.playSkullGiven(player);

        storage.save();
    }

    public void removeSkull(UUID uuid) {
        if (!storage.getSkulls().containsKey(uuid)) return;
        storage.getSkulls().remove(uuid);

        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player != null) {
            removeTabSuffix(player);
            sendMessage(player, Config.MSG_SKULL_REMOVED.get(), ChatFormatting.GREEN);
            if (Config.BROADCAST_ON_LOSE.get()) {
                broadcast(Config.MSG_BROADCAST_LOSE.get()
                        .replace("{player}", player.getGameProfile().getName()), ChatFormatting.GREEN);
            }
        }

        storage.save();
    }

    public void handleKill(ServerPlayer killer, ServerPlayer victim) {
        boolean victimHasSkull = hasSkull(victim.getUUID());
        boolean killerHasSkull = hasSkull(killer.getUUID());

        if (victimHasSkull) {
            double chance = killerHasSkull ? Config.VHS_KHS.get() : Config.VHS_KHNS.get();
            if (Math.random() <= chance) {
                double reward = Config.STANDARD_REWARD_VALUE.get();
                if (reward > 0) {
                    economy.deposit(killer, reward);
                    sendMessage(killer, Config.MSG_SKULL_REWARD.get()
                            .replace("{reward}", formatAmount(reward))
                            .replace("{symbol}", Config.CURRENCY_SYMBOL.get()), ChatFormatting.GOLD);
                }
                // Skull is removed from the victim. Per spec, it is NOT
                // transferred to the killer — the killer keeps their own state.
                removeSkull(victim.getUUID());
                FeedbackManager.playSkullCleared(killer);
            }
        } else {
            double chance = killerHasSkull ? Config.VHNS_KHS.get() : Config.VHNS_KHNS.get();
            if (Math.random() <= chance) {
                giveSkull(killer, victim);
                sendMessage(killer, Config.MSG_KILLED_INNOCENT.get(), ChatFormatting.RED);
            }
        }
    }

    public void handleDeathNoKiller(ServerPlayer victim) {
        if (!Config.REMOVE_ON_DEATH.get()) return;
        if (!hasSkull(victim.getUUID())) return;

        double chance = Config.VHS_NK.get();
        if (Math.random() <= chance) {
            removeSkull(victim.getUUID());
        }
    }

    public void onPlayerJoin(ServerPlayer player) {
        if (hasSkull(player.getUUID())) {
            applyTabSuffix(player);
        }
        if (!storage.getBalances().containsKey(player.getUUID())) {
            double starting = Config.STARTING_BALANCE.get();
            if (starting > 0) {
                storage.getBalances().put(player.getUUID(), starting);
            }
        }
        // Seed lives for brand-new players and refresh their heart suffix.
        livesManager.initPlayer(player.getUUID());
        livesManager.applyHeartsSuffix(player);
    }

    public void applyTabSuffix(ServerPlayer player) {
        Scoreboard scoreboard = server.getScoreboard();
        String teamName = (TEAM_PREFIX + player.getGameProfile().getName());
        if (teamName.length() > 16) teamName = teamName.substring(0, 16);

        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
        }

        String symbol = Config.SKULL_SYMBOL.get();
        ChatFormatting color = parseColor(Config.SKULL_COLOR.get());
        Component suffix = Component.literal(" " + symbol).withStyle(color);
        team.setPlayerSuffix(suffix);

        if (!team.getPlayers().contains(player.getGameProfile().getName())) {
            scoreboard.addPlayerToTeam(player.getGameProfile().getName(), team);
        }
    }

    public void removeTabSuffix(ServerPlayer player) {
        Scoreboard scoreboard = server.getScoreboard();
        String teamName = (TEAM_PREFIX + player.getGameProfile().getName());
        if (teamName.length() > 16) teamName = teamName.substring(0, 16);

        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team != null) {
            // Clear the skull suffix but keep the team so hearts prefix stays.
            team.setPlayerSuffix(net.minecraft.network.chat.Component.empty());
        }
    }

    /** Remove the team for a specific player on disconnect to avoid accumulation. */
    public void removePlayerTeam(ServerPlayer player) {
        Scoreboard scoreboard = server.getScoreboard();
        String teamName = (TEAM_PREFIX + player.getGameProfile().getName());
        if (teamName.length() > 16) teamName = teamName.substring(0, 16);
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team != null) {
            scoreboard.removePlayerTeam(team);
        }
    }

    public void removeAllTabSuffixes() {
        Scoreboard scoreboard = server.getScoreboard();
        List<PlayerTeam> toRemove = new ArrayList<>();
        for (PlayerTeam team : scoreboard.getPlayerTeams()) {
            if (team.getName().startsWith(TEAM_PREFIX)) {
                toRemove.add(team);
            }
        }
        for (PlayerTeam team : toRemove) {
            scoreboard.removePlayerTeam(team);
        }
    }

    private void showSkullTitle(ServerPlayer player, double punishValue) {
        int fadeIn = Config.TITLE_FADE_IN_TICKS.get();
        int stay = Config.TITLE_STAY_TICKS.get();
        int fadeOut = Config.TITLE_FADE_OUT_TICKS.get();

        Component title = Component.literal(Config.SKULL_SYMBOL.get())
                .withStyle(ChatFormatting.RED);
        Component subtitle = Component.literal(
                "Marked! (-" + formatAmount(punishValue) + " " + Config.CURRENCY_SYMBOL.get() + ")")
                .withStyle(ChatFormatting.GRAY);

        player.connection.send(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
        player.connection.send(new ClientboundSetTitleTextPacket(title));
        player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
    }

    public void startExpiryTask() {
        expiryExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SkullMod-Expiry");
            t.setDaemon(true);
            return t;
        });
        expiryTask = expiryExecutor.scheduleAtFixedRate(this::checkExpired,
                60, 60, TimeUnit.SECONDS);
    }

    public void stopExpiryTask() {
        if (expiryTask != null) expiryTask.cancel(false);
        if (expiryExecutor != null) expiryExecutor.shutdownNow();
    }

    private void checkExpired() {
        long now = Instant.now().getEpochSecond();
        List<UUID> expired = new ArrayList<>();
        for (Map.Entry<UUID, SkullData> entry : storage.getSkulls().entrySet()) {
            if (entry.getValue().isExpired(now)) {
                expired.add(entry.getKey());
            }
        }
        if (expired.isEmpty()) return;

        // Mutate game state on the main server thread
        server.execute(() -> {
            for (UUID uuid : expired) {
                removeSkull(uuid);
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (p != null) {
                    sendMessage(p, "Your skull has expired.", ChatFormatting.YELLOW);
                }
            }
        });
    }

    public void reapplyAllSuffixes() {
        for (UUID uuid : storage.getSkulls().keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null) applyTabSuffix(p);
        }
    }

    public static String formatAmount(double amount) {
        if (amount == Math.floor(amount)) return String.valueOf((long) amount);
        return String.format(Locale.ROOT, "%.2f", amount);
    }

    private void sendMessage(ServerPlayer player, String text, ChatFormatting color) {
        if (text == null || text.isEmpty()) return;
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    private void broadcast(String text, ChatFormatting color) {
        if (text == null || text.isEmpty()) return;
        Component msg = Component.literal(text).withStyle(color);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(msg);
        }
    }

    private static ChatFormatting parseColor(String name) {
        if (name == null) return ChatFormatting.WHITE;
        ChatFormatting c = ChatFormatting.getByName(name.toLowerCase(Locale.ROOT));
        return c != null ? c : ChatFormatting.WHITE;
    }
}
