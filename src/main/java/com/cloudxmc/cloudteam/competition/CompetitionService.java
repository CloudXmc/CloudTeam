package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CompetitionSettings;
import com.cloudxmc.cloudteam.integration.McMmoCompetitionBridge;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.economy.TeamEconomy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;
import java.util.*;
import java.util.concurrent.*;

/** 比赛生命周期状态机：名单和胜负在 Global 串行转换，玩家及世界操作交给各自所有者。 */
public final class CompetitionService {
    public enum Phase { IDLE, INVITING, GATHERING, PREPARING, STARTING, RUNNING, CELEBRATING, RETURNING, RESETTING, COOLDOWN, ERROR }
    public record Entrant(UUID team, int side) {
        public Entrant(UUID team, boolean red) { this(team, red ? 0 : 1); }
        public boolean red() { return side == 0; }
    }
    final CloudTeamPlugin plugin;
    private volatile CompetitionSettings settings;
    private final CompetitionArenaManager arenas;
    private final CompetitionPlayers players;
    private final CompetitionScoreboard scoreboard;
    private final CompetitionLootMenu lootMenu;
    final CompetitionRepository repository;
    private final BedWarsRuntime bedwars;
    private final CompetitionCelebration celebration;
    private final CompetitionLobby lobby;
    final Map<UUID, Entrant> entrants = new ConcurrentHashMap<>();
    private final Map<UUID, String> entrantNames = new ConcurrentHashMap<>();
    private final Map<UUID, Entrant> matchParticipants = new ConcurrentHashMap<>();
    private final Set<UUID> alive = ConcurrentHashMap.newKeySet();
    private final Set<UUID> eliminated = ConcurrentHashMap.newKeySet();
    private final List<UUID> eliminatedTeams = new ArrayList<>();
    private final Map<UUID, Integer> teamKills = new ConcurrentHashMap<>();
    private final CompetitionDamageTracker damageTracker = new CompetitionDamageTracker();
    final List<CompletableFuture<Boolean>> arrivals = new CopyOnWriteArrayList<>();
    private volatile Phase phase = Phase.ERROR;
    private volatile boolean stopped, ready, matchPlayed;
    private volatile UUID matchId;
    private volatile long deadline;
    private int lastPreparationCountdownSecond = -1;
    private SchedulerUtil.Cancelable ticker;
    private CompletableFuture<Void> shutdown;
    private CompletableFuture<?> quotaWork = CompletableFuture.completedFuture(null);
    synchronized <T> CompletableFuture<T> quotaOperation(java.util.function.Supplier<T> action) {
        var result = quotaWork.handle((v,e) -> null).thenCompose(v -> SchedulerUtil.supplyAsync(action));
        quotaWork = result; return result;
    }
    public CompetitionService(CloudTeamPlugin plugin, CompetitionSettings settings, McMmoCompetitionBridge bridge,
                              DatabaseManager database, TeamEconomy economy) {
        this.plugin = plugin; this.settings = settings;
        repository = new CompetitionRepository(database, plugin.config().serverId());
        arenas = new CompetitionArenaManager(plugin, settings); players = new CompetitionPlayers(plugin, bridge);
        scoreboard = new CompetitionScoreboard(plugin); lootMenu = new CompetitionLootMenu(plugin, settings);
        bedwars = new BedWarsRuntime(plugin, this); lobby = new CompetitionLobby(plugin, this);
        celebration = new CompetitionCelebration(this);
        plugin.getServer().getPluginManager().registerEvents(lootMenu, plugin);
    }
    public void start() {
        lootMenu.startParticles();
        CompletableFuture.allOf(arenas.load(), players.load(), lootMenu.reload(), bedwars.load(), SchedulerUtil.supplyAsync(() -> {celebration.load(plugin);return null;}), SchedulerUtil.supplyAsync(() -> {
            try { repository.initialize(); for (String p : repository.unsettledPayouts()) plugin.getLogger().warning("比赛奖励待核查（不自动重付）：" + p); return null; }
            catch (Exception e) { throw new CompletionException(e); }
        })).whenComplete((v,e) -> SchedulerUtil.runGlobal(() -> {
            if (stopped) return;
            if (e != null) { phase = Phase.ERROR; plugin.getLogger().warning("比赛初始化失败，场地保持锁定：" + e.getMessage()); return; }
            ready = true; phase = Phase.IDLE;
            for (Player p : Bukkit.getOnlinePlayers()) if (players.pending(p.getUniqueId())) players.restore(p);
            ticker = SchedulerUtil.runAsyncTimer(() -> SchedulerUtil.runGlobal(this::tick), 20, 20);
        }));
    }
    public CompetitionArenaManager arenas() { return arenas; }
    public CompetitionPlayers players() { return players; }
    public CompetitionLootMenu lootMenu() { return lootMenu; }
    public CompetitionScoreboard scoreboard() { return scoreboard; }
    public BedWarsRuntime bedwars() { return bedwars; }
    public CompetitionSettings settings() { return settings; }
    public Phase phase() { return phase; }
    void phase(Phase value) { phase = value; }
    public UUID matchId() { return matchId; }
    boolean current(UUID ticket) { return !stopped && Objects.equals(matchId, ticket); }
    boolean canJoin() { return ready && !stopped && settings.enabled() && !plugin.updatePrepared(); }
    public boolean occupied() { return phase != Phase.IDLE && phase != Phase.ERROR; }
    public boolean participant(UUID id) { return entrants.containsKey(id); }
    /** 已淘汰且仍在本局名单中的玩家处于生存模式观战状态。 */
    public boolean spectating(UUID id) { return participant(id) && eliminated.contains(id); }
    public boolean restricted(UUID id) { return participant(id) || players.pending(id); }
    /** 坐下只受本局参赛阶段限制；赛后恢复日志不能延长 GSit 禁坐状态。 */
    public boolean sittingBlocked(UUID id) {
        if (stopped || !participant(id)) return false;
        return switch (phase) {
            case INVITING, GATHERING, PREPARING, STARTING, RUNNING, CELEBRATING -> true;
            default -> false;
        };
    }
    /** 快照前不能抢先关闭飞行，恢复完成后也不能再次关闭已归还的飞行状态。 */
    public boolean flightBlocked(UUID id) {
        return !spectating(id) && sittingBlocked(id) && players.pending(id) && !players.restoring(id);
    }
    public boolean fighting(UUID id) { return phase == Phase.RUNNING && alive.contains(id) && !bedwars.waiting(id); }
    public Entrant entrant(UUID id) { return entrants.get(id); }
    public boolean sameSide(UUID one, UUID two) { var a = entrants.get(one); var b = entrants.get(two); return a != null && b != null && a.team().equals(b.team()); }
    public boolean hasSide(int side) { return lobby.hasSide(side); }
    public boolean authorized(UUID id) { return participant(id) && phase != Phase.RESETTING && phase != Phase.COOLDOWN; }
    public boolean mayBuild(UUID id) { return fighting(id); }
    public ArenaPoint spectator() { return arenas.arena() == null ? null : arenas.arena().spectator(); }
    public void open(Player player) {
        plugin.teamService().findTeam(player.getUniqueId()).thenAccept(team -> SchedulerUtil.runAtEntity(player, () -> {
            if (team.isEmpty()) { tell(player, "not-team"); return; }
            plugin.menuService().open(player, "team-competition", "team-task-hub", Map.of());
        }));
    }
    public void join(Player player) { lobby.join(player, null, false); }
    public void respond(Player player, UUID invitation, boolean accept) { if (accept) lobby.join(player, invitation, true); else tell(player, "invitation-expired"); }
    public void invite(Player player, String ignored) { lobby.announce(player); }
    public boolean consumeChat(UUID id, String input) { return false; }
    void createLobby() {
        matchId = UUID.randomUUID(); phase = Phase.INVITING; matchPlayed = false;
        entrants.clear(); entrantNames.clear(); matchParticipants.clear(); alive.clear(); eliminated.clear(); eliminatedTeams.clear(); teamKills.clear(); damageTracker.clear(); arrivals.clear();
        deadline = 0; // 凑齐开赛团队前持续等待，不从首位报名时开始计时。
    }
    /** 只持有尚未完成的进退场任务；无限等待报名时也不会持续积累历史 Future。 */
    void trackLobbyTransfer(CompletableFuture<?> transfer) {
        var tracked = transfer.thenApply(ignored -> true);
        arrivals.add(tracked);
        tracked.whenComplete((ok, error) -> arrivals.remove(tracked));
    }
    public void leaveByBed(Player player) { SchedulerUtil.runGlobal(() -> {
        UUID id = player.getUniqueId();
        if (!participant(id)) return;
        if (eliminated.contains(id)) {
            players.restore(player).whenComplete((v, error) -> SchedulerUtil.runGlobal(() -> {
                if (error != null) { plugin.getLogger().warning("观战者退出恢复失败：" + id + " / " + error.getMessage()); return; }
                entrants.remove(id); entrantNames.remove(id); eliminated.remove(id); scoreboard.hide(player);
            }));
            return;
        }
        if (phase == Phase.INVITING) leaveLobby(id);
        else eliminate(id, false);
    }); }
    public void die(UUID id) { die(id, false, null); }

    /**
     * 处理比赛淘汰。虚空淘汰需要单独文案和特效，但仍复用同一套一次性淘汰状态机。
     */
    public void die(UUID id, boolean voidFall) { die(id, voidFall, null); }

    public void die(UUID id, boolean voidFall, UUID killer) {
        UUID ticket = matchId;
        long diedAtNanos = System.nanoTime();
        SchedulerUtil.runGlobal(() -> {
            if (ticket == null || !current(ticket) || !fighting(id)) return;
            UUID markedKiller = damageTracker.consume(ticket, id, diedAtNanos);
            // 虚空严格遵守15秒标记，不能使用原版可能遗留的旧伤害来源绕过时限。
            UUID effectiveKiller = voidFall || killer == null ? markedKiller : killer;
            var victimEntrant = entrants.get(id);
            var killerEntrant = effectiveKiller == null ? null : entrants.get(effectiveKiller);
            if (killerEntrant == null || victimEntrant == null || effectiveKiller.equals(id)
                    || killerEntrant.team().equals(victimEntrant.team())) effectiveKiller = null;
            Player victim = Bukkit.getPlayer(id);
            if (victim != null) playEliminationEffect(victim);
            if (bedwars.death(id)) {
                announceRespawn(id, effectiveKiller, effectiveKiller == null ? "" : entrantNames.getOrDefault(effectiveKiller, ""));
                return;
            }
            eliminateNow(id, false, voidFall, effectiveKiller);
        });
    }
    public void eliminate(UUID id, boolean offline) { SchedulerUtil.runGlobal(() -> eliminateNow(id, offline, false, null)); }
    private void eliminateNow(UUID id, boolean offline, boolean voidFall, UUID killer) {
        if (!participant(id)) return;
        damageTracker.forget(id);
        if (phase == Phase.INVITING) { leaveLobby(id); return; }
        if (phase == Phase.GATHERING || phase == Phase.PREPARING) {
            removeBeforeRunning(id, offline);
            return;
        }
        if (phase != Phase.RUNNING || !alive.remove(id)) return;
        eliminated.add(id); bedwars.finalEliminate(id);
        Player player = Bukkit.getPlayer(id);
        if (!offline && player != null) players.spectate(player, spectator());
        var entrant = entrants.get(id);
        String name = entrantNames.get(id);
        if (entrant != null && name != null) {
            String message = voidFall ? "bedwars.void-eliminated" : "bedwars.eliminated-broadcast";
            broadcastToEntrants(message, Map.of(
                    "player", name, "side", bedwars.sideName(entrant.side())));
            // 不再额外发送“队友已被淘汰，无法复活”的重复提示。
        }
        sendKillFeedback(killer, id, name, entrant);
        if (entrant != null && count(entrant.side()) == 0 && !eliminatedTeams.contains(entrant.team())) {
            eliminatedTeams.add(entrant.team());
        }
        playToEntrants(CompetitionSounds.ELIMINATED);
        checkWin();
    }

    private void sendKillFeedback(UUID killer, UUID victimId, String victimName, Entrant victim) {
        if (killer == null || victimName == null) return;
        Entrant killerEntrant = entrants.get(killer);
        if (killer.equals(victimId) || killerEntrant == null || victim == null
                || killerEntrant.team().equals(victim.team())) return;
        // 战绩归属只依赖同局敌方身份，不依赖击杀者此刻是否仍有在线对象。
        teamKills.merge(killerEntrant.team(), 1, Integer::sum);
        Player player = Bukkit.getPlayer(killer);
        if (player != null) tell(player, "bedwars.kill-feedback", Map.of(
                "player", victimName, "side", bedwars.sideName(victim.side())));
        if (player != null) bedwars.rewardKill(player, matchId);
    }

    /**
     * 报名退出只处理本人；队伍数低于最低开赛数量时必须清零倒计时，重新等待补齐队伍。
     * 不能因为曾经达到过门槛，就让旧倒计时继续推进。
     */
    void leaveLobby(UUID id) {
        lobby.leave(id);
        if (lobby.teamCount() == 0) { finish("cancelled", null); return; }
        if (lobby.teamCount() < bedwars.settings().minimumTeams()) deadline = 0;
    }

    /**
     * 凑齐队伍后进入集结/准备倒计时；期间若队伍数低于最低开赛数量，
     * 释放本轮预留并回到报名等待，避免少一队仍继续倒计时。
     */
    private void removeBeforeRunning(UUID id, boolean offline) {
        if (!participant(id)) return;
        Phase previous = phase;
        lobby.leave(id);
        if (lobby.teamCount() == 0) { finish("cancelled", null); return; }
        if (lobby.teamCount() >= bedwars.settings().minimumTeams()) return;
        // 队伍不足最低开赛数量时保留剩余玩家，返回报名阶段等待；旧异步回调以票据失效隔离。
        UUID oldTicket = matchId;
        if (previous == Phase.PREPARING) releaseQuota(oldTicket);
        matchId = UUID.randomUUID();
        phase = Phase.INVITING;
        matchPlayed = false;
        deadline = 0;
        lastPreparationCountdownSecond = -1;
    }

    private void announceRespawn(UUID id, UUID killer, String killerName) {
        Entrant entrant = entrants.get(id);
        String name = entrantNames.get(id);
        if (entrant == null || name == null) return;
        var values = Map.of("player", name, "side", bedwars.sideName(entrant.side()));
        Player victim = Bukkit.getPlayer(id);
        if (victim != null) tell(victim, "bedwars.respawning", Map.of(
                "killer", killerName.isBlank() ? plugin.messages().plain("competition.bedwars.unknown-killer", Map.of()) : killerName,
                "seconds", String.valueOf(bedwars.settings().respawnSeconds())));
        for (Map.Entry<UUID, Entrant> entry : entrants.entrySet()) {
            if (entry.getKey().equals(id)) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) continue;
            String key = entry.getValue().team().equals(entrant.team())
                    ? "bedwars.team-member-respawned" : "bedwars.respawned";
            tell(player, key, values);
        }
        sendKillFeedback(killer, id, name, entrant);
    }

    /** 记录事件发生时刻，在 Global 串行确认同局敌方身份，防止迟到回调污染下一局。 */
    public void rememberDamage(UUID victim, UUID attacker) {
        UUID ticket = matchId;
        if (victim == null || attacker == null || ticket == null) return;
        long hitAtNanos = System.nanoTime();
        SchedulerUtil.runGlobal(() -> {
            if (!current(ticket) || !fighting(victim) || !fighting(attacker) || sameSide(victim, attacker)) return;
            damageTracker.remember(ticket, victim, attacker, hitAtNanos);
        });
    }

    private void playEliminationEffect(Player player) {
        SchedulerUtil.runAtEntity(player, () -> {
            if (!player.isOnline()) return;
            var location = player.getLocation();
            var world = location.getWorld();
            if (world == null) return;
            // 仅视觉效果，不调用 strikeLightning，避免真实雷击造成额外伤害或改动方块。
            world.strikeLightningEffect(location);
        });
    }
    int count(int side) { return (int) alive.stream().filter(id -> entrants.get(id) != null && entrants.get(id).side() == side).count(); }
    void checkWin() {
        if (phase != Phase.RUNNING) return;
        var active = lobby.teams().values().stream().filter(t -> count(t.side()) > 0).toList();
        if (active.size() <= 1) finish(active.isEmpty() ? "draw" : "bedwars.winner", active.isEmpty() ? null : active.get(0).team().id());
    }
    void prepare() {
        if (phase != Phase.INVITING || lobby.teamCount() < bedwars.settings().minimumTeams() || lobby.waitingForArrivals()) {
            if (phase == Phase.INVITING && lobby.teamCount() < bedwars.settings().minimumTeams()) deadline = 0;
            return;
        }
        phase = Phase.GATHERING; deadline = System.currentTimeMillis() + 45000;
        UUID ticket = matchId;
        CompletableFuture.allOf(arrivals.toArray(CompletableFuture[]::new)).thenCompose(v -> {
            var checks = Map.copyOf(entrants).entrySet().stream().map(entry -> plugin.teamService().findTeam(entry.getKey()).thenApply(team -> {
                // 校验期间已退场的人不再影响剩余名单，也不要求队长必须在场。
                if (!entry.getValue().equals(entrants.get(entry.getKey()))) return true;
                return team.isPresent() && team.get().id().equals(entry.getValue().team());
            })).toList();
            return CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new)).thenApply(x -> checks.stream().allMatch(f -> Boolean.TRUE.equals(f.getNow(false))));
        }).whenComplete((valid,error) -> SchedulerUtil.runGlobal(() -> {
            if (!current(ticket) || phase != Phase.GATHERING) return;
            if (error != null || !Boolean.TRUE.equals(valid)) { finish("cancelled", null); return; }
            if (lobby.teamCount() < bedwars.settings().minimumTeams()) return;
            List<UUID> teamIds = List.copyOf(lobby.teams().keySet()), roster = List.copyOf(entrants.keySet());
            quotaOperation(() -> {
                try { return repository.reserve(ticket, teamIds, roster, settings.dailyTeamLimit(), settings.dailyPlayerLimit()); }
                catch (Exception e) { throw new CompletionException(e); }
            }).whenComplete((reservation,e) -> SchedulerUtil.runGlobal(() -> {
                if (!current(ticket) || phase != Phase.GATHERING) { if (reservation == CompetitionRepository.ReserveResult.SUCCESS) releaseQuota(ticket); return; }
                if (e != null || reservation != CompetitionRepository.ReserveResult.SUCCESS) {
                    broadcastToEntrants(e != null ? "unavailable" : reservation == CompetitionRepository.ReserveResult.TEAM_LIMIT ? "team-daily-limit"
                            : reservation == CompetitionRepository.ReserveResult.PLAYER_LIMIT ? "player-daily-limit" : "banned-entry"); finish("cancelled", null); return;
                }
                phase = Phase.PREPARING; deadline = System.currentTimeMillis() + settings.preparationSeconds() * 1000L;
                lastPreparationCountdownSecond = -1;
                for (UUID id : entrants.keySet()) {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null) players.clearPreparationEffects(player, this, ticket);
                }
                broadcastToEntrants("preparing"); playToEntrants(CompetitionSounds.PREPARE);
            }));
        }));
    }
    private void begin() {
        phase = Phase.STARTING; deadline = System.currentTimeMillis() + 45000;
        UUID ticket = matchId; bedwars.newRound(ticket);
        var moves = new ArrayList<CompletableFuture<Boolean>>();
        for (var entry : Map.copyOf(entrants).entrySet()) {
            var p = Bukkit.getPlayer(entry.getKey()); if (p == null || !participant(entry.getKey())) continue;
            int side = entry.getValue().side();
            var point = bedwars.layout().spawn(arenas.arena(), BedWarsSide.values()[side].id());
            moves.add(players.start(p, point, side));
        }
        CompletableFuture.allOf(moves.toArray(CompletableFuture[]::new)).thenCompose(v -> {
            if (moves.stream().anyMatch(f -> !Boolean.TRUE.equals(f.getNow(false)))) throw new CompletionException(new IllegalStateException("比赛出生点传送失败"));
            return arenas.prepareSupplies().thenCompose(ignored -> bedwars.prepareWorld());
        }).whenComplete((v,error) -> SchedulerUtil.runGlobal(() -> {
            if (!current(ticket) || phase != Phase.STARTING) return;
            if (error != null) { plugin.getLogger().warning("起床战争准备失败：" + error.getMessage()); finish("cancelled", null); return; }
            quotaOperation(() -> { try { return repository.markPlayed(ticket); } catch (Exception e) { throw new CompletionException(e); } })
                    .whenComplete((marked,e) -> SchedulerUtil.runGlobal(() -> {
                if (!current(ticket) || phase != Phase.STARTING) return;
                if (e != null || !Boolean.TRUE.equals(marked)) { finish("cancelled", null); return; }
                matchPlayed = true; matchParticipants.putAll(entrants); alive.addAll(entrants.keySet()); phase = Phase.RUNNING;
                deadline = System.currentTimeMillis() + settings.durationSeconds() * 1000L;
                bedwars.started(); broadcastGlobal("competition.started", Map.of()); playToEntrants(CompetitionSounds.START); checkWin();
                showCompetitionTitle("competition.bedwars.title.start", "competition.bedwars.subtitle.start");
            }));
        }));
    }
    private void tick() {
        if (stopped) return;
        long now = System.currentTimeMillis();
        if (Set.of(Phase.IDLE,Phase.INVITING,Phase.PREPARING,Phase.COOLDOWN).contains(phase)) bedwars.previewGenerators(now);
        if (phase == Phase.INVITING) {
            // 处理退出事件与倒计时 tick 交错的情况：最低队伍数不足时旧 deadline 不能继续生效。
            if (lobby.teamCount() < bedwars.settings().minimumTeams()) deadline = 0;
            if (deadline == 0 && lobby.teamCount() >= bedwars.settings().minimumTeams() && !lobby.waitingForArrivals()) {
                deadline = now + bedwars.settings().registrationSeconds() * 1000L;
                broadcastToEntrants("bedwars.lobby-countdown", Map.of("seconds",
                        String.valueOf(bedwars.settings().registrationSeconds())));
            }
            if (deadline > 0 && now >= deadline) prepare();
        }
        else if ((phase == Phase.GATHERING || phase == Phase.STARTING) && now >= deadline) finish("cancelled", null);
        else if (phase == Phase.PREPARING) {
            if (now >= deadline) begin();
            else {
                int seconds = (int) Math.max(1, (deadline - now + 999) / 1000);
                if (seconds <= 5 && seconds != lastPreparationCountdownSecond) {
                    lastPreparationCountdownSecond = seconds;
                    showPreparationCountdown(seconds);
                    playToEntrants(CompetitionSounds.PREPARATION_COUNTDOWN, seconds);
                }
            }
        }
        else if (phase == Phase.RUNNING) {
            bedwars.tick(now);
            if (now >= deadline) {
                var ranked = lobby.teams().values().stream().sorted(Comparator.comparingInt((CompetitionLobby.Team t) -> count(t.side())).reversed()).toList();
                UUID winner = ranked.size() >= 2 && count(ranked.get(0).side()) > count(ranked.get(1).side()) ? ranked.get(0).team().id() : null;
                finish(winner == null ? "draw" : "bedwars.winner", winner);
            }
        } else if (phase == Phase.CELEBRATING) celebration.tick(now);
        else if (phase == Phase.COOLDOWN && now >= deadline && arenas.available()) {
            phase = Phase.IDLE; matchId = null; lobby.clear(); scoreboard.clear();
            broadcastGlobal("competition.reset-ready",Map.of());
        }
        if (Set.of(Phase.INVITING, Phase.PREPARING, Phase.STARTING, Phase.RUNNING, Phase.COOLDOWN).contains(phase))
            scoreboard.update(arenas.arena(), bedwars.sidebar(lobby.teams(), alive, entrants, phase,
                    phase == Phase.INVITING && deadline == 0 ? -1 : (int)Math.max(0, (deadline - now + 999) / 1000)),
                    Map.copyOf(entrants));
    }
    void finish(String reason, UUID winner) {
        if(phase==Phase.CELEBRATING){if(reason.equals("cancelled"))celebration.complete();return;}
        if (Set.of(Phase.RETURNING, Phase.RESETTING, Phase.COOLDOWN, Phase.IDLE, Phase.ERROR).contains(phase)) return;
        UUID ticket = matchId;
        boolean completed = ticket != null && matchPlayed && (reason.equals("draw") || winner != null);
        phase = completed ? Phase.CELEBRATING : Phase.RETURNING; damageTracker.clear(); scoreboard.clear();
        String name = winner != null && lobby.teams().containsKey(winner) ? lobby.teams().get(winner).team().name() : "";
        broadcastToEntrants(reason, Map.of("team", name));
        if (completed) {
            broadcastRanking(ranking(winner).stream().limit(3).toList());
            settleRewards(ticket, winner, winner == null);
            playToEntrants(CompetitionSounds.FINISH);
            showFinishTitle(winner);
        }
        else if (ticket != null && !matchPlayed) releaseQuota(ticket);
        var cleanup = bedwars.end();
        var finishSettings=settings;
        boolean shouldCooldown=matchPlayed;
        Runnable returning=()->returnAfterMatch(ticket,cleanup,finishSettings,shouldCooldown);
        if(completed){
            if(celebration.seconds()>0)broadcastToEntrants("bedwars.celebration",Map.of("seconds",String.valueOf(celebration.seconds())));
            celebration.begin(ticket,winner,System.currentTimeMillis(),returning);
        }else returning.run();
    }

    /** 庆祝结束后才归还物品/飞行、返回参赛前位置与重置，取消及停服不等待庆祝。 */
    private void returnAfterMatch(UUID ticket,CompletableFuture<Void> cleanup,
                                  CompetitionSettings finishSettings,boolean shouldCooldown){
        if(!current(ticket))return;
        phase=Phase.RETURNING;
        long cooldownUntil = System.currentTimeMillis() + finishSettings.cooldownSeconds() * 1000L;
        CompletableFuture.allOf(arrivals.toArray(CompletableFuture[]::new)).handle((v,e) -> null)
                .thenCompose(v -> CompletableFuture.allOf(cleanup, returnPlayers(null))).whenComplete((v,e) -> SchedulerUtil.runGlobal(() -> {
            if (!current(ticket)) return;
            entrants.clear(); entrantNames.clear(); alive.clear(); eliminated.clear(); eliminatedTeams.clear(); arrivals.clear(); matchParticipants.clear(); lobby.clear();
            if (e != null) { phase = Phase.ERROR; plugin.getLogger().warning("比赛退场失败，保持锁定：" + e.getMessage()); return; }
            phase = Phase.RESETTING;
            arenas.reset().whenComplete((x,error) -> SchedulerUtil.runGlobal(() -> {
                if (!current(ticket)) return;
                if (error != null) {
                    phase = Phase.ERROR; plugin.getLogger().warning("比赛重置失败：" + error.getMessage());
                    if(shouldCooldown)broadcastGlobal("competition.reset-unavailable",Map.of());
                    return;
                }
                arenas.release();
                matchPlayed = false;
                long remaining=Math.max(0,(cooldownUntil-System.currentTimeMillis()+999)/1000);
                if (shouldCooldown && (remaining>0||!arenas.available())) {
                    phase = Phase.COOLDOWN;
                    deadline = cooldownUntil;
                    if(remaining>0)broadcastGlobal("competition.reset-complete",Map.of("seconds",String.valueOf(remaining)));
                    else broadcastGlobal("competition.reset-complete-waiting",Map.of());
                } else {
                    phase = Phase.IDLE;
                    matchId = null;
                    scoreboard.clear();
                    if(shouldCooldown)broadcastGlobal("competition.reset-ready",Map.of());
                }
            }));
        }));
    }

    private void showFinishTitle(UUID winner) {
        for (Map.Entry<UUID, Entrant> entry : entrants.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) continue;
            String key = winner == null ? "draw" : entry.getValue().team().equals(winner) ? "win" : "loss";
            showCompetitionTitle(player, "competition.bedwars.title." + key,
                    "competition.bedwars.subtitle." + key);
        }
    }

    private void showCompetitionTitle(String titleKey, String subtitleKey) {
        for (UUID id : entrants.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) showCompetitionTitle(player, titleKey, subtitleKey);
        }
    }

    private void showCompetitionTitle(Player player, String titleKey, String subtitleKey) {
        SchedulerUtil.runAtEntity(player, () -> {
            if (!player.isOnline()) return;
            var title = plugin.messages().componentWithoutPrefix(titleKey, Map.of());
            var subtitle = plugin.messages().componentWithoutPrefix(subtitleKey, Map.of());
            player.showTitle(net.kyori.adventure.title.Title.title(title, subtitle));
        });
    }
    /** 自家床被摧毁的专属反馈；延迟回调不能污染下一局或已退出玩家。 */
    void showBedDestroyedTitle(BedWarsRound round, int side) {
        if (round == null || !round.open() || phase != Phase.RUNNING || !current(round.id())
                || bedwars.round() != round) return;
        for (Map.Entry<UUID, Entrant> entry : entrants.entrySet()) {
            if (entry.getValue().side() != side) continue;
            UUID id = entry.getKey();
            Entrant expected = entry.getValue();
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            SchedulerUtil.runAtEntity(player, () -> {
                if (!player.isOnline() || !round.open() || !current(round.id()) || phase != Phase.RUNNING
                        || bedwars.round() != round || !expected.equals(entrants.get(id))) return;
                var title = plugin.messages().componentWithoutPrefix("competition.bedwars.title.bed-destroyed", Map.of());
                var subtitle = plugin.messages().componentWithoutPrefix("competition.bedwars.subtitle.bed-destroyed", Map.of());
                player.showTitle(net.kyori.adventure.title.Title.title(title, subtitle,
                        net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(150),
                                java.time.Duration.ofSeconds(3), java.time.Duration.ofMillis(500))));
            });
        }
    }

    private void showPreparationCountdown(int seconds) {
        UUID ticket = matchId;
        for (UUID id : entrants.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            SchedulerUtil.runAtEntity(player, () -> {
                if (!player.isOnline() || !current(ticket) || phase != Phase.PREPARING) return;
                var title = plugin.messages().componentWithoutPrefix("competition.bedwars.title.preparing", Map.of());
                var subtitle = plugin.messages().componentWithoutPrefix("competition.bedwars.subtitle.preparing",
                        Map.of("seconds", String.valueOf(seconds)));
                player.showTitle(net.kyori.adventure.title.Title.title(title, subtitle,
                        net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO,
                                java.time.Duration.ofMillis(850), java.time.Duration.ofMillis(100))));
            });
        }
    }
    private void releaseQuota(UUID ticket) { quotaOperation(() -> { try { repository.releaseReservation(ticket); return null; }
        catch (Exception e) { throw new CompletionException(e); } }).exceptionally(e -> { plugin.getLogger().warning("比赛名额返还失败：" + e.getMessage()); return null; }); }

    private List<RankingEntry> ranking(UUID winner) {
        var teams = lobby.teams();
        var remaining = teams.values().stream()
                .map(team -> new RankingEntry(team.team().id(), team.team().name(), team.side(), teamKills.getOrDefault(team.team().id(), 0)))
                .sorted(Comparator.comparingInt(RankingEntry::kills).reversed()
                        .thenComparingInt(RankingEntry::side))
                .toList();
        var ordered = new ArrayList<RankingEntry>(remaining.size());
        if (winner != null) remaining.stream().filter(team -> team.teamId().equals(winner))
                .findFirst().ifPresent(ordered::add);
        remaining.stream().filter(team -> count(team.side()) > 0 && !team.teamId().equals(winner))
                .forEach(ordered::add);
        for (int index = eliminatedTeams.size() - 1; index >= 0; index--) {
            UUID teamId = eliminatedTeams.get(index);
            remaining.stream().filter(team -> team.teamId().equals(teamId))
                    .filter(team -> ordered.stream().noneMatch(existing -> existing.teamId().equals(teamId)))
                    .findFirst().ifPresent(ordered::add);
        }
        remaining.stream().filter(team -> ordered.stream()
                .noneMatch(existing -> existing.teamId().equals(team.teamId())))
                .forEach(ordered::add);
        return List.copyOf(ordered);
    }

    private void broadcastRanking(List<RankingEntry> entries) {
        if (entries.isEmpty()) return;
        var component = plugin.messages().componentWithoutPrefix("competition.bedwars.ranking.header",
                Map.of("teams", String.valueOf(entries.size())));
        for (int index = 0; index < entries.size(); index++) {
            RankingEntry entry = entries.get(index);
            String rank = switch (index) {
                case 0 -> "<gold>①</gold>";
                case 1 -> "<gray>②</gray>";
                case 2 -> "<#CD7F32>③</#CD7F32>";
                default -> "<dark_gray>" + (index + 1) + "</dark_gray>";
            };
            component = component.append(net.kyori.adventure.text.Component.newline())
                    .append(plugin.messages().componentWithoutPrefix("competition.bedwars.ranking.entry", Map.of(
                            "rank", rank,
                            "side", bedwars.sideName(entry.side()),
                            "kills", String.valueOf(entry.kills())),
                            Map.of("team", parseTeamName(entry.teamName()))));
        }
        var message = component;
        SchedulerUtil.runGlobal(() -> {
            if (stopped || !plugin.isEnabled()) return;
            for (Player player : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(player, () -> {
                if (player.isOnline() && !stopped && plugin.isEnabled()) player.sendMessage(message);
            });
        });
    }

    private net.kyori.adventure.text.Component parseTeamName(String name) {
        try { return plugin.messages().miniMessage().deserialize(name == null ? "" : name); }
        catch (RuntimeException ignored) { return net.kyori.adventure.text.Component.text(name == null ? "" : name); }
    }

    private record RankingEntry(UUID teamId, String teamName, int side, int kills) { }
    private void settleRewards(UUID finishedMatch, UUID winningTeam, boolean draw) {
        long winnerReward = draw ? settings.drawReward() : settings.winnerReward();
        long otherReward = draw ? settings.drawReward() : settings.participationReward();
        List<Map.Entry<UUID, Long>> payouts = matchParticipants.entrySet().stream().map(entry ->
                Map.entry(entry.getKey(), winningTeam == null ? winnerReward
                        : entry.getValue().team().equals(winningTeam) ? winnerReward : otherReward)).toList();
        for (var payout : payouts) {
            if (payout.getValue() <= 0) continue;
            SchedulerUtil.supplyAsync(() -> {
                try { return repository.claimPayout(finishedMatch, payout.getKey(), payout.getValue()); }
                catch (Exception exception) { throw new CompletionException(exception); }
            }).whenComplete((claimed, claimError) -> {
                if (claimError != null) { plugin.getLogger().warning("比赛奖励记账失败：" + claimError.getMessage()); return; }
                if (!Boolean.TRUE.equals(claimed)) return;
                SchedulerUtil.runGlobal(() -> {
                    if (stopped || !plugin.economy().available()) {
                        plugin.getLogger().warning("比赛奖励保持待支付：比赛=" + finishedMatch + " 玩家=" + payout.getKey()); return;
                    }
                    SchedulerUtil.supplyAsync(() -> {
                        try { return repository.beginPayout(finishedMatch, payout.getKey()); }
                        catch (Exception error) { throw new CompletionException(error); }
                    }).thenAccept(started -> {
                        if (!started || stopped) return;
                        SchedulerUtil.supplyGlobal(() -> Bukkit.getPlayer(payout.getKey())).thenAccept(online -> {
                            Runnable payment = () -> {
                                if (stopped) return;
                                // 在线玩家在其 Entity 上下文入账；离线入账仍依赖经济提供者的线程合约。
                                boolean paid = plugin.economy().deposit(online != null ? online : Bukkit.getOfflinePlayer(payout.getKey()), payout.getValue());
                                SchedulerUtil.supplyAsync(() -> {
                                    try { repository.finishPayout(finishedMatch, payout.getKey(), paid ? "PAID" : "UNCERTAIN"); return null; }
                                    catch (Exception error) { throw new CompletionException(error); }
                                }).exceptionally(error -> { plugin.getLogger().warning("比赛奖励支付结果保存失败：" + finishedMatch + " / " + payout.getKey()); return null; });
                                if (paid && online != null) tell(online, "reward-paid", Map.of("amount", String.valueOf(payout.getValue())));
                                if (!paid) plugin.getLogger().warning("比赛奖励支付结果不明，禁止自动重付：比赛=" + finishedMatch + " 玩家=" + payout.getKey());
                            };
                            if (online != null) SchedulerUtil.runAtEntity(online, payment);
                            else SchedulerUtil.runGlobal(payment);
                        });
                    }).exceptionally(error -> { plugin.getLogger().warning("比赛奖励支付启动失败：" + finishedMatch + " / " + payout.getKey()); return null; });
                });
            });
        }
    }

    private CompletableFuture<Void> returnPlayers(Set<UUID> restored) {
        return SchedulerUtil.supplyGlobal(() -> entrants.keySet().stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList())
                .thenCompose(online -> CompletableFuture.allOf(online.stream().map(player -> {
                    UUID id = player.getUniqueId();
                    return players.restore(player).thenCompose(v -> SchedulerUtil.supplyGlobal(() -> {
                        if (!players.pending(id)) {
                            // 每人恢复成功立即解除参赛限制，不等待其他玩家或赛场重置。
                            entrants.remove(id);
                            forgetEntrant(id);
                            alive.remove(id);
                            eliminated.remove(id);
                            scoreboard.hide(player);
                            if (restored != null) restored.add(id);
                        }
                        return null;
                    }));
                }).toArray(CompletableFuture[]::new)));
    }
    /** 热重载/停服时恢复所有在线恢复记录，包含已掉线后重新上线但不在当前名单的玩家。 */
    private CompletableFuture<Void> restoreOnlinePendingPlayers() {
        return SchedulerUtil.supplyGlobal(() -> Bukkit.getOnlinePlayers().stream()
                        .filter(player -> players.pending(player.getUniqueId()))
                        .toList())
                .thenCompose(online -> CompletableFuture.allOf(online.stream()
                        .map(players::restore)
                        .toArray(CompletableFuture[]::new)));
    }
    public void joined(Player player) { players.joined(player.getUniqueId()); SchedulerUtil.runGlobal(() -> {
        if (participant(player.getUniqueId()) && eliminated.contains(player.getUniqueId())) {
            entrants.remove(player.getUniqueId()); forgetEntrant(player.getUniqueId());
        }
        if (ready && players.pending(player.getUniqueId()) && !participant(player.getUniqueId())) players.restore(player);
    }); }
    public void manualReset(Player player) { SchedulerUtil.runGlobal(() -> {
        if (occupied() || stopped || !arenas.canReset()) { tell(player, "busy"); return; }
        phase = Phase.RESETTING;
        arenas.reset().whenComplete((v,e) -> SchedulerUtil.runGlobal(() -> {
            if (stopped) return;
            if (e == null) { arenas.release(); ready = true; matchPlayed = false; matchId = null; phase = Phase.IDLE; scoreboard.clear();
                if (ticker == null) ticker = SchedulerUtil.runAsyncTimer(() -> SchedulerUtil.runGlobal(this::tick),20,20); }
            else phase = Phase.ERROR; tell(player, e == null ? "reset-done" : "reset-failed");
        }));
    }); }
    public void reload(CompetitionSettings updated) {
        lootMenu.reload(); SchedulerUtil.runGlobal(() -> {
            settings = updated; arenas.configure(updated); lootMenu.configure(updated);
            if (occupied() && phase != Phase.COOLDOWN) finish("cancelled", null);
            SchedulerUtil.runAsync(()->celebration.load(plugin));
            bedwars.reload();
        });
    }
    public void quit(Player player) { scoreboard.hide(player); bedwars.forgetViewer(player.getUniqueId()); players.quit(player); eliminate(player.getUniqueId(), true); arenas.clearSelection(player.getUniqueId()); arenas.stopMapEditing(player.getUniqueId()); }
    public synchronized CompletableFuture<Void> stop() {
        if (shutdown != null) return shutdown;
        stopped = true; ready = false; celebration.close(); damageTracker.clear(); if (ticker != null) ticker.cancel(); scoreboard.close(); lootMenu.close();
        if (matchId != null && !matchPlayed) releaseQuota(matchId);
        phase = Phase.RETURNING;
        shutdown = CompletableFuture.allOf(arrivals.toArray(CompletableFuture[]::new)).handle((v,e)->null)
                .thenCompose(v -> CompletableFuture.allOf(bedwars.end(), returnPlayers(null), restoreOnlinePendingPlayers())).whenComplete((v,e) -> {
            bedwars.release(); entrants.clear(); entrantNames.clear(); matchParticipants.clear(); alive.clear(); arrivals.clear(); eliminated.clear(); eliminatedTeams.clear(); lobby.clear(); players.close(); arenas.close();
        }); return shutdown;
    }
    public void tell(Player player, String key) { tell(player, key, Map.of()); }
    public void tell(Player player, String key, Map<String,String> values) { SchedulerUtil.runAtEntity(player, () -> { if (player.isOnline()) plugin.messages().send(player, "competition." + key, values); }); }
    void broadcastToEntrants(String key) { broadcastToEntrants(key, Map.of()); }
    void broadcastToEntrants(String key, Map<String,String> values) { for (UUID id : entrants.keySet()) { Player p = Bukkit.getPlayer(id); if (p != null) tell(p,key,values); } }
    private void broadcastGlobal(String key, Map<String,String> values) {
        SchedulerUtil.runGlobal(() -> {
            if (stopped || !plugin.isEnabled()) return;
            for (Player player : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(player, () -> {
                if (player.isOnline() && !stopped && plugin.isEnabled()) plugin.messages().send(player, key, values);
            });
        });
    }
    void playToEntrants(CompetitionSounds sound) {
        for (UUID id : entrants.keySet()) { Player player = Bukkit.getPlayer(id); if (player != null) sound.play(player); }
    }
    void playToEntrants(CompetitionSounds sound, int seconds) {
        for (UUID id : entrants.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) sound.play(player, seconds);
        }
    }
    void rememberEntrant(UUID id, String name) { entrantNames.put(id, name); }
    void forgetEntrant(UUID id) { entrantNames.remove(id); damageTracker.forget(id); }
    public void manageBan(CommandSender sender, String type, String target, String reason, boolean remove) {
        String actorName = sender.getName();
        SchedulerUtil.supplyAsync(() -> {
            try {
                var resolved = repository.resolveSubject(type, target);
                if (resolved.isEmpty()) return "not-found";
                if (remove) return repository.unban(type, resolved.get()) ? "unbanned" : "not-banned";
                repository.setBan(type, resolved.get(), reason, actorName);
                return "banned";
            } catch (Exception exception) { throw new CompletionException(exception); }
        }).whenComplete((result, error) -> SchedulerUtil.runGlobal(() -> {
            if (error != null) {
                plugin.getLogger().warning("比赛封禁管理失败：" + error.getMessage());
                sendAdminMessage(sender, "competition.admin-error", Map.of());
            } else sendAdminMessage(sender, "competition.admin-" + result,
                    Map.of("type", type.equals("PLAYER") ? "玩家" : "团队", "target", target));
        }));
    }
    private void sendAdminMessage(CommandSender sender, String key, Map<String, String> values) {
        if (sender instanceof Player player) SchedulerUtil.runAtEntity(player, () -> {
            if (player.isOnline()) plugin.messages().send(player, key, values);
        });
        else plugin.messages().send(sender, key, values);
    }
}
