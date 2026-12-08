package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

/** 赛后庆祝规则快照；不改变现有比赛配置公开构造器。 */
public record CompetitionCelebrationSettings(int seconds,boolean fireworks) {
    public static CompetitionCelebrationSettings load(JavaPlugin plugin){
        return parse(ConfigDefaults.load(plugin,"config/team-competition.yml"));
    }
    public static CompetitionCelebrationSettings parse(ConfigurationSection y){
        return new CompetitionCelebrationSettings(Math.clamp(y.getInt("finish-celebration.seconds",10),0,60),
                y.getBoolean("finish-celebration.fireworks",true));
    }
}
