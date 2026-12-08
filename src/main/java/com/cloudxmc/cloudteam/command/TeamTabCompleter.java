package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TeamTabCompleter implements TabCompleter {

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (!PermissionUtil.canUse(sender)) return List.of();
        boolean administrator = PermissionUtil.isAdmin(sender);
        if (args.length == 1) {
            List<String> choices = new ArrayList<>(List.of(
                    "menu", "create", "profession", "checkin", "chat", "invite", "apply",
                    "accept", "decline", "approve", "reject", "transfer",
                    "kick", "leave", "disband", "notice", "description"));
            if (administrator) choices.addAll(List.of("holo", "reload", "spy"));
            return filter(choices, args[0]);
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "spy" -> administrator
                        ? filter(List.of("on", "off"), args[1]) : List.of();
                case "menu" -> administrator ? filter(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName).toList(), args[1]) : List.of();
                case "invite" -> filter(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName).toList(), args[1]);
                case "create" -> filter(List.of("3", "4", "5"), args[1]);
                case "profession" -> filter(java.util.Arrays.stream(ProfessionType.values())
                        .map(type -> type.id()).toList(), args[1]);
                case "disband" -> filter(List.of("confirm"), args[1]);
                case "holo" -> administrator ? filter(List.of("set", "remove", "refresh"), args[1]) : List.of();
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> filter(List<String> values, String prefix) {
        String normalized = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(normalized)) result.add(value);
        }
        return result;
    }
}
