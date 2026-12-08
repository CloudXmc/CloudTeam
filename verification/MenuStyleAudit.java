import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class MenuStyleAudit {

    public static void main(String[] args) throws Exception {
        try (var files = Files.list(Path.of(args[0]))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".yml")).toList()) {
                audit(file);
            }
        }
        System.out.println("CloudTeam LiPet style OK");
    }

    private static void audit(Path file) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        Map<?, ?> filler = (Map<?, ?>) root.get("filler");
        if (!"WHITE_STAINED_GLASS_PANE".equals(filler.get("material"))
                || !"<yellow>✧ 闪闪发光的边框 ✧</yellow>".equals(filler.get("name"))) {
            throw new AssertionError(file.getFileName() + " 未使用指定分隔板");
        }
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        for (Map.Entry<?, ?> entry : items.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> item)) continue;
            Object actionValue = item.get("action");
            String action = actionValue == null ? "NONE" : String.valueOf(actionValue);
            if ("NONE".equals(action)) continue;
            List<String> lore = item.get("lore") instanceof List<?> values
                    ? values.stream().map(String::valueOf).toList()
                    : List.of();
            if (lore.size() < 3
                    || lore.stream().noneMatch(line -> line.contains("◆"))
                    || lore.stream().noneMatch(String::isBlank)
                    || lore.stream().filter(line -> !line.isBlank()).reduce((left, right) -> right)
                    .filter(line -> line.contains("➥")
                            || line.contains("<previous_page_hint>")
                            || line.contains("<next_page_hint>")).isEmpty()) {
                throw new AssertionError(file.getFileName() + "." + entry.getKey()
                        + " 未使用 LiPet 分层 Lore");
            }
        }
    }
}
