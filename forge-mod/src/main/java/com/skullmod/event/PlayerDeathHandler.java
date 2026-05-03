package com.skullmod.event;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.manager.EconomyManager;
import com.skullmod.manager.ItemCurrencyManager;
import com.skullmod.manager.LivesManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.LightningBolt;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.Locale;

public class PlayerDeathHandler {

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof ServerPlayer victim)) return;
        if (SkullMod.getSkullManager() == null) return;

        ServerPlayer killer = resolveKiller(victim, event);

        // 1. Skull system (existing behavior).
        if (killer != null) {
            SkullMod.getSkullManager().handleKill(killer, victim);
            if (SkullMod.getStorage() != null) {
                SkullMod.getStorage().incrementKills(killer.getUUID());
            }
        } else {
            SkullMod.getSkullManager().handleDeathNoKiller(victim);
        }
        if (SkullMod.getStorage() != null) {
            SkullMod.getStorage().incrementDeaths(victim.getUUID());
        }

        // 2. Combat economy (independent of the skull system).
        applyCombatEconomy(victim, killer);

        // 3. Lives system — decrement and maybe temp-ban.
        applyLivesDeath(victim, killer);

        // 4. Cosmetic lightning.
        if (Config.LIGHTNING_ON_DEATH.get() && victim.level() instanceof ServerLevel serverLevel) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(serverLevel);
            if (bolt != null) {
                bolt.moveTo(victim.getX(), victim.getY(), victim.getZ());
                bolt.setVisualOnly(true);
                serverLevel.addFreshEntity(bolt);
            }
            com.skullmod.manager.FeedbackManager.playLightningSound(
                    serverLevel, victim.blockPosition());
        }
    }

    /**
     * Robustly identify the player responsible for the kill.
     *
     * Walks several attribution paths so projectiles, summons (wolf, iron
     * golem set on someone), TNT primed by a player, and ranged kills all
     * count as PvP:
     *   1. {@code source.getEntity()} — owner / shooter (vanilla sets this
     *      for arrows, tridents, etc).
     *   2. {@code source.getDirectEntity()} — the projectile / direct
     *      attacker; if it's a player, count it.
     *   3. {@code victim.getKillCredit()} — vanilla's combat-tracker fallback
     *      for cases where the damage source's entity has already cleaned up
     *      (e.g. arrow despawned in flight).
     */
    private static ServerPlayer resolveKiller(ServerPlayer victim, LivingDeathEvent event) {
        Entity owner = event.getSource().getEntity();
        if (owner instanceof ServerPlayer p && !p.equals(victim)) return p;

        Entity direct = event.getSource().getDirectEntity();
        if (direct instanceof ServerPlayer p && !p.equals(victim)) return p;

        LivingEntity credit = victim.getKillCredit();
        if (credit instanceof ServerPlayer p && !p.equals(victim)) return p;

        return null;
    }

    /**
     * Apply the configured kill bounty + death penalty.
     *
     * Kill reward: paid to the killer on every PvP kill.
     * Death penalty: a flat amount + a percent of the victim's balance,
     * taken from the victim. By default only PvP deaths trigger the
     * penalty; set {@code combat.pvpOnlyPenalty = false} to also penalize
     * mob/fall/void deaths.
     */
    private static void applyCombatEconomy(ServerPlayer victim, ServerPlayer killer) {
        EconomyManager econ = SkullMod.getSkullManager().getEconomy();

        double killReward = Config.COMBAT_KILL_REWARD.get();
        if (killer != null && killReward > 0) {
            econ.deposit(killer, killReward);
            sendMessage(killer, "&a+" + format(killReward) + Config.CURRENCY_SYMBOL.get()
                    + " &7for killing &f" + victim.getGameProfile().getName());
        }

        boolean isPvp = killer != null;
        if (Config.COMBAT_PVP_ONLY_PENALTY.get() && !isPvp) return;

        double flat = Config.COMBAT_DEATH_PENALTY.get();
        double pct  = Config.COMBAT_DEATH_PENALTY_PERCENT.get();
        if (flat <= 0 && pct <= 0) return;

        double bal = econ.getBalance(victim);
        double pctAmount = bal * (pct / 100.0);
        double total = Math.min(bal, flat + pctAmount);
        if (total <= 0) return;

        econ.withdraw(victim, total);
        sendMessage(victim, "&c-" + format(total) + Config.CURRENCY_SYMBOL.get()
                + " &7death penalty");

        // Bounty bonus to killer (already credited the flat kill reward).
        // No double-pay: this is a separate optional flow if you want the
        // killer to take the victim's penalty. We deliberately don't, to
        // avoid stacking — the killReward knob is the killer's money.
    }

    private static void applyLivesDeath(ServerPlayer victim, ServerPlayer killer) {
        if (SkullMod.getSkullManager() == null) return;
        LivesManager lives = SkullMod.getSkullManager().getLivesManager();
        if (lives == null) return;

        boolean isPvp = killer != null;
        // Skip non-PvP deaths if configured to do so.
        if (!Config.LIVES_LOSE_ON_NON_PVP.get() && !isPvp) return;

        boolean ranOut = lives.loseOne(victim.getUUID());

        if (ranOut) {
            // Schedule kick on next tick so the death event fully processes first.
            victim.getServer().execute(() -> {
                Component kickMsg = lives.buildBanKickMessage(victim.getUUID());
                victim.connection.disconnect(kickMsg);
            });
        } else {
            int remaining = lives.getLives(victim.getUUID());
            sendMessage(victim, "&c-1 life &7(" + remaining + " remaining)");
        }
    }

    private static void sendMessage(ServerPlayer p, String msg) {
        Component c = (msg.indexOf('&') >= 0 || msg.indexOf('\u00a7') >= 0)
                ? ItemCurrencyManager.colorize(msg)
                : Component.literal(msg);
        p.sendSystemMessage(c);
    }

    private static String format(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.format(Locale.ROOT, "%d", (long) v);
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
