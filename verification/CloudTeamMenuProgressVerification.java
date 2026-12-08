import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.gui.*;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TeamService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.util.*;

/** 真实菜单占位符和 MiniMessage 颜色边界验证，不访问 Bukkit live state。 */
public final class CloudTeamMenuProgressVerification {
    private static int checks;
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    public static void main(String[] args) throws Exception {
        var style = MenuProgressSettings.from(yaml("config/menu-progress.yml"));
        var bar = new MenuProgressBar(style);
        for (int percent : new int[]{0, 1, 4, 50, 95, 99, 100}) {
            String raw = bar.render(percent);
            var glyphs = new ArrayList<String>();
            collect(MINI.deserialize(raw), null, glyphs);
            check(glyphs.size() == 25, "各进度总长度不同：" + percent);
            check(glyphs.stream().filter(c -> !c.equals("#555555")).count() == percent / 4,
                    "已完成/剩余颜色数量不符：" + percent);
            check(MINI.stripTags(raw).equals("|".repeat(25)), "仍含旧空心斜块或格式泄漏");
        }
        check(MenuProgressBar.percent(199, 200, false) == 99, "99.5%提前显示100%");
        check(MenuProgressBar.percent(Long.MAX_VALUE - 1, Long.MAX_VALUE, false) == 99,
                "极大经验值提前显示100%");
        check(MenuProgressBar.percent(0, 0, false) == 0, "无数据被当成满级");
        check(MenuProgressBar.percent(0, 0, true) == 100, "满级未显示完整进度");
        check(MenuProgressBar.percent(-1, 100, false) == 0, "负值显示进度");
        check(MenuProgressBar.percent(101, 100, false) == 100, "超限未截断");
        var invalid = new MenuProgressSettings(999, "<red>", "bad", null);
        check(invalid.segments() == 40 && invalid.symbol().equals("|")
                && invalid.completedFormat().contains("{bar}"), "配置未限制宽度/字符/格式");
        var creation = new CreationSettings(null);
        var config = new CloudTeamConfig(null);
        var field = CloudTeamConfig.class.getDeclaredField("team"); field.setAccessible(true);
        field.set(config, new TeamSettings(10, 2,
                List.of(100L, 160L, 240L, 340L, 460L, 600L, 760L, 940L, 1140L, 0L), true));
        var professions = new ProfessionSettings(true, 10, 2000L,
                List.of(1000L, 2000L, 4000L, 7000L, 11000L, 16000L, 22000L, 29000L, 38000L, 0L), Map.of(), Map.of());
        var resolver = new MenuPlaceholderService(creation,
                new CheckinSettings(20L, 1.5D, 2D, "default", "vip", "svip"),
                new TeamService(config, creation, null, null, null, null), professions, style);
        UUID uuid = UUID.randomUUID();
        var team = new TeamRecord(UUID.randomUUID(), "测试队", "测试队", uuid, "Tester", uuid,
                "Tester", 3, 1, 4L, "", "", null,
                new TeamSettingsSnapshot(TeamSettingsSnapshot.JoinMode.APPLICATION, false, true), true, 1, 1L, 1L);
        var context = new MenuContext(uuid, "Tester", new PlayerProfile(uuid, "Tester", ProfessionType.ARCHITECT, 1, 40L),
                team, 0, null, 0D, "default", "", "", "", null, Map.of());
        check(resolver.resolve("<team_progress_percent>|<progress_percent>", context).equals("4|4"),
                "团队/职业百分比不是实际快照");
        for (String name : List.of("团队等级", "团队详情", "职业详情", "职业总览")) {
            var menu = yaml("menus/" + name + ".yml");
            for (String id : menu.getConfigurationSection("items").getKeys(false)) {
                for (String line : menu.getStringList("items." + id + ".lore")) {
                    if (!line.contains("progress_bar") && !line.contains("milestone_bar")) continue;
                    check(!line.contains("<gradient:"), "YML外层仍覆盖未完成配色：" + name);
                    String resolved = resolver.resolve(line, context);
                    check(!resolved.contains("progress_bar") && !resolved.contains("milestone_bar"), "进度变量未展开");
                    check(MINI.stripTags(resolved).contains("|".repeat(25)), "菜单未使用统一竖条：" + name);
                    MINI.deserialize(resolved);
                }
            }
        }
        var max = new MenuContext(uuid, "Tester", null, null, 0, null, 0D, "default", "", "", "",
                new ProfessionProgress(ProfessionType.ARCHITECT, 10, 0, 0), Map.of());
        check(resolver.resolve("<progress_percent>", max).equals("100"), "满级经验0导致条空白");
        var zero = new MenuContext(uuid, "Tester", null, null, 0, null, 0D, "default", "", "", "",
                new ProfessionProgress(ProfessionType.ARCHITECT, 0, 0, 0), Map.of());
        check(resolver.resolve("<progress_percent>", zero).equals("0"), "转职0级误显示满格");
        check(resolver.resolve("<team_progress_percent>", zero).equals("0"), "未入队误显示满格");
        System.out.println("Menu progress: " + checks + " checks PASS");
    }
    private static void collect(Component component, TextColor inherited, List<String> glyphs) {
        TextColor color = component.color() == null ? inherited : component.color();
        if (component instanceof TextComponent text) {
            for (char c : text.content().toCharArray()) if (c == '|') glyphs.add(color == null ? "none" : color.asHexString());
        }
        for (Component child : component.children()) collect(child, color, glyphs);
    }
    private static YamlConfiguration yaml(String file) { return YamlConfiguration.loadConfiguration(new File("src/main/resources/" + file)); }
    private static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
}
