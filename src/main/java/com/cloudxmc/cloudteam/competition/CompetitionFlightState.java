package com.cloudxmc.cloudteam.competition;

import org.bukkit.entity.Player;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;

/** 标准Bukkit临时状态桥，供飞行插件跨CloudTeam热重载类加载器读取；仅Player Entity调用。 */
public final class CompetitionFlightState {
    public static final String KEY="cloudteam-competition-flight";
    private CompetitionFlightState(){ }
    public static void participant(Player player,Plugin owner){set(player,owner,"participant");}
    public static void spectator(Player player,Plugin owner){set(player,owner,"spectator");}
    private static void set(Player player,Plugin owner,String mode){
        clear(player,owner);player.setMetadata(KEY,new FixedMetadataValue(owner,mode));
    }
    public static void clear(Player player,Plugin owner){
        // 同时清掉旧类加载器遗留的本插件值，避免玩家长时间持有旧插件引用。
        for(var value:player.getMetadata(KEY)){
            Plugin plugin=value.getOwningPlugin();
            if(plugin!=null&&(plugin==owner||plugin.getName().equals(owner.getName())))player.removeMetadata(KEY,plugin);
        }
    }
}
