package com.skullmod.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Persistent metadata for a SkullMod-tracked sign:
 *  - PaySign:  amount > 0, ownerUuid, itemId/quantity unused
 *  - ChestShop: itemId + quantity + buyPrice/sellPrice + chestPos
 *      - Regular shop: items come from / go to the linked chest, money
 *        flows between buyer and the owner.
 *      - Admin shop: items are infinite (no chest stock check), money is
 *        burned (never paid to or taken from a real account). The sign
 *        is created with /shop admin create and shows "ADMIN" instead of
 *        an owner name above the chest.
 *
 * Display-only hologram fields (optional, shops created before this version
 * leave them null and fall back to vanilla item name / no enchant line):
 *  - displayNameJson: JSON-encoded Component for a custom anvil-renamed item name.
 *    Null means use the vanilla registry name.
 *  - enchantmentsLine: plain-text comma-joined enchantment names (e.g.
 *    "Sharpness V, Unbreaking III"). Null means no enchantment line is shown.
 */
public class SignData {

    public enum Type { PAY, SHOP }

    private final Type type;
    private final DimPos pos;
    private final UUID ownerUuid;
    private final String ownerName;
    // PaySign:
    private final double payAmount;
    // ChestShop:
    private final ResourceLocation itemId;
    private final int quantity;
    private final double buyPrice;   // price players pay TO BUY items from shop. <= 0 = not for sale
    private final double sellPrice;  // price shop pays TO BUY items from players. <= 0 = doesn't buy
    private final BlockPos chestPos; // for shop: linked chest
    private final boolean adminShop; // shop with infinite stock + burned money
    // Display-only hologram extras (null = fall back to defaults):
    private final String displayNameJson;  // JSON Component for custom anvil name
    private final String enchantmentsLine; // "Sharpness V, Unbreaking III" or null

    private SignData(Type type, DimPos pos, UUID ownerUuid, String ownerName,
                     double payAmount, ResourceLocation itemId, int quantity,
                     double buyPrice, double sellPrice, BlockPos chestPos, boolean adminShop,
                     String displayNameJson, String enchantmentsLine) {
        this.type = type;
        this.pos = pos;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.payAmount = payAmount;
        this.itemId = itemId;
        this.quantity = quantity;
        this.buyPrice = buyPrice;
        this.sellPrice = sellPrice;
        this.chestPos = chestPos;
        this.adminShop = adminShop;
        this.displayNameJson = displayNameJson;
        this.enchantmentsLine = enchantmentsLine;
    }

    public static SignData paySign(DimPos pos, UUID owner, String ownerName, double amount) {
        return new SignData(Type.PAY, pos, owner, ownerName, amount,
                null, 0, 0, 0, null, false, null, null);
    }

    public static SignData chestShop(DimPos pos, UUID owner, String ownerName,
                                     ResourceLocation itemId, int quantity,
                                     double buyPrice, double sellPrice, BlockPos chestPos) {
        return new SignData(Type.SHOP, pos, owner, ownerName, 0,
                itemId, quantity, buyPrice, sellPrice, chestPos, false, null, null);
    }

    public static SignData chestShop(DimPos pos, UUID owner, String ownerName,
                                     ResourceLocation itemId, int quantity,
                                     double buyPrice, double sellPrice, BlockPos chestPos,
                                     String displayNameJson, String enchantmentsLine) {
        return new SignData(Type.SHOP, pos, owner, ownerName, 0,
                itemId, quantity, buyPrice, sellPrice, chestPos, false,
                displayNameJson, enchantmentsLine);
    }

    public static SignData adminShop(DimPos pos, UUID owner, String ownerName,
                                     ResourceLocation itemId, int quantity,
                                     double buyPrice, double sellPrice, BlockPos chestPos) {
        return new SignData(Type.SHOP, pos, owner, ownerName, 0,
                itemId, quantity, buyPrice, sellPrice, chestPos, true, null, null);
    }

    public static SignData adminShop(DimPos pos, UUID owner, String ownerName,
                                     ResourceLocation itemId, int quantity,
                                     double buyPrice, double sellPrice, BlockPos chestPos,
                                     String displayNameJson, String enchantmentsLine) {
        return new SignData(Type.SHOP, pos, owner, ownerName, 0,
                itemId, quantity, buyPrice, sellPrice, chestPos, true,
                displayNameJson, enchantmentsLine);
    }

    public Type getType() { return type; }
    public DimPos getPos() { return pos; }
    public UUID getOwnerUuid() { return ownerUuid; }
    public String getOwnerName() { return ownerName; }
    public double getPayAmount() { return payAmount; }
    public ResourceLocation getItemId() { return itemId; }
    public int getQuantity() { return quantity; }
    public double getBuyPrice() { return buyPrice; }
    public double getSellPrice() { return sellPrice; }
    public BlockPos getChestPos() { return chestPos; }
    public boolean isAdminShop() { return adminShop; }

    /**
     * JSON-encoded Component for the hologram item-name line, capturing the
     * custom anvil name (with its color/italic styling) from the item held when
     * the shop was created. Null means the shop was created before this feature
     * or the item had no custom name — callers should fall back to the vanilla
     * registry name via {@code new ItemStack(item).getHoverName()}.
     */
    public String getDisplayNameJson() { return displayNameJson; }

    /**
     * Comma-joined plain-text enchantment names (e.g. "Sharpness V, Unbreaking III")
     * captured from the item held when the shop was created. Null means no enchant
     * line should be shown (item was unenchanted or shop predates this feature).
     */
    public String getEnchantmentsLine() { return enchantmentsLine; }

    /** Display name shown on the hologram and on the sign body. */
    public String getDisplayOwner() {
        if (adminShop) return "ADMIN";
        if (ownerName != null && !ownerName.isEmpty()) return ownerName;
        if (ownerUuid != null) {
            String s = ownerUuid.toString();
            return s.length() > 8 ? s.substring(0, 8) : s;
        }
        return "Unknown";
    }

    public CompoundTag toNbt() {
        CompoundTag t = new CompoundTag();
        t.putString("type", type.name());
        t.put("pos", pos.toNbt());
        t.putUUID("owner", ownerUuid);
        if (ownerName != null) t.putString("ownerName", ownerName);
        if (type == Type.PAY) {
            t.putDouble("amount", payAmount);
        } else {
            t.putString("itemId", itemId == null ? "minecraft:air" : itemId.toString());
            t.putInt("quantity", quantity);
            t.putDouble("buyPrice", buyPrice);
            t.putDouble("sellPrice", sellPrice);
            t.putBoolean("admin", adminShop);
            if (chestPos != null) {
                t.putInt("cx", chestPos.getX());
                t.putInt("cy", chestPos.getY());
                t.putInt("cz", chestPos.getZ());
            }
            if (displayNameJson != null) t.putString("displayName", displayNameJson);
            if (enchantmentsLine != null) t.putString("enchantments", enchantmentsLine);
        }
        return t;
    }

    public static SignData fromNbt(CompoundTag t) {
        Type type = Type.valueOf(t.getString("type"));
        DimPos pos = DimPos.fromNbt(t.getCompound("pos"));
        UUID owner = t.getUUID("owner");
        String ownerName = t.contains("ownerName") ? t.getString("ownerName") : null;
        if (type == Type.PAY) {
            return paySign(pos, owner, ownerName, t.getDouble("amount"));
        } else {
            ResourceLocation rl = ResourceLocation.parse(t.getString("itemId"));
            int qty = t.getInt("quantity");
            double bp = t.getDouble("buyPrice");
            double sp = t.getDouble("sellPrice");
            boolean admin = t.contains("admin") && t.getBoolean("admin");
            BlockPos cp = null;
            if (t.contains("cx")) {
                cp = new BlockPos(t.getInt("cx"), t.getInt("cy"), t.getInt("cz"));
            }
            String displayNameJson = t.contains("displayName") ? t.getString("displayName") : null;
            String enchantmentsLine = t.contains("enchantments") ? t.getString("enchantments") : null;
            return admin
                    ? adminShop(pos, owner, ownerName, rl, qty, bp, sp, cp, displayNameJson, enchantmentsLine)
                    : chestShop(pos, owner, ownerName, rl, qty, bp, sp, cp, displayNameJson, enchantmentsLine);
        }
    }
}
