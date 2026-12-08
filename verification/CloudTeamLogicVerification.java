import com.cloudxmc.cloudteam.config.TeamNameRules;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;

public final class CloudTeamLogicVerification {

    public static void main(String[] args) throws Exception {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                Path.of(args[0]).toFile());
        TeamNameRules rules = new TeamNameRules(null);
        rules.apply(yaml);
        TeamNameValidator validator = new TeamNameValidator(rules);

        require(validator.validate("云朵").valid(), "普通中文队名应通过");
        var miniMessageName = validator.validate("<red>云朵</red>");
        require(miniMessageName.valid(),
                "MiniMessage 颜色不应计入长度：" + miniMessageName.failure()
                        + "，允许标签=" + rules.allowedTags());
        require(validator.validate("&a云朵").valid(), "传统颜色代码不应计入长度");
        require(validator.validate("&a云朵").displayName().contains("<green>"),
                "传统颜色代码应转换为 MiniMessage");
        require(!validator.validate("云").valid(), "过短队名应被拒绝");
        require(!validator.validate("abcdefg").valid(), "超过 6 个可见字符应被拒绝");
        require(!validator.validate("云%朵").valid(), "百分号注入字符应被拒绝");
        require(!validator.validate("<click:run_command:/op>").valid(),
                "交互型 MiniMessage 标签应被拒绝");
        require(!validator.validate("<gradient>云朵</gradient>").valid(),
                "语法不完整的 MiniMessage 标签应被拒绝");
        require(!validator.validate("示例违规词").valid(), "违规词应被拒绝");

        System.out.println("CloudTeam logic OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
