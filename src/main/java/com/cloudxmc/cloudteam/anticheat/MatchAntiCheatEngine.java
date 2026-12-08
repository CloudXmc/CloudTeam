package com.cloudxmc.cloudteam.anticheat;

import org.bukkit.plugin.java.JavaPlugin;
import java.util.UUID;
import java.util.function.Predicate;

/** 内置源码模块与宿主之间只传递UUID状态，不暴露Grim实现或网络对象。 */
public interface MatchAntiCheatEngine extends AutoCloseable {
    void load(JavaPlugin host, Predicate<UUID> active, boolean folia);
    void start();
    boolean tracks(UUID id);
    @Override void close();
}
