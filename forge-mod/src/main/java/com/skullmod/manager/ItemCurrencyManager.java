package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Physical currency for the SkullMod economy.
 *
 * <h3>Banknote mode (default)</h3>
 * {@code /withdraw <amount>} produces ONE enchanted-glow item (default:
 * {@code minecraft:paper}) carrying the exact dollar value in its
 * {@code CUSTOM_DATA} component under the key {@code banknoteValue}.
 * The value is displayed in the item name and lore so players can read it
 * without any mods. Right-clicking the item deposits the encoded amount back
 * into the player's balance and consumes the banknote.
 *
 * <h3>Legacy mode (banknoteMode = false)</h3>
 * The old N-items-per-value model: every item is worth {@code valuePerItem}
 * currency units, and {@code /deposit} counts them up.
 */
public class ItemCurrencyManager {

    /** Key used inside the CUSTOM_DATA CompoundTag to store the banknote value. */
    public static final String BANKNOTE_KEY = "banknoteValue";

    private final EconomyManager economy;

    public ItemCurrencyManager(EconomyManager economy) {
        this.economy = economy;
    }

    public boolean isEnabled() {
        return Config.USE_ITEM_CURRENCY.get();
    }

    public boolean isBanknoteMode() {
        return isEnabled() && Config.CURRENCY_BANKNOTE_MODE.get();
    }

    public Item getCurrencyItem() {
        String id = Config.CURRENCY_ITEM_ID.get();
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        Item item = BuiltInRegistries.ITEM.get(rl);
        if (item == Items.AIR && !"minecraft:air".equals(id)) return null;
        return item;
    }

    public double getValuePerItem() {
        return Config.CURRENCY_ITEM_VALUE.get();
    }

    // =====================================================================
    //  Banknote creation & detection
    // =====================================================================

    /**
     * Create a single banknote item worth exactly {@code amount} currency
     * units. The item gets an enchantment glint (no actual enchantments),
     * a display name showing the value, and CUSTOM_DATA encoding the value.
     */
    public ItemStack makeBanknote(double amount) {
        Item base = getCurrencyItem();
        if (base == null) return ItemStack.EMPTY;

        ItemStack stack = new ItemStack(base, 1);

        // ---- display name: "{baseName} ${amount}" ---
        String symbol = Config.CURRENCY_SYMBOL.get();
        String baseName = Config.CURRENCY_ITEM_NAME.get();
        String amountStr = formatAmount(amount);
        Component displayName = colorize(baseName + symbol + amountStr)
                .copy().withStyle(s -> s.withItalic(false));
        stack.set(DataComponents.CUSTOM_NAME, displayName);

        // ---- lore ----
        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("Value: " + symbol + amountStr)
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        lore.add(Component.literal("Right-click to deposit")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        stack.set(DataComponents.LORE,
                new net.minecraft.world.item.component.ItemLore(lore));

        // ---- enchantment glow (no actual enchantment) ----
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

        // ---- encode value in CUSTOM_DATA ----
        CompoundTag tag = new CompoundTag();
        tag.putDouble(BANKNOTE_KEY, amount);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    /** True if this stack is a valid banknote produced by makeBanknote(). */
    public boolean isBanknote(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item want = getCurrencyItem();
        if (want == null || !stack.is(want)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        return data.copyTag().contains(BANKNOTE_KEY);
    }

    /** Read the dollar value stored in a banknote. Returns 0 if not a banknote. */
    public double getBanknoteValue(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return 0;
        CompoundTag tag = data.copyTag();
        return tag.contains(BANKNOTE_KEY) ? tag.getDouble(BANKNOTE_KEY) : 0;
    }

    // =====================================================================
    //  Legacy item helpers (banknoteMode = false)
    // =====================================================================

    /** Build an ItemStack of n plain currency items with the configured display name. */
    public ItemStack makeCurrency(int count) {
        Item item = getCurrencyItem();
        if (item == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item, Math.max(1, count));
        Component name = colorize(Config.CURRENCY_ITEM_NAME.get())
                .copy().withStyle(s -> s.withItalic(false));
        stack.set(DataComponents.CUSTOM_NAME, name);
        return stack;
    }

    /** True if the stack is the configured currency item (no banknote data required). */
    public boolean isCurrencyItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item want = getCurrencyItem();
        return want != null && stack.is(want);
    }

    /** Count total plain currency items (not banknotes) in the player's inventory. */
    public int countCurrencyItems(ServerPlayer player) {
        int total = 0;
        for (ItemStack s : player.getInventory().items) {
            if (isCurrencyItem(s) && !isBanknote(s)) total += s.getCount();
        }
        for (ItemStack s : player.getInventory().offhand) {
            if (isCurrencyItem(s) && !isBanknote(s)) total += s.getCount();
        }
        return total;
    }

    // =====================================================================
    //  Withdraw
    // =====================================================================

    /**
     * Withdraw {@code amount} from the player's balance and give physical
     * currency.
     * <ul>
     *   <li>Banknote mode: deducts the exact amount and gives one banknote.</li>
     *   <li>Legacy mode: rounds down to whole items and gives N items.</li>
     * </ul>
     * Returns the effective amount deducted, or -1 on failure (no funds /
     * invalid config / disabled).
     */
    public double withdraw(ServerPlayer player, double amount) {
        if (!isEnabled()) return -1;
        Item item = getCurrencyItem();
        if (item == null) {
            SkullMod.LOGGER.warn("Currency item id '{}' is invalid.", Config.CURRENCY_ITEM_ID.get());
            return -1;
        }
        if (amount <= 0) return -1;

        if (isBanknoteMode()) {
            // --- banknote model ---
            if (!economy.has(player, amount)) return -1;
            economy.withdraw(player, amount);
            ItemStack note = makeBanknote(amount);
            if (!player.getInventory().add(note)) {
                ItemEntity ent = new ItemEntity(player.level(),
                        player.getX(), player.getY(), player.getZ(), note);
                ent.setNoPickUpDelay();
                player.level().addFreshEntity(ent);
            }
            return amount;
        } else {
            // --- legacy N-items model ---
            double per = getValuePerItem();
            if (per <= 0) return -1;
            int items = (int) Math.floor(amount / per);
            if (items <= 0) return 0;
            double cost = items * per;
            if (!economy.has(player, cost)) return -1;
            economy.withdraw(player, cost);
            ItemStack template = makeCurrency(1);
            int max = template.getMaxStackSize();
            int remaining = items;
            while (remaining > 0) {
                int give = Math.min(remaining, max);
                ItemStack stack = makeCurrency(give);
                if (!player.getInventory().add(stack)) {
                    ItemEntity ent = new ItemEntity(player.level(),
                            player.getX(), player.getY(), player.getZ(), stack);
                    ent.setNoPickUpDelay();
                    player.level().addFreshEntity(ent);
                }
                remaining -= give;
            }
            return cost;
        }
    }

    // =====================================================================
    //  Deposit
    // =====================================================================

    /**
     * Deposit physical currency from the player's inventory into their balance.
     * <ul>
     *   <li>Banknote mode: sums all banknotes in the inventory by their encoded
     *       values and removes them.</li>
     *   <li>Legacy mode: counts plain currency items × valuePerItem.</li>
     * </ul>
     * If {@code amount < 0} deposits everything; otherwise deposits up to
     * the requested amount. Returns the credited value, or -1 if disabled.
     */
    public double deposit(ServerPlayer player, double amount) {
        if (!isEnabled()) return -1;
        Item item = getCurrencyItem();
        if (item == null) return -1;

        if (isBanknoteMode()) {
            return depositBanknotes(player, amount);
        } else {
            return depositLegacy(player, amount);
        }
    }

    /**
     * Called directly from the right-click event for a single held banknote.
     * Consumes the item and credits its value. Returns the credited value, or
     * 0 if the stack is not a banknote.
     */
    public double depositSingleBanknote(ServerPlayer player, ItemStack held) {
        if (!isBanknote(held)) return 0;
        double value = getBanknoteValue(held);
        if (value <= 0) return 0;
        held.shrink(1);
        economy.depositRaw(player.getUUID(), value);
        player.inventoryMenu.broadcastChanges();
        return value;
    }

    private double depositBanknotes(ServerPlayer player, double maxAmount) {
        List<ItemStack> all = new ArrayList<>();
        all.addAll(player.getInventory().items);
        all.addAll(player.getInventory().offhand);
        double credited = 0;
        for (ItemStack s : all) {
            if (s.isEmpty() || !isBanknote(s)) continue;
            int count = s.getCount();
            for (int i = 0; i < count; i++) {
                double val = getBanknoteValue(s);
                if (val <= 0) continue;
                if (maxAmount >= 0 && credited + val > maxAmount + 1e-9) continue;
                credited += val;
                s.shrink(1);
            }
        }
        if (credited > 0) {
            economy.depositRaw(player.getUUID(), credited);
            player.inventoryMenu.broadcastChanges();
        }
        return credited;
    }

    private double depositLegacy(ServerPlayer player, double amount) {
        double per = getValuePerItem();
        if (per <= 0) return -1;
        int wantItems = amount < 0
                ? countCurrencyItems(player)
                : (int) Math.ceil(amount / per);
        if (wantItems <= 0) return 0;
        List<ItemStack> all = new ArrayList<>();
        all.addAll(player.getInventory().items);
        all.addAll(player.getInventory().offhand);
        int taken = 0;
        for (ItemStack s : all) {
            if (taken >= wantItems) break;
            if (!isCurrencyItem(s) || isBanknote(s)) continue;
            int take = Math.min(s.getCount(), wantItems - taken);
            s.shrink(take);
            taken += take;
        }
        player.inventoryMenu.broadcastChanges();
        double credited = taken * per;
        if (credited > 0) economy.depositRaw(player.getUUID(), credited);
        return credited;
    }

    // =====================================================================
    //  Text helpers
    // =====================================================================

    private static String formatAmount(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return String.format(Locale.ROOT, "%d", (long) v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** Convert "&" color codes to a Minecraft Component, supporting &l, &o, etc. */
    public static MutableComponent colorize(String input) {
        if (input == null) return Component.empty();
        MutableComponent root = Component.empty();
        StringBuilder buf = new StringBuilder();
        Style style = Style.EMPTY;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c == '&' || c == '\u00a7') && i + 1 < input.length()) {
                char code = input.charAt(i + 1);
                ChatFormatting fmt = ChatFormatting.getByCode(Character.toLowerCase(code));
                if (fmt != null) {
                    if (buf.length() > 0) {
                        root.append(Component.literal(buf.toString()).withStyle(style));
                        buf.setLength(0);
                    }
                    if (fmt == ChatFormatting.RESET) {
                        style = Style.EMPTY;
                    } else if (fmt.isColor()) {
                        style = style.withColor(fmt);
                    } else {
                        style = style.applyFormat(fmt);
                    }
                    i++;
                    continue;
                }
            }
            buf.append(c);
        }
        if (buf.length() > 0) {
            root.append(Component.literal(buf.toString()).withStyle(style));
        }
        return root;
    }
}
