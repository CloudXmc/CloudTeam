import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;

/** 仅修改隔离的本地测试服配置，用较小目标验证实际完成；交付默认值不变。 */
public final class ProfessionTaskRuntimeFixture {
    public static void main(String[] args) throws Exception {
        Path data = Path.of("../ce-runtime/plugins/CloudTeam");
        Path tasks = data.resolve("config/profession-tasks.yml");
        if (!Files.exists(Path.of("target/runtime-task-config-before.yml")))
            Files.copy(tasks,Path.of("target/runtime-task-config-before.yml"));
        var config = YamlConfiguration.loadConfiguration(tasks.toFile());
        config.set("professions.architect.tasks.1.target",2);
        config.save(tasks.toFile());
        var file = data.resolve("messages.yml").toFile();
        if (!Files.exists(Path.of("target/runtime-messages-before.yml")))
            Files.copy(file.toPath(),Path.of("target/runtime-messages-before.yml"));
        var messages=YamlConfiguration.loadConfiguration(file);
        var legacy=YamlConfiguration.loadConfiguration(Path.of("src/main/resources/defaults/task-sidebar-legacy.yml").toFile());
        messages.set("team-task.sidebar",null);
        messages.createSection("team-task.sidebar",legacy.getValues(true));
        messages.save(file);
        System.out.println("Isolated runtime fixture: architect daily goal=2 and legacy sidebar defaults prepared");
    }
}
