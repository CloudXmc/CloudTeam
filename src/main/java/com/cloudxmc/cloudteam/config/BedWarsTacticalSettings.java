package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

/** 本局战术道具配置快照，比赛回调不访问YAML或磁盘。 */
public record BedWarsTacticalSettings(int bridgeDistance, int bridgeFlights, int bridgeCooldown,
                                      int platformSeconds, int platformCooldown, int trackerCooldown,
                                      int generatedBlockLimit) {
    public static BedWarsTacticalSettings load(JavaPlugin plugin) {
        return parse(ConfigDefaults.load(plugin, "config/比赛道具.yml"));
    }
    public static BedWarsTacticalSettings parse(ConfigurationSection y) {
        return new BedWarsTacticalSettings(Math.clamp(y.getInt("bridge-egg.distance",32),8,64),
                Math.clamp(y.getInt("bridge-egg.max-flights",16),1,40),
                Math.clamp(y.getInt("bridge-egg.cooldown-seconds",3),1,30),
                Math.clamp(y.getInt("rescue-platform.lifetime-seconds",10),3,30),
                Math.clamp(y.getInt("rescue-platform.cooldown-seconds",8),1,60),
                Math.clamp(y.getInt("tracking-compass.cooldown-seconds",3),1,30),
                Math.clamp(y.getInt("generated-block-limit",8192),256,32768));
    }
}
