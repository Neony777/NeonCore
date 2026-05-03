package com.skullmod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Controls head + ping rendering for SkullMod's custom leaderboard slots.
 *
 * Vanilla 1.21.1 always draws SOME face and SOME ping icon for every listed
 * tab entry, regardless of the textures property or latency value, and the
 * server cannot turn that off via the protocol. Since the mod ships to the
 * client too (side = BOTH in neoforge.mods.toml), we intercept those two
 * draw calls client-side.
 *
 * <h3>Slot identification</h3>
 * Every SkullMod tab slot's GameProfile name starts with U+200B (ZWSP) +
 * a 2-hex slot index (set by {@code TabManager#syncCustomSlots}). The ZWSP
 * prefix keeps vanilla's name-based tab sort in slot-index order so the
 * fixed grid layout is preserved. A trailing U+200C (ZWNJ) marks slots
 * that represent currently-online players in the leaderboard:
 * <ul>
 *   <li><b>Spacer / header / offline-player row</b> — name like {@code "\u200B3c"}.
 *       Head and ping are suppressed.</li>
 *   <li><b>Online-player leaderboard row</b> — name like {@code "\u200B01\u200C"}.
 *       Head is drawn (with the actual player's textures, copied server-side
 *       into the slot's GameProfile) and the hat layer is forced on so the
 *       skin overlay shows even when vanilla's
 *       {@code level.getPlayerByUUID(...)} lookup fails to resolve the
 *       hat-preference. Ping is rendered normally.</li>
 *   <li><b>Real vanilla player entry</b> — name has no ZWSP, vanilla
 *       behavior is preserved.</li>
 * </ul>
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {

    private static final int KIND_NOT_OURS = 0;
    private static final int KIND_SPACER = 1;
    private static final int KIND_REAL_PLAYER = 2;

    /**
     * Wrap the {@code PlayerFaceRenderer.draw(...)} call so we can:
     * (a) skip it entirely for spacer slots, and
     * (b) force the hat layer on for our online-player leaderboard rows.
     * The loop-local {@code playerinfo1} is captured via MixinExtras' @Local.
     */
    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/PlayerFaceRenderer;draw(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/resources/ResourceLocation;IIIZZ)V"))
    private void skullmod$wrapFaceDraw(
            GuiGraphics gui, ResourceLocation tex, int x, int y, int size,
            boolean hat, boolean upsideDown,
            Operation<Void> original,
            @Local PlayerInfo info) {
        int kind = skullmod$slotKind(info);
        if (kind == KIND_SPACER) {
            // Spacer row — render nothing.
            return;
        }
        if (kind == KIND_REAL_PLAYER) {
            // Force hat layer so the player's skin overlay shows in the tab.
            original.call(gui, tex, x, y, size, true, upsideDown);
            return;
        }
        // Not one of our slots — preserve vanilla behavior.
        original.call(gui, tex, x, y, size, hat, upsideDown);
    }

    /**
     * Cancel the protected {@code renderPingIcon} for spacer slots only,
     * so real-player leaderboard rows still show their connection bars.
     */
    @Inject(
            method = "renderPingIcon",
            at = @At("HEAD"),
            cancellable = true)
    private void skullmod$skipFakePing(
            GuiGraphics gui, int width, int x, int y, PlayerInfo info,
            CallbackInfo ci) {
        if (skullmod$slotKind(info) == KIND_SPACER) {
            ci.cancel();
        }
    }

    private static int skullmod$slotKind(PlayerInfo info) {
        if (info == null) return KIND_NOT_OURS;
        GameProfile profile = info.getProfile();
        if (profile == null) return KIND_NOT_OURS;
        String name = profile.getName();
        if (name == null || name.isEmpty() || name.charAt(0) != '\u200B') {
            return KIND_NOT_OURS;
        }
        return name.indexOf('\u200C') >= 0 ? KIND_REAL_PLAYER : KIND_SPACER;
    }
}
