package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.util.PermissionUtil;
import com.cloudxmc.cloudteam.CloudTeamPlugin;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import java.util.*;

public final class CompetitionTabCompleter {
    private CompetitionTabCompleter() { }
    public static List<String> complete(CloudTeamPlugin plugin, CommandSender sender, String[] args) {
        List<String> values = List.of();
        if ("arena".equalsIgnoreCase(args[0]) && PermissionUtil.isAdmin(sender)) {
            if (args.length == 2) values = List.of("a", "b", "inner-a", "inner-b", "wait", "spectator", "red", "blue", "void", "height", "save", "cancel", "reset", "edit", "selector", "rewards","bedtool","bed","shop","upgrades","spawn","generator","generatortool","remove-generator");
            else if (args.length == 3 && args[1].equalsIgnoreCase("edit")) values = List.of("on", "off");
            else if(args.length==3&&Set.of("bedtool","bed","shop","upgrades","spawn").contains(args[1].toLowerCase(Locale.ROOT)))values=com.cloudxmc.cloudteam.competition.BedWarsSide.ids();
            else if(args.length==3&&Set.of("generator","generatortool").contains(args[1].toLowerCase(Locale.ROOT))){values=new ArrayList<>(com.cloudxmc.cloudteam.competition.BedWarsSide.ids());values.addAll(List.of("diamond","emerald"));}
            else if(args.length==4&&Set.of("generator","generatortool").contains(args[1].toLowerCase(Locale.ROOT)))values=List.of("1","2","3","4");
            else if(args.length==3&&args[1].equalsIgnoreCase("remove-generator")&&plugin.competitionService()!=null&&plugin.competitionService().bedwars().layout().layout()!=null)values=new ArrayList<>(plugin.competitionService().bedwars().layout().layout().generators().keySet());
            else if (args.length == 3 && Set.of("red", "blue").contains(args[1].toLowerCase(Locale.ROOT))) values = List.of("1", "2", "3", "4", "5");
            else if (args.length == 3 && args[1].equalsIgnoreCase("save")) values = List.of("arena");
            else if (args.length == 3 && args[1].equalsIgnoreCase("void")) values = List.of("0", "-64");
            else if (args.length == 3 && args[1].equalsIgnoreCase("height")) values = List.of("128", "100", "80");
        } else if ("competition".equalsIgnoreCase(args[0])) {
            if (args.length == 2) {
                values = new ArrayList<>(List.of("menu", "join", "invite", "accept", "decline"));
                if (PermissionUtil.isAdmin(sender)) values.addAll(List.of("ban-player", "unban-player", "ban-team", "unban-team"));
            }
            else if (args.length == 3 && Set.of("ban-player", "unban-player").contains(args[1].toLowerCase(Locale.ROOT)))
                values = Bukkit.getOnlinePlayers().stream().map(org.bukkit.entity.Player::getName).toList();
            else if (args.length == 3 && Set.of("ban-team", "unban-team").contains(args[1].toLowerCase(Locale.ROOT)))
                values = plugin != null && plugin.teamPresenceService() != null
                        ? plugin.teamPresenceService().teamNames() : List.of();
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return values.stream().filter(v -> v.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
