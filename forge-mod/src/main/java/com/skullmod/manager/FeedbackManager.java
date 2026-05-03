package com.skullmod.manager;

import com.skullmod.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Centralized helper that emits tasteful particle bursts and soft sound cues
 * for the mod's key game events.
 *
 * Every public method is a no-op when the master toggle is off, when its own
 * per-event toggle is off, or when the event did not actually succeed (callers
 * are responsible for calling only on the success path).
 *
 * Design goals:
 *   - Server-side only — no client mod required.
 *   - Conservative volumes by default (nothing obnoxious in a busy shop district).
 *   - Zero allocations when disabled (single boolean check, early return).
 *
 * Note on sound event types in 1.21.1: some SoundEvents fields are bare
 * SoundEvent, others are Holder<SoundEvent>.  All public-facing helpers here
 * accept SoundEvent; for Holder-typed fields callers pass `.value()`.
 * Internally we wrap with BuiltInRegistries.SOUND_EVENT.wrapAsHolder() before
 * passing to ClientboundSoundPacket.
 */
public final class FeedbackManager {

    private FeedbackManager() {}

    /** Gold dust particle color (R=1.0, G=0.85, B=0.0). */
    private static final Vector3f COIN_COLOR = new Vector3f(1.0f, 0.85f, 0.0f);

    /**
     * Called after a successful ChestShop BUY (buyer bought items from the shop).
     *
     * Particles: happy_villager burst at the chest + gold coin-dust between player and chest.
     * Sound: soft experience-orb pickup cue for the buyer; quieter bell for the
     *        shop owner if they are online; optional secondary 'cha-ching' tone.
     *
     * @param level     the level the chest/shop is in
     * @param pos       the chest/sign block position
     * @param buyer     the player who bought
     * @param ownerUuid the shop owner UUID (null for admin shops)
     * @param server    live server instance (used to look up online owner)
     */
    public static void playShopBuy(ServerLevel level, BlockPos pos,
                                   ServerPlayer buyer, UUID ownerUuid,
                                   MinecraftServer server) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_BUY_ENABLED.get()) return;

        int count = Config.FEEDBACK_SHOP_BUY_PARTICLES.get();
        if (count > 0) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    count, 0.4, 0.4, 0.4, 0.1);
        }

        int coinCount = Config.FEEDBACK_SHOP_BUY_COIN_PARTICLES.get();
        if (coinCount > 0) {
            spawnCoinParticles(level, pos, buyer, coinCount);
        }

        float vol    = Config.FEEDBACK_SHOP_BUY_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();

        playSoundAt(level, pos, SoundSource.PLAYERS,
                SoundEvents.EXPERIENCE_ORB_PICKUP, vol, 1.1f, radius);

        float secondaryVol = Config.FEEDBACK_SHOP_BUY_SECONDARY_VOLUME.get().floatValue();
        if (secondaryVol > 0) {
            playDirectToPlayer(buyer, SoundEvents.NOTE_BLOCK_BELL.value(),
                    SoundSource.PLAYERS, secondaryVol, 1.8f);
        }

        if (ownerUuid != null) {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            if (owner != null && !owner.equals(buyer)
                    && !isWithinRadius(owner, pos, radius)) {
                playDirectToPlayer(owner, SoundEvents.NOTE_BLOCK_BELL.value(),
                        SoundSource.PLAYERS, vol * 0.6f, 1.4f);
            }
        }
    }

    /**
     * Called after a successful ChestShop SELL (seller sold items to the shop).
     *
     * Particles: composter particles at the chest + gold coin-dust between player and chest.
     * Sound: complementary chime for the seller; quieter bell for the shop
     *        owner if they are online.
     *
     * @param level     the level the chest is in
     * @param pos       the chest/sign block position
     * @param seller    the player who sold
     * @param ownerUuid the shop owner UUID (null for admin shops)
     * @param server    live server instance
     */
    public static void playShopSell(ServerLevel level, BlockPos pos,
                                    ServerPlayer seller, UUID ownerUuid,
                                    MinecraftServer server) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_SELL_ENABLED.get()) return;

        int count = Config.FEEDBACK_SHOP_SELL_PARTICLES.get();
        if (count > 0) {
            level.sendParticles(ParticleTypes.COMPOSTER,
                    pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    count, 0.4, 0.4, 0.4, 0.05);
        }

        int coinCount = Config.FEEDBACK_SHOP_SELL_COIN_PARTICLES.get();
        if (coinCount > 0) {
            spawnCoinParticles(level, pos, seller, coinCount);
        }

        float vol    = Config.FEEDBACK_SHOP_SELL_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();

        // NOTE_BLOCK_CHIME is Holder<SoundEvent> in 1.21.1 — use .value()
        playSoundAt(level, pos, SoundSource.PLAYERS,
                SoundEvents.NOTE_BLOCK_CHIME.value(), vol, 0.9f, radius);

        if (ownerUuid != null) {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerUuid);
            if (owner != null && !owner.equals(seller)
                    && !isWithinRadius(owner, pos, radius)) {
                playDirectToPlayer(owner, SoundEvents.NOTE_BLOCK_BELL.value(),
                        SoundSource.PLAYERS, vol * 0.55f, 1.2f);
            }
        }
    }

    /**
     * Called when a shop transaction FAILS (insufficient funds, out of stock,
     * full inventory). Plays a single soft "blocked" bass click to the player
     * and a small smoke puff at the chest visible to onlookers.
     *
     * @param player the player whose action was blocked
     * @param level  the level the chest is in (may be null — smoke skipped if so)
     * @param pos    the chest block position (may be null — smoke skipped if so)
     */
    public static void playShopFail(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_FAIL_ENABLED.get()) return;

        float vol = Config.FEEDBACK_SHOP_FAIL_VOLUME.get().floatValue();
        // NOTE_BLOCK_BASS is Holder<SoundEvent> in 1.21.1 — use .value()
        playDirectToPlayer(player, SoundEvents.NOTE_BLOCK_BASS.value(),
                SoundSource.PLAYERS, vol, 0.5f);

        if (level != null && pos != null) {
            int smokeCount = Config.FEEDBACK_SHOP_FAIL_SMOKE_PARTICLES.get();
            if (smokeCount > 0) {
                level.sendParticles(ParticleTypes.SMOKE,
                        pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                        smokeCount, 0.3, 0.3, 0.3, 0.02);
            }
        }
    }

    /**
     * Called when a shop is created. Plays a short upbeat sound and a small
     * burst of celebratory particles (happy_villager + end_rod sparkles).
     *
     * @param level the level the chest is in
     * @param pos   the chest block position
     */
    public static void playShopCreated(ServerLevel level, BlockPos pos) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_CREATE_ENABLED.get()) return;

        int count = Config.FEEDBACK_SHOP_CREATE_PARTICLES.get();
        if (count > 0) {
            int half = Math.max(1, count / 2);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    half, 0.4, 0.4, 0.4, 0.1);
            level.sendParticles(ParticleTypes.END_ROD,
                    pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    count - half, 0.3, 0.3, 0.3, 0.08);
        }

        float vol    = Config.FEEDBACK_SHOP_CREATE_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();
        playSoundAt(level, pos, SoundSource.PLAYERS,
                SoundEvents.NOTE_BLOCK_CHIME.value(), vol, 1.5f, radius);
    }

    /**
     * Called when a shop is removed. Plays a soft "poof" sound and a small
     * smoke particle puff at the chest position.
     *
     * @param level the level the chest is in
     * @param pos   the chest block position
     */
    public static void playShopRemoved(ServerLevel level, BlockPos pos) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_REMOVE_ENABLED.get()) return;

        int count = Config.FEEDBACK_SHOP_REMOVE_PARTICLES.get();
        if (count > 0) {
            level.sendParticles(ParticleTypes.SMOKE,
                    pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    count, 0.4, 0.4, 0.4, 0.03);
        }

        float vol    = Config.FEEDBACK_SHOP_REMOVE_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();
        playSoundAt(level, pos, SoundSource.PLAYERS,
                SoundEvents.NOTE_BLOCK_BASS.value(), vol, 0.7f, radius);
    }

    /**
     * Called once when a player shop transitions INTO out-of-stock.
     * Sends the owner a private chat warning and a quiet alert sound.
     *
     * @param owner the shop owner player (must be non-null and online)
     * @param itemName short item name for the chat message
     */
    public static void playShopOutOfStockAlert(ServerPlayer owner, String itemName) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_OOS_ENABLED.get()) return;

        owner.sendSystemMessage(Component.literal(
                "[Shop] Your " + itemName + " shop is now OUT OF STOCK — restock the chest!")
                .withStyle(ChatFormatting.RED));

        float vol = Config.FEEDBACK_SHOP_OOS_VOLUME.get().floatValue();
        // NOTE_BLOCK_BASS is Holder<SoundEvent> in 1.21.1 — use .value()
        playDirectToPlayer(owner, SoundEvents.NOTE_BLOCK_BASS.value(),
                SoundSource.PLAYERS, vol, 0.6f);
    }

    /**
     * Called once when a player shop transitions back to in-stock.
     * Plays a quiet confirmation cue for the owner.
     *
     * @param owner    the shop owner player (must be non-null and online)
     * @param itemName short item name for the chat message
     */
    public static void playShopRestocked(ServerPlayer owner, String itemName) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_RESTOCK_ENABLED.get()) return;

        owner.sendSystemMessage(Component.literal(
                "[Shop] Your " + itemName + " shop is back in stock.")
                .withStyle(ChatFormatting.GREEN));

        float vol = Config.FEEDBACK_SHOP_RESTOCK_VOLUME.get().floatValue();
        playDirectToPlayer(owner, SoundEvents.NOTE_BLOCK_CHIME.value(),
                SoundSource.PLAYERS, vol, 1.2f);
    }

    /**
     * Called when a skull is given to a player (they become marked).
     *
     * Particles: soul particle ring around the newly marked player.
     * Sound: low ominous wither-ambient tone at very low volume.
     *
     * @param player the player who just received the skull
     */
    public static void playSkullGiven(ServerPlayer player) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SKULL_GIVEN_ENABLED.get()) return;

        ServerLevel level = player.serverLevel();
        double x = player.getX();
        double y = player.getY() + 1.0;
        double z = player.getZ();

        int count = Config.FEEDBACK_SKULL_GIVEN_PARTICLES.get();
        if (count > 0) {
            level.sendParticles(ParticleTypes.SOUL,
                    x, y, z, count, 0.6, 0.5, 0.6, 0.05);
        }

        float vol    = Config.FEEDBACK_SKULL_GIVEN_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();
        playSoundAt(level, player.blockPosition(), SoundSource.HOSTILE,
                SoundEvents.WITHER_AMBIENT, vol, 0.7f, radius);
    }

    /**
     * Called when a skull is cleared via a successful kill (killer reward path).
     * Plays an uplifting end_rod particle burst and positive level-up sound around
     * the killer.
     *
     * @param killer the player who removed the skull via a kill
     */
    public static void playSkullCleared(ServerPlayer killer) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SKULL_CLEARED_ENABLED.get()) return;

        ServerLevel level = killer.serverLevel();
        double x = killer.getX();
        double y = killer.getY() + 1.0;
        double z = killer.getZ();

        int count = Config.FEEDBACK_SKULL_CLEARED_PARTICLES.get();
        if (count > 0) {
            level.sendParticles(ParticleTypes.END_ROD,
                    x, y, z, count, 0.5, 0.5, 0.5, 0.08);
        }

        float vol    = Config.FEEDBACK_SKULL_CLEARED_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();
        playSoundAt(level, killer.blockPosition(), SoundSource.PLAYERS,
                SoundEvents.PLAYER_LEVELUP, vol, 1.3f, radius);
    }

    /**
     * Called after the cosmetic lightning bolt is spawned on player death.
     * Plays a quiet thunder-tail sound at the death location.
     * Only fires when {@code feedback.lightning.enabled} is true — the caller
     * already gates on {@code general.toml lightningOnDeath}.
     *
     * @param level the level where the death occurred
     * @param pos   death block position
     */
    public static void playLightningSound(ServerLevel level, BlockPos pos) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_LIGHTNING_ENABLED.get()) return;

        float vol    = Config.FEEDBACK_LIGHTNING_VOLUME.get().floatValue();
        float radius = Config.FEEDBACK_NEARBY_RADIUS.get().floatValue();
        playSoundAt(level, pos, SoundSource.WEATHER,
                SoundEvents.LIGHTNING_BOLT_THUNDER, vol, 0.8f, radius);
    }

    // -----------------------------------------------------------------------
    //  Internal helpers
    // -----------------------------------------------------------------------

    /**
     * Spawn gold-tinted dust particles at the midpoint between a player and the
     * chest — the "coin burst" visual that accompanies a successful transaction.
     */
    private static void spawnCoinParticles(ServerLevel level, BlockPos chestPos,
                                           ServerPlayer player, int count) {
        double midX = (player.getX() + chestPos.getX() + 0.5) * 0.5;
        double midY = (player.getY() + 1.0 + chestPos.getY() + 1.0) * 0.5;
        double midZ = (player.getZ() + chestPos.getZ() + 0.5) * 0.5;
        DustParticleOptions dust = new DustParticleOptions(COIN_COLOR, 0.8f);
        level.sendParticles(dust, midX, midY, midZ, count, 0.3, 0.3, 0.3, 0.02);
    }

    /**
     * Returns true if the player's position is within {@code radius} blocks of
     * {@code pos} (centre of the block).  Used to avoid sending double sound
     * cues to players who are already in the shared area-sound radius.
     */
    private static boolean isWithinRadius(ServerPlayer player, BlockPos pos, float radius) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        double dx = player.getX() - cx;
        double dy = player.getY() - cy;
        double dz = player.getZ() - cz;
        return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
    }

    /**
     * Play a sound at a world position, audible to all players within
     * {@code radius} blocks.  Wraps the bare SoundEvent into a Holder
     * via the built-in registry before sending the packet.
     */
    private static void playSoundAt(ServerLevel level, BlockPos pos,
                                    SoundSource source, SoundEvent sound,
                                    float volume, float pitch, float radius) {
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        double radiusSq = (double) radius * radius;

        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - cx;
            double dy = p.getY() - cy;
            double dz = p.getZ() - cz;
            if (dx * dx + dy * dy + dz * dz <= radiusSq) {
                p.connection.send(new ClientboundSoundPacket(
                        holder, source, cx, cy, cz,
                        volume, pitch, p.level().random.nextLong()));
            }
        }
    }

    /**
     * Play a sound directly to a single player (private notification — no
     * spatial bleed to other nearby players).  Wraps the bare SoundEvent into
     * a Holder via the built-in registry before sending the packet.
     */
    private static void playDirectToPlayer(ServerPlayer player,
                                           SoundEvent sound,
                                           SoundSource source,
                                           float volume, float pitch) {
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
        player.connection.send(new ClientboundSoundPacket(
                holder, source,
                player.getX(), player.getY(), player.getZ(),
                volume, pitch, player.level().random.nextLong()));
    }
}
