package com.skullmod.manager;

import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import com.skullmod.data.DimPos;
import com.skullmod.data.SignData;
import com.skullmod.storage.ModStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.Container;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PaySign and ChestShop logic. Reads sign text, persists ownership in
 * ModStorage, and processes right-click interactions.
 *
 * Sign formats (read on first interaction or via setupSign):
 *
 *   PaySign:
 *     [Pay]
 *     <amount>
 *     <description>     (line 3 — auto-filled with owner name)
 *     <free text>
 *
 *   ChestShop (sign must be on or directly adjacent to a chest):
 *     [Shop]
 *     <quantity>
 *     B <buyPrice> S <sellPrice>     ("B 100 S 50" or "100" or "B100 S50")
 *     <itemId>                         (e.g. "diamond" or "minecraft:diamond")
 */
public class SignManager {

    /** Scoreboard tag we attach to floating ChestShop displays so we can find/clean them. */
    private static final String SHOP_DISPLAY_TAG = "skullmod_shop_display";
    /** Per-display role tags so animation code can find each line by role,
     *  not by fragile Y-coordinate math. */
    private static final String SHOP_ROLE_ITEMNAME = "skullmod_shop_itemname";
    private static final String SHOP_ROLE_OWNER    = "skullmod_shop_owner";
    private static final String SHOP_ROLE_PRICE    = "skullmod_shop_price";
    private static final String SHOP_ROLE_ITEM       = "skullmod_shop_item";
    private static final String SHOP_ROLE_ENCHANTS   = "skullmod_shop_enchants";
    private static final String SHOP_ROLE_PRICE_BUY  = "skullmod_shop_price_buy";
    private static final String SHOP_ROLE_PRICE_SELL = "skullmod_shop_price_sell";

    private final MinecraftServer server;
    private final ModStorage storage;
    private final EconomyManager economy;

    /**
     * Pending button-pulse reverts. Key = position of the activated block;
     * value = (server tick at which to flip it back, original blockstate to
     * compare against so we don't clobber player edits made mid-pulse).
     */
    private record PulseRevert(long revertTick, BlockState originalState) {}
    private final Map<DimPos, PulseRevert> pulseReverts = new HashMap<>();

    /**
     * Pending [Pay] sign press-animation restores. While entry exists the
     * sign block has been temporarily replaced with a pressed stone button;
     * at {@code restoreTick} we put the original sign block + BlockEntity NBT
     * back. Also serves as a per-sign click cooldown so spam-clicks during
     * the press window are silently ignored.
     */
    private record SignPressRestore(long restoreTick,
                                    CompoundTag savedSignStateNbt,
                                    CompoundTag savedSignBlockEntityNbt) {}
    private final Map<DimPos, SignPressRestore> signPressRestores = new HashMap<>();
    /** True until the first tick has drained any restores left over from a /stop mid-press. */
    private boolean pressRestoresDrained = false;

    /** Whether we have already done the one-time scan to spawn missing shop displays. */
    private boolean shopDisplaysInitialized = false;

    /**
     * How often (in ticks) the periodic shop-display reconciliation runs.
     * 100 ticks = 5 seconds; cheap because the inner check is an AABB lookup
     * limited to chests that are currently loaded.
     * This catches chests whose chunk loaded AFTER server start (the original
     * one-shot init missed those).
     */
    private static final int SHOP_DISPLAY_RECONCILE_PERIOD_TICKS = 100;

    /**
     * How often (in ticks) the stock-state scan runs to detect manual restocks
     * (owner puts items back in the chest with no shop transaction involved).
     * Runs independently of animation/display-entity state so restock notifications
     * work even when animations or holograms are disabled.
     * 100 ticks = 5 seconds; cheap because only loaded chunks are scanned.
     */
    private static final int SHOP_STOCK_CHECK_PERIOD_TICKS = 103; // slight offset from reconcile

    // ---- Hologram animation tuning ----
    /**
     * How often (in ticks) we push a fresh rotation target to every shop's
     * ItemDisplay. The client interpolates smoothly between updates, so a
     * generous period keeps server-side cost minimal while the rotation
     * still looks continuous.
     */
    private static final int ANIM_ROTATION_PERIOD_TICKS = 20;

    /**
     * How long a price-line "flash" lasts before snapping back to normal.
     * Task spec: 1.2x -> 1.0x over 0.5s = 10 ticks.
     */
    private static final int ANIM_FLASH_HOLD_TICKS = 10;

    /** Scale applied to the price line during a flash. */
    private static final float ANIM_FLASH_SCALE = 1.2f;

    /** Premium-style red glow color used on the OUT OF STOCK owner line. */
    private static final int ANIM_OOS_GLOW_COLOR = 0xFF5555;

    /**
     * Pending price-display flash reverts. Key = TextDisplay UUID.
     * Value = absolute server tick at which to scale the display back to 1.0.
     */
    private final Map<UUID, Long> flashReverts = new HashMap<>();

    /**
     * Last-known out-of-stock state per shop (keyed by sign DimPos).
     * Used to detect stock-state transitions so we can notify the owner
     * exactly once per transition, not on every tick.
     */
    private final Map<com.skullmod.data.DimPos, Boolean> lastKnownOos = new HashMap<>();

    /**
     * Pending signless shop creation requests, keyed by player UUID.
     * Populated by {@link #requestPendingShopCreation} when a player runs
     * {@code /shop create}, then consumed by
     * {@link #tryConsumePendingShopCreation} on the next chest right-click.
     */
    private final Map<UUID, PendingShopCreate> pendingShopCreations =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** TTL for a pending /shop create request before the player must re-issue it. */
    private static final long PENDING_SHOP_TTL_MS = 30_000L;

    /** Snapshot of a /shop create request waiting for a chest click. */
    public static final class PendingShopCreate {
        public final int amount;
        public final double buyPrice;
        public final double sellPrice;
        public final boolean admin;
        public final ResourceLocation itemId;
        public final long expiresAtMs;
        public final String displayNameJson;
        public final String enchantmentsLine;
        PendingShopCreate(int amount, double buyPrice, double sellPrice,
                          boolean admin, ResourceLocation itemId, long expiresAtMs,
                          String displayNameJson, String enchantmentsLine) {
            this.amount = amount;
            this.buyPrice = buyPrice;
            this.sellPrice = sellPrice;
            this.admin = admin;
            this.itemId = itemId;
            this.expiresAtMs = expiresAtMs;
            this.displayNameJson = displayNameJson;
            this.enchantmentsLine = enchantmentsLine;
        }
    }

    public SignManager(MinecraftServer server, ModStorage storage, EconomyManager economy) {
        this.server = server;
        this.storage = storage;
        this.economy = economy;
    }

    /**
     * Called once per server tick.
     * - Reverts any expired redstone pulses placed by paid PaySigns.
     * - On the first call, makes sure every persisted ChestShop has its
     *   floating ItemDisplay alive in the world.
     */
    public void tick(MinecraftServer srv) {
        long now = srv.getTickCount();
        // First-tick recovery: if the server stopped mid-press, restore any
        // signs that were left as stone buttons on disk.
        if (!pressRestoresDrained) {
            pressRestoresDrained = true;
            drainPersistedSignPressRestores(srv);
        }
        // Per-tick: restore any signs whose press window has elapsed.
        if (!signPressRestores.isEmpty()) {
            signPressRestores.entrySet().removeIf(e -> {
                if (e.getValue().restoreTick() > now) return false;
                ServerLevel lvl = findLevel(srv, e.getKey().dimension());
                if (lvl != null) {
                    restoreSignFromPress(lvl, e.getKey().pos(), e.getValue());
                }
                storage.removePendingSignPress(e.getKey());
                return true;
            });
        }
        if (!pulseReverts.isEmpty()) {
            pulseReverts.entrySet().removeIf(e -> {
                if (e.getValue().revertTick() > now) return false;
                ServerLevel lvl = findLevel(srv, e.getKey().dimension());
                if (lvl != null) {
                    revertPulseAt(lvl, e.getKey().pos(), e.getValue().originalState());
                }
                return true;
            });
        }
        // Initial scan as soon as the server has finished spinning up.
        if (!shopDisplaysInitialized) {
            shopDisplaysInitialized = true;
            ensureAllShopDisplays(srv);
        }
        // Recurring reconciliation: catches chests whose chunks loaded after
        // the initial scan (player travel, /tp, chunk-loaders, etc).
        // spawnShopDisplayIfMissing() is a no-op when displays already exist
        // and skips chunks that are still unloaded, so this is cheap.
        if (now % SHOP_DISPLAY_RECONCILE_PERIOD_TICKS == 0) {
            ensureAllShopDisplays(srv);
        }
        // Hologram animations (rotation + OOS glow refresh). Cheap: only
        // runs every ANIM_ROTATION_PERIOD_TICKS, and the client smoothly
        // interpolates between target rotations so it looks continuous.
        if (Config.CHESTSHOP_ANIMATIONS_ENABLED.get()
                && now % ANIM_ROTATION_PERIOD_TICKS == 0) {
            advanceShopHologramAnimations(srv, now);
        }
        // Stock-state scan: detects manual restocks and session-start OOS shops
        // independently of animation/hologram settings. This is the authoritative
        // periodic check — buy/sell paths also call checkOosTransition immediately
        // for instant transaction feedback.
        if (now % SHOP_STOCK_CHECK_PERIOD_TICKS == 0) {
            advanceShopStockChecks(srv);
        }
        // Per-tick: revert finished price-line flashes back to scale 1.0.
        if (!flashReverts.isEmpty()) {
            flashReverts.entrySet().removeIf(e -> {
                if (e.getValue() > now) return false;
                for (ServerLevel lvl : srv.getAllLevels()) {
                    Entity ent = lvl.getEntity(e.getKey());
                    if (ent instanceof Display.TextDisplay td) {
                        applyDisplayScale(td, 1.0f, ANIM_FLASH_HOLD_TICKS);
                        break;
                    }
                }
                return true;
            });
        }
        // Optional ambient shimmer: emit a single enchant particle above each
        // loaded chest shop at a low rate. Completely gated on the config toggle
        // and the ambient period, so default servers pay zero extra cost.
        if (Config.FEEDBACK_SHOP_AMBIENT_ENABLED.get()) {
            int period = Config.FEEDBACK_SHOP_AMBIENT_PERIOD_TICKS.get();
            if (now % period == 0) {
                advanceShopAmbientParticles(srv);
            }
        }
    }

    private static ServerLevel findLevel(MinecraftServer srv, ResourceLocation dim) {
        for (ServerLevel lvl : srv.getAllLevels()) {
            if (lvl.dimension().location().equals(dim)) return lvl;
        }
        return null;
    }

    private void ensureAllShopDisplays(MinecraftServer srv) {
        // Don't gate on CHESTSHOP_FLOAT_ITEM here: price/owner holograms have
        // their own toggles (SHOW_PRICE_HOLOGRAM / SHOW_OWNER_HOLOGRAM) and
        // must be restored independently after a restart.
        // spawnShopDisplayIfMissing() honours each toggle individually.
        for (SignData data : storage.getSigns().values()) {
            if (data.getType() != SignData.Type.SHOP) continue;
            if (data.getChestPos() == null) continue;
            ServerLevel lvl = findLevel(srv, data.getPos().dimension());
            if (lvl == null) continue;
            if (!lvl.isLoaded(data.getChestPos())) continue;
            spawnShopDisplayIfMissing(lvl, data);
            seedOosStateIfAbsent(lvl, data);
        }
    }

    public boolean isPaySignText(String firstLine) {
        String header = Config.PAYSIGN_HEADER.get();
        return Config.PAYSIGN_ENABLED.get() && firstLine != null
                && firstLine.trim().equalsIgnoreCase(header);
    }

    public boolean isChestShopText(String firstLine) {
        String header = Config.CHESTSHOP_HEADER.get();
        return Config.CHESTSHOP_ENABLED.get() && firstLine != null
                && firstLine.trim().equalsIgnoreCase(header);
    }

    /**
     * Inspect the sign at the given pos. If it has a magic header and is not
     * yet registered, register it with `placer` as owner and rewrite line 3
     * (or 4) with formatting.
     * Returns true if the sign was registered (or already was).
     */
    public boolean tryRegister(ServerLevel level, BlockPos pos, ServerPlayer placer) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof SignBlockEntity sign)) return false;

        DimPos dimPos = new DimPos(level.dimension(), pos);
        if (storage.getSigns().containsKey(dimPos)) return true; // already registered

        String[] front = readLines(sign, true);
        String[] back  = readLines(sign, false);

        if (isPaySignText(front[0])) {
            return registerPaySign(level, sign, dimPos, front, true, placer);
        }
        if (isPaySignText(back[0])) {
            return registerPaySign(level, sign, dimPos, back, false, placer);
        }
        if (isChestShopText(front[0])) {
            return registerChestShop(level, sign, dimPos, front, true, placer);
        }
        if (isChestShopText(back[0])) {
            return registerChestShop(level, sign, dimPos, back, false, placer);
        }
        return false;
    }

    private boolean registerPaySign(ServerLevel level, SignBlockEntity sign, DimPos pos,
                                    String[] lines, boolean front, ServerPlayer placer) {
        double amount = parsePositiveDouble(lines[1]);
        if (amount <= 0) {
            placer.sendSystemMessage(Component.literal(
                    "PaySign: line 2 must be a positive amount.").withStyle(ChatFormatting.RED));
            return false;
        }
        SignData data = SignData.paySign(pos, placer.getUUID(),
                placer.getGameProfile().getName(), amount);
        storage.getSigns().put(pos, data);

        rewriteSign(sign, front, new String[]{
                colored(Config.PAYSIGN_HEADER.get(), Config.PAYSIGN_HEADER_COLOR.get()),
                "" + ChatFormatting.GREEN + ChatFormatting.BOLD
                        + Config.CURRENCY_SYMBOL.get() + SkullManager.formatAmount(amount),
                "" + ChatFormatting.AQUA + placer.getGameProfile().getName(),
                "" + ChatFormatting.YELLOW + ChatFormatting.BOLD + "Right-click!"
        });
        storage.save();

        placer.sendSystemMessage(Component.literal("PaySign created — owner: you, amount: "
                + SkullManager.formatAmount(amount)).withStyle(ChatFormatting.GREEN));
        return true;
    }

    private boolean registerChestShop(ServerLevel level, SignBlockEntity sign, DimPos pos,
                                       String[] lines, boolean front, ServerPlayer placer) {
        BlockPos chestPos = findAdjacentChest(level, sign.getBlockPos());
        if (chestPos == null) {
            placer.sendSystemMessage(Component.literal(
                    "ChestShop: place the sign on or beside a chest.").withStyle(ChatFormatting.RED));
            return false;
        }
        int qty = (int) parsePositiveDouble(lines[1]);
        if (qty <= 0) qty = 1;
        double[] prices = parsePrices(lines[2]);
        ResourceLocation itemId = parseItemId(lines[3]);
        if (itemId == null || BuiltInRegistries.ITEM.get(itemId) == BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("minecraft:air"))) {
            placer.sendSystemMessage(Component.literal(
                    "ChestShop: line 4 must be a valid item id (e.g. diamond).")
                    .withStyle(ChatFormatting.RED));
            return false;
        }
        double buyPrice = prices[0];
        double sellPrice = prices[1];

        String[] displayInfo = captureHeldDisplayInfo(placer, itemId, level);
        SignData data = SignData.chestShop(pos, placer.getUUID(),
                placer.getGameProfile().getName(), itemId, qty, buyPrice, sellPrice, chestPos,
                displayInfo[0], displayInfo[1]);
        storage.getSigns().put(pos, data);

        String priceLine;
        if (buyPrice > 0 && sellPrice > 0) {
            priceLine = ChatFormatting.YELLOW + "B " + SkullManager.formatAmount(buyPrice)
                    + " " + ChatFormatting.AQUA + "S " + SkullManager.formatAmount(sellPrice);
        } else if (buyPrice > 0) {
            priceLine = ChatFormatting.YELLOW + "BUY " + SkullManager.formatAmount(buyPrice);
        } else {
            priceLine = ChatFormatting.AQUA + "SELL " + SkullManager.formatAmount(sellPrice);
        }
        String itemLine = ChatFormatting.WHITE + (qty + " " + shortItemName(itemId));

        rewriteSign(sign, front, new String[]{
                colored(Config.CHESTSHOP_HEADER.get(), Config.CHESTSHOP_HEADER_COLOR.get()),
                ChatFormatting.GRAY + placer.getGameProfile().getName(),
                priceLine,
                itemLine
        });
        storage.save();

        placer.sendSystemMessage(Component.literal(
                "ChestShop created — " + qty + "x " + shortItemName(itemId)
                        + (buyPrice > 0 ? " buy " + SkullManager.formatAmount(buyPrice) : "")
                        + (sellPrice > 0 ? " sell " + SkullManager.formatAmount(sellPrice) : ""))
                .withStyle(ChatFormatting.GREEN));

        spawnShopDisplayIfMissing(level, data);
        seedOosStateIfAbsent(level, data);
        FeedbackManager.playShopCreated(level, chestPos);
        return true;
    }

    /** Handle a right-click interaction with a registered sign. Returns true if handled. */
    public boolean handleClick(ServerLevel level, BlockPos pos, ServerPlayer player, boolean sneaking) {
        DimPos dp = new DimPos(level.dimension(), pos);
        SignData data = storage.getSigns().get(dp);
        if (data == null) return false;
        // Press-animation cooldown: while a [Pay] sign is in its 'pressed
        // button' state, ignore extra clicks so they can't queue overlapping
        // animations or double-charge the player.
        if (signPressRestores.containsKey(dp)) return true;
        if (data.getType() == SignData.Type.PAY) {
            return doPaySignClick(player, data);
        } else if (data.getType() == SignData.Type.SHOP) {
            return doChestShopClick(level, player, data, sneaking);
        }
        return false;
    }

    private boolean doPaySignClick(ServerPlayer player, SignData data) {
        // Owner clicking their own sign: skip the transfer (paying yourself is
        // a no-op), but still fire the redstone pulse so they can test their
        // door / lamp / dispenser wiring without needing a second player.
        if (player.getUUID().equals(data.getOwnerUuid())) {
            emitButtonPulse(player.serverLevel(), data.getPos().pos());
            emitSignButtonPress(player.serverLevel(), data.getPos().pos());
            player.sendSystemMessage(Component.literal(
                    "Owner click — button pulse fired (no charge).")
                    .withStyle(ChatFormatting.AQUA));
            return true;
        }
        double amount = data.getPayAmount();
        if (!economy.has(player, amount)) {
            player.sendSystemMessage(Component.literal(
                    "Insufficient funds: you need " + SkullManager.formatAmount(amount)
                            + " " + Config.CURRENCY_SYMBOL.get()).withStyle(ChatFormatting.RED));
            return true;
        }
        if (!economy.transferRaw(player.getUUID(), data.getOwnerUuid(), amount)) {
            player.sendSystemMessage(Component.literal("Transfer failed.")
                    .withStyle(ChatFormatting.RED));
            return true;
        }
        player.sendSystemMessage(Component.literal("Paid " + SkullManager.formatAmount(amount)
                + " " + Config.CURRENCY_SYMBOL.get() + " to " + data.getOwnerName())
                .withStyle(ChatFormatting.GREEN));
        ServerPlayer owner = server.getPlayerList().getPlayer(data.getOwnerUuid());
        if (owner != null) {
            owner.sendSystemMessage(Component.literal("Received " + SkullManager.formatAmount(amount)
                    + " " + Config.CURRENCY_SYMBOL.get() + " from "
                    + player.getGameProfile().getName() + " (PaySign)")
                    .withStyle(ChatFormatting.GREEN));
        }
        emitButtonPulse(player.serverLevel(), data.getPos().pos());
        emitSignButtonPress(player.serverLevel(), data.getPos().pos());
        return true;
    }

    // =========================================================================
    //  PaySign press-as-button animation
    //
    //  When a [Pay] sign is clicked we briefly replace the sign block with a
    //  pressed stone button so the sign itself "looks pressed" (not just the
    //  doors next to it). After PAYSIGN_PRESS_ANIMATION_TICKS the original
    //  sign block + its full BlockEntity NBT (text, owner line, amount,
    //  colors, glow, dye) are restored byte-for-byte.
    //
    //  Persistence: the saved sign state is also written to ModStorage so a
    //  /stop during the press window doesn't strand a stone button — on the
    //  next server start we drain the list and put the sign back immediately.
    // =========================================================================

    private void emitSignButtonPress(ServerLevel level, BlockPos signPos) {
        if (!Config.PAYSIGN_PRESS_ANIMATION_ENABLED.get()) return;
        DimPos dp = new DimPos(level.dimension(), signPos);
        if (signPressRestores.containsKey(dp)) return; // already pressed — don't restart

        BlockState signState = level.getBlockState(signPos);
        if (!(signState.getBlock() instanceof SignBlock)) return; // not a sign anymore

        BlockEntity be = level.getBlockEntity(signPos);
        if (!(be instanceof SignBlockEntity sign)) return;

        BlockState buttonState = computeButtonStateForSign(signState);
        if (buttonState == null) return; // unsupported sign orientation — skip animation

        HolderLookup.Provider registries = level.registryAccess();
        CompoundTag savedSignStateNbt  = NbtUtils.writeBlockState(signState);
        CompoundTag savedSignBeNbt     = sign.saveWithoutMetadata(registries);

        long restoreTick = server.getTickCount()
                + Math.max(5, Config.PAYSIGN_PRESS_ANIMATION_TICKS.get());

        SignPressRestore entry = new SignPressRestore(restoreTick, savedSignStateNbt, savedSignBeNbt);
        signPressRestores.put(dp, entry);
        storage.putPendingSignPress(dp, savedSignStateNbt, savedSignBeNbt);

        level.setBlock(signPos, buttonState, Block.UPDATE_ALL);
        level.playSound(null, signPos, SoundEvents.STONE_BUTTON_CLICK_ON,
                SoundSource.BLOCKS, 0.3f, 0.6f);
    }

    private void restoreSignFromPress(ServerLevel level, BlockPos pos, SignPressRestore entry) {
        try {
            HolderLookup.Provider registries = level.registryAccess();
            BlockState signState = NbtUtils.readBlockState(
                    registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK),
                    entry.savedSignStateNbt());
            level.setBlock(pos, signState, Block.UPDATE_ALL);
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof SignBlockEntity sign) {
                sign.loadWithComponents(entry.savedSignBlockEntityNbt(), registries);
                sign.setChanged();
                level.sendBlockUpdated(pos, signState, signState, Block.UPDATE_ALL);
            }
            level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_OFF,
                    SoundSource.BLOCKS, 0.3f, 0.5f);
        } catch (Exception ex) {
            SkullMod.LOGGER.warn("Failed to restore [Pay] sign at {}: {}", pos, ex.getMessage());
        }
    }

    private void drainPersistedSignPressRestores(MinecraftServer srv) {
        Map<DimPos, ModStorage.PendingSignPressEntry> persisted = storage.drainPendingSignPresses();
        if (persisted.isEmpty()) return;
        for (Map.Entry<DimPos, ModStorage.PendingSignPressEntry> e : persisted.entrySet()) {
            ServerLevel lvl = findLevel(srv, e.getKey().dimension());
            if (lvl == null) continue;
            SignPressRestore entry = new SignPressRestore(0L,
                    e.getValue().signStateNbt(), e.getValue().signBlockEntityNbt());
            restoreSignFromPress(lvl, e.getKey().pos(), entry);
        }
    }

    /**
     * Build a "pressed stone button" BlockState that matches the orientation
     * of the given sign so the swap looks natural. Returns null when the sign
     * is in a configuration we don't know how to mirror (e.g. hanging signs).
     */
    private static BlockState computeButtonStateForSign(BlockState signState) {
        Block b = signState.getBlock();
        BlockState button = Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(BlockStateProperties.POWERED, true);
        if (b instanceof WallSignBlock) {
            Direction facing = signState.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return button.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        if (b instanceof StandingSignBlock) {
            int rot = signState.getValue(BlockStateProperties.ROTATION_16);
            // Stone buttons only have 4-direction facing; pick the cardinal
            // direction nearest to the sign's 16-segment rotation
            // (vanilla sign rotations are 0..15 in 22.5° increments).
            Direction facing = Direction.fromYRot(rot * 22.5f);
            if (facing.getAxis() == Direction.Axis.Y) facing = Direction.NORTH;
            return button.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        // Hanging / ceiling signs: skip animation rather than guess.
        return null;
    }

    /**
     * Behave like a vanilla button: open every adjacent door / trapdoor /
     * fence-gate, and light every adjacent redstone lamp, for the configured
     * pulse duration — then close / dim them back. Nothing is placed or
     * destroyed in the world, no visible redstone block appears, and existing
     * player-built circuits keep working because we toggle the same
     * blockstates a button would.
     *
     * Searches the 6 direct face neighbours, 2 blocks above and below, plus
     * the full horizontal ring (4 cardinal + 4 diagonal) at sign Y, Y+1, and
     * Y-1 so the sign reaches a door placed beside it on the same wall —
     * where the door block is diagonally offset from the sign's block position
     * — as well as either half of a 2-tall door.
     */
    private void emitButtonPulse(ServerLevel level, BlockPos signPos) {
        if (!Config.PAYSIGN_REDSTONE_ENABLED.get()) return;
        int ticks = Math.max(1, Config.PAYSIGN_REDSTONE_TICKS.get());
        long revertAt = server.getTickCount() + ticks;

        // 6 direct face neighbours — cardinal horizontal at sign Y, one above, one below.
        for (Direction d : Direction.values()) {
            tryActivateAsButton(level, signPos.relative(d), revertAt);
        }

        // Two-block vertical reach (handles a very tall wall or sign placed low).
        tryActivateAsButton(level, signPos.below(2), revertAt);
        tryActivateAsButton(level, signPos.above(2), revertAt);

        // Extended horizontal search — covers the common "doorbell / paywall door" layout
        // where the PaySign is mounted on the same wall directly beside the door.
        //
        // A wall-mounted sign protrudes one block in front of the wall; its block
        // position is therefore diagonally offset from the door block that sits in
        // the wall one step to the side.  The 6-face scan only reaches direct
        // face-neighbours, so that diagonal position is never activated.
        //
        // We therefore probe all eight positions within the 1-block horizontal ring
        // (4 cardinal + 4 diagonal) at sign Y, Y+1, and Y-1.  The 4 cardinal
        // directions at sign Y are already covered by Direction.values() above and
        // are intentionally omitted here to avoid activating the same block twice
        // in the same tick.
        Direction[] horiz = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

        // Cardinal horizontals at Y+1 and Y-1 (new — not in 6-face scan).
        for (Direction h : horiz) {
            tryActivateAsButton(level, signPos.above().relative(h), revertAt);
            tryActivateAsButton(level, signPos.below().relative(h), revertAt);
        }

        // All four horizontal diagonals at Y, Y+1, and Y-1 (new — not in 6-face scan).
        Direction[][] diags = {
            {Direction.NORTH, Direction.EAST},
            {Direction.NORTH, Direction.WEST},
            {Direction.SOUTH, Direction.EAST},
            {Direction.SOUTH, Direction.WEST},
        };
        for (Direction[] diag : diags) {
            BlockPos dp = signPos.relative(diag[0]).relative(diag[1]);
            tryActivateAsButton(level, dp,         revertAt);
            tryActivateAsButton(level, dp.above(), revertAt);
            tryActivateAsButton(level, dp.below(), revertAt);
        }
    }

    /**
     * Fire a single button-style activation at {@code p} if the block there
     * is something a button would normally affect. Schedules a revert at
     * {@code revertAt}. Already-open / already-lit blocks are skipped — we
     * never queue a revert that would close a door the player opened
     * themselves before the pulse started.
     */
    private void tryActivateAsButton(ServerLevel level, BlockPos p, long revertAt) {
        BlockState s = level.getBlockState(p);
        Block b = s.getBlock();

        if (b instanceof DoorBlock dr) {
            // Normalise to the lower half so revert toggles the same door.
            BlockPos lowerPos = p;
            BlockState lowerState = s;
            if (s.hasProperty(DoorBlock.HALF)
                    && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
                lowerPos = p.below();
                lowerState = level.getBlockState(lowerPos);
                if (!(lowerState.getBlock() instanceof DoorBlock)) return;
            }
            if (lowerState.getValue(DoorBlock.OPEN)) return;
            dr.setOpen(null, level, lowerState, lowerPos, true);
            schedulePulseRevert(new DimPos(level.dimension(), lowerPos), revertAt, lowerState);
            return;
        }

        if (b instanceof TrapDoorBlock || b instanceof FenceGateBlock) {
            if (!s.hasProperty(BlockStateProperties.OPEN)) return;
            if (s.getValue(BlockStateProperties.OPEN)) return;
            level.setBlock(p, s.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_ALL);
            playOpenCloseSound(level, p, b, true);
            schedulePulseRevert(new DimPos(level.dimension(), p), revertAt, s);
            return;
        }

        if (b == Blocks.REDSTONE_LAMP
                && s.hasProperty(BlockStateProperties.LIT)
                && !s.getValue(BlockStateProperties.LIT)) {
            level.setBlock(p, s.setValue(BlockStateProperties.LIT, true), Block.UPDATE_ALL);
            schedulePulseRevert(new DimPos(level.dimension(), p), revertAt, s);
        }
    }

    /** Either insert a fresh revert or extend an existing one to the latest expiry. */
    private void schedulePulseRevert(DimPos dp, long revertAt, BlockState original) {
        PulseRevert existing = pulseReverts.get(dp);
        if (existing == null) {
            pulseReverts.put(dp, new PulseRevert(revertAt, original));
        } else if (revertAt > existing.revertTick()) {
            pulseReverts.put(dp, new PulseRevert(revertAt, existing.originalState()));
        }
    }

    /** Reverse a button-style activation if the world block is still ours. */
    private static void revertPulseAt(ServerLevel lvl, BlockPos bp, BlockState original) {
        BlockState current = lvl.getBlockState(bp);
        if (current.getBlock() != original.getBlock()) return; // player replaced it; leave alone
        Block b = current.getBlock();
        if (b instanceof DoorBlock dr) {
            if (current.getValue(DoorBlock.OPEN)) {
                dr.setOpen(null, lvl, current, bp, false);
            }
        } else if (current.hasProperty(BlockStateProperties.OPEN)
                && current.getValue(BlockStateProperties.OPEN)) {
            lvl.setBlock(bp, current.setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);
            playOpenCloseSound(lvl, bp, b, false);
        } else if (b == Blocks.REDSTONE_LAMP
                && current.hasProperty(BlockStateProperties.LIT)
                && current.getValue(BlockStateProperties.LIT)) {
            lvl.setBlock(bp, current.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
        }
    }

    private static void playOpenCloseSound(ServerLevel level, BlockPos p, Block b, boolean open) {
        SoundEvent ev = null;
        if (b instanceof FenceGateBlock) {
            ev = open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE;
        } else if (b instanceof TrapDoorBlock) {
            ev = open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE;
        }
        if (ev != null) level.playSound(null, p, ev, SoundSource.BLOCKS, 1f, 1f);
    }

    private boolean doChestShopClick(ServerLevel level, ServerPlayer player,
                                     SignData data, boolean sneaking) {
        if (data.getChestPos() == null) return true;
        BlockEntity be = level.getBlockEntity(data.getChestPos());
        Container chest = null;
        if (be instanceof ChestBlockEntity cbe) {
            chest = cbe;
        } else if (be instanceof Container c) {
            chest = c;
        }
        if (chest == null) {
            player.sendSystemMessage(Component.literal(
                    "Shop chest is missing!").withStyle(ChatFormatting.RED));
            return true;
        }

        Item item = BuiltInRegistries.ITEM.get(data.getItemId());
        int qty = data.getQuantity();
        boolean wantSell = sneaking; // sneak = sell to shop, normal = buy from shop

        if (player.getUUID().equals(data.getOwnerUuid())) {
            // Owner uses sign as a chest GUI shortcut summary
            int inChest = countInContainer(chest, item);
            int storedSpace = chest.getContainerSize() * item.getDefaultMaxStackSize();
            player.sendSystemMessage(Component.literal("[Shop] you own this. "
                    + inChest + "/" + storedSpace + " stocked.").withStyle(ChatFormatting.GOLD));
            return true;
        }

        if (wantSell) {
            return doShopSell(level, player, data, chest, item, qty);
        } else {
            return doShopBuy(level, player, data, chest, item, qty);
        }
    }

    private boolean doShopBuy(ServerLevel level, ServerPlayer player, SignData data,
                              Container chest, Item item, int qty) {
        if (data.getBuyPrice() <= 0) {
            player.sendSystemMessage(Component.literal("This shop doesn't sell items.")
                    .withStyle(ChatFormatting.YELLOW));
            return true;
        }
        double price = data.getBuyPrice();
        if (!economy.has(player, price)) {
            player.sendSystemMessage(Component.literal("You can't afford that ("
                    + SkullManager.formatAmount(price) + " "
                    + Config.CURRENCY_SYMBOL.get() + ")").withStyle(ChatFormatting.RED));
            FeedbackManager.playShopFail(player, level, data.getChestPos());
            return true;
        }
        // Admin shops have infinite stock — skip chest-stock check
        if (!data.isAdminShop()) {
            int inChest = countInContainer(chest, item);
            if (inChest < qty) {
                player.sendSystemMessage(Component.literal("Shop is out of stock.")
                        .withStyle(ChatFormatting.RED));
                FeedbackManager.playShopFail(player, level, data.getChestPos());
                return true;
            }
        }
        if (!hasInventorySpace(player, item, qty)) {
            player.sendSystemMessage(Component.literal("Your inventory is full.")
                    .withStyle(ChatFormatting.RED));
            FeedbackManager.playShopFail(player, level, data.getChestPos());
            return true;
        }

        double tax = computeTax(price);
        double ownerGets = price - tax;

        if (!data.isAdminShop()) {
            takeFromContainer(chest, item, qty);
        }
        giveItems(player, item, qty);

        // Always charge the buyer.
        economy.withdrawRaw(player.getUUID(), price);
        if (!data.isAdminShop()) {
            economy.depositRaw(data.getOwnerUuid(), ownerGets);
            // If taxes don't burn, refund tax to buyer (no real cost).
            if (!"burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get()) && tax > 0) {
                economy.depositRaw(player.getUUID(), tax);
            }
        }
        // Admin shop: full price disappears (currency sink).

        String taxNote = (tax > 0 && !data.isAdminShop() && "burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get()))
                ? " (-" + SkullManager.formatAmount(tax) + " tax)" : "";
        player.sendSystemMessage(Component.literal("Bought " + qty + "x " + shortItemName(data.getItemId())
                + " for " + SkullManager.formatAmount(price)
                + " " + Config.CURRENCY_SYMBOL.get() + taxNote).withStyle(ChatFormatting.GREEN));
        if (!data.isAdminShop()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(data.getOwnerUuid());
            if (owner != null) {
                owner.sendSystemMessage(Component.literal("Sold " + qty + "x "
                        + shortItemName(data.getItemId()) + " to " + player.getGameProfile().getName()
                        + " (+" + SkullManager.formatAmount(ownerGets) + " "
                        + Config.CURRENCY_SYMBOL.get() + ")").withStyle(ChatFormatting.GREEN));
            }
        }
        // Premium-style polish: flash the price line, refresh OOS state.
        if (Config.CHESTSHOP_ANIMATIONS_ENABLED.get()) {
            flashPriceDisplay(level, data);
            applyAnimationStateForShop(level, data);
        }
        // Check for new OOS transition after the items were removed from chest.
        boolean currentOos = isShopOutOfStock(level, data);
        checkOosTransition(level, data, currentOos);
        FeedbackManager.playShopBuy(level, data.getChestPos(), player,
                data.isAdminShop() ? null : data.getOwnerUuid(), server);
        return true;
    }

    /**
     * Tax taken off the gross price. Always >= 0 and < price.
     * If {@link Config#SHOP_TAX_SINK} is "none", tax is always 0 (no money
     * leaves the economy and no surcharge is applied). For "burn", tax is
     * deducted and disappears from the economy.
     */
    private static double computeTax(double gross) {
        if (!"burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get())) return 0;
        double pct = Config.SHOP_TAX_PERCENT.get();
        if (pct <= 0) return 0;
        if (pct > 100) pct = 100;
        return gross * (pct / 100.0);
    }

    private boolean doShopSell(ServerLevel level, ServerPlayer player, SignData data,
                               Container chest, Item item, int qty) {
        if (data.getSellPrice() <= 0) {
            player.sendSystemMessage(Component.literal("This shop doesn't buy items.")
                    .withStyle(ChatFormatting.YELLOW));
            return true;
        }
        double price = data.getSellPrice();
        int playerHas = countInPlayerInventory(player, item);
        if (playerHas < qty) {
            player.sendSystemMessage(Component.literal("You don't have enough " + shortItemName(data.getItemId()))
                    .withStyle(ChatFormatting.RED));
            FeedbackManager.playShopFail(player, level, data.getChestPos());
            return true;
        }
        // Admin shops have infinite money + infinite chest space — skip checks
        if (!data.isAdminShop()) {
            if (economy.getBalance(data.getOwnerUuid()) < price) {
                player.sendSystemMessage(Component.literal("Shop owner can't afford this.")
                        .withStyle(ChatFormatting.RED));
                FeedbackManager.playShopFail(player, level, data.getChestPos());
                return true;
            }
            if (!containerHasSpaceFor(chest, item, qty)) {
                player.sendSystemMessage(Component.literal("Shop chest is full.")
                        .withStyle(ChatFormatting.RED));
                FeedbackManager.playShopFail(player, level, data.getChestPos());
                return true;
            }
        }

        double tax = computeTax(price);
        double sellerGets = price - tax;

        takeFromPlayer(player, item, qty);
        if (!data.isAdminShop()) {
            addToContainer(chest, item, qty);
            // Owner pays full price; player receives net of tax.
            economy.withdrawRaw(data.getOwnerUuid(), price);
            economy.depositRaw(player.getUUID(), sellerGets);
            // Tax not burned -> give the rest to the seller.
            if (!"burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get()) && tax > 0) {
                economy.depositRaw(player.getUUID(), tax);
            }
        } else {
            // Admin shop: items vanish, money is conjured (admin shops are
            // both source and sink of currency for sells, but tax still
            // applies if configured).
            economy.depositRaw(player.getUUID(), sellerGets);
            if (!"burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get()) && tax > 0) {
                economy.depositRaw(player.getUUID(), tax);
            }
        }

        String taxNote = (tax > 0 && "burn".equalsIgnoreCase(Config.SHOP_TAX_SINK.get()))
                ? " (-" + SkullManager.formatAmount(tax) + " tax)" : "";
        player.sendSystemMessage(Component.literal("Sold " + qty + "x " + shortItemName(data.getItemId())
                + " for " + SkullManager.formatAmount(sellerGets)
                + " " + Config.CURRENCY_SYMBOL.get() + taxNote).withStyle(ChatFormatting.GREEN));
        if (!data.isAdminShop()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(data.getOwnerUuid());
            if (owner != null) {
                owner.sendSystemMessage(Component.literal("Bought " + qty + "x "
                        + shortItemName(data.getItemId()) + " from " + player.getGameProfile().getName()
                        + " (-" + SkullManager.formatAmount(price) + " "
                        + Config.CURRENCY_SYMBOL.get() + ")").withStyle(ChatFormatting.GREEN));
            }
        }
        // Premium-style polish: flash the price line, refresh OOS state.
        if (Config.CHESTSHOP_ANIMATIONS_ENABLED.get()) {
            flashPriceDisplay(level, data);
            applyAnimationStateForShop(level, data);
        }
        // Selling into the chest may bring the shop back in-stock — check.
        boolean currentOosAfterSell = isShopOutOfStock(level, data);
        checkOosTransition(level, data, currentOosAfterSell);
        FeedbackManager.playShopSell(level, data.getChestPos(), player,
                data.isAdminShop() ? null : data.getOwnerUuid(), server);
        return true;
    }

    /** Remove a sign's tracking entry (called when block is broken). */
    public boolean unregister(Level level, BlockPos pos) {
        DimPos dp = new DimPos(level.dimension(), pos);
        SignData removed = storage.getSigns().remove(dp);
        if (removed != null) {
            if (removed.getType() == SignData.Type.SHOP
                    && removed.getChestPos() != null
                    && level instanceof ServerLevel sl) {
                removeShopDisplay(sl, removed.getChestPos());
                FeedbackManager.playShopRemoved(sl, removed.getChestPos());
            }
            lastKnownOos.remove(dp);
            storage.save();
            return true;
        }
        return false;
    }

    // ============================================================
    //  Floating ItemDisplay above ChestShop chests
    // ============================================================

    /**
     * Spawns up to six displays above the chest:
     *
     *     [   OWNER   ]    (gold — ADMIN is gold-bold, OUT OF STOCK is red-bold)
     *     [ ENCHANTS  ]    (optional, aqua, lists enchantments)
     *     [   Name    ]    (custom/vanilla item name — no qty prefix)
     *     [  BUY $X   ]    (green — buy+sell shops get two separate lines)
     *     [  SELL $X  ]    (gold  — omitted when shop is buy-only or sell-only)
     *           o
     *           |          ← floating, slowly rotating 3D item
     *      [chest]
     *
     * Each display is tagged with {@link #SHOP_DISPLAY_TAG} (for cleanup)
     * and a role-specific sub-tag so the animation code can find each line
     * directly. The AABB is tightened to ±0.45 blocks horizontally so
     * adjacent chests are treated as independent shops.
     * The function is idempotent — if any tagged display already exists in
     * the search box, nothing is added.
     */
    private void spawnShopDisplayIfMissing(ServerLevel level, SignData data) {
        if (data.getChestPos() == null || data.getItemId() == null) return;

        BlockPos chestPos = data.getChestPos();
        double base = chestPos.getY() + Config.CHESTSHOP_FLOAT_HEIGHT.get();
        double cx = chestPos.getX() + 0.5;
        double cz = chestPos.getZ() + 0.5;

        AABB box = shopDisplaySearchBox(chestPos);
        List<Entity> existing = level.getEntitiesOfClass(Entity.class, box,
                e -> e.getTags().contains(SHOP_DISPLAY_TAG));
        if (!existing.isEmpty()) return;

        Item item = BuiltInRegistries.ITEM.get(data.getItemId());
        if (item == null) return;

        boolean hasBuy  = data.getBuyPrice()  > 0;
        boolean hasSell = data.getSellPrice() > 0;
        boolean bothPrices = hasBuy && hasSell;
        boolean hasEnchants = Config.CHESTSHOP_SHOW_ITEMNAME_HOLOGRAM.get()
                && data.getEnchantmentsLine() != null;

        // ---- Compute Y positions, bottom → top ----
        // 3D item at the base, then price(s), item-name, optional enchants, owner.
        double yItem = base;

        // Price lines: buy+sell shops get two stacked lines.
        double yPriceLow  = base + 0.65; // BUY line (or single price)
        double yPriceHigh = base + 0.95; // SELL line (buy+sell only)

        // Item-name, enchants, owner each step +0.30 above the topmost price line.
        double priceTop  = bothPrices ? yPriceHigh : yPriceLow;
        double yItemName = priceTop   + 0.30;
        double yEnchants = yItemName  + 0.30;
        double yOwner    = (hasEnchants ? yEnchants : yItemName) + 0.30;

        // ---- 1. floating 3D item (just above the chest lid) ----
        if (Config.CHESTSHOP_FLOAT_ITEM.get()) {
            Display.ItemDisplay item3d = EntityType.ITEM_DISPLAY.create(level);
            if (item3d != null) {
                item3d.moveTo(cx, yItem, cz, 0f, 0f);
                item3d.addTag(SHOP_DISPLAY_TAG);
                item3d.addTag(SHOP_ROLE_ITEM);
                CompoundTag tag = new CompoundTag();
                item3d.saveWithoutId(tag);
                tag.put("item", new ItemStack(item, 1).save(level.registryAccess()));
                float scale = getItemDisplayScale(data);
                tag.put("transformation", buildTransformationTag(
                        new float[]{0f, 0f, 0f},
                        new float[]{0f, 0f, 0f, 1f},
                        new float[]{scale, scale, scale},
                        new float[]{0f, 0f, 0f, 1f}));
                item3d.load(tag);
                level.addFreshEntity(item3d);
            }
        }

        // ---- 2. price line(s) ----
        if (Config.CHESTSHOP_SHOW_PRICE_HOLOGRAM.get() && (hasBuy || hasSell)) {
            if (bothPrices) {
                // Two separate lines: BUY on the lower line, SELL on the upper.
                MutableComponent buyComp = Component.empty()
                        .append(Component.literal("BUY ").withStyle(ChatFormatting.GREEN))
                        .append(Component.literal(data.getQuantity() + " for $"
                                + SkullManager.formatAmount(data.getBuyPrice()))
                                .withStyle(ChatFormatting.GREEN));
                MutableComponent sellComp = Component.empty()
                        .append(Component.literal("SELL ").withStyle(ChatFormatting.GOLD))
                        .append(Component.literal(data.getQuantity() + " for $"
                                + SkullManager.formatAmount(data.getSellPrice()))
                                .withStyle(ChatFormatting.GREEN));
                spawnLabel(level, cx, yPriceLow,  cz, buyComp,  SHOP_ROLE_PRICE, SHOP_ROLE_PRICE_BUY);
                spawnLabel(level, cx, yPriceHigh, cz, sellComp, SHOP_ROLE_PRICE, SHOP_ROLE_PRICE_SELL);
            } else {
                spawnLabel(level, cx, yPriceLow, cz, priceComponent(data), SHOP_ROLE_PRICE);
            }
        }

        // ---- 3. owner / ADMIN / OUT OF STOCK line ----
        if (Config.CHESTSHOP_SHOW_OWNER_HOLOGRAM.get()) {
            MutableComponent ownerText = ownerComponent(data, isShopOutOfStock(level, data));
            spawnLabel(level, cx, yOwner, cz, ownerText, SHOP_ROLE_OWNER);
        }

        // ---- 4. item-name line: display name only (qty shown on price line) ----
        if (Config.CHESTSHOP_SHOW_ITEMNAME_HOLOGRAM.get()) {
            MutableComponent nameText = buildItemNameComponent(data, item, level);
            spawnLabel(level, cx, yItemName, cz, nameText, SHOP_ROLE_ITEMNAME);
        }

        // ---- 5. optional enchantment line (only when shop was created with enchanted item) ----
        if (hasEnchants) {
            MutableComponent enchText = Component.literal(data.getEnchantmentsLine())
                    .withStyle(ChatFormatting.AQUA);
            spawnLabel(level, cx, yEnchants, cz, enchText, SHOP_ROLE_ENCHANTS);
        }

        // ---- 6. apply initial OOS glow + rotation start ----
        if (Config.CHESTSHOP_ANIMATIONS_ENABLED.get()) {
            applyAnimationStateForShop(level, data);
        }
    }

    /**
     * Build the item-name hologram component.
     * Shows only the item's display name — no quantity prefix (quantity is
     * shown on the price line only). The name comes from the stored custom
     * anvil name JSON (if present) or the vanilla registry hover name.
     * Anvil names carry their own italic+color styling; vanilla names render
     * plain white.
     */
    private static MutableComponent buildItemNameComponent(SignData data, Item item,
                                                           ServerLevel level) {
        if (data.getDisplayNameJson() != null) {
            try {
                MutableComponent nameComp = (MutableComponent) Component.Serializer
                        .fromJson(data.getDisplayNameJson(), level.registryAccess());
                if (nameComp == null) throw new IllegalStateException("null component");
                return nameComp;
            } catch (Exception e) {
                // fall through to vanilla hover name
            }
        }
        return new ItemStack(item).getHoverName().copy()
                .withStyle(ChatFormatting.WHITE);
    }

    /**
     * Build the price component shown in the middle line. Each branch emits a
     * clearly labelled, quantity-prefixed line:
     *  - Buy-only:  "BUY 10 for $10"
     *  - Sell-only: "SELL 10 for $10"
     *  - Both:      "BUY 10 for $10 | SELL 10 for $10"
     * Label / price / separator colors are read from the mod config
     * (CHESTSHOP_HOLOGRAM_*_COLOR), so server operators can theme the
     * hologram without recompiling.
     * The quantity reflects items moved per click, not stock count.
     */
    private static MutableComponent priceComponent(SignData data) {
        MutableComponent root = Component.empty();
        boolean hasBuy  = data.getBuyPrice()  > 0;
        boolean hasSell = data.getSellPrice() > 0;
        int qty = data.getQuantity();
        ChatFormatting buyColor   = parseColor(Config.CHESTSHOP_HOLOGRAM_BUY_COLOR.get(),       ChatFormatting.GOLD);
        ChatFormatting sellColor  = parseColor(Config.CHESTSHOP_HOLOGRAM_SELL_COLOR.get(),      ChatFormatting.GOLD);
        ChatFormatting priceColor = parseColor(Config.CHESTSHOP_HOLOGRAM_PRICE_COLOR.get(),     ChatFormatting.GREEN);
        ChatFormatting sepColor   = parseColor(Config.CHESTSHOP_HOLOGRAM_SEPARATOR_COLOR.get(), ChatFormatting.DARK_GRAY);
        if (hasBuy && hasSell) {
            root.append(Component.literal("BUY ").withStyle(buyColor));
            root.append(Component.literal(qty + " for $" + SkullManager.formatAmount(data.getBuyPrice()))
                    .withStyle(priceColor));
            root.append(Component.literal(" | ").withStyle(sepColor));
            root.append(Component.literal("SELL ").withStyle(sellColor));
            root.append(Component.literal(qty + " for $" + SkullManager.formatAmount(data.getSellPrice()))
                    .withStyle(priceColor));
        } else if (hasBuy) {
            root.append(Component.literal("BUY ").withStyle(buyColor));
            root.append(Component.literal(qty + " for $" + SkullManager.formatAmount(data.getBuyPrice()))
                    .withStyle(priceColor));
        } else if (hasSell) {
            root.append(Component.literal("SELL ").withStyle(sellColor));
            root.append(Component.literal(qty + " for $" + SkullManager.formatAmount(data.getSellPrice()))
                    .withStyle(priceColor));
        }
        return root;
    }

    /**
     * Resolve a config color name (e.g. "dark_green") to a ChatFormatting,
     * falling back to {@code fallback} when the name is null, blank, or
     * not a valid vanilla color. Comparison is case-insensitive.
     */
    private static ChatFormatting parseColor(String name, ChatFormatting fallback) {
        if (name == null || name.isBlank()) return fallback;
        ChatFormatting c = ChatFormatting.getByName(name.toLowerCase(java.util.Locale.ROOT));
        return (c != null && c.isColor()) ? c : fallback;
    }

    /**
     * Spawn a single tagged TextDisplay holding {@code text} at the given world position.
     * The first role tag is the primary role; any additional tags are applied as well
     * (used for buy/sell price lines that carry both SHOP_ROLE_PRICE and a sub-role).
     */
    private void spawnLabel(ServerLevel level, double x, double y, double z,
                            Component text, String... roleTags) {
        Display.TextDisplay td = EntityType.TEXT_DISPLAY.create(level);
        if (td == null) return;
        td.moveTo(x, y, z, 0f, 0f);
        td.addTag(SHOP_DISPLAY_TAG);
        for (String roleTag : roleTags) {
            if (roleTag != null) td.addTag(roleTag);
        }
        // Some setters on TextDisplay (setText, setBackgroundColor, ...) are
        // private — go through NBT for full control. The format is the same
        // one used by /summon text_display{...}.
        CompoundTag tag = new CompoundTag();
        td.saveWithoutId(tag);
        tag.putString("text", Component.Serializer.toJson(text, level.registryAccess()));
        tag.putString("alignment", "center");
        tag.putString("billboard", "center");           // always face the camera
        tag.putInt("background", 0x40000000);           // semi-transparent black
        tag.putBoolean("see_through", false);
        td.load(tag);
        level.addFreshEntity(td);
    }

    private void removeShopDisplay(ServerLevel level, BlockPos chestPos) {
        AABB box = shopDisplaySearchBox(chestPos);
        List<Entity> hits = level.getEntitiesOfClass(Entity.class, box,
                e -> (e instanceof Display) && e.getTags().contains(SHOP_DISPLAY_TAG));
        for (Entity e : hits) e.discard();
    }

    // ============================================================
    //  Hologram animations: rotation, OOS glow, transaction flash
    // ============================================================

    /**
     * Tight AABB around a chest that covers the 4 stacked shop displays
     * (item-name, owner, price, 3D item). Reused by every animation helper
     * AND by removeShopDisplay so they all sweep the same volume.
     */
    private static AABB shopDisplaySearchBox(BlockPos chestPos) {
        double height = Config.CHESTSHOP_FLOAT_HEIGHT.get();
        double cx = chestPos.getX() + 0.5;
        double cz = chestPos.getZ() + 0.5;
        return new AABB(cx - 0.45, chestPos.getY() - 0.5, cz - 0.45,
                cx + 0.45, chestPos.getY() + height + 2.8, cz + 0.45);
    }

    /**
     * True when this is a finite-stock player shop whose chest can't even
     * fulfil one transaction. Admin shops are always considered in stock.
     * Sell-only shops (no buy price) are also always "in stock" — there is
     * no item to run out of from the buyer's perspective.
     */
    private boolean isShopOutOfStock(ServerLevel level, SignData data) {
        if (data == null || data.getType() != SignData.Type.SHOP) return false;
        if (data.isAdminShop()) return false;
        if (data.getBuyPrice() <= 0) return false; // sell-only -> never OOS
        if (data.getChestPos() == null) return false;
        if (!level.isLoaded(data.getChestPos())) return false;
        BlockEntity be = level.getBlockEntity(data.getChestPos());
        if (!(be instanceof Container chest)) return false;
        Item item = BuiltInRegistries.ITEM.get(data.getItemId());
        if (item == null) return false;
        return countInContainer(chest, item) < Math.max(1, data.getQuantity());
    }

    /** Build the appropriate owner-line component for this shop's state. */
    private static MutableComponent ownerComponent(SignData data, boolean outOfStock) {
        if (outOfStock) {
            return Component.literal("OUT OF STOCK")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        }
        if (data.isAdminShop()) {
            return Component.literal("ADMIN")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        }
        return Component.literal(data.getDisplayOwner()).withStyle(ChatFormatting.GOLD);
    }

    /**
     * Apply current animation state to a shop's existing displays:
     * rotation target on the floating item, OOS text + glow on the owner
     * line. Called after spawn and after every transaction so the visuals
     * are always in sync with the chest's true stock.
     */
    private void applyAnimationStateForShop(ServerLevel level, SignData data) {
        if (data.getChestPos() == null) return;
        BlockPos chestPos = data.getChestPos();
        AABB box = shopDisplaySearchBox(chestPos);
        List<Entity> displays = level.getEntitiesOfClass(Entity.class, box,
                e -> (e instanceof Display) && e.getTags().contains(SHOP_DISPLAY_TAG));
        if (displays.isEmpty()) return;

        boolean oos = isShopOutOfStock(level, data);
        double rotAngle = computeRotationAngle(server.getTickCount());

        float scale = getItemDisplayScale(data);
        for (Entity e : displays) {
            if (e instanceof Display.ItemDisplay id && e.getTags().contains(SHOP_ROLE_ITEM)) {
                applyYRotation(id, (float) rotAngle, ANIM_ROTATION_PERIOD_TICKS, scale);
            } else if (e instanceof Display.TextDisplay td
                    && e.getTags().contains(SHOP_ROLE_OWNER)) {
                applyOwnerState(td, data, oos);
            }
        }
    }

    /**
     * Cumulative rotation angle (radians) for the given server tick. Using
     * a monotonic angle means every shop in the world rotates in lockstep,
     * which on its own looks fine and is much cheaper than tracking phase
     * per-display.
     */
    private static double computeRotationAngle(long tickCount) {
        double radPerSec = Config.CHESTSHOP_ITEM_ROT_RAD_PER_SEC.get();
        return (tickCount / 20.0) * radPerSec;
    }

    /**
     * Per-tick driver invoked once every {@link #ANIM_ROTATION_PERIOD_TICKS}.
     * Pushes the next rotation target to every shop's ItemDisplay and
     * refreshes the OUT OF STOCK state on every player shop's owner line.
     */
    private void advanceShopHologramAnimations(MinecraftServer srv, long now) {
        double angle = computeRotationAngle(now);
        for (SignData data : storage.getSigns().values()) {
            if (data.getType() != SignData.Type.SHOP) continue;
            if (data.getChestPos() == null) continue;
            ServerLevel lvl = findLevel(srv, data.getPos().dimension());
            if (lvl == null || !lvl.isLoaded(data.getChestPos())) continue;

            BlockPos chestPos = data.getChestPos();
            AABB box = shopDisplaySearchBox(chestPos);
            List<Entity> displays = lvl.getEntitiesOfClass(Entity.class, box,
                    e -> (e instanceof Display) && e.getTags().contains(SHOP_DISPLAY_TAG));
            if (displays.isEmpty()) continue;

            boolean oos = isShopOutOfStock(lvl, data);
            float scale = getItemDisplayScale(data);
            for (Entity e : displays) {
                if (e instanceof Display.ItemDisplay id && e.getTags().contains(SHOP_ROLE_ITEM)) {
                    applyYRotation(id, (float) angle, ANIM_ROTATION_PERIOD_TICKS, scale);
                } else if (e instanceof Display.TextDisplay td
                        && e.getTags().contains(SHOP_ROLE_OWNER)) {
                    applyOwnerState(td, data, oos);
                }
            }
        }
    }

    /**
     * Trigger a brief "1.2x for 0.5s then back to 1.0x" flash on all price
     * lines of the given shop (covers single-line, buy-only, sell-only, and
     * the two-line buy+sell layout). Called from {@link #doShopBuy} and
     * {@link #doShopSell} on every successful transaction.
     */
    private void flashPriceDisplay(ServerLevel level, SignData data) {
        if (!Config.CHESTSHOP_ANIMATIONS_ENABLED.get()) return;
        if (data.getChestPos() == null) return;
        BlockPos chestPos = data.getChestPos();
        AABB box = shopDisplaySearchBox(chestPos);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box,
                ent -> (ent instanceof Display.TextDisplay)
                        && ent.getTags().contains(SHOP_ROLE_PRICE))) {
            if (e instanceof Display.TextDisplay td) {
                applyDisplayScale(td, ANIM_FLASH_SCALE, 0);
                flashReverts.put(td.getUUID(),
                        (long) server.getTickCount() + ANIM_FLASH_HOLD_TICKS);
            }
        }
    }

    /**
     * Push a Y-axis rotation target into a Display via NBT round-trip,
     * preserving the per-shop item scale so block-item previews stay shrunk
     * after each animation tick.
     *
     * The Display setters we'd want (setTransformation, setInterpolationXxx)
     * are all package-private, so we rebuild the relevant tags and feed
     * them through {@code load()} which calls those setters internally.
     * The client smoothly interpolates from the previously-set rotation
     * over {@code interpDuration} ticks.
     *
     * @param scale uniform scale to bake into the transformation (1.0 = normal,
     *              ~0.45 for block items).
     */
    private static void applyYRotation(Display d, float angleRad, int interpDuration, float scale) {
        Quaternionf q = new Quaternionf().rotateY(angleRad);
        CompoundTag tag = new CompoundTag();
        d.saveWithoutId(tag);
        tag.put("transformation", buildTransformationTag(
                new float[]{0f, 0f, 0f},
                new float[]{q.x, q.y, q.z, q.w},
                new float[]{scale, scale, scale},
                new float[]{0f, 0f, 0f, 1f}));
        tag.putInt("start_interpolation", 0);
        tag.putInt("interpolation_duration", interpDuration);
        d.load(tag);
    }

    /**
     * Returns the uniform display scale for this shop's floating item.
     * Block items (cobblestone, oak_log, etc.) render at full 1×1×1 in an
     * ItemDisplay by default, which looks oversized next to text holograms.
     * A configurable shrink factor (~0.45) gives them the same visual footprint
     * as flat item renders (carrot, diamond, etc.).
     */
    private static float getItemDisplayScale(SignData data) {
        if (data.getItemId() == null) return 1.0f;
        Item item = BuiltInRegistries.ITEM.get(data.getItemId());
        if (item instanceof BlockItem) {
            return Config.CHESTSHOP_FLOAT_ITEM_BLOCK_SCALE.get().floatValue();
        }
        return Config.CHESTSHOP_FLOAT_ITEM_SCALE.get().floatValue();
    }

    /**
     * Check whether the shop's OOS state has changed since the last recorded
     * state. If it has, notify the owner (if online) and update lastKnownOos.
     * Safe to call frequently — it's a no-op when nothing changed.
     */
    private void checkOosTransition(ServerLevel level, SignData data, boolean currentOos) {
        if (data == null || data.getType() != SignData.Type.SHOP) return;
        if (data.isAdminShop()) return;
        if (data.getOwnerUuid() == null) return;

        com.skullmod.data.DimPos key = data.getPos();
        Boolean prev = lastKnownOos.get(key);
        lastKnownOos.put(key, currentOos);

        if (prev == null || prev == currentOos) {
            // First observation this session (seed silently) or no state change.
            // Never fire a notification on the first check — the shop may have
            // been in this state long before this session started, so there is
            // no real "transition" to report.
            return;
        }

        ServerPlayer owner = server.getPlayerList().getPlayer(data.getOwnerUuid());
        String itemName = data.getItemId() != null ? data.getItemId().getPath() : "unknown";
        if (currentOos) {
            if (owner != null) {
                FeedbackManager.playShopOutOfStockAlert(owner, itemName);
            }
        } else {
            if (owner != null) {
                FeedbackManager.playShopRestocked(owner, itemName);
            }
        }
    }

    /**
     * Seed the OOS baseline for a shop if we haven't observed it yet this session.
     * Uses putIfAbsent so it never overwrites a state we already know — safe to
     * call at creation time, during reconciliation, and from any code path that
     * first becomes aware of a shop in the current server run.
     *
     * After this call, the next {@link #checkOosTransition} call that detects a
     * real change (false→true or true→false) will fire the owner notification.
     */
    private void seedOosStateIfAbsent(ServerLevel level, SignData data) {
        if (data == null || data.getType() != SignData.Type.SHOP) return;
        if (data.isAdminShop() || data.getOwnerUuid() == null) return;
        if (data.getChestPos() == null) return;
        lastKnownOos.putIfAbsent(data.getPos(), isShopOutOfStock(level, data));
    }

    /**
     * Periodic stock-state scan: checks every loaded player-owned shop for OOS
     * transitions. This is the authoritative path for detecting manual restocks
     * (owner puts items back in the chest — no transaction event fires) and for
     * surfacing OOS shops that were already empty when the server started.
     *
     * Runs every {@link #SHOP_STOCK_CHECK_PERIOD_TICKS} ticks regardless of
     * whether animations or hologram displays are enabled. Does not require any
     * display entity to be present.
     */
    private void advanceShopStockChecks(MinecraftServer srv) {
        if (!Config.FEEDBACK_ENABLED.get()) return;
        if (!Config.FEEDBACK_SHOP_OOS_ENABLED.get() && !Config.FEEDBACK_SHOP_RESTOCK_ENABLED.get()) return;
        for (SignData data : storage.getSigns().values()) {
            if (data.getType() != SignData.Type.SHOP) continue;
            if (data.isAdminShop()) continue;
            if (data.getOwnerUuid() == null) continue;
            if (data.getChestPos() == null) continue;
            ServerLevel lvl = findLevel(srv, data.getPos().dimension());
            if (lvl == null || !lvl.isLoaded(data.getChestPos())) continue;
            boolean oos = isShopOutOfStock(lvl, data);
            checkOosTransition(lvl, data, oos);
        }
    }

    /**
     * Emit a low-rate ambient enchant particle above each loaded shop chest.
     * Only called when {@code feedback.shopAmbient.enabled} is true.
     */
    private void advanceShopAmbientParticles(MinecraftServer srv) {
        int particleCount = Config.FEEDBACK_SHOP_AMBIENT_PARTICLES.get();
        for (SignData data : storage.getSigns().values()) {
            if (data.getType() != SignData.Type.SHOP) continue;
            if (data.getChestPos() == null) continue;
            ServerLevel lvl = findLevel(srv, data.getPos().dimension());
            if (lvl == null || !lvl.isLoaded(data.getChestPos())) continue;
            BlockPos cp = data.getChestPos();
            lvl.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                    cp.getX() + 0.5, cp.getY() + 1.5, cp.getZ() + 0.5,
                    particleCount, 0.4, 0.3, 0.4, 0.05);
        }
    }

    /**
     * Push a uniform-scale transformation into a Display via the same NBT
     * round-trip mechanism used for rotation. interpDuration = 0 makes the
     * change snap, > 0 lets the client tween smoothly.
     */
    private static void applyDisplayScale(Display d, float scale, int interpDuration) {
        CompoundTag tag = new CompoundTag();
        d.saveWithoutId(tag);
        tag.put("transformation", buildTransformationTag(
                new float[]{0f, 0f, 0f},
                new float[]{0f, 0f, 0f, 1f},
                new float[]{scale, scale, scale},
                new float[]{0f, 0f, 0f, 1f}));
        tag.putInt("start_interpolation", 0);
        tag.putInt("interpolation_duration", interpDuration);
        d.load(tag);
    }

    /**
     * Update an owner TextDisplay's text + glow to match the current OOS
     * state. Idempotent: writes the same NBT every call, which the client
     * data-watcher silently de-dupes when nothing changed, so it's safe to
     * call from the per-second tick loop.
     */
    private void applyOwnerState(Display.TextDisplay td, SignData data, boolean oos) {
        MutableComponent text = ownerComponent(data, oos);
        CompoundTag tag = new CompoundTag();
        td.saveWithoutId(tag);
        tag.putString("text", Component.Serializer.toJson(text, td.level().registryAccess()));
        tag.putInt("glow_color_override", oos ? ANIM_OOS_GLOW_COLOR : -1);
        td.load(tag);
        // setGlowingTag toggles the entity flag the client uses to render
        // the outline. Without it the glow_color_override is invisible.
        td.setGlowingTag(oos);
    }

    /** Build a Transformation NBT compound matching the vanilla codec. */
    private static CompoundTag buildTransformationTag(float[] translation, float[] leftRot,
                                                      float[] scale, float[] rightRot) {
        CompoundTag t = new CompoundTag();
        t.put("translation", floatList(translation));
        t.put("left_rotation", floatList(leftRot));
        t.put("scale", floatList(scale));
        t.put("right_rotation", floatList(rightRot));
        return t;
    }

    private static ListTag floatList(float[] arr) {
        ListTag l = new ListTag();
        for (float f : arr) l.add(FloatTag.valueOf(f));
        return l;
    }

    /** Quick check: is this position a registered SkullMod sign owned by `uuid`? */
    public SignData getSignAt(Level level, BlockPos pos) {
        return storage.getSigns().get(new DimPos(level.dimension(), pos));
    }

    /** All registered signs (read-only snapshot list). */
    public List<SignData> listSigns() {
        return new ArrayList<>(storage.getSigns().values());
    }

    /**
     * Find the SHOP sign (if any) attached to the given chest. Handles double
     * chests: if the broken / clicked half is the unlinked half, we still
     * resolve the shop registered against the other half.
     */
    public SignData findShopForChest(ServerLevel level, BlockPos chestPos) {
        ResourceLocation dim = level.dimension().location();
        BlockPos other = otherHalfOfChest(level, chestPos);
        for (SignData s : storage.getSigns().values()) {
            if (s.getType() != SignData.Type.SHOP) continue;
            if (s.getChestPos() == null) continue;
            if (!s.getPos().dimension().equals(dim)) continue;
            if (s.getChestPos().equals(chestPos)) return s;
            if (other != null && s.getChestPos().equals(other)) return s;
        }
        return null;
    }

    /**
     * Return the BlockPos of the other half of a double chest, or null if
     * this is a single chest / not a chest at all.
     */
    private BlockPos otherHalfOfChest(ServerLevel level, BlockPos chestPos) {
        var state = level.getBlockState(chestPos);
        if (!(state.getBlock() instanceof ChestBlock)) return null;
        // Iterate horizontal neighbours; the partner is whichever neighbour
        // is also a chest in the same orientation pair. Cheap & version-safe.
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = chestPos.relative(d);
            var ns = level.getBlockState(n);
            if (ns.getBlock() instanceof ChestBlock
                    && level.getBlockEntity(n) instanceof ChestBlockEntity) {
                // Quick double-chest check: same FACING and complementary TYPE.
                try {
                    var stateType = state.getValue(ChestBlock.TYPE);
                    var nType = ns.getValue(ChestBlock.TYPE);
                    var stateFacing = state.getValue(ChestBlock.FACING);
                    var nFacing = ns.getValue(ChestBlock.FACING);
                    if (stateFacing == nFacing
                            && stateType != net.minecraft.world.level.block.state.properties.ChestType.SINGLE
                            && nType != net.minecraft.world.level.block.state.properties.ChestType.SINGLE
                            && stateType != nType) {
                        return n;
                    }
                } catch (IllegalArgumentException ignored) {
                    // missing property -> not a vanilla chest pair
                }
            }
        }
        return null;
    }

    // ============================================================
    //  /shop command entry points
    // ============================================================

    /** Result of an attempted command-driven shop creation. */
    public static final class CreateResult {
        public final boolean ok;
        public final String message;
        public final SignData data;
        public CreateResult(boolean ok, String msg, SignData d) {
            this.ok = ok; this.message = msg; this.data = d;
        }
    }

    /**
     * Create a chest shop from a slash command. The player must be looking at
     * a chest that has an adjacent sign and isn't already a shop. The item
     * sold is taken from the player's main hand (and not consumed). Charges
     * the shop creation cost from the player's balance unless they're an op.
     *
     * @param player    player issuing the command
     * @param amount    items per transaction (must be > 0)
     * @param buyPrice  price players pay TO BUY (<= 0 disables buying)
     * @param sellPrice price shop pays TO BUY (<= 0 disables selling)
     * @param admin     true = create an admin shop
     */
    public CreateResult createShopFromCommand(ServerPlayer player, int amount,
                                              double buyPrice, double sellPrice, boolean admin) {
        ServerLevel level = player.serverLevel();
        BlockPos hit = pickBlockInFront(player, 6.0);
        if (hit == null) {
            return new CreateResult(false,
                    "Look at the shop's chest or sign within 6 blocks first.", null);
        }

        // Accept either: looking at the chest (preferred) or looking at the sign.
        BlockPos chestPos;
        BlockPos signPos;
        if (level.getBlockState(hit).getBlock() instanceof ChestBlock) {
            chestPos = hit;
            signPos = findAdjacentSign(level, chestPos);
            if (signPos == null) {
                return new CreateResult(false,
                        "Place a sign on a side of the chest first.", null);
            }
        } else if (level.getBlockEntity(hit) instanceof SignBlockEntity) {
            signPos = hit;
            chestPos = findAdjacentChest(level, signPos);
            if (chestPos == null) {
                return new CreateResult(false,
                        "That sign isn't next to a chest.", null);
            }
        } else {
            return new CreateResult(false,
                    "Look at the shop's chest or sign first.", null);
        }
        if (!(level.getBlockEntity(chestPos) instanceof ChestBlockEntity)) {
            return new CreateResult(false, "That isn't a chest.", null);
        }
        if (!(level.getBlockEntity(signPos) instanceof SignBlockEntity sign)) {
            return new CreateResult(false, "That sign is broken.", null);
        }
        DimPos dimPos = new DimPos(level.dimension(), signPos);
        if (storage.getSigns().containsKey(dimPos)) {
            return new CreateResult(false, "That sign is already a shop.", null);
        }
        ItemStack inHand = player.getMainHandItem();
        if (inHand.isEmpty()) {
            return new CreateResult(false, "Hold the item you want to sell in your main hand.", null);
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(inHand.getItem());

        if (amount <= 0) amount = 1;
        if (buyPrice < 0) buyPrice = 0;
        if (sellPrice < 0) sellPrice = 0;
        if (buyPrice <= 0 && sellPrice <= 0) {
            return new CreateResult(false,
                    "Set at least one of buy/sell to a positive number.", null);
        }

        // Creation cost (skipped for ops and admin shops)
        if (!admin && !player.hasPermissions(2)) {
            double cost = Config.SHOP_CREATION_COST.get();
            if (cost > 0) {
                if (!economy.has(player, cost)) {
                    return new CreateResult(false,
                            "Creating a shop costs " + SkullManager.formatAmount(cost) + " "
                                    + Config.CURRENCY_SYMBOL.get() + " — you can't afford it.",
                            null);
                }
                economy.withdrawRaw(player.getUUID(), cost);
            }
        }

        String[] displayInfo = captureHeldDisplayInfo(player, itemId, level);
        SignData data = admin
                ? SignData.adminShop(dimPos, player.getUUID(),
                        player.getGameProfile().getName(), itemId, amount,
                        buyPrice, sellPrice, chestPos, displayInfo[0], displayInfo[1])
                : SignData.chestShop(dimPos, player.getUUID(),
                        player.getGameProfile().getName(), itemId, amount,
                        buyPrice, sellPrice, chestPos, displayInfo[0], displayInfo[1]);
        storage.getSigns().put(dimPos, data);

        // Re-letter the sign so it reads like a shop sign in-world.
        String priceLine;
        if (buyPrice > 0 && sellPrice > 0) {
            priceLine = ChatFormatting.YELLOW + "B " + SkullManager.formatAmount(buyPrice)
                    + " " + ChatFormatting.AQUA + "S " + SkullManager.formatAmount(sellPrice);
        } else if (buyPrice > 0) {
            priceLine = ChatFormatting.YELLOW + "BUY " + SkullManager.formatAmount(buyPrice);
        } else {
            priceLine = ChatFormatting.AQUA + "SELL " + SkullManager.formatAmount(sellPrice);
        }
        rewriteSign(sign, true, new String[]{
                colored(Config.CHESTSHOP_HEADER.get(), Config.CHESTSHOP_HEADER_COLOR.get()),
                ChatFormatting.GRAY + data.getDisplayOwner(),
                priceLine,
                ChatFormatting.WHITE + (amount + " " + shortItemName(itemId))
        });
        storage.save();
        spawnShopDisplayIfMissing(level, data);
        seedOosStateIfAbsent(level, data);
        FeedbackManager.playShopCreated(level, chestPos);

        return new CreateResult(true, "Shop created.", data);
    }

    /**
     * Register a "pending" shop creation for the given player. The shop will
     * actually be created when the player right-clicks a valid chest within
     * {@link #PENDING_SHOP_TTL_MS}. Item is captured from the player's main
     * hand at request time so swapping the held item afterwards doesn't
     * change which item the shop will sell.
     */
    public CreateResult requestPendingShopCreation(ServerPlayer player, int amount,
                                                   double buyPrice, double sellPrice,
                                                   boolean admin) {
        ItemStack hand = player.getMainHandItem();
        if (hand.isEmpty()) {
            return new CreateResult(false,
                    "Hold the item you want to sell in your main hand.", null);
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(hand.getItem());
        if (amount <= 0) amount = 1;
        if (buyPrice < 0) buyPrice = 0;
        if (sellPrice < 0) sellPrice = 0;
        if (buyPrice <= 0 && sellPrice <= 0) {
            return new CreateResult(false,
                    "Set at least one of buy/sell to a positive number.", null);
        }
        String[] displayInfo = captureHeldDisplayInfo(player, itemId, player.serverLevel());
        long expiresAt = System.currentTimeMillis() + PENDING_SHOP_TTL_MS;
        pendingShopCreations.put(player.getUUID(),
                new PendingShopCreate(amount, buyPrice, sellPrice, admin, itemId, expiresAt,
                        displayInfo[0], displayInfo[1]));
        return new CreateResult(true,
                "Right-click an empty chest (or one already filled with that item) within "
                        + (PENDING_SHOP_TTL_MS / 1000) + "s to make it a shop.", null);
    }

    /** Discard a pending shop request, e.g. on player logout. */
    public void cancelPendingShopCreation(UUID playerId) {
        pendingShopCreations.remove(playerId);
    }

    /**
     * Try to finalise a pending shop creation by anchoring it to {@code chestPos}.
     * Returns {@code true} if the click should be consumed (event cancelled) —
     * either because we created a shop, reported a problem to the player, or
     * the request expired and was cleaned up.
     */
    public boolean tryConsumePendingShopCreation(ServerPlayer player, ServerLevel level,
                                                 BlockPos chestPos) {
        PendingShopCreate pend = pendingShopCreations.get(player.getUUID());
        if (pend == null) return false;
        if (System.currentTimeMillis() > pend.expiresAtMs) {
            pendingShopCreations.remove(player.getUUID());
            player.sendSystemMessage(Component.literal(
                    "Your shop-creation request expired — re-run /shop create.")
                    .withStyle(ChatFormatting.YELLOW));
            return false; // let chest open normally
        }
        if (!(level.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
            return false; // not a chest — ignore, keep pending
        }
        if (!(level.getBlockEntity(chestPos) instanceof ChestBlockEntity ce)) {
            return false;
        }
        // Refuse if the chest is already part of a shop.
        if (findShopForChest(level, chestPos) != null) {
            player.sendSystemMessage(Component.literal(
                    "That chest is already a shop.").withStyle(ChatFormatting.RED));
            pendingShopCreations.remove(player.getUUID());
            return true;
        }
        // Use chest pos as the registry key (signless shop).
        DimPos key = new DimPos(level.dimension(), chestPos);
        if (storage.getSigns().containsKey(key)) {
            player.sendSystemMessage(Component.literal(
                    "That position is already registered.").withStyle(ChatFormatting.RED));
            pendingShopCreations.remove(player.getUUID());
            return true;
        }
        // Chest must be empty OR contain only the item being sold.
        Item item = BuiltInRegistries.ITEM.get(pend.itemId);
        for (int i = 0; i < ce.getContainerSize(); i++) {
            ItemStack s = ce.getItem(i);
            if (!s.isEmpty() && !s.is(item)) {
                player.sendSystemMessage(Component.literal(
                        "Chest must be empty OR contain only "
                                + pend.itemId.getPath() + ".")
                        .withStyle(ChatFormatting.RED));
                return true; // consume click but keep pending so they can try another chest
            }
        }
        // Charge creation cost (skipped for ops and admin shops).
        if (!pend.admin && !player.hasPermissions(2)) {
            double cost = Config.SHOP_CREATION_COST.get();
            if (cost > 0) {
                if (!economy.has(player, cost)) {
                    player.sendSystemMessage(Component.literal(
                            "Creating a shop costs " + SkullManager.formatAmount(cost)
                                    + " " + Config.CURRENCY_SYMBOL.get()
                                    + " — you can't afford it.")
                            .withStyle(ChatFormatting.RED));
                    pendingShopCreations.remove(player.getUUID());
                    return true;
                }
                economy.withdrawRaw(player.getUUID(), cost);
            }
        }
        SignData data = pend.admin
                ? SignData.adminShop(key, player.getUUID(),
                        player.getGameProfile().getName(), pend.itemId, pend.amount,
                        pend.buyPrice, pend.sellPrice, chestPos,
                        pend.displayNameJson, pend.enchantmentsLine)
                : SignData.chestShop(key, player.getUUID(),
                        player.getGameProfile().getName(), pend.itemId, pend.amount,
                        pend.buyPrice, pend.sellPrice, chestPos,
                        pend.displayNameJson, pend.enchantmentsLine);
        storage.getSigns().put(key, data);
        storage.save();
        spawnShopDisplayIfMissing(level, data);
        seedOosStateIfAbsent(level, data);
        FeedbackManager.playShopCreated(level, chestPos);
        pendingShopCreations.remove(player.getUUID());
        final PendingShopCreate p = pend;
        player.sendSystemMessage(Component.literal(
                (p.admin ? "[ADMIN] " : "") + "Shop created: " + p.amount + "x "
                        + p.itemId.getPath()
                        + (p.buyPrice > 0 ? "  buy " + SkullManager.formatAmount(p.buyPrice) : "")
                        + (p.sellPrice > 0 ? "  sell " + SkullManager.formatAmount(p.sellPrice) : ""))
                .withStyle(ChatFormatting.GREEN));
        return true;
    }

    /** Remove a shop the player is looking at (or its linked chest). */
    public CreateResult removeShopFromCommand(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos hit = pickBlockInFront(player, 6.0);
        if (hit == null) return new CreateResult(false, "Look at the shop sign or chest.", null);

        SignData data = storage.getSigns().get(new DimPos(level.dimension(), hit));
        if (data == null && level.getBlockEntity(hit) instanceof ChestBlockEntity) {
            data = findShopForChest(level, hit);
        }
        if (data == null || data.getType() != SignData.Type.SHOP) {
            return new CreateResult(false, "That isn't a shop.", null);
        }
        boolean isOwner = player.getUUID().equals(data.getOwnerUuid());
        if (!isOwner && !player.hasPermissions(2)) {
            return new CreateResult(false, "Only the owner or an op can remove this shop.", null);
        }
        storage.getSigns().remove(data.getPos());
        lastKnownOos.remove(data.getPos());
        if (data.getChestPos() != null) {
            removeShopDisplay(level, data.getChestPos());
            FeedbackManager.playShopRemoved(level, data.getChestPos());
        }
        storage.save();
        return new CreateResult(true, "Shop removed.", data);
    }

    // ---- raytrace helpers used by /shop ----

    /** Block the player is currently looking at, or null if too far / hit air. */
    public BlockPos pickBlockInFront(ServerPlayer player, double maxDistance) {
        var hit = player.pick(maxDistance, 1.0f, false);
        if (hit instanceof net.minecraft.world.phys.BlockHitResult bhr
                && bhr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return bhr.getBlockPos();
        }
        return null;
    }

    private BlockPos pickChestInFront(ServerPlayer player, double maxDistance) {
        BlockPos hit = pickBlockInFront(player, maxDistance);
        if (hit == null) return null;
        if (player.serverLevel().getBlockState(hit).getBlock() instanceof ChestBlock) return hit;
        return null;
    }

    private BlockPos findAdjacentSign(ServerLevel level, BlockPos chestPos) {
        for (Direction d : Direction.values()) {
            BlockPos p = chestPos.relative(d);
            if (level.getBlockEntity(p) instanceof SignBlockEntity) return p;
        }
        return null;
    }

    // ---------- helpers ----------

    private String[] readLines(SignBlockEntity sign, boolean front) {
        SignText text = front ? sign.getFrontText() : sign.getBackText();
        String[] out = new String[4];
        for (int i = 0; i < 4; i++) {
            out[i] = text.getMessage(i, false).getString();
        }
        return out;
    }

    private void rewriteSign(SignBlockEntity sign, boolean front, String[] lines) {
        SignText text = front ? sign.getFrontText() : sign.getBackText();
        for (int i = 0; i < 4 && i < lines.length; i++) {
            text = text.setMessage(i, Component.literal(lines[i]));
        }
        if (front) sign.setText(text, true); else sign.setText(text, false);
        sign.setChanged();
        if (sign.getLevel() != null) {
            BlockState st = sign.getBlockState();
            sign.getLevel().sendBlockUpdated(sign.getBlockPos(), st, st, Block.UPDATE_ALL);
        }
    }

    private static double parsePositiveDouble(String s) {
        if (s == null) return -1;
        try {
            return Double.parseDouble(s.trim().replaceAll("[^0-9.]", ""));
        } catch (Exception e) { return -1; }
    }

    /** Parses lines like "B 100 S 50", "100", "B 100", "S 50". Returns [buy, sell]. */
    private static double[] parsePrices(String s) {
        double[] out = {0, 0};
        if (s == null) return out;
        String norm = s.toLowerCase(Locale.ROOT).replace("buy", "b").replace("sell", "s");
        // tokenize
        String[] parts = norm.split("[^0-9.bs]+");
        char mode = 'b';
        boolean explicitMode = false;
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (p.equals("b") || p.equals("s")) {
                mode = p.charAt(0);
                explicitMode = true;
                continue;
            }
            if (p.startsWith("b")) { mode = 'b'; explicitMode = true; p = p.substring(1); }
            else if (p.startsWith("s")) { mode = 's'; explicitMode = true; p = p.substring(1); }
            try {
                double v = Double.parseDouble(p);
                if (mode == 'b') out[0] = v; else out[1] = v;
            } catch (Exception ignored) {}
        }
        if (!explicitMode && out[0] > 0 && out[1] == 0) {
            // single number = buy price only
        }
        return out;
    }

    private static ResourceLocation parseItemId(String s) {
        if (s == null) return null;
        String trimmed = s.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) return null;
        if (!trimmed.contains(":")) trimmed = "minecraft:" + trimmed;
        return ResourceLocation.tryParse(trimmed);
    }

    private static String shortItemName(ResourceLocation rl) {
        if (rl == null) return "?";
        String p = rl.getPath();
        if (p.length() > 13) p = p.substring(0, 13);
        return p;
    }

    private static String colored(String text, String colorName) {
        ChatFormatting c = ChatFormatting.getByName(colorName == null ? "white"
                : colorName.toLowerCase(Locale.ROOT));
        if (c == null) c = ChatFormatting.WHITE;
        return c + text;
    }

    private BlockPos findAdjacentChest(ServerLevel level, BlockPos signPos) {
        // Check the block the sign is mounted on first
        BlockState signState = level.getBlockState(signPos);
        if (signState.getBlock() instanceof WallSignBlock) {
            Direction facing = signState.getValue(BlockStateProperties.HORIZONTAL_FACING);
            BlockPos behind = signPos.relative(facing.getOpposite());
            if (level.getBlockState(behind).getBlock() instanceof ChestBlock) return behind;
        }
        // Below or sides
        for (Direction d : Direction.values()) {
            BlockPos p = signPos.relative(d);
            if (level.getBlockState(p).getBlock() instanceof ChestBlock) return p;
        }
        return null;
    }

    private static int countInContainer(Container c, Item item) {
        int total = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && s.is(item)) total += s.getCount();
        }
        return total;
    }

    private static boolean containerHasSpaceFor(Container c, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) {
                remaining -= Math.min(remaining, item.getDefaultMaxStackSize());
            } else if (s.is(item)) {
                int free = s.getMaxStackSize() - s.getCount();
                remaining -= Math.min(remaining, free);
            }
        }
        return remaining <= 0;
    }

    private static void takeFromContainer(Container c, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && s.is(item)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                if (s.isEmpty()) c.setItem(i, ItemStack.EMPTY);
                remaining -= take;
            }
        }
        c.setChanged();
    }

    private static void addToContainer(Container c, Item item, int amount) {
        int remaining = amount;
        // first fill existing stacks
        for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && s.is(item)) {
                int free = s.getMaxStackSize() - s.getCount();
                int add = Math.min(free, remaining);
                if (add > 0) { s.grow(add); remaining -= add; }
            }
        }
        // then place into empty slots
        for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) {
                int add = Math.min(item.getDefaultMaxStackSize(), remaining);
                c.setItem(i, new ItemStack(item, add));
                remaining -= add;
            }
        }
        c.setChanged();
    }

    private static int countInPlayerInventory(ServerPlayer player, Item item) {
        int total = 0;
        for (ItemStack s : player.getInventory().items)
            if (!s.isEmpty() && s.is(item)) total += s.getCount();
        for (ItemStack s : player.getInventory().offhand)
            if (!s.isEmpty() && s.is(item)) total += s.getCount();
        return total;
    }

    private static void takeFromPlayer(ServerPlayer player, Item item, int amount) {
        int remaining = amount;
        List<ItemStack> all = new ArrayList<>();
        all.addAll(player.getInventory().items);
        all.addAll(player.getInventory().offhand);
        for (ItemStack s : all) {
            if (remaining <= 0) break;
            if (!s.isEmpty() && s.is(item)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static boolean hasInventorySpace(ServerPlayer player, Item item, int amount) {
        int remaining = amount;
        for (ItemStack s : player.getInventory().items) {
            if (s.isEmpty()) {
                remaining -= item.getDefaultMaxStackSize();
            } else if (s.is(item)) {
                remaining -= s.getMaxStackSize() - s.getCount();
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    private static void giveItems(ServerPlayer player, Item item, int amount) {
        ItemStack remaining = new ItemStack(item, amount);
        int max = remaining.getMaxStackSize();
        while (!remaining.isEmpty()) {
            int give = Math.min(max, remaining.getCount());
            ItemStack chunk = new ItemStack(item, give);
            if (!player.getInventory().add(chunk)) {
                ItemEntity ent = new ItemEntity(player.level(), player.getX(), player.getY(),
                        player.getZ(), chunk);
                ent.setNoPickUpDelay();
                player.level().addFreshEntity(ent);
            }
            remaining.shrink(give);
        }
    }

    /**
     * Capture display-only info from the item the placer is currently holding
     * so the hologram can show custom anvil names and enchantments.
     *
     * Returns a two-element array:
     *   [0] JSON-encoded Component of the custom hover name, or null if no
     *       custom name (vanilla registry name will be used as fallback).
     *   [1] Comma-joined plain-text enchantment names (e.g. "Sharpness V,
     *       Unbreaking III"), or null if the item had no enchantments.
     *
     * If the held item doesn't match {@code itemId}, both elements are null
     * so the shop still registers with the vanilla fallback display.
     */
    private static String[] captureHeldDisplayInfo(ServerPlayer placer,
                                                    ResourceLocation itemId,
                                                    ServerLevel level) {
        ItemStack held = placer.getMainHandItem();
        if (held.isEmpty()) return new String[]{null, null};
        if (!BuiltInRegistries.ITEM.getKey(held.getItem()).equals(itemId)) {
            return new String[]{null, null};
        }

        String displayNameJson = null;
        if (held.has(DataComponents.CUSTOM_NAME)) {
            displayNameJson = Component.Serializer.toJson(
                    held.getHoverName(), level.registryAccess());
        }

        String enchantmentsLine = null;
        var enchants = held.getEnchantments();
        if (!enchants.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (var entry : enchants.entrySet()) {
                int lvl = entry.getIntValue();
                names.add(net.minecraft.world.item.enchantment.Enchantment
                        .getFullname(entry.getKey(), lvl).getString());
            }
            enchantmentsLine = String.join(", ", names);
        }

        return new String[]{displayNameJson, enchantmentsLine};
    }
}
