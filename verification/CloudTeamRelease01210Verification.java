import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import com.cloudxmc.cloudteam.storage.*;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.logging.Logger;

/** 配置迁移保值、真实 SQLite 管理事务/签到/重载任务记录及队名绕过回归。 */
public final class CloudTeamRelease01210Verification {
    private static int checks;
    public static void main(String[] args) throws Exception {
        configs(); names(); database();
        System.out.println("CloudTeam 0.12.10 PASS: " + checks + " assertions: config retention/comments, names, admin transactions, checkin dates and task cleanup.");
    }
    private static YamlConfiguration yaml(String path) throws Exception {
        var value = new YamlConfiguration(); value.load(Path.of("src/main/resources/" + path).toFile()); return value;
    }
    private static void configs() throws Exception {
        var defaults = yaml("config/team-creation.yml");
        var old = new YamlConfiguration();
        old.loadFromString("# 我的注释\nteam-creation:\n  # 自定义冷却\n  membership-cooldown-seconds: 1234\n  broadcast-on-create: false\n  tiers:\n    '3':\n      cost: 777\nunknown: keep\n");
        var changes = ConfigDefaults.supplement(old, defaults, "config/team-creation.yml");
        check(old.getLong("team-creation.membership-cooldown-seconds") == 1234, "preserve cooldown");
        check(!old.getBoolean("team-creation.broadcast-on-create"), "preserve false");
        check(old.getLong("team-creation.tiers.3.cost") == 777, "preserve prices");
        check(old.getString("unknown").equals("keep"), "preserve unknown");
        check(old.saveToString().contains("自定义冷却"), "preserve comments");
        check(old.getComments("team-creation.invitation-validity-seconds").stream().anyMatch(s -> s.contains("秒")), "add Chinese comments");
        check(changes.contains("team-creation.upgrade-costs.4"), "upgrade prices visible");
        check(ConfigDefaults.supplement(old, defaults, "config/team-creation.yml").isEmpty(), "idempotence");
        var missing = new YamlConfiguration(); ConfigDefaults.supplement(missing, defaults, "config/team-creation.yml");
        check(missing.getLong("team-creation.membership-cooldown-seconds") == 3600, "missing cooldown filled");
        var creation = new CreationSettings(null);
        var costs = CreationSettings.class.getDeclaredField("upgradeCosts"); costs.setAccessible(true);
        costs.set(creation, Map.of(4, 50000L, 5, 100000L));
        check(creation.upgradeCost(3,4) == 50000 && creation.upgradeCost(4,5) == 100000
                && creation.upgradeCost(3,5) == 150000, "same costs for preview and withdrawal");
        var main = yaml("config.yml");
        var custom = new YamlConfiguration(); custom.set("professions.level-required-experience", List.of(9,8,7));
        ConfigDefaults.supplement(custom, main, "config.yml");
        check(custom.getIntegerList("professions.level-required-experience").equals(List.of(9,8,7)), "custom curve retained");
        var legacy = new YamlConfiguration(); legacy.set("professions.level-required-experience", List.of(100,160,240,340,460,600,760,940,1140,0));
        ConfigDefaults.supplement(legacy, main, "config.yml");
        check(legacy.getIntegerList("professions.level-required-experience").equals(main.getIntegerList("professions.level-required-experience")), "old curve migrated");
        check(main.getIntegerList("professions.level-required-experience").stream().mapToLong(Integer::longValue).sum() == 130000L, "curve sum");
        var customTasks = new YamlConfiguration(); customTasks.set("professions.architect.tasks.1.target", 999);
        ConfigDefaults.supplement(customTasks, yaml("config/profession-tasks.yml"), "config/profession-tasks.yml");
        check(!customTasks.contains("professions.architect.tasks.1.rule", true), "custom legacy task filter unchanged");
        var help = yaml("menus/玩法说明.yml");
        check(!help.contains("items.safety"), "safety removed");
        int slot=20; for (String key : List.of("profession","uniqueness","team-level","checkin","team-chat"))
            check(help.getInt("items." + key + ".slot") == slot++, "five aligned items " + key);
    }
    private static void names() throws Exception {
        var rules = new TeamNameRules(null); rules.apply(yaml("config/team-name-rules.yml"));
        var validator = new TeamNameValidator(rules);
        for (String name : List.of("&l云朵", "&L云朵", "<bold>云朵</bold>", "<b>云朵</b>", "<bold:true>云朵</bold>", "＆ｌ云朵"))
            check(validator.validate(name).failure() == TeamNameValidator.Failure.BOLD_NOT_ALLOWED, "bold blocked " + name);
        for (String name : List.of("官方", "官&f方", "官\u200B方", "官 方", "官·方", "<red>官</red>方", "管理员"))
            check(!validator.validate(name).valid(), "sensitive blocked " + name);
        check(validator.validate("&f云朵").valid(), "color allowed");
        check(validator.lookupKey("<bold>官方</bold>").equals("官方"), "old names administrable");
    }
    private static void database() throws Exception {
        var folder = Files.createTempDirectory("cloudteam-01210-");
        var mysql = new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"unused", "https://example.invalid");
        var db = new DatabaseManager(folder, Logger.getAnonymousLogger(), new StorageSettings(StorageSettings.Type.SQLITE,"test.db",mysql,1,5000));
        db.initialize();
        var teamSettings = new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true);
        var config = new CloudTeamConfig(null);
        var field = CloudTeamConfig.class.getDeclaredField("team"); field.setAccessible(true); field.set(config, teamSettings);
        field = CloudTeamConfig.class.getDeclaredField("memberSettings"); field.setAccessible(true); field.set(config, new MemberSettings(100,10,5,600,25,100,25));
        var teams = new TeamRepository(db,teamSettings); var admin = new TeamAdminRepository(db,teams,config); var tasks = new TeamTaskRepository(db);
        professionCurve(teams);
        UUID uuid=UUID.randomUUID(), actor=UUID.randomUUID();
        teams.saveProfession(uuid,"Tester",ProfessionType.ARCHITECT);
        var reservation = teams.reserveTeam(uuid,"Tester","审查测试","审查测试",new TeamTier(3,0L),0L);
        teams.activateReservedTeam(reservation.teamId(),reservation.paymentId(),uuid,"Tester");
        UUID team=reservation.teamId();
        check(!teams.hasCheckedIn(uuid,LocalDate.of(2026,11,12)), "before checkin");
        check(teams.checkIn(uuid,team,LocalDate.of(2026,11,12),50,"default").status()==CheckinResult.Status.SUCCESS, "checkin");
        check(teams.hasCheckedIn(uuid,LocalDate.of(2026,11,12)), "after checkin");
        check(!teams.hasCheckedIn(uuid,LocalDate.of(2026,11,13)), "new day checkin");
        check(teams.checkIn(uuid,team,LocalDate.of(2026,11,12),50,"default").status()==CheckinResult.Status.ALREADY_CHECKED_IN, "duplicate denied");
        check(!admin.change(team,TeamAdminAction.LEVEL,11,actor,"Admin").success(), "invalid level");
        check(admin.change(team,TeamAdminAction.LEVEL,10,actor,"Admin").success(), "set level 10");
        check(!admin.change(team,TeamAdminAction.EXPERIENCE,1,actor,"Admin").success(), "max level exp rejected");
        check(admin.change(team,TeamAdminAction.LEVEL,3,actor,"Admin").success(), "set level 3");
        check(admin.change(team,TeamAdminAction.EXPERIENCE,239,actor,"Admin").success(), "set current exp");
        check(!admin.change(team,TeamAdminAction.EXPERIENCE,240,actor,"Admin").success(), "exp boundary");
        check(teams.findTeamById(team).orElseThrow().experience()==239, "rollback preserves old value");
        check(admin.change(team,TeamAdminAction.CAPACITY,5,actor,"Admin").success(), "admin capacity");
        long now=System.currentTimeMillis();
        var completed=tasks.createProfessionTask(uuid,team,TeamTaskType.ARCHITECT_DAILY,1,3600,now).orElseThrow();
        tasks.addProgress(uuid,completed.id(),completed.type(),1,now+1);
        var active=tasks.createProfessionTask(uuid,team,TeamTaskType.ARCHITECT_ADVANCED,100,3600,now+2).orElseThrow();
        tasks.abandonActiveBefore(uuid,now+3);
        check(tasks.findActive(uuid,now+4).isEmpty(), "reload stops active task");
        check(tasks.dailyStatus(uuid,now+4).completedTiers().contains(1), "completed daily record retained");
        check(admin.change(team,TeamAdminAction.DELETE,0,actor,"Admin").success(), "delete team");
        check(teams.findTeamById(team).isEmpty() && teams.findTeamByPlayer(uuid).isEmpty(), "team and membership removed");
        check(teams.findProfile(uuid,"Tester").profession()==null, "personal profession reset");
        check(teams.hasCheckedIn(uuid,LocalDate.of(2026,11,12)), "delete cannot reset daily checkin");
        check(!admin.change(team,TeamAdminAction.DELETE,0,actor,"Admin").success(), "duplicate delete rejected");
        db.close();
    }
    /** 使用真实 SQLite 验证升级边界、日上限以及旧玩家保留进度。 */
    private static void professionCurve(TeamRepository teams) throws Exception {
        var main = yaml("config.yml");
        var requirements = main.getLongList("professions.level-required-experience");
        var settings = new ProfessionSettings(true, 10, main.getLong("professions.daily-experience-cap"),
                requirements, Map.of(), Map.of());
        UUID uuid = UUID.randomUUID();
        teams.saveProfession(uuid, "CurveTest", ProfessionType.ARCHITECT);
        LocalDate start = LocalDate.of(2026, 11, 12);
        var gain = teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 999, start, settings);
        check(gain.newLevel() == 1 && gain.newExperience() == 999, "new threshold cannot upgrade early");
        gain = teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 1, start, settings);
        check(gain.newLevel() == 2 && gain.newExperience() == 0, "exact first level threshold");
        gain = teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 5000, start, settings);
        check(gain.gainedExperience() == 1000 && gain.dailyExperience() == 2000, "oversized grant clipped by daily cap");
        check(teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 1, start, settings).status()
                == ProfessionGainResult.Status.DAILY_CAP_REACHED, "same day further growth denied");
        for (int day = 1; day < 64; day++) {
            gain = teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 2000, start.plusDays(day), settings);
            check(gain.gainedExperience() == 2000, "daily cap resets on day " + day);
        }
        check(gain.newLevel() == 9 && gain.newExperience() == 36000, "64 full days cannot reach max");
        gain = teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 2000, start.plusDays(64), settings);
        check(gain.newLevel() == 10 && gain.newExperience() == 0, "65 full days reach max");
        check(teams.gainProfessionExperience(uuid, "CurveTest", ProfessionType.ARCHITECT, 2000, start.plusDays(65), settings).status()
                == ProfessionGainResult.Status.MAX_LEVEL, "max level stops growth");
        UUID oldPlayer = UUID.randomUUID();
        teams.saveProfession(oldPlayer, "LegacyTest", ProfessionType.ARCHITECT);
        var oldSettings = new ProfessionSettings(true, 10, 2000,
                List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L), Map.of(), Map.of());
        teams.gainProfessionExperience(oldPlayer, "LegacyTest", ProfessionType.ARCHITECT, 150, start, oldSettings);
        gain = teams.gainProfessionExperience(oldPlayer, "LegacyTest", ProfessionType.ARCHITECT, 2, start, settings);
        check(gain.oldLevel() == 2 && gain.newLevel() == 2 && gain.newExperience() == 52,
                "existing level and accumulated experience survive new curve");
    }
    private static void check(boolean ok, String name) { checks++; if(!ok) throw new AssertionError(name); }
}
