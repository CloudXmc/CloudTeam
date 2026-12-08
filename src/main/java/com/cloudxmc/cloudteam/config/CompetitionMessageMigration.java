package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import java.util.List;
import java.util.Map;

/** 仅替换已发布的旧默认消息；服主自定义文本保持不变，由ConfigDefaults统一备份。 */
final class CompetitionMessageMigration {
    private static final Map<String,String> LEGACY=Map.ofEntries(
            Map.entry("competition.draw","<aqua>本场比赛平局，正在返回原位置。</aqua>"),
            Map.entry("competition.bedwars.celebration","<gold>赛后庆祝</gold><dark_gray> · </dark_gray><gray>{seconds} 秒后返回主城。</gray>"),
            Map.entry("competition.bedwars.lobby-full","<yellow>报名已满：最多8队，且不能超过已设置的基地数。</yellow>"),
            Map.entry("competition.bedwars.roster-full","<yellow>本队参赛已满，最多5人（含队长）。</yellow>"),
            Map.entry("competition.bedwars.setup-incomplete","<yellow>赛场配置不完整：至少2队，并设置床、出生点、商店、强化和资源点。</yellow>"),
            Map.entry("competition.bedwars.villager-blocked","<yellow>比赛期间不能使用赛场外的交易村民。</yellow>"));
    private CompetitionMessageMigration(){ }
    static void migrate(YamlConfiguration current,YamlConfiguration defaults,List<String> changed){
        LEGACY.forEach((key,old)->{
            String replacement=defaults.getString(key);
            if(replacement!=null&&!replacement.equals(old)&&old.equals(current.getString(key))){
                current.set(key,replacement);current.setComments(key,defaults.getComments(key));
                changed.add(key+"（同步当前比赛规则）");
            }
        });
    }
}
