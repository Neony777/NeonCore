package com.skullmod.data;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

public class SkullData {

    private final UUID playerUuid;
    private final long gainedAtEpoch;
    private final long expiryEpoch; // -1 = never
    private final int killCount;
    private final UUID lastVictimUuid;

    public SkullData(UUID playerUuid, long gainedAtEpoch, long expiryEpoch,
                     int killCount, UUID lastVictimUuid) {
        this.playerUuid = playerUuid;
        this.gainedAtEpoch = gainedAtEpoch;
        this.expiryEpoch = expiryEpoch;
        this.killCount = killCount;
        this.lastVictimUuid = lastVictimUuid;
    }

    public UUID getPlayerUuid() { return playerUuid; }
    public long getGainedAtEpoch() { return gainedAtEpoch; }
    public long getExpiryEpoch() { return expiryEpoch; }
    public int getKillCount() { return killCount; }
    public UUID getLastVictimUuid() { return lastVictimUuid; }

    public boolean isExpired(long nowEpoch) {
        return expiryEpoch > 0 && nowEpoch >= expiryEpoch;
    }

    public long getRemainingSeconds(long nowEpoch) {
        if (expiryEpoch <= 0) return -1;
        return Math.max(0, expiryEpoch - nowEpoch);
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("uuid", playerUuid);
        tag.putLong("gainedAt", gainedAtEpoch);
        tag.putLong("expiry", expiryEpoch);
        tag.putInt("killCount", killCount);
        if (lastVictimUuid != null) {
            tag.putUUID("lastVictim", lastVictimUuid);
        }
        return tag;
    }

    public static SkullData fromNbt(CompoundTag tag) {
        UUID uuid = tag.getUUID("uuid");
        long gainedAt = tag.getLong("gainedAt");
        long expiry = tag.getLong("expiry");
        int killCount = tag.getInt("killCount");
        UUID lastVictim = tag.hasUUID("lastVictim") ? tag.getUUID("lastVictim") : null;
        return new SkullData(uuid, gainedAt, expiry, killCount, lastVictim);
    }
}
