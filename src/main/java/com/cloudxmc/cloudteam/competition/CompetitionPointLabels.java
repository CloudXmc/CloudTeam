package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.config.MessageService;
import java.util.Map;
import java.util.Set;

/** 管理提示的中文显示标签，命令和落盘ID保持英文；只读取消息快照。 */
final class CompetitionPointLabels {
    private CompetitionPointLabels(){ }
    static String selection(MessageService messages,String key){
        if(Set.of("a","b","inner-a","inner-b","wait","spectator").contains(key))
            return messages.plain("competition.points."+key,Map.of());
        var legacy=java.util.regex.Pattern.compile("(red|blue)([1-9]|10)").matcher(key);
        if(legacy.matches())return messages.plain("competition.points.legacy-spawn",Map.of(
                "side",messages.plain("bedwars.sides."+legacy.group(1),Map.of()),"id",legacy.group(2)));
        return messages.plain("competition.points.unknown",Map.of());
    }
    static String saved(MessageService messages,String kind,String type,String id){
        String label=BedWarsSide.from(type)!=null?messages.plain("bedwars.sides."+type,Map.of())
                :Set.of("diamond","emerald").contains(type)?messages.plain("bedwars.generator-types."+type,Map.of())
                :messages.plain("competition.points.unknown",Map.of());
        String key=Set.of("bed","spawn","shop","upgrades","generator").contains(kind)?kind:"unknown";
        return messages.plain("competition.points."+key,Map.of("side",label,"id",id));
    }
}
