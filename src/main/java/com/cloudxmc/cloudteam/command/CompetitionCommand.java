package com.cloudxmc.cloudteam.command;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.*;

/** 比赛与场地命令执行，补全单独由 CompetitionTabCompleter 提供。 */
public final class CompetitionCommand {
    private final CloudTeamPlugin plugin;
    public CompetitionCommand(CloudTeamPlugin plugin) { this.plugin = plugin; }
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length >= 2 && "competition".equalsIgnoreCase(args[0]) && Set.of("ban-player", "unban-player", "ban-team", "unban-team").contains(args[1].toLowerCase(Locale.ROOT))) {
            if (!PermissionUtil.isAdmin(sender)) { plugin.messages().send(sender, "general.no-permission", Map.of()); return true; }
            if (args.length < 3) { plugin.messages().send(sender, "competition.admin-usage", Map.of()); return true; }
            var service = plugin.competitionService();
            if (service == null) { plugin.messages().send(sender, "general.database-loading", Map.of()); return true; }
            String action = args[1].toLowerCase(Locale.ROOT);
            String target = args[2];
            String reason = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                    : plugin.messages().plain("competition.admin-default-reason", Map.of());
            if (reason.length() > 255) reason = reason.substring(0, 255);
            service.manageBan(sender, action.endsWith("player") ? "PLAYER" : "TEAM", target, reason, action.startsWith("unban"));
            return true;
        }
        if (!(sender instanceof Player player)) { plugin.messages().send(sender, "general.player-only", Map.of()); return true; }
        var service = plugin.competitionService();
        if (service == null) { plugin.messages().send(sender, "general.database-loading", Map.of()); return true; }
        if ("arena".equalsIgnoreCase(args[0])) {
            if (!PermissionUtil.isAdmin(sender)) { plugin.messages().send(sender, "general.no-permission", Map.of()); return true; }
            String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "help";
            if (sub.equals("edit") && args.length == 3 && Set.of("on", "off").contains(args[2].toLowerCase(Locale.ROOT)))
                service.arenas().mapEditMode(player, args[2].equalsIgnoreCase("on"));
            else if(sub.equals("bedtool")&&args.length==3&&com.cloudxmc.cloudteam.competition.BedWarsSide.from(args[2])!=null)plugin.bedTool().give(player,args[2].toLowerCase(Locale.ROOT));
            else if(sub.equals("generatortool")&&(args.length==3||args.length==4)) {
                String type=args[2].toLowerCase(Locale.ROOT),id=args.length==4?args[3]:"1";
                if ((com.cloudxmc.cloudteam.competition.BedWarsSide.from(type)!=null||Set.of("diamond","emerald").contains(type))&&id.matches("[A-Za-z0-9_-]{1,16}"))
                    new com.cloudxmc.cloudteam.competition.BedWarsGeneratorTool(plugin).give(player,type,id);
                else service.tell(player,"bedwars.command-usage");
            }
            else if(Set.of("bed","shop","upgrades","spawn","generator").contains(sub)&&args.length>=3){
                String type=args[2].toLowerCase(Locale.ROOT);boolean side=com.cloudxmc.cloudteam.competition.BedWarsSide.from(type)!=null;
                if((sub.equals("generator")&&(side||Set.of("diamond","emerald").contains(type)))||(!sub.equals("generator")&&side)){
                    String index=args.length>=4?args[3]:"1";
                    if(sub.equals("spawn")&&!index.matches("[1-5]")||!index.matches("[A-Za-z0-9_-]{1,16}")){service.tell(player,"bedwars.command-usage");return true;}
                    service.bedwars().layout().select(player,sub,type,index);
                }else service.tell(player,"bedwars.command-usage");
            }
            else if(sub.equals("remove-generator")&&args.length==3)service.bedwars().layout().removeGenerator(player,args[2]);
            else if (Set.of("a", "b", "inner-a", "inner-b", "wait", "spectator").contains(sub)) service.arenas().select(player, sub);
            else if (sub.equals("void")) {
                try { service.arenas().voidHeight(player, args.length == 3 ? Double.parseDouble(args[2]) : 0); }
                catch (NumberFormatException error) { service.tell(player, "invalid-region"); }
            }
            else if (sub.equals("height") && args.length == 3) {
                try { service.arenas().buildHeight(player, Integer.parseInt(args[2])); }
                catch (NumberFormatException error) { service.tell(player, "invalid-region"); }
            }
            else if (Set.of("red", "blue").contains(sub) && args.length == 3 && args[2].matches("(?:[1-9]|10)")) service.arenas().select(player, sub + args[2]);
            else if (sub.equals("save") && args.length == 3 && args[2].matches("[A-Za-z0-9_-]{1,32}")) service.arenas().save(player, args[2]);
            else if (sub.equals("cancel")) { service.arenas().clearSelection(player.getUniqueId()); service.tell(player, "selection-cancelled"); }
            else if (sub.equals("selector")) service.lootMenu().giveSelector(player);
            else if (sub.equals("rewards")) service.lootMenu().open(player);
            else if (sub.equals("reset")) {
                service.manualReset(player);
            } else plugin.messages().send(sender, "competition.arena-help", Map.of());
            return true;
        }
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "menu";
        switch (sub) {
            case "join" -> service.join(player);
            case "invite" -> {
                SchedulerUtil.runGlobal(() -> service.invite(player, args.length >= 3 ? args[2] : ""));
            }
            case "accept", "decline" -> {
                try {
                    if (args.length != 3) throw new IllegalArgumentException();
                    service.respond(player, UUID.fromString(args[2]), sub.equals("accept"));
                } catch (IllegalArgumentException error) { service.tell(player, "invitation-expired"); }
            }
            default -> service.open(player);
        }
        return true;
    }
}
