import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

/** 真实 SQLite 事务验证；经济提供者行为另在隔离 Folia 用模拟器检查。 */
public final class CloudTeamProfessionChangeVerification {
    private static int checks;
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("cloudteam-change");
        var mysql=new StorageSettings.MysqlSettings("localhost",3306,"unused","","",false,5000,"unused.jar","https://example.invalid");
        var db=new DatabaseManager(dir,java.util.logging.Logger.getAnonymousLogger(),new StorageSettings(StorageSettings.Type.SQLITE,"change.db",mysql,1,5000));
        try {
            db.initialize();
            var teams=new TeamRepository(db,new TeamSettings(10,2,List.of(100L,200L,300L,400L,500L,600L,700L,800L,900L,0L),true));
            var changes=new ProfessionChangeRepository(db);
            UUID player=UUID.randomUUID();
            check(changes.reserve(player,ProfessionType.FISHER,10000).status().equals("not-member"),"非成员不能付费换职");
            teams.saveProfession(player,"Tester",ProfessionType.ARCHITECT);
            var reservation=teams.reserveTeam(player,"Tester","换职验证","换职验证",new TeamTier(3,0),0);
            teams.activateReservedTeam(reservation.teamId(),reservation.paymentId(),player,"Tester");
            check(changes.reserve(player,ProfessionType.ARCHITECT,10000).status().equals("same"),"相同职业不收费");
            try { teams.saveProfession(player,"Tester",ProfessionType.FISHER); throw new AssertionError("免费绕过收费"); }
            catch(java.sql.SQLException expected){checks++;}
            var settings=new ProfessionSettings(true,10,10000,List.of(100L,200L,300L,400L,500L,600L,700L,800L,900L,0L),Map.of(),Map.of());
            check(teams.gainProfessionExperience(player,"Tester",ProfessionType.ARCHITECT,170,LocalDate.now(),settings).newLevel()==2,"旧职业升级");
            teams.claimProfessionMilestone(player,ProfessionType.ARCHITECT,2);
            var tasks=new TeamTaskRepository(db);
            long now=System.currentTimeMillis();
            var completed=tasks.createProfessionTask(player,reservation.teamId(),TeamTaskType.ARCHITECT_DAILY,1,3600,now).orElseThrow();
            tasks.addProgress(player,completed.id(),completed.type(),1,now+1);
            tasks.createProfessionTask(player,reservation.teamId(),TeamTaskType.ARCHITECT_ADVANCED,20,3600,now+2).orElseThrow();
            var first=changes.reserve(player,ProfessionType.FISHER,10000);
            check(first.status().equals("ready")&&first.request().cost()==10000,"费用快照");
            check(changes.reserve(player,ProfessionType.FISHER,10000).status().equals("busy"),"跨服重复预留被拒绝");
            check(teams.gainProfessionExperience(player,"Tester",ProfessionType.ARCHITECT,99,LocalDate.now(),settings).status()==ProfessionGainResult.Status.NOT_SELECTED,"付款期间暂停经验");
            check(changes.transition(first.request(),"PREPARED","DEBITING"),"扣款前持久状态");
            check(!changes.transition(first.request(),"PREPARED","DEBITING"),"同一请求不重复扣款");
            check(changes.transition(first.request(),"DEBITING","DEBITED"),"扣款后持久状态");
            long oldEvent=System.currentTimeMillis();
            check(changes.commit(first.request(),"Tester"),"已付款提交");
            var profile=teams.findProfile(player,"Tester");
            check(profile.profession()==ProfessionType.FISHER&&profile.professionLevel()==0&&profile.professionExperience()==0,"新职业0级0经验");
            check(tasks.findActive(player,System.currentTimeMillis()).isEmpty(),"旧职业任务已结束");
            check(tasks.dailyStatus(player,now+3).completedTiers().contains(1),"不清当天档位限制");
            check(teams.findTeamByPlayer(player).orElseThrow().level()==1,"团队等级不变");
            check(teams.gainProfessionExperience(player,"Tester",ProfessionType.ARCHITECT,99,LocalDate.now(),settings).status()==ProfessionGainResult.Status.NOT_SELECTED,"旧职业事件被拒绝");
            check(teams.gainProfessionExperience(player,"Tester",ProfessionType.FISHER,100,LocalDate.now(),settings,oldEvent).status()==ProfessionGainResult.Status.NOT_SELECTED,"旧时间快照被拒绝");
            var level=teams.gainProfessionExperience(player,"Tester",ProfessionType.FISHER,100,LocalDate.now(),settings,System.currentTimeMillis()+1);
            check(level.newLevel()==1&&level.newExperience()==0,"0级正常升到1级");
            var back=changes.reserve(player,ProfessionType.ARCHITECT,10000).request();
            changes.transition(back,"PREPARED","DEBITING");changes.transition(back,"DEBITING","DEBITED");
            check(changes.commit(back,"Tester"),"切回旧职业");
            check(teams.findProfile(player,"Tester").professionLevel()==0,"旧职业等级不继承");
            check(teams.findProfessionProgress(player,ProfessionType.ARCHITECT).dailyExperience()==170,"旧职业每日经验上限不清");
            check(!teams.claimProfessionMilestone(player,ProfessionType.ARCHITECT,2),"旧里程碑不能重复领取");
            // 真实双连接竞争，只有一个请求可取得支付锁。
            try(var pool=Executors.newFixedThreadPool(2)) {
                var start=new CountDownLatch(1);
                var results=java.util.stream.IntStream.range(0,2).mapToObj(i->pool.submit(()->{start.await();return changes.reserve(player,ProfessionType.FISHER,10000);})).toList();
                start.countDown();int count=0;ProfessionChangeRepository.Request active=null;
                for(var result:results){var value=result.get(10,TimeUnit.SECONDS);if(value.request()!=null){count++;active=value.request();}}
                check(count==1,"并发请求只有一个取得支付锁");
                check(changes.transition(active,"PREPARED","DEBITING")&&changes.transition(active,"DEBITING","CANCELLED"),"余额不足/退休取消可释放锁");
            }
            var unfinished=changes.reserve(player,ProfessionType.FISHER,10000).request();
            changes.transition(unfinished,"PREPARED","DEBITING");
            db.close();db.initialize();
            check(new ProfessionChangeRepository(db).reserve(player,ProfessionType.FISHER,10000).status().equals("busy"),"重启后未知扣款锁仍在");
            check(changes.transition(unfinished,"DEBITING","DEBITED"),"模拟已扣款");
            check(teams.disbandTeam(reservation.teamId(),player).success(),"扣款后团队状态失效");
            check(!changes.commit(unfinished,"Tester"),"不向已退出成员提交转职");
            check(changes.transition(unfinished,"DEBITED","REFUNDING"),"明确业务失效才进入补偿");
            check(!changes.transition(unfinished,"DEBITED","REFUNDING"),"不可重复发起退款");
            check(changes.transition(unfinished,"REFUNDING","REFUNDED"),"退款结果持久化");
            System.out.println("Profession change: "+checks+" checks PASS");
        } finally {
            db.close();
            try(var files=Files.walk(dir)){for(var file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}
        }
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;}
}
