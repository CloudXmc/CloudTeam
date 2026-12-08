package com.cloudxmc.cloudteam.economy;

import org.bukkit.OfflinePlayer;

public interface TeamEconomy {

    boolean available();

    String providerName();

    double balance(OfflinePlayer player);

    WithdrawResult withdraw(OfflinePlayer player, double amount);

    boolean deposit(OfflinePlayer player, double amount);

    record WithdrawResult(Status status, double balance) {
        public enum Status {
            SUCCESS,
            INSUFFICIENT_FUNDS,
            UNAVAILABLE,
            FAILED
        }

        public boolean success() {
            return status == Status.SUCCESS;
        }
    }
}
