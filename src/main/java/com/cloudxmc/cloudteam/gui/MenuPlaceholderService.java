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
import com.cloudxmc.cloudteam.util.DurationText;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.HashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Map;

public final class MenuPlaceholderService {

    private static final Pattern PLACEHOLDER = Pattern.compile("<([a-z][a-z0-9_]*)>");
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final NumberFormat NUMBER = NumberFormat.getIntegerInstance(Locale.US);
    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final CreationSettings creationSettings;
    private final CheckinSettings checkinSettings;
    private final TeamService teamService;
    private final ProfessionSettings professionSettings;
    private final MenuProgressBar progressBar;

    public MenuPlaceholderService(
            CreationSettings creationSettings,
            CheckinSettings checkinSettings,
            TeamService teamService,
            ProfessionSettings professionSettings
    ) {
        this(creationSettings, checkinSettings, teamService, professionSettings,
                com.cloudxmc.cloudteam.config.MenuProgressSettings.defaults());
    }

    public MenuPlaceholderService(CreationSettings creationSettings,
                                  CheckinSettings checkinSettings, TeamService teamService,
                                  ProfessionSettings professionSettings,
                                  com.cloudxmc.cloudteam.config.MenuProgressSettings progressSettings) {
        this.creationSettings = creationSettings;
        this.checkinSettings = checkinSettings;
        this.teamService = teamService;
        this.professionSettings = professionSettings;
        this.progressBar = new MenuProgressBar(progressSettings);
    }

    public String resolve(String raw, MenuContext context) {
        return resolve(raw, context, Map.of());
    }

    public String resolve(String raw, MenuContext context, Map<String, String> localExtra) {
        if (raw == null) return "";
        Map<String, String> values = new HashMap<>();
        TeamRecord team = context.team();
        PlayerProfile profile = context.profile();
        TeamTier selectedTier = creationSettings.tier(context.selectedCapacity());

        values.put("player_name", safe(context.playerName()));
        values.put("player_balance", number(context.playerBalance()));
        values.put("lp_group", safe(context.lpGroup()));
        values.put("checkin_bonus", bonusText(context.lpGroup()));
        values.put("base_team_level_progress",
                number(checkinSettings.defaultProgress()));
        values.put("actual_team_level_progress",
                number(actualCheckinProgress(context.lpGroup())));
        values.put("default_team_level_progress",
                number(checkinSettings.defaultProgress()));
        values.put("vip_team_level_progress",
                number(Math.round(checkinSettings.defaultProgress()
                        * checkinSettings.vipMultiplier())));
        values.put("svip_team_level_progress",
                number(Math.round(checkinSettings.defaultProgress()
                        * checkinSettings.svipMultiplier())));
        values.put("default_bonus", "1.00x");
        values.put("vip_bonus", checkinSettings.vipMultiplier() + "x");
        values.put("svip_bonus", checkinSettings.svipMultiplier() + "x");
        values.put("default_group", safe(checkinSettings.defaultGroup()));
        values.put("vip_group", safe(checkinSettings.vipGroup()));
        values.put("svip_group", safe(checkinSettings.svipGroup()));
        values.put("next_checkin_time", "<gray>每日 00:00 重置</gray>");
        values.put("default_group_status",
                checkinSettings.defaultGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");
        values.put("vip_group_status",
                checkinSettings.vipGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");
        values.put("svip_group_status",
                checkinSettings.svipGroup().equalsIgnoreCase(context.lpGroup())
                        ? "<green>当前组</green>" : "<gray>未生效</gray>");

        values.put("selected_capacity",
                context.selectedCapacity() <= 0 ? "-" : String.valueOf(context.selectedCapacity()));
        values.put("pending_team_name",
                context.teamNameInput() == null
                        ? "<gray>尚未输入</gray>"
                        : "<white>" + context.teamNameInput());
        values.put("capacity_cost",
                selectedTier == null ? "0" : number(selectedTier.cost()));
        values.put("three_player_cost", creationCost(3));
        values.put("four_player_cost", creationCost(4));
        values.put("five_player_cost", creationCost(5));
        java.util.List<TeamTier> availableTiers = creationSettings.tiers().values().stream()
                .sorted(java.util.Comparator.comparingInt(TeamTier::memberLimit)).toList();
        for (int index = 0; index < 3; index++) {
            TeamTier tier = index < availableTiers.size() ? availableTiers.get(index) : null;
            String prefix = "team_tier_" + (index + 1) + "_";
            values.put(prefix + "capacity", tier == null ? "-" : String.valueOf(tier.memberLimit()));
            values.put(prefix + "cost", tier == null ? "-" : number(tier.cost()));
        }
        values.put("three_player_affordable", affordability(context, 3));
        values.put("four_player_affordable", affordability(context, 4));
        values.put("five_player_affordable", affordability(context, 5));
        values.put("three_player_selected", selectedText(context, 3));
        values.put("four_player_selected", selectedText(context, 4));
        values.put("five_player_selected", selectedText(context, 5));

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
        int professionPercent = MenuProgressBar.percent(professionExperience, professionRequired,
                profession != null && professionLevel >= professionSettings.maxLevel());
        values.put("profession_name",
                profession == null ? "<gray>未选择</gray>" : profession.displayName());
        values.put("profession_metric",
                profession == null ? "-" : profession.progressionMetric());
        values.put("profession_level",
                String.valueOf(professionLevel));
        values.put("profession_experience",
                String.valueOf(professionExperience));
        values.put("profession_required",
                String.valueOf(professionRequired));
        values.put("profession_summary",
                profession == null ? "未选择" : profession.displayName());
        values.put("current_profession",
                profession == null ? "<gray>未选择</gray>" : profession.displayName());
        values.put("level", String.valueOf(professionLevel));
        values.put("experience", String.valueOf(professionExperience));
        values.put("required_experience",
                String.valueOf(professionRequired));
        values.put("progress_bar", progressBar.render(professionPercent));
        values.put("progress_percent",
                String.valueOf(professionPercent));
        values.put("remaining_experience",
                String.valueOf(Math.max(0L, professionRequired - professionExperience)));
        values.put("is_primary",
                detail != null && profile != null && profile.profession() == detail.profession()
                        ? "<green>是 · 当前主职业</green>"
                        : "<gray>否 · 已保存的独立进度</gray>");
        values.put("profession_source",
                profession == null ? "-" : profession.progressionMetric());
        values.put("experience_per_action",
                profession == null ? "0" : String.valueOf(
                        professionSettings.actionExperience(profession.id())));
        values.put("daily_cap",
                String.valueOf(professionSettings.dailyExperienceCap()));
        int nextLevel = Math.min(professionSettings.maxLevel(), professionLevel + 1);
        values.put("next_level", String.valueOf(nextLevel));
        values.put("next_level_unlock",
                professionLevel >= professionSettings.maxLevel()
                        ? "<green>已达到最高等级</green>"
                        : "<yellow>下一等级职业里程碑</yellow>");
        values.put("next_level_description",
                professionLevel >= professionSettings.maxLevel()
                        ? "当前职业已满级"
                        : "继续完成有效职业行为，累计经验后自动升级");
        values.put("milestone_bar",
                levelBar(professionLevel));
        values.put("unlocked_levels",
                professionLevel + " / " + professionSettings.maxLevel());
        values.put("milestone_next_level",
                professionLevel >= professionSettings.maxLevel()
                        ? "<green>已达到最高等级</green>"
                        : "<yellow>Lv." + nextLevel + "</yellow>");
        values.put("reward_summary",
                profession == null ? "未配置" : rewardSummary(profession));
        values.put("integration_status",
                profession == ProfessionType.CHEF
                        ? "<green>已接入森罗物语料理事件</green>"
                        : "<gray>使用服务器原版职业行为统计</gray>");

        values.put("team_name",
                team == null ? "<gray>未加入团队</gray>" : "<white>" + team.name());
        values.put("team_name_plain",
                team == null ? "未加入团队" : MINI_MESSAGE.stripTags(team.name()));
        values.put("team_name_bracketed",
                team == null ? "" : "[<white>" + team.name() + "]");
        values.put("membership_cooldown", creationSettings.membershipCooldownSeconds() == 0
                ? "无限制" : creationSettings.membershipCooldownSeconds() % 3600 == 0
                ? creationSettings.membershipCooldownSeconds() / 3600 + " 小时"
                : creationSettings.membershipCooldownSeconds() % 60 == 0
                ? creationSettings.membershipCooldownSeconds() / 60 + " 分钟"
                : creationSettings.membershipCooldownSeconds() + " 秒");
        values.put("team_level",
                team == null ? "0" : String.valueOf(team.level()));
        values.put("team_experience",
                team == null ? "0" : String.valueOf(team.experience()));
        values.put("team_total_experience",
                team == null ? "0" : String.valueOf(team.totalExperience()));
        long required = teamService.requiredExperience(team);
        values.put("team_required",
                team == null ? "0" : String.valueOf(required));
        int progressPercent = team == null ? 0 : MenuProgressBar.percent(
                team.experience(), required, required <= 0L);
        values.put("team_progress_percent",
                String.valueOf(progressPercent));
        values.put("team_progress_bar",
                progressBar.render(progressPercent));
        values.put("team_remaining_experience",
                team == null ? "0" : String.valueOf(Math.max(0L, required - team.experience())));
        values.put("member_count",
                team == null ? "0" : String.valueOf(team.memberCount()));
        values.put("member_limit",
                team == null ? "0" : String.valueOf(team.memberLimit()));
        values.put("member_level", "1");
        values.put("member_name", "-");
        values.put("member_role", "成员");
        values.put("joined_at", "-");
        values.put("last_seen", "-");
        values.put("member_level_cap",
                team == null ? "0" : String.valueOf(teamService.memberLevelCap(team)));
        values.put("health_bonus",
                team == null ? "0" : String.valueOf(teamService.healthBonus(team)));
        values.put("leader_name",
                team == null ? "-" : safe(team.leaderName()));
        values.put("team_description",
                team == null ? "" : team.description());
        values.put("team_description_max_length",
                String.valueOf(creationSettings.descriptionMaxLength()));
        values.put("team_notice", team == null ? "" : team.notice());
        values.put("notice_author", team == null ? "-" : safe(team.leaderName()));
        values.put("notice_updated_at",
                team == null || team.notice().isBlank()
                        ? "-" : formatTime(team.updatedAt()));
        values.put("logo_name",
                team == null || team.logoData() == null
                        ? "<gray>默认队标</gray>" : "<green>自定义队标</green>");
        values.put("logo_updated_at",
                team == null || team.logoData() == null
                        ? "-" : formatTime(team.updatedAt()));
        values.put("logo_preview_name", "-");
        values.put("logo_status",
                team == null ? "-" : team.logoData() == null
                        ? "<gray>默认队标</gray>" : "<green>自定义队标</green>");
        values.put("inviter_name", "-");
        values.put("invitation_validity", DurationText.seconds(creationSettings.invitationValiditySeconds()));
        values.put("expires_in", "-");
        values.put("application_message", "-");
        values.put("applied_at", "-");
        values.put("next_team_level",
                team == null ? "1" : String.valueOf(Math.min(10, team.level() + 1)));
        values.put("team_next_level_text",
                team == null ? "-" : team.level() >= 10
                        ? "<green>已达到最高等级</green>"
                        : "<yellow>Lv." + Math.min(10, team.level() + 1) + "</yellow>");
        values.put("team_level_bar", levelBar(team == null ? 0 : team.level()));
        values.put("friendly_fire_state",
                team == null ? "-" : team.settings().friendlyFire()
                        ? "<red>已开启</red>" : "<green>已关闭</green>");
        values.put("join_mode",
                team == null ? "-" : "INVITE".equals(team.settings().joinMode().name())
                        ? "<yellow>仅邀请</yellow>" : "<green>公开申请</green>");
        values.put("team_chat_state",
                team == null ? "-" : team.settings().teamChat()
                        ? "<green>默认开启</green>" : "<gray>默认关闭</gray>");
        values.put("recruiting_state",
                team == null ? "-" : team.recruiting()
                        ? "<green>正在招募</green>" : "<gray>停止招募</gray>");
        values.put("tier_current",
                team == null ? "0" : String.valueOf(team.memberLimit()));
        values.put("upgrade_four_cost",
                String.valueOf(upgradeCost(team, 4)));
        values.put("upgrade_five_cost",
                String.valueOf(upgradeCost(team, 5)));
        values.put("tier_four_status",
                team != null && team.memberLimit() >= 4
                        ? "<green>已解锁</green>" : "<yellow>可升级</yellow>");
        values.put("tier_five_status",
                team != null && team.memberLimit() >= 5
                        ? "<green>已解锁</green>" : "<yellow>可升级</yellow>");
        values.put("online_member_count",
                "0");
        values.put("online_count",
                context.extra().getOrDefault("online_member_count",
                        "0"));
        values.put("application_count", "0");
        values.put("invitation_count", "0");
        values.put("online_status", "<green>在线</green>");
        values.put("confirm_title", safe(context.confirmTitle()));
        values.put("confirm_description", safe(context.confirmDescription()));
        values.put("confirm_warning", safe(context.confirmWarning()));
        values.put("team_filter", "全部团队");
        values.put("next_filter", "招募中");
        values.put("page", "1");
        values.put("pages", "1");
        values.put("primary_action",
                team == null ? "创建团队" : "我的团队");
        values.put("primary_action_description",
                team == null ? "选择职业与团队规模后创建" : "返回当前团队主页");
        values.put("team_status", "招募中");
        values.put("available_slots",
                team == null ? "0" : String.valueOf(Math.max(
                        0, team.memberLimit() - team.memberCount())));
        values.put("join_button_status", "<green>可提交入队申请</green>");
        values.put("members_title", "团队成员");
        values.put("member_action_hint", "队长可点击管理该成员");

        for (var entry : context.extra().entrySet()) {
            values.put(entry.getKey(), entry.getValue());
        }
        for (var entry : localExtra.entrySet()) {
            values.put(entry.getKey(), entry.getValue());
        }
        // 同一个变量只解析一次：物品局部值 > 页面数据 > 默认值。
        Matcher matcher = PLACEHOLDER.matcher(raw);
        StringBuilder resolved = new StringBuilder();
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(
                    value == null ? matcher.group() : value));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private String creationCost(int capacity) {
        TeamTier tier = creationSettings.tier(capacity);
        return tier == null ? "-" : number(tier.cost());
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

    private long upgradeCost(TeamRecord team, int targetCapacity) {
        if (team == null || targetCapacity <= team.memberLimit()) return 0L;
        TeamTier current = creationSettings.tier(team.memberLimit());
        TeamTier target = creationSettings.tier(targetCapacity);
        if (current == null || target == null) return 0L;
        return creationSettings.upgradeCost(team.memberLimit(), targetCapacity);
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

    private String safe(String value) {
        return value == null ? "" : MINI_MESSAGE.escapeTags(value);
    }

    private String number(double value) {
        return number(Math.max(0L, Math.round(value)));
    }

    private String number(long value) {
        synchronized (NUMBER) {
            return NUMBER.format(Math.max(0L, value));
        }
    }

    private String formatTime(long epochMillis) {
        return DATE_TIME.format(Instant.ofEpochMilli(epochMillis).atZone(DISPLAY_ZONE));
    }

    private String levelBar(int level) {
        return progressBar.render(Math.clamp(level, 0, 10) * 10);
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
