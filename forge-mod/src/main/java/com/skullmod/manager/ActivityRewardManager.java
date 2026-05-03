package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.storage.ModStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pays online players a configurable amount every N minutes of online time.
 *
 * <h3>Daily cap</h3>
 * When {@code activity.dailyCap > 0}, no player can earn more than that
 * amount from activity rewards in a single UTC calendar day. The running
 * total is persisted through server restarts via {@link ModStorage} so a
 * restart doesn't reset the cap. A one-time notification is sent when the
 * cap is first reached.
 *
 * <h3>Tick behaviour</h3>
 * Hooked into the existing per-tick loop in {@code SkullMod.TickHandler}.
 * A single wall-clock diff is computed once per tick and applied to every
 * online player's accumulator, so cost is O(online players) per tick.
 */
public class ActivityRewardManager {

    private final MinecraftServer server;
    private final EconomyManager economy;
    private final ModStorage storage;

    /**
     * Per-player accumulated milliseconds for the CURRENT session. Reset on
     * join, removed on leave.
     */
    private final Map<UUID, Long> sessionAccumMillis = new HashMap<>();

    /**
     * Players who have already received the "cap reached" notification during
     * the current UTC day. Cleared lazily when the date rolls over for each
     * player.
     */
    private final Set<UUID> capNotifiedToday = new HashSet<>();

    /** Wall-clock millis at the end of the last tick. */
    private long lastTickWallMs;

    public ActivityRewardManager(MinecraftServer server, EconomyManager economy,
                                 ModStorage storage) {
        this.server = server;
        this.economy = economy;
        this.storage = storage;
        this.lastTickWallMs = System.currentTimeMillis();
    }

    /** Register a fresh session for a player who just joined. */
    public void onJoin(ServerPlayer player) {
        sessionAccumMillis.put(player.getUUID(), 0L);
    }

    /** Drop session state when a player leaves. */
    public void onLeave(ServerPlayer player) {
        sessionAccumMillis.remove(player.getUUID());
        capNotifiedToday.remove(player.getUUID());
    }

    /**
     * Called once per server tick. Cheap: a single wall-clock diff plus
     * one HashMap update per online player.
     */
    public void onServerTick() {
        if (!Config.ACTIVITY_ENABLED.get()) return;

        long now = System.currentTimeMillis();
        long deltaMs = now - lastTickWallMs;
        lastTickWallMs = now;
        if (deltaMs <= 0)    return;
        if (deltaMs > 5_000) deltaMs = 5_000;

        long intervalMs = Math.max(1L,
                (long) (Config.ACTIVITY_INTERVAL_MINUTES.get() * 60_000.0));
        double reward   = Config.ACTIVITY_REWARD_AMOUNT.get();
        double cap      = Config.ACTIVITY_DAILY_CAP.get();
        String today    = todayUtc();

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            long acc = sessionAccumMillis.getOrDefault(id, 0L) + deltaMs;

            while (acc >= intervalMs && reward > 0) {
                // ---- daily cap check ----
                if (cap > 0) {
                    // Roll over date if needed.
                    String storedDate = storage.getDailyActivityDate(id);
                    double earned;
                    if (!today.equals(storedDate)) {
                        // New day — reset.
                        earned = 0.0;
                        storage.setDailyActivity(id, today, 0.0);
                        capNotifiedToday.remove(id);
                    } else {
                        earned = storage.getDailyActivityEarned(id);
                    }

                    if (earned >= cap) {
                        // Already at cap — send one-time notification.
                        if (!capNotifiedToday.contains(id)) {
                            sendCapMessage(p, cap);
                            capNotifiedToday.add(id);
                        }
                        // Still consume the accumulated time so the timer
                        // doesn't pile up and flood payouts after midnight.
                        acc -= intervalMs;
                        continue;
                    }

                    // Partial payout: if paying full reward would exceed cap,
                    // only pay what remains.
                    double actual = Math.min(reward, cap - earned);
                    economy.deposit(p, actual);
                    sendPayoutMessage(p, actual);
                    double newEarned = earned + actual;
                    storage.setDailyActivity(id, today, newEarned);

                    // If we just hit the cap exactly, notify immediately.
                    if (newEarned >= cap && !capNotifiedToday.contains(id)) {
                        sendCapMessage(p, cap);
                        capNotifiedToday.add(id);
                    }
                } else {
                    // No cap — normal payout.
                    economy.deposit(p, reward);
                    sendPayoutMessage(p, reward);
                }

                acc -= intervalMs;
            }
            sessionAccumMillis.put(id, acc);
        }
    }

    // ---- helpers ----

    private static String todayUtc() {
        return LocalDate.now(ZoneOffset.UTC).toString(); // "yyyy-MM-dd"
    }

    private static void sendPayoutMessage(ServerPlayer p, double amount) {
        String tpl = Config.ACTIVITY_MESSAGE.get();
        if (tpl == null || tpl.isEmpty()) return;

        double bal = SkullMod.getSkullManager() == null
                ? 0.0
                : SkullMod.getSkullManager().getEconomy().getBalance(p);
        String msg = tpl
                .replace("{amount}",  formatAmount(amount))
                .replace("{symbol}",  Config.CURRENCY_SYMBOL.get())
                .replace("{minutes}", formatMinutes(Config.ACTIVITY_INTERVAL_MINUTES.get()))
                .replace("{balance}", formatAmount(bal));
        p.sendSystemMessage(colorize(msg));
    }

    private static void sendCapMessage(ServerPlayer p, double cap) {
        String tpl = Config.ACTIVITY_CAP_MESSAGE.get();
        if (tpl == null || tpl.isEmpty()) return;

        double bal = SkullMod.getSkullManager() == null
                ? 0.0
                : SkullMod.getSkullManager().getEconomy().getBalance(p);
        String msg = tpl
                .replace("{cap}",    formatAmount(cap))
                .replace("{symbol}", Config.CURRENCY_SYMBOL.get())
                .replace("{balance}", formatAmount(bal));
        p.sendSystemMessage(colorize(msg));
    }

    private static Component colorize(String msg) {
        return (msg.indexOf('&') >= 0 || msg.indexOf('\u00a7') >= 0)
                ? ItemCurrencyManager.colorize(msg)
                : Component.literal(msg);
    }

    private static String formatAmount(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return String.format(Locale.ROOT, "%d", (long) v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String formatMinutes(double m) {
        if (Math.abs(m - Math.rint(m)) < 1e-6) {
            return String.format(Locale.ROOT, "%d", (long) m);
        }
        return String.format(Locale.ROOT, "%.1f", m);
    }
}
