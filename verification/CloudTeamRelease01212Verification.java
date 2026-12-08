import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.gui.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TeamService;
import com.cloudxmc.cloudteam.util.DurationText;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;
import java.util.*;

/** 回归服主默认资源保值、配置精确迁移和真实报价变量。 */
public final class CloudTeamRelease01212Verification {
    private static int checks;
    public static void main(String[] args) throws Exception {
        var defaults = yaml("config/team-creation.yml");
        String key = "team-creation.invitation-validity-seconds";
        check(defaults.getLong(key) == 259200, "new invitations default to three days");
        check(defaults.getBoolean("team-creation.broadcast-on-level-up"), "level broadcast enabled by default");
        var legacy = new YamlConfiguration(); legacy.set(key, 60); legacy.set("unknown", "keep");
        ConfigDefaults.supplement(legacy, defaults, "config/team-creation.yml");
        check(legacy.getLong(key) == 259200, "legacy minute migrated");
        check(legacy.getString("unknown").equals("keep"), "unknown keys preserved");
        check(legacy.getComments(key).stream().anyMatch(s -> s.contains("3 天")), "migration comments updated");
        check(ConfigDefaults.supplement(legacy, defaults, "config/team-creation.yml").isEmpty(), "migration idempotent");
        var custom = new YamlConfiguration(); custom.set(key, 172800); custom.set("team-creation.broadcast-on-level-up", false);
        ConfigDefaults.supplement(custom, defaults, "config/team-creation.yml");
        check(custom.getLong(key) == 172800, "custom invitation validity retained");
        check(!custom.getBoolean("team-creation.broadcast-on-level-up"), "custom broadcast toggle retained");
        check(defaults.getLong("team-creation.application-validity-seconds") == 86400, "application duration unchanged");
        check(defaults.getLong("team-creation.confirmation-timeout-seconds") == 60, "create confirmation unchanged");
        var messages = yaml("messages.yml");
        var oldMessage = new YamlConfiguration(); oldMessage.set("team.target-online", "<green>{player} 已在线，邀请将在 60 秒后失效。</green>");
        ConfigDefaults.supplement(oldMessage, messages, "messages.yml");
        check(!oldMessage.getString("team.target-online").contains("60"), "old misleading default message migrated");
        var customMessage = new YamlConfiguration(); customMessage.set("team.target-online", "自定义邀请提示");
        ConfigDefaults.supplement(customMessage, messages, "messages.yml");
        check(customMessage.getString("team.target-online").equals("自定义邀请提示"), "custom message preserved");
        var creation = new CreationSettings(null);
        field(creation, "tiers", Map.of(3, new TeamTier(3, 1234), 4, new TeamTier(4, 5678), 5, new TeamTier(5, 99999)));
        field(creation, "invitationValiditySeconds", 259200L);
        var checkin = new CheckinSettings(50, 1.25, 1.5, "default", "vip", "svip");
        var professions = new ProfessionSettings(true, 10, 2000, List.of(1000L,2000L,4000L,7000L,11000L,16000L,22000L,29000L,38000L,0L),Map.of(),Map.of());
        var resolver = new MenuPlaceholderService(creation,checkin,new TeamService(new CloudTeamConfig(null),creation,null,null,null,null),professions);
        var context = new MenuContext(UUID.randomUUID(),"Viewer",null,null,0,null,0,"default","","","",null,Map.of("checkin_status","今日已签到"));
        check(resolver.resolve("<three_player_cost>|<four_player_cost>|<five_player_cost>",context).equals("1,234|5,678|99,999"), "prices resolve real custom configuration");
        check(resolver.resolve("<invitation_validity>",context).equals("3 天"), "invitation duration resolves configuration");
        check(resolver.resolve("<checkin_status>",context).equals("今日已签到"), "real checkin status retained");
        check(resolver.resolve("<checkin_status>",context,Map.of("checkin_status","今日未签到")).equals("今日未签到"), "fresh page status overrides previous value");
        field(creation, "invitationValiditySeconds", 172800L);
        check(resolver.resolve("<invitation_validity>",context).equals("2 天"), "custom validity displayed without hardcoding");
        check(DurationText.seconds(259199).equals("2 天 23 小时"), "three-day remaining time compact");
        check(DurationText.seconds(3661).equals("1 小时 1 分钟"), "hours and minutes");
        check(DurationText.seconds(61).equals("1 分钟 1 秒"), "minute boundary");
        check(DurationText.seconds(-1).equals("0 秒"), "expired durations clamped");
        check(!yaml("menus/创建团队.yml").contains("items.name-summary"), "user removed duplicate name summary retained");
        check(!yaml("menus/团队等级.yml").contains("items.source"), "user removed growth-source icon retained");
        check(yaml("menus/团队签到.yml").getStringList("items.rules.lore").contains("<gray>会员玩家享有特殊加成</gray>"), "user checkin wording retained");
        for (String menu : List.of("团队管理.yml","邀请成员.yml","团队邀请.yml"))
            check(Files.readString(Path.of("src/main/resources/menus",menu)).contains("<invitation_validity>"), "dynamic validity in " + menu);
        check(!Files.readString(Path.of("src/main/resources/menus/团队邀请.yml")).contains("<expires_in> 秒"), "remaining time has one unit");
        var announcement = messages.getString("team.level-up-broadcast");
        check(announcement.contains("团队系统") && announcement.contains("{team}") && announcement.contains("{old_level}") && announcement.contains("{level}"), "broadcast template configurable with correct name and levels");
        check(!new TeamExperienceResult(UUID.randomUUID(),"test",1,2,2).leveledUp(), "no growth means no upgrade event");
        check(new TeamExperienceResult(UUID.randomUUID(),"test",500,1,3).leveledUp(), "multi-level growth is one committed result");
        commandLimits(); logRetention();
        System.out.println("CloudTeam 0.12.12 PASS: " + checks + " assertions.");
    }
    private static void commandLimits() throws Exception {
        var limiter = new com.cloudxmc.cloudteam.service.CommandRateLimiter(new CommandLimitSettings(true,1000,false));
        UUID one=UUID.randomUUID(), two=UUID.randomUUID();
        check(limiter.accept(one,0,false).allowed(), "first command admitted");
        var denied=limiter.accept(one,1,false);
        check(!denied.allowed() && denied.notifyPlayer() && denied.waitMillis()==999, "spam blocked before execution");
        check(!limiter.accept(one,2,false).notifyPlayer(), "warning flood suppressed");
        check(limiter.accept(two,2,false).allowed(), "different players independent");
        check(limiter.accept(one,1000,true).allowed(), "cooldown boundary permits next command");
        check(!limiter.accept(one,1001,true).allowed(), "admin limited by default");
        limiter.clear(one); check(limiter.accept(one,1001,false).allowed(), "quit removes session");
        limiter.configure(new CommandLimitSettings(true,1000,true));
        check(limiter.accept(one,0,true).allowed() && limiter.accept(one,1,true).allowed(), "configured admin bypass");
        limiter.configure(new CommandLimitSettings(false,1000,false));
        check(limiter.accept(one,0,false).allowed() && limiter.accept(one,1,false).allowed(), "disabled limiter permits commands");
        limiter.configure(new CommandLimitSettings(true,1000,false));
        var accepted=new java.util.concurrent.atomic.AtomicInteger();
        var workers=java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            var jobs=new ArrayList<java.util.concurrent.Future<?>>();
            for(int i=0;i<64;i++) jobs.add(workers.submit(() -> { if(limiter.accept(one,5000,false).allowed()) accepted.incrementAndGet(); }));
            for(var job:jobs) job.get(5,java.util.concurrent.TimeUnit.SECONDS);
        } finally { workers.shutdownNow(); }
        check(accepted.get()==1, "concurrent commands admit once atomically");
        limiter.configure(new CommandLimitSettings(true,100,false));
        limiter.accept(one,0,false); check(limiter.accept(one,1,false).notifyPlayer(), "first fast-interval warning shown");
        limiter.accept(one,100,false); check(!limiter.accept(one,101,false).notifyPlayer(), "subsecond successful commands do not reset warning throttle");
        limiter.close(); check(!limiter.accept(one,10000,false).allowed(), "closed service rejects old calls");
    }
    private static void logRetention() throws Exception {
        Path folder=Files.createTempDirectory("cloudteam-01212-logs-");
        var mysql=new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"unused","https://example.invalid");
        var db=new com.cloudxmc.cloudteam.storage.DatabaseManager(folder,java.util.logging.Logger.getAnonymousLogger(),new StorageSettings(StorageSettings.Type.SQLITE,"test.db",mysql,1,5000));
        try {
            db.initialize();
            var teams=new com.cloudxmc.cloudteam.storage.TeamRepository(db,new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
            var teamIds=new ArrayList<UUID>();
            for(int i=0;i<2;i++) {
                UUID owner=UUID.randomUUID(); String name="Retention"+i;
                teams.saveProfession(owner,name,ProfessionType.ARCHITECT);
                var reserved=teams.reserveTeam(owner,name,name,name,new TeamTier(3,0),0);
                teams.activateReservedTeam(reserved.teamId(),reserved.paymentId(),owner,name); teamIds.add(reserved.teamId());
            }
            long now=System.currentTimeMillis(); var retention=new TeamLogSettings(true,7,3600,true,2,10); long cutoff=retention.cutoff(now);
            check(now-cutoff==604800000L, "seven days measured as 168 hours");
            try(var connection=db.openConnection();var insert=connection.prepareStatement("INSERT INTO cloudteam_logs (id,team_id,actor_uuid,actor_name,action_type,detail,created_at) VALUES (?,?,?,?,?,?,?)")) {
                for(int i=0;i<8;i++) {
                    insert.setString(1,"retention-"+i); insert.setString(2,teamIds.get(i%2).toString()); insert.setString(3,UUID.randomUUID().toString());
                    insert.setString(4,"Tester"); insert.setString(5,"NOTICE"); insert.setString(6,"test");
                    insert.setLong(7,i<5?cutoff-100-i:i==5?cutoff:i==6?now:now+1000); insert.executeUpdate();
                }
            }
            var repo=new com.cloudxmc.cloudteam.storage.TeamLogCleanupRepository(db);
            check(repo.deleteExpiredBatch(cutoff,2)==2, "cleanup bounded first batch");
            check(repo.deleteExpiredBatch(cutoff,2)==2, "cleanup bounded second batch");
            check(repo.deleteExpiredBatch(cutoff,2)==1, "cleanup final old row");
            check(repo.deleteExpiredBatch(cutoff,2)==0, "cleanup idempotent");
            try(var connection=db.openConnection();var query=connection.createStatement();var rows=query.executeQuery("SELECT id FROM cloudteam_logs WHERE id LIKE 'retention-%' ORDER BY id")) {
                var remaining=new ArrayList<String>(); while(rows.next())remaining.add(rows.getString(1));
                check(remaining.equals(List.of("retention-5","retention-6","retention-7")), "cutoff boundary, recent and future logs retained across teams");
            }
            try(var connection=db.openConnection();var query=connection.createStatement();var rows=query.executeQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='index' AND name='idx_cloudteam_logs_created'")) {
                check(rows.next() && rows.getInt(1)==1,"retention query has time index");
            }
        } finally {
            db.close(); try(var stream=Files.walk(folder)) { for(var path:stream.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path); }
        }
    }
    private static YamlConfiguration yaml(String path) throws Exception {
        var yaml = new YamlConfiguration(); yaml.options().parseComments(true); yaml.load(Path.of("src/main/resources",path).toFile()); return yaml;
    }
    private static void field(Object target,String name,Object value) throws Exception {
        var field=target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target,value);
    }
    private static void check(boolean condition,String label) { checks++; if (!condition) throw new AssertionError(label); }
}
