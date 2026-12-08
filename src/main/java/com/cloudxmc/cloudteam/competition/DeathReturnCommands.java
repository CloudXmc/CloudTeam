package com.cloudxmc.cloudteam.competition;

import java.util.List;
import java.util.Locale;

/** 仅匹配命令词，不扫描玩家参数；支持插件命名空间与多级子命令。 */
public final class DeathReturnCommands {
    private DeathReturnCommands() { }

    public static boolean blocked(String message, String canonicalRoot, List<String> patterns) {
        String command = normalize(message);
        if (command.isEmpty()) return false;
        int space = command.indexOf(' ');
        String suffix = space < 0 ? "" : command.substring(space);
        String canonical = canonicalRoot == null ? command : normalize(canonicalRoot) + suffix;
        for (String pattern : patterns) {
            String candidate = normalize(pattern);
            if (!candidate.isEmpty() && (matches(command, candidate) || matches(canonical, candidate))) return true;
        }
        return false;
    }

    private static boolean matches(String command, String pattern) {
        return command.equals(pattern) || command.startsWith(pattern + " ");
    }

    private static String normalize(String value) {
        String text = value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        while (text.startsWith("/")) text = text.substring(1);
        int end = text.indexOf(' '), colon = text.indexOf(':');
        if (colon >= 0 && (end < 0 || colon < end)) text = text.substring(colon + 1);
        return text;
    }
}
