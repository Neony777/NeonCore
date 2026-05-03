package com.skullmod.manager;

import com.skullmod.SkullMod;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * Helper for building a {@link ClientboundPlayerInfoUpdatePacket} that contains
 * arbitrary entries (including "fake" tab-slot entries that don't correspond to
 * a real {@link ServerPlayer}).
 *
 * Verified against the merged NeoForge 21.1.228 jar: the packet only exposes two
 * public constructors, both of which derive entries from real ServerPlayers:
 *   - {@code (EnumSet<Action>, Collection<ServerPlayer>)}
 *   - {@code (Action, ServerPlayer)}
 * There is intentionally no {@code (EnumSet, List<Entry>)} constructor we could
 * use, so we construct an empty packet and replace its {@code entries} field via
 * reflection. The field is non-static and instance-final, which the JVM permits
 * via {@code setAccessible(true) + Field.set} on Java 17+ (Minecraft's runtime
 * module is open to ours).
 *
 * If a future MC version renames {@code entries}, the static initializer logs
 * the failure once and the custom-tab feature degrades gracefully (entries
 * stay empty — clients won't show the fake slots, no crash).
 */
final class PacketBuilder {

    private static final Field ENTRIES_FIELD;

    static {
        Field f = null;
        try {
            f = ClientboundPlayerInfoUpdatePacket.class.getDeclaredField("entries");
            f.setAccessible(true);
        } catch (NoSuchFieldException ex) {
            SkullMod.LOGGER.error(
                    "Reflective access to ClientboundPlayerInfoUpdatePacket.entries failed; "
                            + "custom tab slots will be disabled.", ex);
        }
        ENTRIES_FIELD = f;
    }

    static ClientboundPlayerInfoUpdatePacket build(
            EnumSet<ClientboundPlayerInfoUpdatePacket.Action> actions,
            List<ClientboundPlayerInfoUpdatePacket.Entry> entries) {
        // Always use the (EnumSet, Collection<ServerPlayer>) constructor with
        // an empty player list — produces a packet whose `entries` is empty.
        ClientboundPlayerInfoUpdatePacket pkt =
                new ClientboundPlayerInfoUpdatePacket(actions, Collections.<ServerPlayer>emptyList());
        if (ENTRIES_FIELD != null) {
            try {
                ENTRIES_FIELD.set(pkt, entries);
            } catch (IllegalAccessException ex) {
                SkullMod.LOGGER.warn(
                        "Failed to inject custom tab-slot entries: {}", ex.getMessage());
            }
        }
        return pkt;
    }

    private PacketBuilder() {}
}
