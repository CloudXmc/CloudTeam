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
        require(values.get("remaining").contains("#FFE3A3"),"正常时间颜色错误");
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
        for(long seconds:new long[]{300,60,0}) {
            var sample=new TeamTaskRecord(task.id(),task.playerUuid(),task.teamId(),task.type(),"ACTIVE",128,256,
                    now,now+seconds*1000,null);
            var view=TaskSidebarPresentation.values(sample,definition,now,(key,replacements)-> {
                String value=messages.getString(key);
                for(var entry:replacements.entrySet())value=value.replace("{"+entry.getKey()+"}",entry.getValue());
                return value;
            });
            require(view.get("remaining").contains(seconds<=60?"#FF8585":"#FFBC70"),"时间提醒阈值错误");
            String bar=mini.stripTags(view.get("bar"));
            require(bar.equals("▰".repeat(6)+"▱".repeat(6)),"进度条长度不稳定");
        }
        System.out.println("CloudTeam sidebar: layout text, 12-cell bar, urgency, 99% boundary and custom style preservation OK");
    }
    private static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
}
