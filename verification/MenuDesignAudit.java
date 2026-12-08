import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MenuDesignAudit {

    private static final Set<String> NAVIGATION = Set.of(
            "back", "close", "cancel", "previous", "next", "empty");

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
        Map<Integer, List<String>> slots = new HashMap<>();
        Map<String, List<String>> materials = new HashMap<>();
        for (Map.Entry<?, ?> entry : items.entrySet()) {
            String id = String.valueOf(entry.getKey());
            if (!(entry.getValue() instanceof Map<?, ?> item)) continue;
            for (int slot : slots(item)) {
                slots.computeIfAbsent(slot, ignored -> new ArrayList<>()).add(id);
            }
            if (!NAVIGATION.contains(id)
                    && !"PLAYER_HEAD".equals(item.get("material"))) {
                materials.computeIfAbsent(
                        String.valueOf(item.get("material")), ignored -> new ArrayList<>()).add(id);
            }
        }
        for (Map.Entry<Integer, List<String>> entry : slots.entrySet()) {
            List<String> ids = entry.getValue();
            if (ids.size() > 1 && !ids.contains("empty")) {
                System.out.println(menu + " slot " + entry.getKey() + " collision=" + ids);
            }
        }
        for (Map.Entry<String, List<String>> entry : materials.entrySet()) {
            if (entry.getValue().size() > 1) {
                System.out.println(menu + " material " + entry.getKey()
                        + " repeated=" + entry.getValue());
            }
        }
    }

    private static List<Integer> slots(Map<?, ?> item) {
        if (item.get("slot") instanceof Number slot) return List.of(slot.intValue());
        if (item.get("slots") instanceof List<?> values) {
            return values.stream()
                    .filter(Number.class::isInstance)
                    .map(Number.class::cast)
                    .map(Number::intValue)
                    .toList();
        }
        return List.of();
    }
}
