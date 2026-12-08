import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.integration.TaskSidebarPresentation;
import com.cloudxmc.cloudteam.model.*;
import org.bukkit.configuration.file.YamlConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import java.io.File;
import java.util.*;

public final class CloudTeamSidebarVerification {
    public static void main(String[] args) {
        var messages = YamlConfiguration.loadConfiguration(new File("src/main/resources/messages.yml"));
        var config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config/profession-tasks.yml"));
        var definition = ProfessionTaskSettings.from(config).definition(TeamTaskType.ARCHITECT_CHALLENGE);
        long now = 1_000_000;
        var task = new TeamTaskRecord(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                definition.type(),"ACTIVE",255,256,now,now+301000,null);
        var values = TaskSidebarPresentation.values(task,definition,now,(key,replacements)->{
            String value = messages.getString(key);
            if(value==null) throw new AssertionError("缺消息："+key);
            for(var entry:replacements.entrySet()) value=value.replace("{"+entry.getKey()+"}",entry.getValue());
            return value;
        });
        require(values.get("percent").equals("99"),"未完成显示100%");
        require(values.get("profession").equals("建筑师") && values.get("tier").equals("挑战委托"),"职业/档位错误");
        require(values.get("target").contains("256") && !values.get("target").contains("{goal}"),"目标错误");
        require(values.get("remaining").contains("#9AD9EA"),"正常时间颜色错误");
        var mini = MiniMessage.miniMessage();
        for(var entry:messages.getConfigurationSection("team-task.sidebar").getValues(false).entrySet()) {
            String text=String.valueOf(entry.getValue());
            for(var value:values.entrySet()) text=text.replace("{"+value.getKey()+"}",value.getValue());
            mini.deserialize(text);
        }
        var legacy = YamlConfiguration.loadConfiguration(new File("src/main/resources/defaults/task-sidebar-legacy.yml"));
        var old = new YamlConfiguration(); old.createSection("team-task.sidebar",legacy.getValues(true));
        require(TaskSidebarStyleMigration.matchesLegacy(old,legacy),"旧默认样式无法升级");
        old.set("team-task.sidebar.task","自定义任务");
        require(!TaskSidebarStyleMigration.matchesLegacy(old,legacy),"自定义样式会被覆盖");
        require(TaskSidebarStyleMigration.applyStyle(old,messages,List.of(legacy)),"自定义侧栏缺少原行序");
        require(old.getString("team-task.sidebar.task").equals("自定义任务")
                && old.getStringList("team-task.sidebar.lines").size()==13,"自定义样式或原行序丢失");
        require(!TaskSidebarStyleMigration.applyStyle(old,messages,List.of(legacy)),"重复迁移改变自定义样式");
        var recent=YamlConfiguration.loadConfiguration(new File("src/main/resources/defaults/task-sidebar-0.12.12.yml"));
        var installed=new YamlConfiguration(); installed.createSection("team-task.sidebar",recent.getValues(true));
        require(TaskSidebarStyleMigration.applyStyle(installed,messages,List.of(legacy,recent)),"最近默认未迁移");
        require(installed.getStringList("team-task.sidebar.lines").size()==12,"默认没有分段留白");
        require(!TaskSidebarStyleMigration.applyStyle(installed,messages,List.of(legacy,recent)),"新默认迁移不幂等");
        require(TaskSidebarPresentation.lineKeys(List.of("bad","task","progress")).equals(List.of("task","progress")),"无效行没有过滤");
        require(TaskSidebarPresentation.lineKeys(Collections.nCopies(20,"rule")).size()==15,"行数超过客户端上限");
        require(TaskSidebarPresentation.lineKeys(List.of()).size()==12,"缺失配置没有默认十二行");
        for(long seconds:new long[]{300,60,0}) {
            var sample=new TeamTaskRecord(task.id(),task.playerUuid(),task.teamId(),task.type(),"ACTIVE",128,256,
                    now,now+seconds*1000,null);
            var view=TaskSidebarPresentation.values(sample,definition,now,(key,replacements)-> {
                String value=messages.getString(key);
                for(var entry:replacements.entrySet())value=value.replace("{"+entry.getKey()+"}",entry.getValue());
                return value;
            });
            require(view.get("remaining").contains(seconds<=60?"#E899A4":"#E6C58A"),"时间提醒阈值错误");
            String bar=mini.stripTags(view.get("bar"));
            require(bar.equals("▰".repeat(5)+"▱".repeat(5)),"进度条长度不稳定");
        }
        System.out.println("CloudTeam sidebar: spaced 12-line layout, cyan/lavender palette, migration/custom preservation, line bounds, 10-cell bar, urgency and 99% boundary OK");
    }
    private static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
}
