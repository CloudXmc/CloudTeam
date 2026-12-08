package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;

import java.util.List;
import java.util.Map;

/** 比赛参与规则迁移；只处理配置快照，写入和备份统一交给 ConfigDefaults。 */
public final class CompetitionParticipationMigration {
    private CompetitionParticipationMigration() { }

    public static void migrate(YamlConfiguration current, YamlConfiguration defaults,
                               String resource, List<String> changes) {
        if (resource.equals("config/team-competition.yml")
                && current.getInt("daily-limit.rule-version", 0) < 1) {
            // 本次明确改为不限次数；版本标记确保以后重载不会覆盖服主重新设置的上限。
            for (String key : List.of("daily-limit.player-matches", "daily-limit.team-matches",
                    "daily-limit.rule-version")) {
                current.set(key, key.endsWith("rule-version") ? 1 : 0);
                current.setComments(key, defaults.getComments(key));
                changes.add(key + "（每日比赛不限次数）");
            }
        }
        if (!resource.equals("menus/团队比赛.yml") && !resource.equals("menus/团队任务分类.yml")) return;
        Map<String, String> lines = Map.of(
                "<gray>队长报名后，成员手动点击队内邀请加入</gray>", "<gray>任意队员均可报名，其他成员手动参加</gray>",
                "<gray>队长先报名并前往准备大厅</gray>", "<gray>队长或队员均可报名并前往准备大厅</gray>",
                "<gray>全服邀请其他团队，队内邀请参赛成员</gray>", "<gray>全服发布邀请，其他玩家点击参加</gray>",
                "<gray>队长约战，在线成员一起参赛</gray>", "<gray>任意队员均可发起，在线成员手动参赛</gray>",
                "<gray>红蓝对抗 · 单局淘汰</gray>", "<gray>守护床位 · 收集资源 · 拆床决战</gray>",
                "<gradient:#FFD180:#FF8A80>➥ 队长点击查看团队比赛</gradient>", "<gradient:#FFD180:#FF8A80>➥ 点击查看团队比赛</gradient>");
        for (String key : List.of("items.summary.lore", "items.join.lore", "items.competition.lore")) {
            List<String> old = current.getStringList(key);
            List<String> updated = old.stream().map(line -> lines.getOrDefault(line, line)).toList();
            if (!old.equals(updated)) {
                current.set(key, updated);
                changes.add(key + "（允许队员报名）");
            }
        }
    }
}
