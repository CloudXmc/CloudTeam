import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.gui.TeamLogFormatter;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Logger;

/** 日志翻译、旧数据兼容、目标语义与用户文本安全；使用临时 SQLite 验证真实写入格式。 */
public final class CloudTeamLogVerification {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static TeamLogFormatter formatter;
    private static int checks;

    public static void main(String[] args) throws Exception {
        var yaml = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/messages.yml").toFile());
        formatter = new TeamLogFormatter((key, values) -> {
            String text = yaml.getString(key);
            if (text == null) throw new AssertionError("Missing message: " + key);
            for (var value : values.entrySet()) text = text.replace("{" + value.getKey() + "}", value.getValue());
            return text;
        });
        Map<String, String> labels = Map.ofEntries(
                Map.entry("INVITE", "发送邀请"), Map.entry("JOIN_ACCEPT", "接受邀请"),
                Map.entry("INVITE_DECLINE", "拒绝邀请"), Map.entry("APPLICATION", "提交申请"),
                Map.entry("APPLICATION_ACCEPT", "同意申请"), Map.entry("APPLICATION_DECLINE", "拒绝申请"),
                Map.entry("ROLE", "职位调整"), Map.entry("TRANSFER", "转让队长"),
                Map.entry("KICK", "移出成员"), Map.entry("LEAVE", "成员退出"),
                Map.entry("RENAME", "团队改名"), Map.entry("NOTICE", "更新公告"),
                Map.entry("DESCRIPTION", "更新描述"), Map.entry("SETTINGS", "更新设置"),
                Map.entry("LOGO", "更新队标"), Map.entry("RECRUITING", "调整招募"), Map.entry("TIER", "升级档位"));
        labels.forEach((action, expected) -> require(display(action, "").get("log_type").equals(expected), action));
        for (String mode : List.of("APPLICATION", "INVITE")) {
            for (boolean fire : List.of(true, false)) for (boolean chat : List.of(true, false)) {
                String old = new TeamSettingsSnapshot(TeamSettingsSnapshot.JoinMode.valueOf(mode), fire, chat).toString();
                var actual = display("SETTINGS", old);
                String detail = plain(actual.get("log_detail"));
                require(detail.equals("入队：" + (mode.equals("APPLICATION") ? "申请加入" : "仅限邀请")
                        + "；友伤：" + (fire ? "开启" : "关闭") + "；聊天：" + (chat ? "开启" : "关闭")), "settings " + old);
                require(actual.get("log_target").equals("—"), "settings is not related member");
            }
        }
        require(display("SETTINGS", "damaged=true").get("log_detail").contains("旧记录"), "malformed old settings fallback");
        require(display("TIER", "3 -> 5").get("log_detail").equals("成员上限：3 人 → 5 人"), "tier formatting");
        require(display("RECRUITING", "停止招募").get("log_detail").equals("已停止招募"), "recruiting formatting");
        require(display("INVITE", "邀请 Friend").get("log_target").equals("Friend"), "invited member");
        require(display("KICK", "Friend").get("log_detail").equals("将 Friend 移出团队"), "kick detail");
        require(display("APPLICATION", "hello").get("log_target").equals("Leader"), "application target is actor");
        require(display("RENAME", "<gradient:#FFD36E:#FF8A65>云朵</gradient>").get("log_detail").equals("新队名：云朵"), "MiniMessage name");
        require(display("RENAME", "&6§l云朵").get("log_detail").equals("新队名：云朵"), "legacy name");
        String malicious = "<click:run_command:'/op Test'><red>欢迎</red></click>";
        String notice = display("NOTICE", MINI.escapeTags(malicious)).get("log_detail");
        require(plain(notice).equals(malicious), "escaped notice decodes exactly once");
        require(noInteractions(MINI.deserialize(notice)), "notice cannot inject interactions");
        String application = display("APPLICATION", malicious).get("log_detail");
        require(plain(application).equals(malicious) && noInteractions(MINI.deserialize(application)), "raw application text stays literal");
        require(plain(display("NOTICE", "a\nb\tc").get("log_detail")).equals("a b c"), "single line controls");
        require(display("NOTICE", "").get("log_detail").equals("已清空内容"), "cleared notice");
        require(display("FUTURE_ACTION", "InternalRecord[foo=true]").get("log_type").equals("团队操作"), "unknown action fallback");
        require(display(null, null).get("log_type").equals("团队操作"), "null-safe old record");
        database();
        System.out.println("CloudTeam logs PASS: " + checks + " checks, 17 action labels, 8 setting combinations, old rows, targets and literal-safe text.");
    }

    private static void database() throws Exception {
        Path folder = Files.createTempDirectory("cloudteam-logs-");
        var mysql = new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"lib/mysql.jar","https://example.invalid");
        var database = new DatabaseManager(folder, Logger.getAnonymousLogger(), new StorageSettings(StorageSettings.Type.SQLITE,"test.db",mysql,1,5000));
        database.initialize();
        try {
            var repository = new TeamRepository(database, new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
            UUID leader = UUID.randomUUID();
            var team = repository.reserveTeam(leader,"Leader","测试","测试",new TeamTier(3,0),0);
            require(team.success(), "reserve");
            repository.activateReservedTeam(team.teamId(),team.paymentId(),leader,"Leader");
            require(repository.updateSettings(team.teamId(),leader,new TeamSettingsSnapshot(TeamSettingsSnapshot.JoinMode.INVITE,false,true)).success(), "write settings");
            require(repository.updateRecruiting(team.teamId(),leader,false).success(), "write recruiting");
            require(repository.upgradeTier(team.teamId(),leader,3,4).success(), "write tier");
            require(repository.updateName(team.teamId(),leader,"<gold>新队名</gold>","新队名").success(), "write rename");
            String notice=MINI.escapeTags("公告 <red>原文");
            require(repository.updateNotice(team.teamId(),leader,notice).success(), "write notice");
            var logs=repository.listLogs(team.teamId(),10);
            require(logs.size()==5 && repository.countLogs(team.teamId())==5, "logs retained");
            for (var entry:logs) {
                var local=formatter.placeholders(entry);
                require(!plain(local.get("log_type")).matches("[A-Z_]+"), "stored action translated");
                require(local.get("log_target").equals("—"), "non-member action has no member");
                if(entry.actionType().equals("SETTINGS")) {
                    require(entry.detail().startsWith("TeamSettingsSnapshot["), "raw old format retained");
                    require(local.get("log_detail").contains("仅限邀请"), "real settings localized");
                }
                if(entry.actionType().equals("NOTICE")) require(plain(local.get("log_detail")).equals("公告 <red>原文"), "real notice not double escaped");
            }
        } finally { database.close(); }
    }
    private static Map<String,String> display(String type, String detail) {
        return formatter.placeholders(new TeamLogEntry(UUID.randomUUID(),UUID.randomUUID(),"Leader",type,detail,0));
    }
    private static String plain(String mini) { return PLAIN.serialize(MINI.deserialize(mini)); }
    private static boolean noInteractions(Component component) {
        return component.clickEvent()==null && component.hoverEvent()==null && component.insertion()==null
                && component.children().stream().allMatch(CloudTeamLogVerification::noInteractions);
    }
    private static void require(boolean result,String label) {
        if(!result) throw new AssertionError(label);
        checks++;
    }
}
