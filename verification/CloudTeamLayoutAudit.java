import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class CloudTeamLayoutAudit {

    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        List<Path> files;
        try (var stream = Files.list(directory)) {
            files = stream.filter(path -> path.toString().endsWith(".yml"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
        for (Path file : files) {
            audit(file);
        }
    }

    private static void audit(Path file) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        int size = ((Number) root.get("size")).intValue();
        System.out.printf("%n=== %s | %d slots | %s ===%n", file.getFileName(), size, root.get("title"));
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<?, ?> itemEntry : items.entrySet()) {
            if (!(itemEntry.getValue() instanceof Map<?, ?> item)) continue;
            if (item.get("slot") instanceof Number slot) {
                entries.add(new Entry(slot.intValue(), String.valueOf(itemEntry.getKey())));
            }
            if (item.get("slots") instanceof List<?> slots) {
                for (Object slot : slots) {
                    if (slot instanceof Number number) {
                        entries.add(new Entry(number.intValue(), String.valueOf(itemEntry.getKey())));
                    }
                }
            }
        }
        entries.sort(Comparator.comparingInt(Entry::slot));
        for (int row = 0; row < size / 9; row++) {
            int start = row * 9;
            int end = start + 9;
            List<Entry> rowEntries = entries.stream()
                    .filter(entry -> entry.slot >= start && entry.slot < end)
                    .toList();
            if (rowEntries.isEmpty()) continue;
            System.out.printf("row %d:", row);
            for (Entry entry : rowEntries) {
                System.out.printf(" %d=%s", entry.slot, entry.name);
            }
            System.out.println();
        }
    }

    private record Entry(int slot, String name) {
    }
}
