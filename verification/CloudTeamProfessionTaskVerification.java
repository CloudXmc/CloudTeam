import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;

/** 检查玩家可观察结果：职业隔离、每日三档、跨午夜、换队和并发领取。 */
public final class CloudTeamProfessionTaskVerification {
    public static void main(String[] args) throws Exception {
        var yaml = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/config/profession-tasks.yml").toFile());
        var tasks = ProfessionTaskSettings.from(yaml);
        for (var profession : ProfessionType.values()) {
            var choices = tasks.forProfession(profession);
            require(choices.size() == 3, "职业没有三档委托：" + profession);
            require(choices.stream().map(d -> d.type().tier()).distinct().count() == 3, "档位重复");
            require(choices.stream().map(ProfessionTaskDefinition::material).distinct().count() == 3, "图标重复");
            require(choices.stream().allMatch(d -> !d.description(d.target()).contains("{goal}")), "目标未解析");
        }
        var mysql = new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,
                "lib/mariadb.jar","https://example.invalid");
        var db = new DatabaseManager(Files.createTempDirectory("cloudteam-profession-tasks"),
                Logger.getAnonymousLogger(), new StorageSettings(StorageSettings.Type.SQLITE,"tasks.db",mysql,1,5000));
        db.initialize();
        var teamSettings = new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true);
        var teams = new TeamRepository(db, teamSettings);
        var repo = new TeamTaskRepository(db);
        UUID uuid = UUID.randomUUID();
        teams.saveProfession(uuid,"Tester",ProfessionType.ARCHITECT);
        var reserved = teams.reserveTeam(uuid,"Tester","每日测试","每日测试",new TeamTier(3,0L),0L);
        require(reserved.success(), "创建测试团队失败");
        teams.activateReservedTeam(reserved.teamId(), reserved.paymentId(), uuid, "Tester");
        UUID team = reserved.teamId();
        long beforeMidnight = ZonedDateTime.of(2026,11,12,23,59,40,0,ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        expect(TaskEligibilityException.Reason.WRONG_PROFESSION,
                () -> repo.createProfessionTask(uuid,team,TeamTaskType.FISHER_DAILY,2,3600,beforeMidnight));
        expect(TaskEligibilityException.Reason.NOT_IN_TEAM,
                () -> repo.createProfessionTask(uuid,UUID.randomUUID(),TeamTaskType.ARCHITECT_DAILY,2,3600,beforeMidnight));
        var first = repo.createProfessionTask(uuid,team,TeamTaskType.ARCHITECT_DAILY,2,3600,beforeMidnight).orElseThrow();
        require(repo.addProgress(uuid,first.id(),TeamTaskType.FISHER_DAILY,2,beforeMidnight+1000)
                .status() == TeamTaskRepository.ProgressStatus.NONE, "钓鱼推进建筑任务");
        require(repo.addProgress(uuid,first.id(),first.type(),2,beforeMidnight+2000).completed(), "有效行为未完成");
        expect(TaskEligibilityException.Reason.DAILY_COMPLETED,
                () -> repo.createProfessionTask(uuid,team,first.type(),2,3600,beforeMidnight+3000));
        var changes = new ProfessionChangeRepository(db);
        var request = changes.reserve(uuid,ProfessionType.FISHER,10000).request();
        require(request != null && changes.transition(request,"PREPARED","DEBITING")
                && changes.transition(request,"DEBITING","DEBITED") && changes.commit(request,"Tester"), "付费换职事务失败");
        expect(TaskEligibilityException.Reason.DAILY_COMPLETED,
                () -> repo.createProfessionTask(uuid,team,TeamTaskType.FISHER_DAILY,2,3600,beforeMidnight+4000));
        var advanced = repo.createProfessionTask(uuid,team,TeamTaskType.FISHER_ADVANCED,2,3600,beforeMidnight+5000).orElseThrow();
        require(repo.addProgress(uuid,advanced.id(),advanced.type(),2,beforeMidnight+6000).completed(), "其他档位被锁");
        repo.deleteForPlayer(uuid);
        repo.deleteForTeam(team);
        require(repo.dailyStatus(uuid,beforeMidnight+7000).completedTiers().equals(Set.of(1,2)), "清理删除当天次数");
        require(teams.disbandTeam(team,uuid).success(), "解散失败");
        teams.saveProfession(uuid,"Tester",ProfessionType.FISHER);
        var nextTeam = teams.reserveTeam(uuid,"Tester","新队测试","新队测试",new TeamTier(3,0L),0L);
        teams.activateReservedTeam(nextTeam.teamId(), nextTeam.paymentId(), uuid, "Tester");
        expect(TaskEligibilityException.Reason.DAILY_COMPLETED,
                () -> repo.createProfessionTask(uuid,nextTeam.teamId(),TeamTaskType.FISHER_DAILY,2,3600,beforeMidnight+8000));
        long midnight = TaskDailyStatus.window(beforeMidnight).nextReset();
        require(repo.dailyStatus(uuid,midnight-1).completedTiers().size()==2, "午夜前次数过早刷新");
        require(repo.dailyStatus(uuid,midnight).completedTiers().isEmpty(), "0点未刷新");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var futures = java.util.stream.IntStream.range(0,2).mapToObj(i -> pool.submit(() -> {
                start.await();
                return repo.createProfessionTask(uuid,nextTeam.teamId(),TeamTaskType.FISHER_DAILY,2,3600,midnight+1).isPresent();
            })).toList();
            start.countDown();
            int accepted = 0;
            for (var future : futures) if (future.get(10,TimeUnit.SECONDS)) accepted++;
            require(accepted==1, "并发领取多个任务");
        }
        var overnight = repo.findActive(uuid,midnight+2).orElseThrow();
        require(repo.addProgress(uuid,overnight.id(),overnight.type(),2,midnight+3).completed(), "次日任务不能完成");
        require(repo.dailyStatus(uuid,midnight+4).completedTiers().equals(Set.of(1)), "完成日期记入错误");
        db.close();
        System.out.println("CloudTeam profession tasks: 10 professions, 30 tasks, daily tiers, midnight, team reset and concurrency OK");
    }
    private interface SqlCall { Object run() throws Exception; }
    private static void expect(TaskEligibilityException.Reason reason, SqlCall call) throws Exception {
        try { call.run(); throw new AssertionError("未拒绝：" + reason); }
        catch (TaskEligibilityException rejected) { require(rejected.reason()==reason,"错误拒绝原因"); }
    }
    private static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
}
