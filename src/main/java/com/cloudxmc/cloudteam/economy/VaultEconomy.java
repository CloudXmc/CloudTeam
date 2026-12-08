package com.cloudxmc.cloudteam.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

public final class VaultEconomy implements TeamEconomy {

    private final Economy economy;

    private VaultEconomy(Economy economy) {
        this.economy = economy;
    }

    public static TeamEconomy hook() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return new UnavailableEconomy();
        }
        try {
            RegisteredServiceProvider<Economy> registration =
                    Bukkit.getServicesManager().getRegistration(Economy.class);
            if (registration == null || registration.getProvider() == null) {
                return new UnavailableEconomy();
            }
            return new VaultEconomy(registration.getProvider());
        } catch (LinkageError error) {
            return new UnavailableEconomy();
        }
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String providerName() {
        return economy.getName();
    }

    @Override
    public double balance(OfflinePlayer player) {
        try {
            return economy.getBalance(player);
        } catch (RuntimeException exception) {
            return -1.0D;
        }
    }

    @Override
    public WithdrawResult withdraw(OfflinePlayer player, double amount) {
        if (amount <= 0.0D) return new WithdrawResult(WithdrawResult.Status.SUCCESS, balance(player));
        try {
            double current = economy.getBalance(player);
            if (current < amount) {
                return new WithdrawResult(WithdrawResult.Status.INSUFFICIENT_FUNDS, current);
            }
            EconomyResponse response = economy.withdrawPlayer(player, amount);
            if (response.transactionSuccess()) {
                return new WithdrawResult(WithdrawResult.Status.SUCCESS, response.balance);
            }
            return new WithdrawResult(WithdrawResult.Status.FAILED, response.balance);
        } catch (RuntimeException exception) {
            return new WithdrawResult(WithdrawResult.Status.FAILED, balance(player));
        }
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        if (amount <= 0.0D) return true;
        try {
            return economy.depositPlayer(player, amount).transactionSuccess();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public static final class UnavailableEconomy implements TeamEconomy {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public String providerName() {
            return "Unavailable";
        }

        @Override
        public double balance(OfflinePlayer player) {
            return -1.0D;
        }

        @Override
        public WithdrawResult withdraw(OfflinePlayer player, double amount) {
            return new WithdrawResult(WithdrawResult.Status.UNAVAILABLE, -1.0D);
        }

        @Override
        public boolean deposit(OfflinePlayer player, double amount) {
            return false;
        }
    }
}
