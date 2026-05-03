package com.skullmod.mixin;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.gui.screens.social.SocialInteractionsPlayerList;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.UUID;

/**
 * Hides SkullMod's fake leaderboard slots from the Social Interactions screen
 * (default key: P).
 *
 * The screen iterates {@code ClientPacketListener#getOnlinePlayerIds()} and
 * resolves each UUID to a PlayerInfo via {@code getPlayerInfo(UUID)}. By
 * redirecting that lookup we can return {@code null} for our fake slots —
 * the calling loop in {@code SocialInteractionsPlayerList.addOnlinePlayers}
 * already handles a null result by skipping that UUID.
 *
 * Real players are unaffected because their GameProfile name is their actual
 * Minecraft username (no leading U+200B).
 */
@Mixin(SocialInteractionsPlayerList.class)
public abstract class SocialInteractionsPlayerListMixin {

    @Redirect(
            method = "addOnlinePlayers",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getPlayerInfo(Ljava/util/UUID;)Lnet/minecraft/client/multiplayer/PlayerInfo;"))
    private PlayerInfo skullmod$filterFakeSlots(ClientPacketListener listener, UUID uuid) {
        PlayerInfo info = listener.getPlayerInfo(uuid);
        if (info == null) return null;
        GameProfile profile = info.getProfile();
        if (profile != null) {
            String name = profile.getName();
            if (name != null && !name.isEmpty() && name.charAt(0) == '\u200B') {
                return null;
            }
        }
        return info;
    }
}
