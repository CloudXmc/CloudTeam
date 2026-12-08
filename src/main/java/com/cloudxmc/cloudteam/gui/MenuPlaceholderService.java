package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.ProfessionSettings;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionProgress;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.service.TeamService;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;

public final class MenuPlaceholderService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final NumberFormat NUMBER = NumberFormat.getIntegerInstance(Locale.US);

    private final CreationSettings creationSettings;
    private final CheckinSettings checkinSettings;
    private final TeamService teamService;
    private final ProfessionSettings professionSettings;

    public MenuPlaceholderService(
            CreationSettings creationSettings,
            CheckinSettings checkinSettings,
            TeamService teamService,
            ProfessionSettings professionSettings
    ) {
        this.creationSettings = creationSettings;
        this.checkinSettings = checkinSettings;
        this.teamService = teamService;
        this.professionSettings = professionSettings;
    }

    public String resolve(String raw, MenuContext context) {
        return resolve(raw, context, Map.of());
    }

    public String resolve(String raw, MenuContext context, Map<String, String> localExtra) {
        if (raw == null) return "";
        String result = raw;
        TeamRecord team = context.team();
        PlayerProfile profile = context.profile();
        TeamTier selectedTier = creationSettings.tier(context.selectedCapacity());

        result = replace(result, "player_name", safe(context.playerName()));
        result = replace(result, "player_balance", number(context.playerBalance()));
        result = replace(result, "lp_group", safe(context.lpGroup()));
        result = replace(result, "checkin_bonus", bonusText(context.lpGroup()));
        result = replace(result, "base_team_level_progress",
                number(checkinSettings.defaultProgress()));
        result = replace(result, "actual_team_level_progress",
                number(actualCheckinProgress(context.lpGroup())));
        result = replace(result, "default_team_level_progress",
                number(checkinSettings.defaultProgress()));
        result = replace(result, "vip_team_level_progress",
                number(Math.round(checkinSettings.defaultProgress()
                        * checkinSettings.vipMultiplier())));
        result = replace(result, "svip_team_level_progress",
                number(Math.round(checkinSettings.defaultProgress()
                        * checkinSettings.svipMultiplier())));
        result = replace(result, "default_bonus", "1.00x");
        result = replace(result, "vip_bonus", checkinSettings.vipMultiplier() + "x");
        result = replace(result, "svip_bonus", checkinSettings.svipMultiplier() + "x");
        result = replace(result, "default_group", safe(checkinSettings.defaultGroup()));
        result = replace(result, "vip_group", safe(checkinSettings.vipGroup()));
        result = replace(result, "svip_group", safe(checkinSettings.svipGroup()));
        result = replace(result, "checkin_status", "<yellow>点击下方按钮签到</yellow>");
        result = replace(result, "next_checkin_time", "<gray>每日 00:00 重置</gray>");
        result = replace(result, "default_group_status",
                checkinSettings.defaultGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");
        result = replace(result, "vip_group_status",
                checkinSettings.vipGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");
        result = replace(result, "svip_group_status",
                checkinSettings.svipGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");

        result = replace(result, "selected_capacity",
                context.selectedCapacity() <= 0 ? "-" : String.valueOf(context.selectedCapacity()));
        result = replace(result, "pending_team_name",
                context.teamNameInput() == null
                        ? "<gray>尚未输入</gray>"
                        : context.teamNameInput());
        result = replace(result, "capacity_cost",
                selectedTier == null ? "0" : number(selectedTier.cost()));
        result = replace(result, "three_player_affordable", affordability(context, 3));
        result = replace(result, "four_player_affordable", affordability(context, 4));
        result = replace(result, "five_player_affordable", affordability(context, 5));
        result = replace(result, "three_player_selected", selectedText(context, 3));
        result = replace(result, "four_player_selected", selectedText(context, 4));
        result = replace(result, "five_player_selected", selectedText(context, 5));

        ProfessionProgress detail = context.detailProfession();
        ProfessionType profession = detail == null
                ? (profile == null ? null : profile.profession())
                : detail.profession();
        int professionLevel = detail == null
                ? (profile == null ? 1 : profile.professionLevel())
                : detail.level();
        long professionExperience = detail == null
                ? (profile == null ? 0L : profile.professionExperience())
                : detail.experience();
        long professionRequired = professionSettings.requiredExperience(professionLevel);
        int professionPercent = professionRequired <= 0L
                ? 100
                : (int) Math.min(100L,
                        Math.round(professionExperience * 100.0D / professionRequired));
        result = replace(result, "profession_name",
                profession == null ? "<gray>未选择</gray>" : profession.displayName());
        result = replace(result, "profession_metric",
                profession == null ? "-" : profession.progressionMetric());
        result = replace(result, "profession_level",
                String.valueOf(professionLevel));
        result = replace(result, "profession_experience",
                String.valueOf(professionExperience));
        result = replace(result, "profession_required",
                String.valueOf(professionRequired));
        result = replace(result, "profession_summary",
                profession == null ? "未选择" : profession.displayName());
        result = replace(result, "current_profession",
                profession == null ? "<gray>未选择</gray>" : profession.displayName());
        result = replace(result, "level", String.valueOf(professionLevel));
        result = replace(result, "experience", String.valueOf(professionExperience));
        result = replace(result, "required_experience",
                String.valueOf(professionRequired));
        result = replace(result, "progress_bar", progressBar(professionPercent));
        result = replace(result, "progress_percent",
                String.valueOf(professionPercent));
        result = replace(result, "remaining_experience",
                String.valueOf(Math.max(0L, professionRequired - professionExperience)));
        result = replace(result, "is_primary",
                detail != null && profile != null && profile.profession() == detail.profession()
                        ? "<green>是 · 当前主职业</green>"
                        : "<gray>否 · 已保存的独立进度</gray>");
        result = replace(result, "profession_source",
                profession == null ? "-" : profession.progressionMetric());
        result = replace(result, "experience_per_action",
                profession == null ? "0" : String.valueOf(
                        professionSettings.actionExperience(profession.id())));
        result = replace(result, "daily_cap",
                String.valueOf(professionSettings.dailyExperienceCap()));
        int nextLevel = Math.min(professionSettings.maxLevel(), professionLevel + 1);
        result = replace(result, "next_level", String.valueOf(nextLevel));
        result = replace(result, "next_level_unlock",
                professionLevel >= professionSettings.maxLevel()
                        ? "<green>已达到最高等级</green>"
                        : "<yellow>下一等级职业里程碑</yellow>");
        result = replace(result, "next_level_description",
                professionLevel >= professionSettings.maxLevel()
                        ? "当前职业已满级"
                        : "继续完成有效职业行为，累计经验后自动升级");
        result = replace(result, "milestone_bar",
                levelBar(professionLevel));
        result = replace(result, "unlocked_levels",
                "已解锁 " + professionLevel + " 个等级");
        result = replace(result, "reward_summary",
                profession == null ? "未配置" : rewardSummary(profession));
        result = replace(result, "integration_status",
                profession == ProfessionType.CHEF
                        ? "<green>已接入森罗物语料理事件</green>"
                        : "<gray>使用服务器原版职业行为统计</gray>");

        result = replace(result, "team_name",
                team == null ? "<gray>未加入团队</gray>" : team.name());
        result = replace(result, "team_name_plain",
                team == null ? "未加入团队" : MINI_MESSAGE.stripTags(team.name()));
        result = replace(result, "team_name_bracketed",
                team == null ? "" : "[" + team.name() + "]");
        result = replace(result, "team_level",
                team == null ? "0" : String.valueOf(team.level()));
        result = replace(result, "team_experience",
                team == null ? "0" : String.valueOf(team.experience()));
        long required = teamService.requiredExperience(team);
        result = replace(result, "team_required",
                team == null ? "0" : String.valueOf(required));
        int progressPercent = team == null || required <= 0L ? 100
                : (int) Math.min(100L, Math.round(team.experience() * 100.0D / required));
        result = replace(result, "team_progress_percent",
                String.valueOf(progressPercent));
        result = replace(result, "team_progress_bar",
                progressBar(progressPercent));
        result = replace(result, "team_remaining_experience",
                team == null ? "0" : String.valueOf(Math.max(0L, required - team.experience())));
        result = replace(result, "member_count",
                team == null ? "0" : String.valueOf(team.memberCount()));
        result = replace(result, "member_limit",
                team == null ? "0" : String.valueOf(team.memberLimit()));
        result = replace(result, "member_level", "1");
        result = replace(result, "member_name", "-");
        result = replace(result, "member_role", "成员");
        result = replace(result, "joined_at", "-");
        result = replace(result, "last_seen", "-");
        result = replace(result, "member_level_cap",
                team == null ? "0" : String.valueOf(teamService.memberLevelCap(team)));
        result = replace(result, "health_bonus",
                team == null ? "0" : String.valueOf(teamService.healthBonus(team)));
        result = replace(result, "leader_name",
                team == null ? "-" : safe(team.leaderName()));
        result = replace(result, "team_description",
                team == null ? "" : team.description());
        result = replace(result, "team_notice", team == null ? "" : team.notice());
        result = replace(result, "notice_author", team == null ? "-" : safe(team.leaderName()));
        result = replace(result, "notice_updated_at", "-");
        result = replace(result, "logo_name",
                team == null || team.logoData() == null ? "<gray>默认队标</gray>" : "自定义队标");
        result = replace(result, "logo_updated_at", "-");
        result = replace(result, "logo_preview_name", "-");
        result = replace(result, "logo_status",
                team == null ? "-" : "<green>已设置</green>");
        result = replace(result, "inviter_name", "-");
        result = replace(result, "expires_in", "<gray>60 秒</gray>");
        result = replace(result, "application_message", "-");
        result = replace(result, "applied_at", "-");
        result = replace(result, "next_team_level",
                team == null ? "1" : String.valueOf(Math.min(10, team.level() + 1)));
        result = replace(result, "team_level_bar", levelBar(team == null ? 1 : team.level()));
        result = replace(result, "friendly_fire_state", "<gray>已关闭</gray>");
        result = replace(result, "join_mode", "<gray>申请加入</gray>");
        result = replace(result, "team_chat_state", "<gray>默认开启</gray>");
        result = replace(result, "online_member_count",
                team == null ? "0" : String.valueOf(Math.min(1, team.memberCount())));
        result = replace(result, "online_count",
                context.extra().getOrDefault("online_member_count",
                        team == null ? "0" : String.valueOf(Math.min(1, team.memberCount()))));
        result = replace(result, "application_count", "0");
        result = replace(result, "invitation_count", "0");
        result = replace(result, "online_status", "<green>在线</green>");
        result = replace(result, "confirm_title", safe(context.confirmTitle()));
        result = replace(result, "confirm_description", safe(context.confirmDescription()));
        result = replace(result, "confirm_warning", safe(context.confirmWarning()));
        result = replace(result, "team_filter", "全部团队");
        result = replace(result, "next_filter", "招募中");
        result = replace(result, "page", "1");
        result = replace(result, "pages", "1");
        result = replace(result, "primary_action",
                team == null ? "创建团队" : "我的团队");
        result = replace(result, "primary_action_description",
                team == null ? "选择职业与团队规模后创建" : "返回当前团队主页");
        result = replace(result, "team_status", "招募中");
        result = replace(result, "available_slots",
                team == null ? "0" : String.valueOf(Math.max(
                        0, team.memberLimit() - team.memberCount())));
        result = replace(result, "join_button_status", "<green>可提交入队申请</green>");
        result = replace(result, "members_title",
                "transfer".equals(context.extra().get("select_mode"))
                        ? "选择新队长"
                        : "团队成员");
        result = replace(result, "member_action_hint",
                "transfer".equals(context.extra().get("select_mode"))
                        ? "点击选择该成员接任队长"
                        : "队长可点击管理该成员");

        for (var entry : context.extra().entrySet()) {
            result = replace(result, entry.getKey(), entry.getValue());
        }
        for (var entry : localExtra.entrySet()) {
            result = replace(result, entry.getKey(), entry.getValue());
        }
        return result;
    }

    private String affordability(MenuContext context, int capacity) {
        TeamTier tier = creationSettings.tier(capacity);
        if (tier == null) return "<red>未配置</red>";
        return context.playerBalance() >= tier.cost()
                ? "<green>余额充足</green>"
                : "<red>金币不足</red>";
    }

    private String selectedText(MenuContext context, int capacity) {
        return context.selectedCapacity() == capacity
                ? "<green>已选中</green>"
                : "<gray>未选中</gray>";
    }

    private long actualCheckinProgress(String group) {
        double multiplier = 1.0D;
        if (checkinSettings.vipGroup().equalsIgnoreCase(group)) {
            multiplier = checkinSettings.vipMultiplier();
        } else if (checkinSettings.svipGroup().equalsIgnoreCase(group)) {
            multiplier = checkinSettings.svipMultiplier();
        }
        return Math.round(checkinSettings.defaultProgress() * multiplier);
    }

    private String bonusText(String group) {
        double multiplier = 1.0D;
        if (checkinSettings.vipGroup().equalsIgnoreCase(group)) {
            multiplier = checkinSettings.vipMultiplier();
        } else if (checkinSettings.svipGroup().equalsIgnoreCase(group)) {
            multiplier = checkinSettings.svipMultiplier();
        }
        long percent = Math.round((multiplier - 1.0D) * 100.0D);
        return percent <= 0 ? "<gray>无额外加成</gray>" : "<green>+" + percent + "%</green>";
    }

    private String replace(String input, String key, String value) {
        return input.replace("<" + key + ">", value == null ? "" : value);
    }

    private String safe(String value) {
        return value == null ? "" : MINI_MESSAGE.escapeTags(value);
    }

    private String number(double value) {
        return number(Math.max(0L, Math.round(value)));
    }

    private String number(long value) {
        return NUMBER.format(Math.max(0L, value));
    }

    private String progressBar(int percent) {
        int filled = Math.max(0, Math.min(10, Math.round(percent / 10.0F)));
        return "▰".repeat(filled) + "▱".repeat(10 - filled);
    }

    private String levelBar(int level) {
        int filled = Math.max(0, Math.min(10, level));
        return "■ ".repeat(filled).trim() + " " + "□ ".repeat(10 - filled).trim();
    }

    private String rewardSummary(ProfessionType profession) {
        String levels = java.util.stream.IntStream.rangeClosed(
                        1, professionSettings.maxLevel())
                .filter(level -> !professionSettings.commandsFor(
                        profession.id(), level).isEmpty())
                .mapToObj(String::valueOf)
                .reduce((left, right) -> left + "、" + right)
                .orElse("");
        return levels.isBlank() ? "暂无已配置的等级奖励" : "奖励等级：" + levels;
    }
}
