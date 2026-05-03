package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraft.core.particles.ParticleTypes;

import java.util.List;
import java.util.Optional;

/**
 * Creates and recognises the Life Bottle item.
 *
 * The bottle is a vanilla {@code minecraft:potion} stack with:
 *   - A custom display name from config (with ❤ symbols on each side)
 *   - Lore explaining the effect
 *   - A red potion tint via POTION_CONTENTS (no actual effects)
 *   - An enchantment glint so it shimmers in inventory/hand
 *   - A hidden {@code CustomData} NBT tag {@code {skullmod_life_bottle: 1b}} so
 *     the mod can identify it on use
 *
 * When a player finishes drinking the bottle (right-click + hold), the
 * {@link LivingEntityUseItemEvent.Finish} event fires. We check for the tag,
 * credit the player's lives, and emit a heart-particle burst + celebratory sound.
 * If the player is already at max lives the bottle is returned silently — no burst.
 */
public class LifeBottleManager {

    private static final String NBT_KEY = "skullmod_life_bottle";

    /** Fallback red color (0xFF0000) used when the configured color name is unrecognised. */
    private static final int DEFAULT_RED = 0xFF0000;

    // =====================================================================
    //  Factory
    // =====================================================================

    /**
     * Build a single Life Bottle ItemStack.
     * The potion has no effects; we rely purely on the marker tag.
     */
    public static ItemStack createBottle() {
        ItemStack stack = new ItemStack(Items.POTION);

        // Custom display name — always wrap with red heart symbols on each side
        // so any configured value (including admin overrides) gets the hearts.
        String rawName = Config.LIVES_BOTTLE_NAME.get();
        MutableComponent heart = Component.literal("\u2764 ").withStyle(ChatFormatting.RED);
        MutableComponent nameComp = heart.copy()
                .append(ItemCurrencyManager.colorize(rawName))
                .append(Component.literal(" \u2764").withStyle(ChatFormatting.RED));
        stack.set(DataComponents.CUSTOM_NAME, nameComp);

        // Lore
        int gain = Config.LIVES_BOTTLE_GAIN.get();
        Component loreLine = Component.literal("Grants +" + gain + " life when consumed.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        Component loreShop = Component.literal("Available in the admin shop.")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
        stack.set(DataComponents.LORE, new ItemLore(List.of(loreLine, loreShop)));

        // Red (or config-driven) liquid tint — no actual potion effects
        int color = resolveColor(Config.LIVES_BOTTLE_COLOR.get());
        stack.set(DataComponents.POTION_CONTENTS,
                new PotionContents(Optional.empty(), Optional.of(color), List.of()));

        // Enchantment glint so the bottle shimmers in inventory and in-hand
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

        // Hidden marker tag so we can identify this item on use
        CompoundTag tag = new CompoundTag();
        tag.putByte(NBT_KEY, (byte) 1);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    /**
     * Returns true if the given ItemStack is a Life Bottle created by this mod.
     */
    public static boolean isLifeBottle(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() != Items.POTION) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        return data.copyTag().contains(NBT_KEY);
    }

    // =====================================================================
    //  Event handler — registered on NeoForge.EVENT_BUS by SkullMod
    // =====================================================================

    @SubscribeEvent
    public void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = event.getItem();
        if (!isLifeBottle(stack)) return;

        // The vanilla code already replaced the bottle with a glass-bottle result
        // via event.setResultStack(); we don't override that (glass bottle is fine).

        LivesManager lives = getLivesManager();
        if (lives == null) return;

        int gain = Config.LIVES_BOTTLE_GAIN.get();
        int before = lives.getLives(player.getUUID());
        int max = lives.getMax();

        if (before >= max) {
            player.sendSystemMessage(ItemCurrencyManager.colorize(
                    "&cYou already have the maximum number of lives (" + max + ")."));
            // Return the bottle to the player instead of consuming it — no burst.
            event.setResultStack(stack.copy());
            return;
        }

        lives.add(player.getUUID(), gain);
        int after = lives.getLives(player.getUUID());

        player.sendSystemMessage(ItemCurrencyManager.colorize(
                "&c\u2764 &aLife Bottle consumed! &7Lives: &c" + after + "&7/&c" + max));

        // Heart-particle burst + celebratory sound visible/audible to nearby players
        spawnHeartBurst(player);
        playConsumeSound(player);
    }

    // =====================================================================
    //  Consume effects
    // =====================================================================

    /**
     * Burst of HEART particles around the player after a successful life gain.
     */
    private static void spawnHeartBurst(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double x = player.getX();
        double y = player.getY() + 1.1;
        double z = player.getZ();
        level.sendParticles(ParticleTypes.HEART, x, y, z, 14, 0.5, 0.5, 0.5, 0.05);
    }

    /**
     * Celebratory level-up sound at the player's location, audible to nearby players.
     */
    private static void playConsumeSound(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // Pitch slightly above 1 for a bright, uplifting tone
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.9f, 1.2f);
    }

    // =====================================================================
    //  Internal helpers
    // =====================================================================

    /**
     * Converts a ChatFormatting color name (e.g. "red", "light_purple") to an
     * RGB integer suitable for {@code POTION_CONTENTS}. Falls back to red if the
     * name is unrecognised or refers to a non-color formatting code.
     */
    private static int resolveColor(String name) {
        if (name != null) {
            ChatFormatting fmt = ChatFormatting.getByName(name.toLowerCase(java.util.Locale.ROOT));
            if (fmt != null && fmt.isColor()) {
                Integer c = fmt.getColor();
                if (c != null) return c;
            }
        }
        return DEFAULT_RED;
    }

    private static LivesManager getLivesManager() {
        if (SkullMod.getSkullManager() == null) return null;
        return SkullMod.getSkullManager().getLivesManager();
    }
}
