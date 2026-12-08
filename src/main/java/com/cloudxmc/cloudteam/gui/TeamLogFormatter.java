package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.model.TeamLogEntry;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/** 仅处理不可变日志快照；兼容旧数据库内容，不把内部枚举或 record.toString 交给菜单。 */
public final class TeamLogFormatter {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern SETTINGS = Pattern.compile(
            "TeamSettingsSnapshot\\[joinMode=(APPLICATION|INVITE), friendlyFire=(true|false), teamChat=(true|false)]");
    private static final Pattern TIER = Pattern.compile("(\\d{1,2})\\s*->\\s*(\\d{1,2})");
    private static final Pattern LEGACY_COLOR = Pattern.compile(
            "(?i)[&§]#[0-9a-f]{6}|[&§][0-9a-fk-orx]");
    private static final Pattern SECTION_COLOR = Pattern.compile("(?i)§#[0-9a-f]{6}|§[0-9a-fk-orx]");
    private static final Map<String, String> ACTIONS = Map.ofEntries(
            Map.entry("INVITE", "invite"), Map.entry("JOIN_ACCEPT", "join-accept"),
            Map.entry("INVITE_DECLINE", "invite-decline"), Map.entry("APPLICATION", "application"),
            Map.entry("APPLICATION_ACCEPT", "application-accept"),
            Map.entry("APPLICATION_DECLINE", "application-decline"), Map.entry("ROLE", "role"),
            Map.entry("TRANSFER", "transfer"), Map.entry("KICK", "kick"), Map.entry("LEAVE", "leave"),
            Map.entry("RENAME", "rename"), Map.entry("NOTICE", "notice"),
            Map.entry("DESCRIPTION", "description"), Map.entry("SETTINGS", "settings"),
            Map.entry("LOGO", "logo"), Map.entry("RECRUITING", "recruiting"), Map.entry("TIER", "tier"),
            Map.entry("ADMIN_LEVEL", "admin-level"), Map.entry("ADMIN_EXPERIENCE", "admin-experience"),
            Map.entry("ADMIN_CAPACITY", "admin-capacity"));

    private final BiFunction<String, Map<String, String>, String> messages;

    public TeamLogFormatter(BiFunction<String, Map<String, String>, String> messages) {
        this.messages = messages;
    }

    public Map<String, String> placeholders(TeamLogEntry log) {
        String action = log.actionType() == null ? "" : log.actionType().toUpperCase(Locale.ROOT);
        String detail = log.detail() == null ? "" : log.detail();
        String actor = literal(log.actorName());
        if (actor.isBlank()) actor = message("unknown-actor");
        String target = switch (action) {
            case "INVITE" -> detail.startsWith("邀请 ") ? literal(detail.substring(3)) : message("no-target");
            case "APPLICATION_ACCEPT", "APPLICATION_DECLINE", "TRANSFER", "KICK" ->
                    detail.isBlank() ? message("no-target") : literal(detail);
            case "JOIN_ACCEPT", "INVITE_DECLINE", "APPLICATION", "LEAVE" -> actor;
            default -> message("no-target");
        };
        String rendered = switch (action) {
            case "SETTINGS" -> settings(detail);
            case "TIER" -> tier(detail);
            case "RENAME" -> message("details.rename", Map.of("value", storedText(detail, true)));
            case "NOTICE", "DESCRIPTION" -> detail.isBlank()
                    ? message("empty-content") : storedText(detail, false);
            // 申请留言按原始纯文本存储，不能当成已转义的 MiniMessage 再解析。
            case "APPLICATION" -> detail.isBlank() ? message("details.application") : literal(detail);
            case "INVITE", "APPLICATION_ACCEPT", "APPLICATION_DECLINE", "TRANSFER", "KICK" ->
                    message("details." + ACTIONS.get(action), Map.of("player", target));
            case "JOIN_ACCEPT", "INVITE_DECLINE", "LEAVE" -> message("details." + ACTIONS.get(action));
            case "RECRUITING" -> switch (detail) {
                case "开启招募" -> message("details.recruiting-on");
                case "停止招募" -> message("details.recruiting-off");
                default -> message("details.recruiting");
            };
            case "LOGO" -> switch (detail) {
                case "默认队标" -> message("details.logo-default");
                case "自定义队标" -> message("details.logo-custom");
                default -> message("details.logo");
            };
            case "ADMIN_LEVEL" -> message("details.admin-level", Map.of("value", literal(detail)));
            case "ADMIN_EXPERIENCE" -> message("details.admin-experience", Map.of("value", literal(detail)));
            case "ADMIN_CAPACITY" -> message("details.admin-capacity", Map.of("value", literal(detail)));
            case "ROLE" -> message("details.role");
            default -> message("unavailable");
        };
        return Map.of("log_type", message("actions." + ACTIONS.getOrDefault(action, "unknown")),
                "log_actor", actor, "log_target", target, "log_detail", rendered);
    }

    private String settings(String detail) {
        var match = SETTINGS.matcher(detail);
        if (!match.matches()) return message("details.settings-unavailable");
        return message("details.settings", Map.of(
                "join_mode", message("join-modes." + match.group(1).toLowerCase(Locale.ROOT)),
                "friendly_fire", message(Boolean.parseBoolean(match.group(2)) ? "enabled" : "disabled"),
                "team_chat", message(Boolean.parseBoolean(match.group(3)) ? "enabled" : "disabled")));
    }

    private String tier(String detail) {
        var match = TIER.matcher(detail);
        if (!match.matches()) return message("details.tier-unavailable");
        return message("details.tier", Map.of("before", match.group(1), "after", match.group(2)));
    }

    private String storedText(String stored, boolean name) {
        // 已转义公告先还原一次；队名去掉颜色标签。最终重新转义，禁止带入交互组件。
        String normalized = (name ? LEGACY_COLOR : SECTION_COLOR).matcher(stored).replaceAll("");
        String text = PLAIN.serialize(MINI.deserialize(normalized));
        if (name) text = LEGACY_COLOR.matcher(text).replaceAll("");
        return text.isBlank() ? message("empty-content") : literal(text);
    }

    private String literal(String value) {
        // 日志始终单行，避免换行/控制符破坏 Lore 布局。
        String text = value == null ? "" : SECTION_COLOR.matcher(value).replaceAll("");
        return MINI.escapeTags(text.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " "));
    }

    private String message(String key) { return message(key, Map.of()); }
    private String message(String key, Map<String, String> replacements) {
        return messages.apply("team-log." + key, replacements);
    }
}
