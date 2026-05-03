package com.skullmod.event;

import com.skullmod.SkullMod;
import com.skullmod.data.DimPos;
import com.skullmod.data.SignData;
import com.skullmod.manager.FeedbackManager;
import com.skullmod.manager.SignManager;
import com.skullmod.manager.SkullManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import com.skullmod.config.Config;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.ChatFormatting;

/**
 * Listens for sign placement, right-click, and break events.
 *
 * Strategy for ownership: when a player places a sign, we record (pos -> placer)
 * in a short-TTL transient map. The first time the sign is right-clicked OR the
 * first server tick after the player closes the edit screen, we check the sign
 * text. If it has a magic header ([Pay] / [Shop]), we register it permanently
 * with the placer as the owner.
 */
public class SignEventHandler {

    /** Map of recently placed signs awaiting first edit. (DimPos -> placer UUID). Limited TTL. */
    private final Map<DimPos, PendingPlacement> pending = new ConcurrentHashMap<>();

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        Entity placer = event.getEntity();
        if (!(placer instanceof ServerPlayer player)) return;
        if (event.getLevel().isClientSide()) return;
        if (!(event.getLevel() instanceof ServerLevel sl)) return;

        BlockPos pos = event.getPos();
        DimPos key = new DimPos(sl.dimension(), pos);
        sl.getServer().execute(() -> {
            BlockEntity be = sl.getBlockEntity(pos);
            if (be instanceof SignBlockEntity) {
                pending.put(key,
                        new PendingPlacement(player.getUUID(), System.currentTimeMillis()));
            }
        });
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) return;
        SignManager mgr = signManager();
        if (mgr == null) return;
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());

        // ---- chest protection: a chest linked to a registered SHOP sign ----
        if (be instanceof ChestBlockEntity
                && event.getLevel() instanceof ServerLevel slvl
                && Config.CHESTSHOP_PROTECT_CHEST.get()) {
            SignData shop = mgr.findShopForChest(slvl, event.getPos());
            if (shop != null && event.getPlayer() instanceof ServerPlayer p) {
                boolean isOwner = p.getUUID().equals(shop.getOwnerUuid());
                boolean isOp = p.hasPermissions(2);
                if (!isOwner && !isOp) {
                    event.setCanceled(true);
                    p.sendSystemMessage(Component.literal(
                            "This chest belongs to " + shop.getDisplayOwner()
                                    + "'s shop. You can't break it.")
                            .withStyle(ChatFormatting.RED));
                    return;
                }
                // Owner/op breaks: also clean up the linked sign so the world
                // doesn't end up with a phantom shop sign next to nothing.
                BlockPos signPos = shop.getPos().pos();
                mgr.unregister((Level) event.getLevel(), signPos);
                p.sendSystemMessage(Component.literal(
                        "Shop chest broken — linked sign cleaned up.")
                        .withStyle(ChatFormatting.GRAY));
                return;
            }
        }

        if (!(be instanceof SignBlockEntity)) return;

        SignData data = mgr.getSignAt((Level) event.getLevel(), event.getPos());
        if (data == null) {
            if (event.getLevel() instanceof ServerLevel sl) {
                pending.remove(new DimPos(sl.dimension(), event.getPos()));
            }
            return;
        }
        // Only the owner or an op may break a registered sign
        if (event.getPlayer() instanceof ServerPlayer p) {
            boolean isOwner = p.getUUID().equals(data.getOwnerUuid());
            boolean isOp = p.hasPermissions(2);
            if (!isOwner && !isOp) {
                event.setCanceled(true);
                p.sendSystemMessage(Component.literal(
                        "This is " + data.getOwnerName() + "'s sign. You can't break it.")
                        .withStyle(ChatFormatting.RED));
                return;
            }
        }
        mgr.unregister((Level) event.getLevel(), event.getPos());
        if (event.getPlayer() instanceof ServerPlayer p) {
            p.sendSystemMessage(Component.literal("Sign removed from registry.")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getLevel().isClientSide()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        SignManager mgr = signManager();
        if (mgr == null) return;

        BlockPos pos = event.getPos();
        BlockEntity be = event.getLevel().getBlockEntity(pos);

        // ---- chest right-clicks: pending shop creation + signless shop trade ----
        if (be instanceof ChestBlockEntity
                && event.getLevel() instanceof ServerLevel slvlChest) {
            // 1. Player has a /shop create pending → finalise on this chest.
            if (mgr.tryConsumePendingShopCreation(player, slvlChest, pos)) {
                event.setCanceled(true);
                event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
                return;
            }
            // 2. This chest IS a shop (signless OR legacy sign-keyed; also
            //    handles the other half of a double chest) → route non-owner
            //    clicks to buy/sell, owners get vanilla open for restocking.
            SignData chestShop = mgr.findShopForChest(slvlChest, pos);
            if (chestShop != null
                    && !player.getUUID().equals(chestShop.getOwnerUuid())) {
                // Use the shop's registry pos so handleClick can resolve it
                // regardless of whether the key is the chest pos (signless)
                // or the sign pos (legacy).
                BlockPos signKey = chestShop.getPos().pos();
                boolean handled = mgr.handleClick(slvlChest, signKey, player,
                        player.isShiftKeyDown());
                if (handled) {
                    event.setCanceled(true);
                    event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
                }
                return;
            }
            // Owner of a shop chest, or unrelated chest: vanilla behaviour.
            return;
        }

        if (!(be instanceof SignBlockEntity sign)) return;

        // First try registered actions
        SignData existing = mgr.getSignAt((Level) event.getLevel(), pos);
        if (existing != null) {
            boolean handled = mgr.handleClick((ServerLevel) event.getLevel(), pos, player, player.isShiftKeyDown());
            if (handled) {
                event.setCanceled(true);
                event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
            }
            return;
        }

        // Not yet registered — try to register if it has the magic header.
        // The placer might not be the clicker. We trust pending placement records.
        ServerLevel slvl = (ServerLevel) event.getLevel();
        PendingPlacement p = pending.remove(new DimPos(slvl.dimension(), pos));
        // SECURITY: if no pending record exists, we can NOT trust the clicker as
        // the owner — that would let any player hijack any unregistered sign.
        // Instead, only the placer (recorded at place-time) can register a sign.
        if (p == null) {
            return; // let vanilla sign-edit GUI open as normal
        }
        UUID ownerCandidate = p.placer;
        // Use the placer's online ServerPlayer for messages
        ServerPlayer ownerPlayer = (ServerPlayer) ((ServerLevel) event.getLevel())
                .getServer().getPlayerList().getPlayer(ownerCandidate);
        if (ownerPlayer == null) ownerPlayer = player;

        boolean registered = mgr.tryRegister((ServerLevel) event.getLevel(), pos, ownerPlayer);
        if (registered) {
            event.setCanceled(true);
            event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
        }
    }

    private static SignManager signManager() {
        if (SkullMod.getSkullManager() == null) return null;
        return SkullMod.getSkullManager().getSignManager();
    }

    private record PendingPlacement(UUID placer, long timestampMs) {}

    /** Periodically purge pending entries older than 5 minutes. */
    public void tick() {
        long now = System.currentTimeMillis();
        pending.entrySet().removeIf(e -> now - e.getValue().timestampMs > 5 * 60 * 1000L);
    }

    /** Try to register signs that have been edited but not yet right-clicked. */
    public void scanPendingForRegistration(ServerLevel level) {
        SignManager mgr = signManager();
        if (mgr == null) return;
        var dim = level.dimension().location();
        for (Map.Entry<DimPos, PendingPlacement> e : pending.entrySet()) {
            DimPos key = e.getKey();
            // Only process entries belonging to THIS level's dimension.
            if (!key.dimension().equals(dim)) continue;
            BlockPos pos = key.pos();
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof SignBlockEntity)) {
                // Sign no longer present in its own dimension — drop it.
                pending.remove(key);
                continue;
            }
            ServerPlayer placer = level.getServer().getPlayerList().getPlayer(e.getValue().placer);
            if (placer == null) continue;
            if (mgr.tryRegister(level, pos, placer)) {
                pending.remove(key);
            }
        }
    }

    // -------------------------------------------------------------------------
    //  Banknote deposit: right-clicking with a banknote in hand deposits it.
    // -------------------------------------------------------------------------

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getLevel().isClientSide()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var ic = SkullMod.getSkullManager().getItemCurrency();
        if (ic == null || !ic.isEnabled() || !ic.isBanknoteMode()) return;
        ItemStack held = player.getMainHandItem();
        if (!ic.isBanknote(held)) return;
        double value = ic.depositSingleBanknote(player, held);
        if (value <= 0) return;
        final double val = value;
        player.sendSystemMessage(
                Component.literal("Deposited banknote: +" + Config.CURRENCY_SYMBOL.get()
                        + SkullManager.formatAmount(val) + " → balance: "
                        + Config.CURRENCY_SYMBOL.get()
                        + SkullManager.formatAmount(SkullMod.getSkullManager().getEconomy().getBalance(player)))
                        .withStyle(ChatFormatting.GREEN));
        event.setCanceled(true);
    }

    // unused, kept for future use
    @SuppressWarnings("unused")
    private static boolean isHand(LivingEntity e) {
        return e != null;
    }

    @SuppressWarnings("unused")
    private static boolean isEmpty(ItemStack s) { return s == null || s.isEmpty(); }
}
