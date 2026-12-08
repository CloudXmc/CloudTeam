import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 递归解析 messages.yml 中所有字符串，提前发现损坏的 MiniMessage 标签。
 */
public final class MiniMessageVerification {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    public static void main(String[] args) throws Exception {
        Path input = Path.of(args.length == 0
                ? "../src/main/resources/messages.yml"
                : args[0]);
        try (InputStream stream = Files.newInputStream(input)) {
            Object root = new Yaml().load(stream);
            verify(root);
        }
        Path craftEngineItems = Path.of(args.length <= 1
                ? "../src/main/resources/messages.yml"
                : args[1]);
        if (Files.exists(craftEngineItems)) {
            try (InputStream stream = Files.newInputStream(craftEngineItems)) {
                verify(new Yaml().load(stream));
            }
        }
        Path craftEngineFurniture = Path.of(args.length <= 2
                ? "../src/main/resources/messages.yml"
                : args[2]);
        if (Files.exists(craftEngineFurniture)) {
            try (InputStream stream = Files.newInputStream(craftEngineFurniture)) {
                verify(new Yaml().load(stream));
            }
        }
        var component = MINI_MESSAGE.deserialize(
                "<gradient:#55e6ff:#9d7bff>云朵银行</gradient>");
        String legacy = LegacyComponentSerializer.legacySection().serialize(component);
        System.out.println("Legacy sample length=" + legacy.length());
        if (!PlainTextComponentSerializer.plainText().serialize(component).contains("云朵银行")) {
            throw new AssertionError("MiniMessage 渐变解析失败");
        }
        String safeFallback = com.cloudxmc.cloudbank.util.MiniMessageUtil
                .toLegacySafe("<red>缺少结束标签");
        if (!safeFallback.contains("缺少结束标签")) {
            throw new AssertionError("损坏的 MiniMessage 未安全降级");
        }
        System.out.println("MiniMessage OK");
    }

    private static void verify(Object value) {
        if (value instanceof Map<?, ?> map) {
            map.values().forEach(MiniMessageVerification::verify);
        } else if (value instanceof Iterable<?> iterable) {
            iterable.forEach(MiniMessageVerification::verify);
        } else if (value instanceof String text) {
            MINI_MESSAGE.deserialize(text);
        }
    }
}
