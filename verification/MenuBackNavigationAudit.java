import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class MenuBackNavigationAudit {

    public static void main(String[] args) throws Exception {
        try (var files = Files.list(Path.of(args[0]))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".yml")).toList()) {
                Map<?, ?> root;
                try (InputStream stream = Files.newInputStream(file)) {
                    root = (Map<?, ?>) new Yaml().load(stream);
                }
                Map<?, ?> items = (Map<?, ?>) root.get("items");
                for (Map.Entry<?, ?> entry : items.entrySet()) {
                    String id = String.valueOf(entry.getKey());
                    if (!(entry.getValue() instanceof Map<?, ?> item)) continue;
                    Object action = item.get("action");
                    if ("back".equals(id) && !"BACK".equals(action)) {
                        throw new AssertionError(
                                file.getFileName() + ".back 返回动作错误：" + action);
                    }
                    if ("close".equals(id) && !"CLOSE".equals(action)) {
                        throw new AssertionError(
                                file.getFileName() + ".close 关闭动作错误：" + action);
                    }
                }
            }
        }
        System.out.println("CloudTeam back navigation OK");
    }
}
