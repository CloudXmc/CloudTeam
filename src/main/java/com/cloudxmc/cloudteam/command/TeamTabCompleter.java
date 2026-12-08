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
    private final com.cloudxmc.cloudteam.CloudTeamPlugin plugin;
    public TeamTabCompleter() { this(null); }
    public TeamTabCompleter(com.cloudxmc.cloudteam.CloudTeamPlugin plugin) { this.plugin = plugin; }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (!PermissionUtil.canUse(sender)) return List.of();
        boolean administrator = PermissionUtil.isAdmin(sender);
        if (args.length >= 2 && ("competition".equalsIgnoreCase(args[0]) || "arena".equalsIgnoreCase(args[0])))
            return CompetitionTabCompleter.complete(plugin, sender, args);
        if (args.length == 1) {
            List<String> choices = new ArrayList<>(List.of(
                    "menu", "competition", "create", "profession", "checkin", "chat", "invite", "apply",
                    "accept", "decline", "approve", "reject", "transfer",
                    "kick", "leave", "disband", "notice", "description"));
            if (administrator) choices.addAll(List.of("arena", "holo", "reload", "spy", "admin"));
            return filter(choices, args[0]);
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "admin" -> administrator ? filter(List.of("list", "info", "delete", "setlevel", "setexp", "setcapacity", "prepareupdate"), args[1]) : List.of();
                case "spy" -> administrator
                        ? filter(List.of("on", "off"), args[1]) : List.of();
                case "menu" -> administrator ? filter(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName).toList(), args[1]) : List.of();
                case "invite" -> filter(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName).toList(), args[1]);
                case "create" -> filter(capacityChoices(), args[1]);
                case "profession" -> filter(java.util.Arrays.stream(ProfessionType.values())
                        .map(type -> type.id()).toList(), args[1]);
                case "disband" -> filter(List.of("confirm"), args[1]);
                case "holo" -> administrator ? filter(List.of("set", "remove", "refresh"), args[1]) : List.of();
                default -> List.of();
            };
        }
        if (administrator && "admin".equalsIgnoreCase(args[0])) {
            if (args.length == 3) return filter("list".equalsIgnoreCase(args[1])
                    ? List.of("1", "2", "3") : plugin != null && plugin.teamPresenceService() != null
                    ? plugin.teamPresenceService().teamNames() : List.of(), args[2]);
            if (args.length == 4) return filter(switch (args[1].toLowerCase(Locale.ROOT)) {
                case "delete" -> List.of("confirm");
                case "setlevel" -> List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10");
                case "setcapacity" -> capacityChoices();
                case "setexp" -> List.of("0", "10", "50");
                default -> List.of();
            }, args[3]);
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

    private List<String> capacityChoices() {
        if (plugin == null || plugin.creationSettings() == null) return List.of("5", "7", "10");
        return plugin.creationSettings().tiers().keySet().stream()
                .sorted().map(String::valueOf).toList();
    }
}
