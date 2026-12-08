import com.cloudxmc.cloudteam.config.*;
import com.cloudxmc.cloudteam.gui.PlayerMenuState;
import com.cloudxmc.cloudteam.model.*;
import com.cloudxmc.cloudteam.service.TeamNameValidator;
import com.cloudxmc.cloudteam.storage.*;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;

/** RGB 实际显示、同名约束、解散查询与默认队标持久化回归；不依赖真实经济服务。 */
public final class CloudTeamRelease01211Verification {
    private static int checks;
    private static final String RAW = "#97d9e1云#a4dbe3朵#b2dee5管#bfe1e8理#cce3ea组";
    public static void main(String[] args) throws Exception {
        var yaml = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/config/team-name-rules.yml").toFile());
        var rules = new TeamNameRules(null); rules.apply(yaml);
        var validator = new TeamNameValidator(rules);
        var name = validator.validate(RAW);
        check(name.valid() && name.plainText().equals("云朵管理组"), "reported five-character name accepted");
        check(name.nameKey().equals("云朵管理组"), "colors absent from unique key");
        Component display = MiniMessage.miniMessage().deserialize(name.displayName());
        check(PlainTextComponentSerializer.plainText().serialize(display).equals("云朵管理组"), "no literal color code in display");
        var colors = new ArrayList<String>(); colors(display, null, colors);
        check(colors.equals(List.of("#97d9e1", "#a4dbe3", "#b2dee5", "#bfe1e8", "#cce3ea")), "five exact RGB character colors: " + colors + " display=" + name.displayName());
        for (String input : List.of(RAW.toUpperCase(Locale.ROOT), RAW.replace("#", "&#"), name.displayName(),
                "<gradient:#97d9e1:#cce3ea>云朵管理组</gradient>", "&f云朵管理组", "云朵管理组")) {
            var result = validator.validate(input);
            check(result.valid() && result.nameKey().equals(name.nameKey()), "equivalent form shares unique key " + input);
            check(validator.lookupKey(input).equals(name.nameKey()), "admin lookup key " + input);
        }
        check(validator.validate("#ff0000ABC").valid(), "RGB supports English letters A-F directly after code");
        check(validator.validate("#112233云朵小队管理组").failure() == TeamNameValidator.Failure.TOO_LONG,
                "visible length limit still enforced");
        check(validator.validate("官#112233方").failure() == TeamNameValidator.Failure.BANNED_WORD,
                "bare RGB cannot bypass banned words");
        check(validator.validate("#112233&l云朵").failure() == TeamNameValidator.Failure.BOLD_NOT_ALLOWED,
                "bare RGB cannot bypass bold restriction");
        yaml.set("team-name.allow-color-codes", false); rules.apply(yaml);
        check(validator.validate(RAW).failure() == TeamNameValidator.Failure.INVALID_FORMAT, "color switch includes bare RGB");
        yaml.set("team-name.allow-color-codes", true); rules.apply(yaml);
        database(validator, name);
        var state = new PlayerMenuState(); state.pendingLogo("custom", "自定义");
        state.pendingLogo(null, "默认队标");
        check(state.logoPreviewSet() && state.pendingLogoData() == null, "default reset remains a pending confirmation");
        state.clearLogoPreview(); check(!state.logoPreviewSet(), "return discards reset preview");
        var main = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/menus/主菜单.yml").toFile());
        check(main.getInt("size") == 54 && main.getIntegerList("items.team-entry.slots")
                .equals(List.of(20,21,22,23,24,29,30,31,32,33)), "user lobby slots preserved");
        check(main.getString("items.team-entry.name").equals("<gradient:#8DEBFF:#B9A7FF><team_name></gradient>"),
                "user lobby team names not bold");
        check(main.getString("items.game-menu.action").equals("PLAYER_COMMAND:playermenu open menu"), "user player command preserved");
        System.out.println("CloudTeam 0.12.11 PASS: " + checks + " assertions: RGB display/validation, unique names, rename, disband list and default logo.");
    }
    private static void colors(Component component, TextColor inherited, List<String> colors) {
        TextColor color = component.color() == null ? inherited : component.color();
        if (component instanceof TextComponent text) text.content().codePoints().forEach(character ->
                colors.add(color == null ? "none" : color.asHexString().toLowerCase(Locale.ROOT)));
        for (Component child : component.children()) colors(child, color, colors);
    }
    private static void database(TeamNameValidator validator, TeamNameValidator.ValidationResult name) throws Exception {
        Path folder = Files.createTempDirectory("cloudteam-01211-");
        var mysql = new StorageSettings.MysqlSettings("127.0.0.1",3306,"test","root","",false,5000,"unused", "https://example.invalid");
        var db = new DatabaseManager(folder, Logger.getAnonymousLogger(), new StorageSettings(StorageSettings.Type.SQLITE,"test.db",mysql,1,5000));
        try {
            db.initialize();
            var teams = new TeamRepository(db, new TeamSettings(10,2,List.of(100L,160L,240L,340L,460L,600L,760L,940L,1140L,0L),true));
            UUID creator = UUID.randomUUID(); teams.saveProfession(creator, "RGBTest", ProfessionType.ARCHITECT);
            var reserve = teams.reserveTeam(creator,"RGBTest",name.displayName(),name.nameKey(),new TeamTier(3,0),0);
            check(reserve.success(), "RGB name reserves actual SQLite team");
            teams.activateReservedTeam(reserve.teamId(), reserve.paymentId(), creator, "RGBTest");
            check(teams.findTeamByNameKey(validator.lookupKey(RAW)).isPresent(), "RGB lookup finds stored team");
            check(teams.findTeamByNameKey("云朵管理组").isPresent(), "plain lookup finds RGB team");
            UUID duplicate = UUID.randomUUID(); teams.saveProfession(duplicate, "Duplicate", ProfessionType.ARCHITECT);
            check(teams.reserveTeam(duplicate, "Duplicate", validator.validate("&a云朵管理组").displayName(),
                    validator.validate("&a云朵管理组").nameKey(), new TeamTier(3,0), 0).duplicateName(),
                    "alternate colors do not bypass uniqueness");
            var renamed = validator.validate("#ff0000云#00ff00朵队");
            check(teams.updateName(reserve.teamId(),creator,renamed.displayName(),renamed.nameKey()).success(), "RGB rename persists");
            check(teams.findTeamByNameKey("云朵队").isPresent(), "renamed team found without colors");
            check(teams.updateLogo(reserve.teamId(), creator, "test-custom-data").success(), "custom logo stored");
            check(teams.updateLogo(reserve.teamId(), creator, null).success(), "default logo reset committed");
            var stored = teams.findTeamById(reserve.teamId()).orElseThrow();
            check(stored.logoData() == null && stored.creatorUuid().equals(creator), "default is null with original creator retained");
            var oldList = teams.listActiveTeams(10,0,TeamBrowseFilter.ALL);
            check(oldList.size() == 1, "pre-dissolve menu snapshot exists");
            check(teams.disbandTeam(reserve.teamId(), creator).success(), "leader dissolves team");
            check(teams.countActiveTeams(TeamBrowseFilter.ALL) == 0 && teams.listActiveTeams(10,0,TeamBrowseFilter.ALL).isEmpty(),
                    "fresh lobby query has no dissolved team");
            check(oldList.size() == 1, "old immutable snapshot requires menu invalidation");
            check(teams.findTeamById(reserve.teamId()).isEmpty(), "dissolved detail cannot be opened again");
        } finally {
            db.close();
            try (var paths = Files.walk(folder)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
    private static void check(boolean result, String label) { checks++; if (!result) throw new AssertionError(label); }
}
