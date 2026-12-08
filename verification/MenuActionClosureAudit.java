import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MenuActionClosureAudit {

    private static final Pattern ACTION = Pattern.compile(
            "^\\s*action:\\s*'?([A-Z_]+)(?::[^']*)?'?\\s*$");
    private static final Pattern CASE = Pattern.compile(
            "case\\s+\"([A-Z_]+)\"");

    public static void main(String[] args) throws Exception {
        Set<String> supported = new HashSet<>();
        String source = Files.readString(Path.of(args[1]));
        int start = source.indexOf("public void handleAction");
        int end = source.indexOf("public void submitChatInput", start);
        if (start < 0 || end < 0) throw new AssertionError("找不到动作处理器");
        Matcher cases = CASE.matcher(source.substring(start, end));
        while (cases.find()) supported.add(cases.group(1));

        try (var files = Files.list(Path.of(args[0]))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".yml")).toList()) {
                Map<?, ?> root;
                try (InputStream stream = Files.newInputStream(file)) {
                    root = (Map<?, ?>) new Yaml().load(stream);
                }
                Map<?, ?> items = (Map<?, ?>) root.get("items");
                for (Object value : items.values()) {
                    if (!(value instanceof Map<?, ?> item)) continue;
                    Object actionValue = item.get("action");
                    if (actionValue == null) continue;
                    Matcher action = ACTION.matcher("action: " + actionValue);
                    if (!action.find() || "NONE".equals(action.group(1))) continue;
                    if (!supported.contains(action.group(1))) {
                        throw new AssertionError(
                                file.getFileName() + " 动作没有处理器：" + action.group(1));
                    }
                }
            }
        }
        System.out.println("CloudTeam menu action closure OK");
    }
}
