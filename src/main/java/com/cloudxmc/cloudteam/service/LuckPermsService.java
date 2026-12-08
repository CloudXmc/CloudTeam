package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.CheckinSettings;
import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class LuckPermsService {

    private final CheckinSettings settings;
    private volatile boolean initialized;
    private Object userManager;
    private Method getUserMethod;
    private Method getPrimaryGroupMethod;

    public LuckPermsService(CheckinSettings settings) {
        this.settings = settings;
    }

    public String primaryGroup(UUID playerUuid) {
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null) {
            return settings.defaultGroup();
        }
        initialize();
        if (userManager == null || getUserMethod == null || getPrimaryGroupMethod == null) {
            return settings.defaultGroup();
        }
        try {
            Object user = getUserMethod.invoke(userManager, playerUuid);
            if (user instanceof CompletableFuture<?> future) {
                user = future.join();
            }
            if (user == null) return settings.defaultGroup();
            Object group = getPrimaryGroupMethod.invoke(user);
            return group instanceof String text && !text.isBlank()
                    ? text
                    : settings.defaultGroup();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return settings.defaultGroup();
        }
    }

    public double multiplier(String group) {
        if (settings.svipGroup().equalsIgnoreCase(group)) return settings.svipMultiplier();
        if (settings.vipGroup().equalsIgnoreCase(group)) return settings.vipMultiplier();
        return 1.0D;
    }

    private void initialize() {
        if (initialized) return;
        synchronized (this) {
            if (initialized) return;
            initialized = true;
            try {
                Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
                Class<?> luckPermsClass = Class.forName("net.luckperms.api.LuckPerms");
                Class<?> userManagerClass = Class.forName("net.luckperms.api.model.user.UserManager");
                Class<?> userClass = Class.forName("net.luckperms.api.model.user.User");
                Object luckPerms = provider.getMethod("get").invoke(null);
                userManager = luckPermsClass.getMethod("getUserManager").invoke(luckPerms);
                getUserMethod = userManagerClass.getMethod("getUser", UUID.class);
                getPrimaryGroupMethod = userClass.getMethod("getPrimaryGroup");
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                userManager = null;
                getUserMethod = null;
                getPrimaryGroupMethod = null;
            }
        }
    }
}
