import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.gui.*;
import com.cloudxmc.cloudteam.integration.TaskSidebarPresentation;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import org.bukkit.configuration.file.YamlConfiguration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import java.io.File;
import java.util.*;

/** 可控时序验证：旧按钮、取消、重连、邀请目标切换和真实颜色组件。 */
public final class CloudTeamRelease01214Verification {
    private static int checks;
    public static void main(String[] args) throws Exception {
        var state = new PlayerMenuState();
        long oldHolder = state.requests().begin();
        var operation = MenuOperationGuard.capture(state);
        check(!state.requests().accepts(oldHolder), "连点旧按钮仍可提交");
        check(operation.sameSession(state) && operation.currentPage(), "原会话回调被阻止");
        state.requests().closed();
        check(!operation.currentPage(), "ESC 后旧回调仍导航");
        var next = MenuOperationGuard.capture(state);
        state.requests().begin();
        check(!next.currentPage() && next.sameSession(state), "换页应保留业务刷新、禁止自动导航");
        check(!next.sameSession(new PlayerMenuState()) && !next.sameSession(null), "退出重连旧会话混入");
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        state.pendingInvitation(a); state.pendingJoin(b,"新团队");
        check(state.pendingInvitationId()==null && b.equals(state.pendingJoinTeamId()), "旧邀请覆盖新申请");
        state.pendingInvitation(a);
        check(state.pendingJoinTeamId()==null && state.pendingJoinTeamName()==null, "旧申请覆盖新邀请");
        state.clearPendingJoin();
        check(state.pendingInvitationId()==null && state.pendingJoinTeamId()==null, "取消仍残留入队目标");
        var nav=new MenuNavigation();
        nav.remember("team-details","team-main",Map.of());
        nav.remember("confirm","team-details",Map.of());
        check(nav.back("confirm",null).page().equals("team-details"), "退出确认返回错误父页");
        var rules=new TeamNameRules(null);
        var y=new YamlConfiguration();y.set("team-name.min-visible-length",3);y.set("team-name.max-visible-length",8);
        rules.apply(y);var validator=new TeamNameValidator(rules);
        check(validator.validate("小队").detail().equals("3"), "最短长度提示未使用配置");
        check(validator.validate("").detail().equals("3"), "空名称长度提示未使用配置");
        check(validator.validate("一二三四五六七八九").detail().equals("8"), "最长长度提示未使用配置");
        var messages=yaml("messages.yml");
        var compact=yaml("defaults/task-sidebar-0.12.13.yml");
        var installed=new YamlConfiguration();installed.createSection("team-task.sidebar",compact.getValues(true));
        check(TaskSidebarStyleMigration.applyStyle(installed,messages,List.of(compact)), "九行默认未升级留白布局");
        check(!TaskSidebarStyleMigration.applyStyle(installed,messages,List.of(compact)), "新样式不幂等");
        var custom=new YamlConfiguration();custom.createSection("team-task.sidebar",compact.getValues(true));
        custom.set("team-task.sidebar.lines",List.of("task","bar","remaining"));
        String before=custom.saveToString();
        check(!TaskSidebarStyleMigration.applyStyle(custom,messages,List.of(compact))
                && before.equals(custom.saveToString()), "自定义行序被覆盖");
        var lines=TaskSidebarPresentation.lineKeys(messages.getStringList("team-task.sidebar.lines"));
        check(lines.size()==12 && lines.stream().filter(k->k.startsWith("spacer-")).count()==5, "十二行五处留白未生效");
        var definition=ProfessionTaskSettings.from(yaml("config/profession-tasks.yml")).definition(TeamTaskType.ARCHITECT_DAILY);
        var mini=MiniMessage.miniMessage();
        for(int percent:new int[]{0,1,50,99,100}) {
            var task=new TeamTaskRecord(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),definition.type(),"ACTIVE",percent,100,1,600001,null);
            var values=TaskSidebarPresentation.values(task,definition,1,(key,replacements)->{
                String text=messages.getString(key);for(var e:replacements.entrySet())text=text.replace("{"+e.getKey()+"}",e.getValue());return text;
            });
            String plain=mini.stripTags(values.get("bar"));
            check(plain.length()==10,"进度条不是十段");
            check(plain.chars().filter(c->c=='▰').count()==percent/10,"未满百分比显示满格");
            String raw=messages.getString("team-task.sidebar.bar").replace("{bar}",values.get("bar")).replace("{percent}",values.get("percent"));
            List<Component> leaves=new ArrayList<>();collect(mini.deserialize(raw),leaves);
            check(leaves.stream().anyMatch(c->c.color()!=null&&c.color().asHexString().equalsIgnoreCase("#69f0ae")),"薄荷起色丢失");
            check(leaves.stream().anyMatch(c->c.color()!=null&&c.color().asHexString().equalsIgnoreCase("#40c4ff")),"青蓝尾色丢失");
            check(leaves.stream().anyMatch(c->c instanceof TextComponent t&&t.content().contains(percent+"%")
                    &&c.color()!=null&&c.color().asHexString().equalsIgnoreCase("#aaaaaa")),"百分比没有灰色显示");
        }
        var notice=yaml("menus/团队公告.yml");
        check(notice.getInt("items.notice.slot")==21 && notice.getInt("items.edit.slot")==23
                && notice.getInt("items.back.slot")==40, "用户公告布局不一致");
        databaseMetadata();
        var menus=new MenuConfigService(null);
        var field=MenuConfigService.class.getDeclaredField("menus");field.setAccessible(true);
        @SuppressWarnings("unchecked") var definitions=(Map<String,MenuDefinition>)field.get(menus);
        var template=new MenuItemDefinition("team-entry",List.of(20,21,22),org.bukkit.Material.PLAYER_HEAD,
                "","","团队",List.of(),0,"OPEN_TEAM_VIEW",Map.of());
        definitions.put("main",new MenuDefinition("main","选择团队",54,null,null,Map.of(20,template,21,template,22,template)));
        check(menus.pageSize("main")==3,"自定义三格列表仍用十条分页");
        System.out.println("CloudTeam 0.12.14: "+checks+" checks PASS");
    }
    private static void databaseMetadata() throws Exception {
        var directory=java.nio.file.Files.createTempDirectory("cloudteam-metadata");
        var mysql=new StorageSettings.MysqlSettings("127.0.0.1",3306,"unused","","",false,5000,"lib/unused.jar","https://example.invalid");
        var db=new com.cloudxmc.cloudteam.storage.DatabaseManager(directory,java.util.logging.Logger.getAnonymousLogger(),
                new StorageSettings(StorageSettings.Type.SQLITE,"test.db",mysql,1,3000L));
        try {
            db.initialize();
            var repo=new com.cloudxmc.cloudteam.storage.TeamRepository(db,new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
            UUID leader=UUID.randomUUID(),guest=UUID.randomUUID();
            repo.saveProfession(leader,"Leader",ProfessionType.ARCHITECT);
            repo.saveProfession(guest,"Guest",ProfessionType.FISHER);
            var reserve=repo.reserveTeam(leader,"Leader","测试队","测试队",new TeamTier(3,0),0);
            repo.activateReservedTeam(reserve.teamId(),reserve.paymentId(),leader,"Leader");
            check(repo.createInvitation(reserve.teamId(),leader,guest,"Guest",System.currentTimeMillis()+259200000).success(),"邀请无法创建");
            var invite=repo.listInvitations(guest,System.currentTimeMillis()).getFirst();
            check(invite.leaderName().equals("Leader")&&invite.memberCount()==1&&invite.memberLimit()==3,"邀请人数/队长误用浏览者数据");
            check(repo.updateNotice(reserve.teamId(),leader,"明天一起钓鱼").success(),"公告无法保存");
            var metadata=repo.noticeMetadata(reserve.teamId());
            check(metadata.author().equals("Leader")&&metadata.updatedAt()>0,"公告未保存独立元数据");
            check(repo.resolveInvitation(invite.id(),guest,"Guest",true).success(),"邀请无法接受");
            check(repo.transferLeader(reserve.teamId(),leader,guest).success(),"队长无法转让");
            check(repo.updateDescription(reserve.teamId(),guest,"修改团队介绍").success(),"新队长无法编辑介绍");
            check(repo.noticeMetadata(reserve.teamId()).equals(metadata),"队长转让/其他编辑改写了公告作者时间");
            try(var c=db.openConnection();var s=c.createStatement()){s.executeUpdate("DELETE FROM cloudteam_logs");}
            check(repo.noticeMetadata(reserve.teamId()).equals(metadata),"日志清理导致公告元数据丢失");
            check(repo.updateNotice(reserve.teamId(),guest,"新的安排").success()
                    &&repo.noticeMetadata(reserve.teamId()).author().equals("Guest"),"新公告作者未更新");
        } finally {
            db.close();try(var paths=java.nio.file.Files.walk(directory)) {for(var path:paths.sorted(Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(path);}
        }
    }
    private static void collect(Component c,List<Component> leaves){if(c instanceof TextComponent t&&!t.content().isEmpty())leaves.add(c);for(var child:c.children())collect(child,leaves);}
    private static YamlConfiguration yaml(String file){return YamlConfiguration.loadConfiguration(new File("src/main/resources/"+file));}
    private static void check(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
}
