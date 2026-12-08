import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class YamlVerification {

    public static void main(String[] args) throws IOException {
        verify(Path.of("src/main/resources/config.yml"));
        verify(Path.of("src/main/resources/messages.yml"));
        verify(Path.of("src/main/resources/plugin.yml"));
        verify(Path.of("../CloudBankResources/CraftEngine-CloudBank/pack.yml"));
        verify(Path.of("../CloudBankResources/CraftEngine-CloudBank/configuration/items/cards.yml"));
        verify(Path.of("../CloudBankResources/CraftEngine-CloudBank/configuration/furniture/atm.yml"));
        try (var menus = Files.list(Path.of("src/main/resources/menus"))) {
            for (Path menu : menus.filter(path -> path.toString().endsWith(".yml")).toList()) {
                verify(menu);
            }
        }
        System.out.println("YAML OK");
    }

    private static void verify(Path path) throws IOException {
        try (InputStream stream = Files.newInputStream(path)) {
            Object loaded = new Yaml().load(stream);
            if (!(loaded instanceof Map<?, ?>)) {
                throw new AssertionError(path + " 根节点不是 Map");
            }
        }
    }
}
