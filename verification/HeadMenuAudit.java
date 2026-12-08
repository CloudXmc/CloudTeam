import com.cloudxmc.cloudteam.gui.DynamicMenuItemRegistry;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HeadMenuAudit {

    public static void main(String[] args) throws Exception {
        try (var files = Files.list(Path.of(args[0]))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".yml")).toList()) {
                audit(file);
            }
        }
    }

    private static void audit(Path file) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        String menu = file.getFileName().toString().replace(".yml", "");
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        for (Map.Entry<?, ?> entry : items.entrySet()) {
            String id = String.valueOf(entry.getKey());
            if (!(entry.getValue() instanceof Map<?, ?> item)
                    || !"PLAYER_HEAD".equals(item.get("material"))) continue;
            Object actionValue = item.get("action");
            String action = actionValue == null ? "NONE" : String.valueOf(actionValue);
            boolean dynamic = DynamicMenuItemRegistry.isTemplate(menu, id);
            boolean navigation = "BACK".equals(action) || "CLOSE".equals(action)
                    || "back".equalsIgnoreCase(id) || "close".equalsIgnoreCase(id);
            boolean semanticHead = Set.of("leader-head", "member")
                    .contains(id);
            if (!dynamic && !navigation && !semanticHead) {
                Object slots = item.containsKey("slot") ? item.get("slot") : item.get("slots");
                System.out.println(menu + "." + id + " action=" + action
                        + " slots=" + slots);
            }
        }
    }
}
