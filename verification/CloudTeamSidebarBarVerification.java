import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.integration.TaskSidebarPresentation;
import com.cloudxmc.cloudteam.model.*;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.util.*;

/** 验证实际侧栏文本颜色以及旧配置升级，不只检查字符串样式。 */
public final class CloudTeamSidebarBarVerification {
    private static int checks;
    public static void main(String[] args) {
        var messages = yaml("messages.yml");
        var previous = yaml("defaults/task-sidebar-0.12.16.yml");
        var definition = ProfessionTaskSettings.from(yaml("config/profession-tasks.yml"))
                .definition(TeamTaskType.ARCHITECT_DAILY);
        var mini = MiniMessage.miniMessage();
        for (int percent : new int[]{0, 1, 4, 50, 95, 99, 100}) {
            var task = new TeamTaskRecord(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    definition.type(), "ACTIVE", percent, 100, 1, 600001, null);
            var values = TaskSidebarPresentation.values(task, definition, 1,
                    (key, replacements) -> resolve(messages, key, replacements));
            String raw = resolve(messages, "team-task.sidebar.bar", values);
            var colors = new ArrayList<String>();
            collect(mini.deserialize(raw), null, colors);
            check(colors.size() == 25, "不是固定25段：" + percent);
            check(colors.stream().filter(x -> x.equals("#555555")).count() == 25 - percent / 4,
                    "未完成区没有深灰分色：" + percent);
            check(mini.stripTags(raw).equals(" " + "|".repeat(25) + " " + percent + "%"),
                    "百分比/字符/间隔错误");
        }
        var existing = new YamlConfiguration();
        existing.createSection("team-task.sidebar", previous.getValues(true));
        check(TaskSidebarStyleMigration.matchesLegacy(existing, previous), "快照无法识别0.12.16");
        check(TaskSidebarStyleMigration.applyStyle(existing, messages, List.of(previous)), "旧默认未迁移");
        check(existing.getInt("team-task.sidebar.bar-segments") == 25
                && existing.getString("team-task.sidebar.bar-filled").equals("|"), "迁移未替换条");
        check(existing.getStringList("team-task.sidebar.lines").size() == 12, "迁移丢失留白");
        check(!TaskSidebarStyleMigration.applyStyle(existing, messages, List.of(previous)), "迁移不幂等");
        var partial = new YamlConfiguration();
        partial.createSection("team-task.sidebar", previous.getValues(true));
        partial.set("team-task.sidebar.title", "服主的任务板");
        partial.set("team-task.sidebar.lines", List.of("task", "spacer-top", "bar", "remaining"));
        check(TaskSidebarStyleMigration.applyStyle(partial, messages, List.of(previous)), "改过标题的旧条未迁移");
        check(partial.getString("team-task.sidebar.title").equals("服主的任务板")
                && partial.getStringList("team-task.sidebar.lines").size() == 4, "条升级覆盖自定义标题/行序");
        check(partial.getInt("team-task.sidebar.bar-segments") == 25, "局部升级缺少25段");
        check(!TaskSidebarStyleMigration.applyStyle(partial, messages, List.of(previous)), "局部升级不幂等");
        var custom = new YamlConfiguration();
        custom.createSection("team-task.sidebar", previous.getValues(true));
        custom.set("team-task.sidebar.bar-filled", "<red>#</red>");
        custom.set("team-task.sidebar.bar-empty", "<gray>-</gray>");
        check(TaskSidebarStyleMigration.applyStyle(custom, messages, List.of(previous)), "自定义条未补原宽度");
        check(custom.getInt("team-task.sidebar.bar-segments") == 10
                && custom.getString("team-task.sidebar.bar-filled").equals("<red>#</red>"), "自定义条被覆盖");
        check(!TaskSidebarStyleMigration.applyStyle(custom, messages, List.of(previous)), "自定义配置反复改写");
        check(TaskSidebarPresentation.lineKeys(messages.getStringList("team-task.sidebar.lines")).stream()
                .filter(x -> x.startsWith("spacer-")).count() == 5, "五处留白丢失");
        var task = new TeamTaskRecord(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                definition.type(), "ACTIVE", 50, 100, 1, 600001, null);
        for (String segments : List.of("5", "40", "999", "invalid")) {
            var values = TaskSidebarPresentation.values(task, definition, 1,
                    (key, replacements) -> key.endsWith(".bar-segments") ? segments : resolve(messages, key, replacements));
            int expected = segments.equals("5") ? 5 : segments.equals("invalid") ? 10 : 40;
            check(mini.stripTags(values.get("bar")).length() == expected, "段数边界失败：" + segments);
        }
        System.out.println("Sidebar bar: " + checks + " checks PASS");
    }
    private static String resolve(YamlConfiguration yaml, String key, Map<String,String> values) {
        String result = yaml.getString(key, key);
        for (var entry : values.entrySet()) result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        return result;
    }
    private static void collect(Component component, TextColor inherited, List<String> colors) {
        TextColor color = component.color() == null ? inherited : component.color();
        if (component instanceof TextComponent text) for (char c : text.content().toCharArray())
            if (c == '|') colors.add(color == null ? "none" : color.asHexString());
        for (var child : component.children()) collect(child, color, colors);
    }
    private static YamlConfiguration yaml(String name) { return YamlConfiguration.loadConfiguration(new File("src/main/resources/" + name)); }
    private static void check(boolean ok, String message) { checks++; if (!ok) throw new AssertionError(message); }
}
