import com.cloudxmc.cloudteam.config.CheckinSettings;
import com.cloudxmc.cloudteam.config.CloudTeamConfig;
import com.cloudxmc.cloudteam.config.CreationSettings;
import com.cloudxmc.cloudteam.config.ProfessionSettings;
import com.cloudxmc.cloudteam.gui.MenuContext;
import com.cloudxmc.cloudteam.gui.MenuNavigation;
import com.cloudxmc.cloudteam.gui.MenuPlaceholderService;
import com.cloudxmc.cloudteam.service.TeamService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CloudTeamMenuBehaviorVerification {

    public static void main(String[] args) {
        navigation();
        placeholders();
        System.out.println("CloudTeam menu behavior OK");
    }

    private static void navigation() {
        MenuNavigation navigation = new MenuNavigation();
        navigation.remember("main", null, Map.of("page", "2", "team_filter", "ALL"));
        navigation.remember("team-main", "main", Map.of());
        navigation.remember("management", "team-main", Map.of());
        navigation.remember("members", "management", Map.of("page", "1"));
        Map<String, String> selected = new HashMap<>();
        selected.put("target_uuid", "selected-member");
        navigation.remember("member-manage", "members", selected);
        selected.put("target_uuid", "changed-after-open");
        navigation.remember("confirm", "member-manage", Map.of());
        MenuNavigation.View view = navigation.back("confirm", "member-manage");
        require("selected-member".equals(view.extra().get("target_uuid")),
                "确认返回丢失或修改了原成员参数");
        view = navigation.back(view.page(), view.parent());
        require("members".equals(view.page()) && "management".equals(view.parent()),
                "成员管理返回丢失上层团队管理");
        view = navigation.back(view.page(), view.parent());
        require("management".equals(view.page()), "成员列表返回未回到入口管理页");
        view = navigation.back(view.page(), view.parent());
        require("team-main".equals(view.page()), "管理返回未回到我的团队");
        view = navigation.back(view.page(), view.parent());
        require("main".equals(view.page()) && "2".equals(view.extra().get("page")),
                "返回大厅丢失原来页码");
        navigation.remember("main", null, Map.of());
        require(navigation.back("main", null) == null, "大厅返回应结束菜单导航");
        require("team-main".equals(navigation.back("management", null).page()),
                "指令直接进入的菜单缺少默认返回");
        require("management".equals(navigation.back("team-tier", null).page()),
                "档位入口应归队长管理");
        navigation.remember("members", "members", Map.of());
        require("team-details".equals(navigation.back("members", "members").page()),
                "自引用返回应回退到默认父菜单");
    }

    private static void placeholders() {
        CreationSettings creation = new CreationSettings(null);
        CheckinSettings checkin = new CheckinSettings(20L, 1.5D, 2D,
                "default", "vip", "svip");
        ProfessionSettings professions = new ProfessionSettings(true, 10, 2000L,
                List.of(100L, 160L, 240L, 340L, 460L, 600L, 760L, 940L, 1140L, 0L),
                Map.of(), Map.of());
        TeamService teams = new TeamService(new CloudTeamConfig(null), creation,
                null, null, null, null);
        MenuPlaceholderService resolver = new MenuPlaceholderService(
                creation, checkin, teams, professions);
        MenuContext context = new MenuContext(UUID.randomUUID(), "Viewer", null, null,
                0, null, 0D, "vip", "", "", "", null,
                Map.of("page", "3", "pages", "7", "member_name", "ContextMember",
                        "profession_name", "钓鱼佬", "checkin_status", "已签到",
                        "online_member_count", "4"));
        String actual = resolver.resolve(
                "<aqua><member_name></aqua>|<profession_name>|<level>|<page>/<pages>"
                        + "|<checkin_status>|<online_member_count>",
                context, Map.of("member_name", "ActualMember", "profession_name", "农场主",
                        "level", "8"));
        require(actual.equals("<aqua>ActualMember</aqua>|农场主|8|3/7|已签到|4"),
                "动态变量优先级错误：" + actual);
        require(resolver.resolve("<member_name>", context,
                        Map.of("member_name", "$1\\name<page>")).equals("$1\\name<page>"),
                "替换值不应被递归展开或当正则表达式解释");
        require(resolver.resolve("<gradient:#66ccff:#9966ff>文字</gradient>", context)
                        .equals("<gradient:#66ccff:#9966ff>文字</gradient>"),
                "MiniMessage 格式标签被破坏");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
