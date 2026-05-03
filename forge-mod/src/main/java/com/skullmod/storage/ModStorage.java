package com.skullmod.storage;

import com.skullmod.SkullMod;
import com.skullmod.data.DimPos;
import com.skullmod.data.SignData;
import com.skullmod.data.SkullData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persists skull, balance, sign, kill, death, username, and playtime data
 * to a single NBT file in the world's serverconfig folder.
 *
 * File: world/serverconfig/skullmod_data.dat
 */
public class ModStorage {

    private static final String FILE_NAME = "skullmod_data.dat";

    private final File dataFile;
    private final Map<UUID, SkullData> skulls = new HashMap<>();
    private final Map<UUID, Double> balances = new HashMap<>();
    private final Map<DimPos, SignData> signs = new ConcurrentHashMap<>();
    /** Per-player PvP kill count (only counts deaths caused by another player). */
    private final Map<UUID, Integer> kills = new ConcurrentHashMap<>();
    /** Per-player total death count (any cause). */
    private final Map<UUID, Integer> deaths = new ConcurrentHashMap<>();
    /**
     * Last seen username for every UUID we have ever observed. Used so that
     * leaderboards (top money / top deaths) can render offline players by
     * their human-readable name instead of a raw UUID.
     */
    private final Map<UUID, String> nameByUuid = new ConcurrentHashMap<>();
    /** Total accumulated online time per player, in milliseconds. */
    private final Map<UUID, Long> playTimeMillis = new ConcurrentHashMap<>();
    /** Per-player remaining lives count. */
    private final Map<UUID, Integer> lives = new ConcurrentHashMap<>();
    /**
     * In-flight [Pay] sign press animations that have not yet been restored.
     * Persisted so a /stop during the press window can recover the original
     * sign block on the next server start. Keyed by sign DimPos.
     */
    private final Map<DimPos, PendingSignPressEntry> pendingSignPresses = new ConcurrentHashMap<>();
    /** Snapshot of a sign that was temporarily replaced with a pressed button. */
    public record PendingSignPressEntry(CompoundTag signStateNbt, CompoundTag signBlockEntityNbt) {}
    /** Epoch-millis timestamp at which the player's lives-ban expires (0 = not banned). */
    private final Map<UUID, Long> banUntilMillis = new ConcurrentHashMap<>();
    /** UTC date string ("yyyy-MM-dd") for which the daily activity cap was last counted. */
    private final Map<UUID, String> dailyActivityDate = new ConcurrentHashMap<>();
    /** Accumulated activity earnings for the current UTC day, per player. */
    private final Map<UUID, Double> dailyActivityEarned = new ConcurrentHashMap<>();

    public ModStorage(MinecraftServer server) {
        Path serverConfig = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig");
        serverConfig.toFile().mkdirs();
        this.dataFile = serverConfig.resolve(FILE_NAME).toFile();
    }

    public synchronized void load() {
        if (!dataFile.exists()) return;
        try {
            CompoundTag root = NbtIo.readCompressed(dataFile.toPath(), NbtAccounter.unlimitedHeap());

            ListTag skullList = root.getList("skulls", Tag.TAG_COMPOUND);
            for (int i = 0; i < skullList.size(); i++) {
                CompoundTag t = skullList.getCompound(i);
                SkullData data = SkullData.fromNbt(t);
                skulls.put(data.getPlayerUuid(), data);
            }

            ListTag balList = root.getList("balances", Tag.TAG_COMPOUND);
            for (int i = 0; i < balList.size(); i++) {
                CompoundTag t = balList.getCompound(i);
                balances.put(t.getUUID("uuid"), t.getDouble("amount"));
            }

            ListTag signList = root.getList("signs", Tag.TAG_COMPOUND);
            for (int i = 0; i < signList.size(); i++) {
                try {
                    CompoundTag t = signList.getCompound(i);
                    SignData s = SignData.fromNbt(t);
                    signs.put(s.getPos(), s);
                } catch (Exception ex) {
                    SkullMod.LOGGER.warn("Skipping bad sign entry in storage: {}", ex.getMessage());
                }
            }

            ListTag killList = root.getList("kills", Tag.TAG_COMPOUND);
            for (int i = 0; i < killList.size(); i++) {
                CompoundTag t = killList.getCompound(i);
                kills.put(t.getUUID("uuid"), t.getInt("count"));
            }
            ListTag deathList = root.getList("deaths", Tag.TAG_COMPOUND);
            for (int i = 0; i < deathList.size(); i++) {
                CompoundTag t = deathList.getCompound(i);
                deaths.put(t.getUUID("uuid"), t.getInt("count"));
            }

            // names + playtime are optional (older save files won't have them).
            ListTag nameList = root.getList("names", Tag.TAG_COMPOUND);
            for (int i = 0; i < nameList.size(); i++) {
                CompoundTag t = nameList.getCompound(i);
                nameByUuid.put(t.getUUID("uuid"), t.getString("name"));
            }
            ListTag ptList = root.getList("playtime", Tag.TAG_COMPOUND);
            for (int i = 0; i < ptList.size(); i++) {
                CompoundTag t = ptList.getCompound(i);
                playTimeMillis.put(t.getUUID("uuid"), t.getLong("ms"));
            }

            // lives + bans are optional (older save files won't have them).
            ListTag livesList = root.getList("lives", Tag.TAG_COMPOUND);
            for (int i = 0; i < livesList.size(); i++) {
                CompoundTag t = livesList.getCompound(i);
                lives.put(t.getUUID("uuid"), t.getInt("count"));
            }
            ListTag banList = root.getList("bans", Tag.TAG_COMPOUND);
            for (int i = 0; i < banList.size(); i++) {
                CompoundTag t = banList.getCompound(i);
                banUntilMillis.put(t.getUUID("uuid"), t.getLong("until"));
            }

            // Pending [Pay] sign press-animation restores (optional — absent in older saves).
            ListTag pspList = root.getList("pendingSignPress", Tag.TAG_COMPOUND);
            for (int i = 0; i < pspList.size(); i++) {
                try {
                    CompoundTag t = pspList.getCompound(i);
                    DimPos dp = DimPos.fromNbt(t.getCompound("pos"));
                    CompoundTag bs = t.getCompound("blockState");
                    CompoundTag be = t.getCompound("blockEntity");
                    pendingSignPresses.put(dp, new PendingSignPressEntry(bs, be));
                } catch (Exception ex) {
                    SkullMod.LOGGER.warn("Skipping bad pending sign-press entry: {}", ex.getMessage());
                }
            }

            // Daily activity cap tracking (optional — absent in older saves).
            ListTag dalList = root.getList("dailyActivity", Tag.TAG_COMPOUND);
            for (int i = 0; i < dalList.size(); i++) {
                CompoundTag t = dalList.getCompound(i);
                UUID id = t.getUUID("uuid");
                dailyActivityDate.put(id, t.getString("date"));
                dailyActivityEarned.put(id, t.getDouble("earned"));
            }
        } catch (IOException e) {
            SkullMod.LOGGER.error("Failed to load SkullMod data", e);
        }
    }

    public synchronized void save() {
        try {
            CompoundTag root = new CompoundTag();

            ListTag skullList = new ListTag();
            for (SkullData data : skulls.values()) {
                skullList.add(data.toNbt());
            }
            root.put("skulls", skullList);

            ListTag balList = new ListTag();
            for (Map.Entry<UUID, Double> entry : balances.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", entry.getKey());
                t.putDouble("amount", entry.getValue());
                balList.add(t);
            }
            root.put("balances", balList);

            ListTag signList = new ListTag();
            for (SignData sd : signs.values()) {
                signList.add(sd.toNbt());
            }
            root.put("signs", signList);

            ListTag killList = new ListTag();
            for (Map.Entry<UUID, Integer> e : kills.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putInt("count", e.getValue());
                killList.add(t);
            }
            root.put("kills", killList);

            ListTag deathList = new ListTag();
            for (Map.Entry<UUID, Integer> e : deaths.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putInt("count", e.getValue());
                deathList.add(t);
            }
            root.put("deaths", deathList);

            ListTag nameList = new ListTag();
            for (Map.Entry<UUID, String> e : nameByUuid.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putString("name", e.getValue() == null ? "" : e.getValue());
                nameList.add(t);
            }
            root.put("names", nameList);

            ListTag ptList = new ListTag();
            for (Map.Entry<UUID, Long> e : playTimeMillis.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putLong("ms", e.getValue());
                ptList.add(t);
            }
            root.put("playtime", ptList);

            ListTag livesList = new ListTag();
            for (Map.Entry<UUID, Integer> e : lives.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putInt("count", e.getValue());
                livesList.add(t);
            }
            root.put("lives", livesList);

            ListTag banList = new ListTag();
            for (Map.Entry<UUID, Long> e : banUntilMillis.entrySet()) {
                if (e.getValue() > 0) {
                    CompoundTag t = new CompoundTag();
                    t.putUUID("uuid", e.getKey());
                    t.putLong("until", e.getValue());
                    banList.add(t);
                }
            }
            root.put("bans", banList);

            ListTag dalList = new ListTag();
            for (Map.Entry<UUID, String> e : dailyActivityDate.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("uuid", e.getKey());
                t.putString("date", e.getValue() == null ? "" : e.getValue());
                t.putDouble("earned",
                        dailyActivityEarned.getOrDefault(e.getKey(), 0.0));
                dalList.add(t);
            }
            root.put("dailyActivity", dalList);

            ListTag pspList = new ListTag();
            for (Map.Entry<DimPos, PendingSignPressEntry> e : pendingSignPresses.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.put("pos", e.getKey().toNbt());
                t.put("blockState", e.getValue().signStateNbt());
                t.put("blockEntity", e.getValue().signBlockEntityNbt());
                pspList.add(t);
            }
            root.put("pendingSignPress", pspList);

            NbtIo.writeCompressed(root, dataFile.toPath());
        } catch (IOException e) {
            SkullMod.LOGGER.error("Failed to save SkullMod data", e);
        }
    }

    /** Record an in-flight [Pay] sign press so it can be recovered after a /stop. */
    public synchronized void putPendingSignPress(DimPos pos, CompoundTag signStateNbt,
                                                  CompoundTag signBlockEntityNbt) {
        pendingSignPresses.put(pos, new PendingSignPressEntry(signStateNbt, signBlockEntityNbt));
        save();
    }

    /** Forget an in-flight [Pay] sign press once it has been restored. */
    public synchronized void removePendingSignPress(DimPos pos) {
        if (pendingSignPresses.remove(pos) != null) save();
    }

    /** Take and clear all persisted in-flight sign-press restores (called on first tick). */
    public synchronized Map<DimPos, PendingSignPressEntry> drainPendingSignPresses() {
        if (pendingSignPresses.isEmpty()) return java.util.Collections.emptyMap();
        Map<DimPos, PendingSignPressEntry> snapshot = new HashMap<>(pendingSignPresses);
        pendingSignPresses.clear();
        save();
        return snapshot;
    }

    public Map<UUID, SkullData> getSkulls() { return skulls; }
    public Map<UUID, Double> getBalances() { return balances; }
    public Map<DimPos, SignData> getSigns() { return signs; }
    public int getSkullCount() { return skulls.size(); }
    public int getBalanceCount() { return balances.size(); }
    public int getSignCount() { return signs.size(); }

    public int getKills(UUID uuid)  { return kills.getOrDefault(uuid, 0); }
    public int getDeaths(UUID uuid) { return deaths.getOrDefault(uuid, 0); }
    public synchronized void incrementKills(UUID uuid)  { kills.merge(uuid, 1, Integer::sum); }
    public synchronized void incrementDeaths(UUID uuid) { deaths.merge(uuid, 1, Integer::sum); }

    /** Cache the last seen username for a UUID. Called on every player login. */
    public void recordName(UUID uuid, String name) {
        if (uuid == null || name == null || name.isEmpty()) return;
        nameByUuid.put(uuid, name);
    }

    /** Best-effort display name for offline-friendly leaderboards. */
    public String getName(UUID uuid) {
        if (uuid == null) return "?";
        String n = nameByUuid.get(uuid);
        if (n != null && !n.isEmpty()) return n;
        // Fall back to first 8 chars of UUID so the row still renders.
        return uuid.toString().substring(0, 8);
    }

    /**
     * Reverse lookup: find a player's UUID by their cached username,
     * case-insensitively. Returns null if no such name has been seen.
     */
    public UUID findUuidByName(String name) {
        if (name == null || name.isEmpty()) return null;
        for (Map.Entry<UUID, String> e : nameByUuid.entrySet()) {
            if (name.equalsIgnoreCase(e.getValue())) return e.getKey();
        }
        return null;
    }

    public long getPlayTimeMillis(UUID uuid) { return playTimeMillis.getOrDefault(uuid, 0L); }

    /** Add elapsed online time to a player's lifetime playtime counter. */
    public synchronized void addPlayTime(UUID uuid, long ms) {
        if (uuid == null || ms <= 0) return;
        playTimeMillis.merge(uuid, ms, Long::sum);
    }

    // =====================================================================
    //  Leaderboard helpers — used by /baltop, /killstop, /deathstop and the
    //  multi-column tab list.
    // =====================================================================

    /** Top-N (uuid, balance) pairs, descending. Skips zero balances. */
    public List<Map.Entry<UUID, Double>> topBalances(int n) {
        List<Map.Entry<UUID, Double>> list = new ArrayList<>(balances.entrySet());
        list.removeIf(e -> e.getValue() == null || e.getValue() <= 0.0);
        list.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());
        if (list.size() > n) list = new ArrayList<>(list.subList(0, n));
        return list;
    }

    /** Top-N (uuid, kills) pairs, descending. Skips zero counts. */
    public List<Map.Entry<UUID, Integer>> topKills(int n) {
        List<Map.Entry<UUID, Integer>> list = new ArrayList<>(kills.entrySet());
        list.removeIf(e -> e.getValue() == null || e.getValue() <= 0);
        list.sort(Map.Entry.<UUID, Integer>comparingByValue().reversed());
        if (list.size() > n) list = new ArrayList<>(list.subList(0, n));
        return list;
    }

    /** Top-N (uuid, deaths) pairs, descending. Skips zero counts. */
    public List<Map.Entry<UUID, Integer>> topDeaths(int n) {
        List<Map.Entry<UUID, Integer>> list = new ArrayList<>(deaths.entrySet());
        list.removeIf(e -> e.getValue() == null || e.getValue() <= 0);
        list.sort(Map.Entry.<UUID, Integer>comparingByValue().reversed());
        if (list.size() > n) list = new ArrayList<>(list.subList(0, n));
        return list;
    }

    // =====================================================================
    //  Lives & ban helpers
    // =====================================================================

    /** Returns the player's current life count, or -1 if never initialised. */
    public int getLives(UUID uuid) {
        Integer v = lives.get(uuid);
        return v != null ? v : -1;
    }

    public synchronized void setLives(UUID uuid, int count) {
        lives.put(uuid, Math.max(0, count));
    }

    /** Epoch-millis until which the player is banned; 0 means not banned. */
    public long getBanUntilMillis(UUID uuid) {
        return banUntilMillis.getOrDefault(uuid, 0L);
    }

    public synchronized void setBanUntilMillis(UUID uuid, long millis) {
        banUntilMillis.put(uuid, millis);
    }

    public synchronized void clearBan(UUID uuid) {
        banUntilMillis.put(uuid, 0L);
    }

    // =====================================================================
    //  Daily activity cap helpers
    // =====================================================================

    /**
     * Returns the UTC date string ("yyyy-MM-dd") for the last recorded daily
     * activity period, or an empty string if no record exists.
     */
    public String getDailyActivityDate(UUID uuid) {
        return dailyActivityDate.getOrDefault(uuid, "");
    }

    /** Returns the accumulated activity earnings for the stored daily period. */
    public double getDailyActivityEarned(UUID uuid) {
        return dailyActivityEarned.getOrDefault(uuid, 0.0);
    }

    /** Update (or initialise) the daily activity record for a player. */
    public synchronized void setDailyActivity(UUID uuid, String date, double earned) {
        dailyActivityDate.put(uuid, date);
        dailyActivityEarned.put(uuid, earned);
    }

}
