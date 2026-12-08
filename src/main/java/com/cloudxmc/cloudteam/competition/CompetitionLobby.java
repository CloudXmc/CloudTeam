package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.*;

/** 团队成员自主报名；名单变更仅在 Global 上下文。 */
public final class CompetitionLobby {
    public record Team(TeamRecord team, int side) { }
    private final CloudTeamPlugin plugin;
    private final CompetitionService service;
    private final Map<UUID, Team> teams = new ConcurrentHashMap<>();
    private final Map<UUID, Object> requests = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Boolean>> arriving = new ConcurrentHashMap<>();
    private final Set<UUID> announced = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();
    public CompetitionLobby(CloudTeamPlugin plugin, CompetitionService service) { this.plugin = plugin; this.service = service; }
    public Map<UUID, Team> teams() { return Map.copyOf(teams); }
    public boolean hasSide(int side) { return teams.values().stream().anyMatch(t -> t.side() == side); }
    int teamCount() { return teams.size(); }
    boolean waitingForArrivals() { return !arriving.isEmpty(); }
    public void join(Player player, UUID invitation, boolean clicked) {
        UUID id = player.getUniqueId();
        String playerName = player.getName();
        Object request = new Object();
        long requestGeneration = generation.get();
        if (requests.putIfAbsent(id, request) != null) return;
        plugin.teamService().findTeam(id).thenCompose(team -> {
            if (team.isEmpty()) return CompletableFuture.completedFuture(new Eligibility(null,false));
            return SchedulerUtil.supplyAsync(() -> {
                try { return new Eligibility(team.get(), service.repository.banned("PLAYER",id.toString())
                        || service.repository.banned("TEAM",team.get().id().toString())); }
                catch (Exception e) { throw new CompletionException(e); }
            });
        }).whenComplete((eligibility,error) -> SchedulerUtil.runGlobal(() -> {
            if (!requests.remove(id, request) || generation.get() != requestGeneration || Bukkit.getPlayer(id) != player) return;
            if (error != null || !service.canJoin()) { service.tell(player,"unavailable"); return; }
            if (!plugin.matchAntiCheatReady(id)) { service.tell(player, "anticheat-not-ready"); return; }
            if (eligibility.team() == null) { service.tell(player,"not-team"); return; }
            if (eligibility.banned()) { service.tell(player,"banned-entry"); return; }
            if (service.restricted(id) || arriving.containsKey(id)) { service.tell(player,"busy"); return; }
            if (clicked && (invitation == null || !service.current(invitation) || service.phase() != CompetitionService.Phase.INVITING)) {
                service.tell(player,"invitation-expired"); return;
            }
            if (service.phase() == CompetitionService.Phase.IDLE) {
                if (!service.scoreboard().available()) { service.tell(player,"bedwars.sidebar-unavailable"); return; }
                int minimum = service.bedwars().settings().minimumTeams();
                if (service.bedwars().layout().sides(service.arenas().arena()).size() < minimum) {
                    service.tell(player, "bedwars.arena-team-minimum", Map.of("teams", String.valueOf(minimum)));
                    return;
                }
                if (!service.arenas().reserve()) { service.tell(player,"busy"); return; }
                service.createLobby();
            }
            if (service.phase() != CompetitionService.Phase.INVITING) { service.tell(player,"busy"); return; }
            TeamRecord team = eligibility.team();
            Team registered = teams.get(team.id());
            if (registered == null) {
                int maximum = Math.min(service.bedwars().settings().maximumTeams(), service.bedwars().layout().sides(service.arenas().arena()).size());
                if (teams.size() >= maximum) { service.tell(player,"bedwars.lobby-full",Map.of("limit",String.valueOf(maximum))); return; }
                int side = service.bedwars().layout().sides(service.arenas().arena()).stream().filter(s -> !hasSide(s)).findFirst().orElse(-1);
                if (side < 0) { service.tell(player,"bedwars.lobby-full",Map.of("limit",String.valueOf(maximum))); return; }
                registered = new Team(team,side); teams.put(team.id(),registered);
            }
            if (service.entrants.values().stream().filter(e -> e.team().equals(team.id())).count() >= service.bedwars().settings().membersPerTeam()) {
                service.tell(player,"bedwars.roster-full",Map.of("limit",String.valueOf(service.bedwars().settings().membersPerTeam()))); return;
            }
            service.entrants.put(id,new CompetitionService.Entrant(team.id(),registered.side()));
            service.rememberEntrant(id, playerName);
            var arrival = service.players().enter(player, service.arenas().arena().waiting());
            arriving.put(id, arrival);
            service.trackLobbyTransfer(arrival);
            Team enrolled = registered;
            arrival.whenComplete((ok,e) -> SchedulerUtil.runGlobal(() -> {
                if (!arriving.remove(id, arrival) || generation.get() != requestGeneration
                        || service.phase() != CompetitionService.Phase.INVITING || !service.participant(id)) return;
                if (e != null || !Boolean.TRUE.equals(ok) || Bukkit.getPlayer(id) != player) {
                    service.tell(player, "unavailable");
                    service.leaveLobby(id);
                    return;
                }
                // 首位成功传送的成员负责播报，单人进场失败不会取消其他队伍。
                if (announced.add(team.id())) announce(player);
                service.tell(player, "bedwars.joined", Map.of("team", team.name(), "side",
                        plugin.messages().plain("bedwars.sides." + BedWarsSide.values()[enrolled.side()].id(), Map.of())));
            }));
        }));
    }
    private record Eligibility(TeamRecord team, boolean banned) { }
    public void announce(Player sender) {
        var entrant = service.entrant(sender.getUniqueId());
        var team = entrant == null ? null : teams.get(entrant.team());
        if (team == null || service.phase() != CompetitionService.Phase.INVITING) return;
        UUID ticket = service.matchId();
        for (Player p : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(p, () -> {
            if (p.isOnline() && service.current(ticket) && service.phase() == CompetitionService.Phase.INVITING)
                plugin.messages().send(p,"competition.bedwars.public-invitation",Map.of("team",team.team().name(),"id",ticket.toString()));
        });
    }
    /** 退场只移除本人，队伍在最后一名成员离开后才退出。 */
    public void leave(UUID id) {
        var entrant = service.entrants.remove(id);
        if (entrant == null) return;
        service.forgetEntrant(id);
        if (service.entrants.values().stream().noneMatch(member -> member.team().equals(entrant.team()))) {
            teams.remove(entrant.team());
            announced.remove(entrant.team());
        }
        // 等该玩家进场操作结束再恢复，避免背包快照尚未落盘就提前恢复。
        var arrival = arriving.get(id);
        var readyToRestore = arrival == null ? CompletableFuture.completedFuture(null) : arrival.handle((ok, error) -> null);
        var restore = readyToRestore.thenCompose(ignored -> SchedulerUtil.supplyGlobal(() -> Bukkit.getPlayer(id)))
                .thenCompose(player -> player == null ? CompletableFuture.completedFuture(null) : service.players().restore(player));
        service.trackLobbyTransfer(restore);
        restore.exceptionally(error -> {
            plugin.getLogger().warning("比赛退场恢复失败：" + id + " / " + error.getMessage());
            return null;
        });
    }
    public void clear() {
        generation.incrementAndGet();
        teams.clear();
        requests.clear();
        arriving.clear();
        announced.clear();
    }
}
