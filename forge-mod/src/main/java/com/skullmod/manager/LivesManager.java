package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.storage.ModStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.Locale;
import java.util.UUID;

/**
 * Manages the limited-lives system.
 *
 * Each player has a life count stored in ModStorage. When lives hit 0 a
 * temp-ban (stored as an epoch-millis timestamp) is set. The join handler
 * checks the timestamp on every connect: if still banned the player is
 * kicked; if expired, lives are restored to the configured after-ban amount.
 *
 * Hearts are shown as a scoreboard-team PREFIX on the same shared "sk_" team
 * that SkullManager uses for the skull SUFFIX. A player can only be in one
 * scoreboard team at a time so both systems share the team.
 */
public class LivesManager {

    private final MinecraftServer server;
    private final ModStorage storage;

    public LivesManager(MinecraftServer server, ModStorage storage) {
        this.server = server;
        this.storage = storage;
    }

    // =====================================================================
    //  Initialisation
    // =====================================================================

    /**
     * Ensures a player has a lives entry. If they have never been seen before
     * (getLives returns -1) they are seeded with the configured starting lives.
     */
    public void initPlayer(UUID uuid) {
        if (storage.getLives(uuid) < 0) {
            storage.setLives(uuid, Config.LIVES_STARTING.get());
            storage.save();
        }
    }

    // =====================================================================
    //  Reads
    // =====================================================================

    public int getLives(UUID uuid) {
        int v = storage.getLives(uuid);
        return v < 0 ? Config.LIVES_STARTING.get() : v;
    }

    public int getMax() {
        return Config.LIVES_MAX.get();
    }

    public boolean isBanned(UUID uuid) {
        long until = storage.getBanUntilMillis(uuid);
        return until > 0 && System.currentTimeMillis() < until;
    }

    /** Remaining ban time in milliseconds, or 0 if not banned / ban expired. */
    public long getRemainingBanMillis(UUID uuid) {
        long until = storage.getBanUntilMillis(uuid);
        if (until <= 0) return 0;
        long remaining = until - System.currentTimeMillis();
        return Math.max(0, remaining);
    }

    // =====================================================================
    //  Mutations
    // =====================================================================

    public synchronized void set(UUID uuid, int count) {
        int capped = Math.min(Math.max(0, count), Config.LIVES_MAX.get());
        storage.setLives(uuid, capped);
        refreshTabSuffix(uuid);
        storage.save();
    }

    public synchronized void add(UUID uuid, int amount) {
        int cur = getLives(uuid);
        set(uuid, cur + amount);
    }

    public synchronized void remove(UUID uuid, int amount) {
        int cur = getLives(uuid);
        set(uuid, cur - amount);
    }

    /**
     * Decrements lives by 1 and handles the zero-lives ban.
     * Returns true if the player just ran out of lives (ban applied).
     */
    public synchronized boolean loseOne(UUID uuid) {
        int cur = getLives(uuid);
        int next = Math.max(0, cur - 1);
        storage.setLives(uuid, next);
        refreshTabSuffix(uuid);

        if (next <= 0) {
            long durationMs = (long) Config.LIVES_BAN_DURATION_HOURS.get() * 3_600_000L;
            storage.setBanUntilMillis(uuid, System.currentTimeMillis() + durationMs);
            storage.save();
            return true;
        }
        storage.save();
        return false;
    }

    /** Restore lives to the after-ban amount and clear the ban timestamp. */
    public synchronized void restoreAfterBan(UUID uuid) {
        storage.setLives(uuid, Config.LIVES_RESTORED_AFTER_BAN.get());
        storage.clearBan(uuid);
        storage.save();
    }

    public void unban(UUID uuid) {
        storage.clearBan(uuid);
        storage.save();
    }

    // =====================================================================
    //  Tab-list hearts prefix
    //
    //  Lives hearts are shown as a TEAM PREFIX on the same shared team that
    //  SkullManager uses for the skull SUFFIX.  A player can only be in one
    //  scoreboard team at a time, so we must coordinate: SkullManager owns
    //  the team (prefix "sk_") and sets the suffix; LivesManager sets the
    //  prefix of that same team.  When neither a skull nor lives-hearts is
    //  active the team is left in place with empty components so the player
    //  is not moved between teams unnecessarily.
    // =====================================================================

    private static final String SHARED_TEAM_PREFIX = "sk_";

    /** Called whenever lives change — re-renders the hearts prefix. */
    public void refreshTabSuffix(UUID uuid) {
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null) return;
        applyHeartsSuffix(player);
    }

    /**
     * Sets the scoreboard team PREFIX to the current hearts string for this
     * player.  Creates the shared team if it doesn't yet exist.
     */
    public void applyHeartsSuffix(ServerPlayer player) {
        Scoreboard scoreboard = server.getScoreboard();
        String teamName = sharedTeamName(player);

        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
        }

        int cur = getLives(player.getUUID());
        int max = Config.LIVES_MAX.get();

        if (Config.LIVES_HEARTS_IN_NAMETAG.get()) {
            String hearts = buildHeartsString(cur, max);
            team.setPlayerPrefix(ItemCurrencyManager.colorize(hearts + " "));
        } else {
            // Hearts shown in the tab footer only — clear any prefix so the
            // player's tab entry and nametag show their name without clutter.
            team.setPlayerPrefix(net.minecraft.network.chat.Component.empty());
        }

        if (!team.getPlayers().contains(player.getGameProfile().getName())) {
            scoreboard.addPlayerToTeam(player.getGameProfile().getName(), team);
        }
    }

    /** Clears the hearts prefix (sets it to empty). Does NOT remove the team. */
    public void removeHeartsSuffix(ServerPlayer player) {
        Scoreboard scoreboard = server.getScoreboard();
        String teamName = sharedTeamName(player);
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team != null) {
            team.setPlayerPrefix(net.minecraft.network.chat.Component.empty());
        }
    }

    /**
     * Builds a compact heart string like {@code &c❤❤&7♡}.
     * Full hearts are red, empty hearts are dark-gray.
     * Caps the display to min(cur, max) and min(max, 10) to avoid spam.
     */
    public static String buildHeartsString(int cur, int max) {
        int displayMax = Math.min(max, 10);
        int full = Math.min(cur, displayMax);
        int empty = displayMax - full;
        StringBuilder sb = new StringBuilder();
        if (full > 0) sb.append("&c");
        for (int i = 0; i < full; i++) sb.append('\u2764');
        if (empty > 0) sb.append("&8");
        for (int i = 0; i < empty; i++) sb.append('\u2665');
        return sb.toString();
    }

    // =====================================================================
    //  Ban kick message helpers
    // =====================================================================

    /**
     * Produces the kick/re-kick message shown when a player is temp-banned.
     */
    public Component buildBanKickMessage(UUID uuid) {
        long remainMs = getRemainingBanMillis(uuid);
        String timeStr = formatDuration(remainMs);
        return ItemCurrencyManager.colorize(
                "&cYou're out of lives.\n&7You'll be able to rejoin in &e" + timeStr + "&7.");
    }

    public static String formatDuration(long millis) {
        if (millis <= 0) return "0s";
        long totalSec = millis / 1000;
        long hours = totalSec / 3600;
        long minutes = (totalSec % 3600) / 60;
        long seconds = totalSec % 60;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%dh %02dm", hours, minutes);
        } else if (minutes > 0) {
            return String.format(Locale.ROOT, "%dm %02ds", minutes, seconds);
        } else {
            return String.format(Locale.ROOT, "%ds", seconds);
        }
    }

    // =====================================================================
    //  Helpers
    // =====================================================================

    /** Returns the shared scoreboard team name (same prefix as SkullManager). */
    private static String sharedTeamName(ServerPlayer player) {
        String name = SHARED_TEAM_PREFIX + player.getGameProfile().getName();
        return name.length() > 16 ? name.substring(0, 16) : name;
    }
}
