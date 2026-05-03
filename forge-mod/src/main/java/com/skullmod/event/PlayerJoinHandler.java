package com.skullmod.event;

import com.skullmod.SkullMod;
import com.skullmod.manager.ItemCurrencyManager;
import com.skullmod.manager.LivesManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerJoinHandler {

    /**
     * Wall-clock millis at which each currently-online player logged in.
     * Used to add accumulated session time to ModStorage.playTimeMillis on
     * logout, so /playtime survives restarts.
     */
    private final Map<UUID, Long> sessionStartMs = new HashMap<>();

    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (SkullMod.getSkullManager() == null) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        // --- Lives ban check (must run before any other join logic) ---
        LivesManager lives = SkullMod.getSkullManager().getLivesManager();
        if (lives != null) {
            UUID uuid = player.getUUID();
            if (lives.isBanned(uuid)) {
                // Player is still temp-banned — kick them with the countdown.
                Component kickMsg = lives.buildBanKickMessage(uuid);
                player.getServer().execute(() -> player.connection.disconnect(kickMsg));
                return;
            }
            // Ban just expired — restore lives and let them in with a message.
            long banUntil = SkullMod.getStorage() != null
                    ? SkullMod.getStorage().getBanUntilMillis(uuid) : 0;
            if (banUntil > 0) {
                // Ban timestamp was set but is now expired — restore lives.
                lives.restoreAfterBan(uuid);
                final int restoredLives = lives.getLives(uuid);
                player.getServer().execute(() ->
                        player.sendSystemMessage(
                                ItemCurrencyManager.colorize(
                                        "&aWelcome back! Your ban has expired. Lives restored: &c"
                                                + restoredLives)));
            }
        }

        // Cache the player's username so leaderboards can display offline
        // players by name instead of UUID.
        if (SkullMod.getStorage() != null) {
            SkullMod.getStorage().recordName(player.getUUID(),
                    player.getGameProfile().getName());
        }

        SkullMod.getSkullManager().onPlayerJoin(player);
        // Push the custom tab list immediately on join.
        SkullMod.getSkullManager().getTabManager().sendTabFor(player);
        // Start the activity-reward session timer.
        SkullMod.getSkullManager().getActivityRewards().onJoin(player);
        // Track session start for lifetime playtime accounting.
        sessionStartMs.put(player.getUUID(), System.currentTimeMillis());
    }

    @SubscribeEvent
    public void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (SkullMod.getSkullManager() == null) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        SkullMod.getSkullManager().getTabManager().clearForPlayer(player);
        SkullMod.getSkullManager().getActivityRewards().onLeave(player);
        // Discard any unfinished /shop create request so it doesn't leak.
        SkullMod.getSkullManager().getSignManager()
                .cancelPendingShopCreation(player.getUUID());
        SkullMod.getSkullManager().removePlayerTeam(player);

        Long start = sessionStartMs.remove(player.getUUID());
        if (start != null && SkullMod.getStorage() != null) {
            long elapsed = System.currentTimeMillis() - start;
            if (elapsed > 0) {
                SkullMod.getStorage().addPlayTime(player.getUUID(), elapsed);
            }
        }
    }
}
