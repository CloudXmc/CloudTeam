import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TaskSession;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/** 验证玩家可观察的分类隔离、难度、探索去重和旧配置升级边界。 */
public final class CloudTeamTaskVarietyVerification {
    public static void main(String[] args) throws Exception {
        var yaml=YamlConfiguration.loadConfiguration(Path.of("src/main/resources/config/profession-tasks.yml").toFile());
        var tasks=ProfessionTaskSettings.from(yaml);
        var legacy=YamlConfiguration.loadConfiguration(Path.of("src/main/resources/defaults/profession-tasks-legacy.yml").toFile());
        var old=ProfessionTaskSettings.from(legacy);
        Set<String> names=new HashSet<>();
        for(var profession:ProfessionType.values()) {
            var choices=tasks.forProfession(profession);
            check(choices.size()==3,"缺少三档任务");
            check(choices.stream().map(ProfessionTaskDefinition::objective).distinct().count()==3,"目标没有差异："+profession);
            for(var d:choices) {
                check(names.add(d.name()),"任务重名");
                // 第一档全部提高数量；高档含宝藏/稀有矿/高等级附魔等额外条件，不能只比数量。
                if(d.type().tier()==1)
                    check(d.target()>old.definition(d.type()).target(),"没有提高任务量："+d.name());
                check(!d.rule().matches(ProfessionActivity.unspecified()),"缺少事件快照仍可推进："+d.name());
                var r=d.rule();
                String source=r.sources().iterator().next();
                String key=r.keys().isEmpty()?"minecraft:plains":r.keys().iterator().next();
                check(r.matches(new ProfessionActivity(source,key,r.minimumLevel(),r.environment())),"有效行为未通过："+d.name());
                check(!r.matches(new ProfessionActivity("invalid",key,100,r.environment())),"错误来源推进："+d.name());
                if(!r.keys().isEmpty())check(!r.matches(new ProfessionActivity(source,"DIRT",100,r.environment())),"错误材料推进："+d.name());
            }
        }
        check(tasks.definition(TeamTaskType.ARCHITECT_DAILY).rule().matches(ProfessionActivity.of("place","STONE")),"石材建筑不计数");
        check(!tasks.definition(TeamTaskType.ARCHITECT_ADVANCED).rule().matches(ProfessionActivity.of("place","STONE")),"石材冒充木作");
        check(!tasks.definition(TeamTaskType.FISHER_CHALLENGE).rule().matches(ProfessionActivity.of("fish","COD")),"普通鱼冒充宝藏");
        check(!tasks.definition(TeamTaskType.ENCHANTER_CHALLENGE).rule().matches(new ProfessionActivity("enchant","BOOK",29,"")),"低级附魔冒充30级");
        check(tasks.definition(TeamTaskType.CHEF_CHALLENGE).rule().matches(ProfessionActivity.of("pot","COOKERY_DISH")),"森罗出餐无法推进");
        check(!tasks.definition(TeamTaskType.EXPLORER_ADVANCED).rule().matches(new ProfessionActivity("visit","minecraft:plains",0,"NORMAL")),"主世界冒充下界");
        var copy=new YamlConfiguration();copy.loadFromString(legacy.saveToString());
        check(DefaultProfessionTasksMigration.matchesLegacy(copy,legacy),"旧默认不升级");
        copy.set("professions.architect.tasks.1.target",99);
        check(!DefaultProfessionTasksMigration.matchesLegacy(copy,legacy),"覆盖自定义配置");
        check(ProfessionTaskSettings.from(copy).definition(TeamTaskType.ARCHITECT_DAILY).rule().matches(ProfessionActivity.unspecified()),"旧自定义被套上新筛选");
        var withDefaults=new YamlConfiguration();withDefaults.loadFromString(copy.saveToString());withDefaults.setDefaults(yaml);
        check(ProfessionTaskSettings.from(withDefaults).definition(TeamTaskType.ARCHITECT_DAILY).rule().matches(ProfessionActivity.unspecified()),"默认回退污染旧自定义规则");
        try(var pool=Executors.newFixedThreadPool(4)) {
            var session=new TaskSession(pool);UUID first=UUID.randomUUID();
            session.task(task(first));
            List<Future<Boolean>> attempts=new ArrayList<>();
            for(int i=0;i<20;i++)attempts.add(pool.submit(()->session.markActivity(first,"minecraft:plains")));
            int accepted=0;for(var f:attempts)if(f.get(5,TimeUnit.SECONDS))accepted++;
            check(accepted==1,"同一群系并发重复计数");
            session.task(task(first));check(!session.markActivity(first,"minecraft:plains"),"刷新进度清空去重");
            session.task(null);UUID second=UUID.randomUUID();session.task(task(second));
            check(session.markActivity(second,"minecraft:plains"),"下次任务无法重复到访");
            check(!session.markActivity(first,"minecraft:forest"),"旧任务污染新任务");
            session.invalidate();check(!session.markActivity(second,"minecraft:forest"),"退出后继续计数");
        }
        var messages=YamlConfiguration.loadConfiguration(Path.of("src/main/resources/messages.yml").toFile());
        check("普通玩家".equals(messages.getString("menu.group-display.default")),"default显示错误");
        check("会员玩家".equals(messages.getString("menu.group-display.vip")),"vip显示错误");
        check("永久会员".equals(messages.getString("menu.group-display.svip")),"svip显示错误");
        System.out.println("Task variety PASS: 30 distinct/harder goals, source/material/level/dimension filters, concurrent biome dedup/lifecycle, legacy/custom migration, Chinese identities.");
    }
    static TeamTaskRecord task(UUID id) {
        return new TeamTaskRecord(id,UUID.randomUUID(),UUID.randomUUID(),TeamTaskType.EXPLORER_DAILY,
                "ACTIVE",0,5,1,1000000,null);
    }
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
}
