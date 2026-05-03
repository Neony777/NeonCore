package com.skullmod.manager;

import com.skullmod.storage.ModStorage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Built-in economy. Persists per-player balances via ModStorage.
 *
 * The system intentionally has no hard external dependency. If a future
 * common economy mod API emerges for NeoForge 1.21.x, this is the
 * single place to wire it in.
 */
public class EconomyManager {

    private final MinecraftServer server;
    private final ModStorage storage;

    public EconomyManager(MinecraftServer server, ModStorage storage) {
        this.server = server;
        this.storage = storage;
    }

    public double getBalance(UUID uuid) {
        return storage.getBalances().getOrDefault(uuid, 0.0);
    }

    public double getBalance(ServerPlayer player) {
        return getBalance(player.getUUID());
    }

    public void setBalance(UUID uuid, double amount) {
        if (amount < 0) amount = 0;
        storage.getBalances().put(uuid, amount);
        storage.save();
    }

    public boolean has(ServerPlayer player, double amount) {
        return getBalance(player) >= amount;
    }

    public void deposit(ServerPlayer player, double amount) {
        depositRaw(player.getUUID(), amount);
    }

    public void depositRaw(UUID uuid, double amount) {
        if (amount <= 0) return;
        double current = getBalance(uuid);
        storage.getBalances().put(uuid, current + amount);
        storage.save();
    }

    public void withdraw(ServerPlayer player, double amount) {
        withdrawRaw(player.getUUID(), amount);
    }

    public void withdrawRaw(UUID uuid, double amount) {
        if (amount <= 0) return;
        double current = getBalance(uuid);
        double newBalance = Math.max(0, current - amount);
        storage.getBalances().put(uuid, newBalance);
        storage.save();
    }

    public boolean transfer(ServerPlayer from, ServerPlayer to, double amount) {
        return transferRaw(from.getUUID(), to.getUUID(), amount);
    }

    public boolean transferRaw(UUID fromUuid, UUID toUuid, double amount) {
        if (amount <= 0) return false;
        if (getBalance(fromUuid) < amount) return false;
        withdrawRaw(fromUuid, amount);
        depositRaw(toUuid, amount);
        return true;
    }
}
