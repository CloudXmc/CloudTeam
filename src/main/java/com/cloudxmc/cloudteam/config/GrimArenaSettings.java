package com.cloudxmc.cloudteam.config;
import org.bukkit.plugin.java.JavaPlugin;
/** 内置引擎总开关；作用范围固定为正式比赛存活选手，不能扩大到普通生存。 */
public record GrimArenaSettings(boolean enabled) {
    public static GrimArenaSettings load(JavaPlugin plugin) {
        return new GrimArenaSettings(ConfigDefaults.load(plugin, "config/competition-grim.yml").getBoolean("enabled", true));
    }
}
