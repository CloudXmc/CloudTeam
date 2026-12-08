package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

/** 火球击退配置快照；比赛回调不读取磁盘。 */
public record BedWarsFireballSettings(double radius, double horizontal, double vertical) {
    public static BedWarsFireballSettings load(JavaPlugin plugin) {
        return parse(ConfigDefaults.load(plugin, "config/比赛道具.yml"));
    }
    public static BedWarsFireballSettings parse(ConfigurationSection y) {
        return new BedWarsFireballSettings(value(y,"radius",4,1,8),
                value(y,"horizontal",1.5,0,3),value(y,"vertical",1,0,2));
    }
    private static double value(ConfigurationSection y,String key,double fallback,double min,double max) {
        double value=y.getDouble("fireball-knockback."+key,fallback);
        return Double.isFinite(value)?Math.clamp(value,min,max):fallback;
    }
}
