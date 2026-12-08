import com.cloudxmc.cloudteam.gui.DynamicMenuItemRegistry;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class CloudTeamMenuVerification {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final Pattern LEGACY_COLOR = Pattern.compile("&[0-9a-fk-or]", Pattern.CASE_INSENSITIVE);
    private static final Set<String> PROFESSIONS = Set.of(
            "建筑师", "钓鱼佬", "采矿家", "农场主", "狩猎者",
            "料理师", "锻造师", "附魔师", "杂货商", "探险家");
    private static final Map<String, String> MENU_FILE_KEYS = Map.ofEntries(
            Map.entry("main", "主菜单.yml"),
            Map.entry("team-view", "团队浏览.yml"),
            Map.entry("profession-select", "职业选择.yml"),
            Map.entry("profession-confirm", "职业确认.yml"),
            Map.entry("professions", "职业总览.yml"),
            Map.entry("profession-detail", "职业详情.yml"),
            Map.entry("create", "创建团队.yml"),
            Map.entry("invitations", "团队邀请.yml"),
            Map.entry("team-main", "我的团队.yml"),
            Map.entry("team-details", "团队详情.yml"),
            Map.entry("team-tier", "团队档位.yml"),
            Map.entry("team-level", "团队等级.yml"),
            Map.entry("team-checkin", "团队签到.yml"),
            Map.entry("management", "团队管理.yml"),
            Map.entry("members", "成员列表.yml"),
            Map.entry("member-manage", "成员管理.yml"),
            Map.entry("invite-player", "邀请成员.yml"),
            Map.entry("applications", "入队申请.yml"),
            Map.entry("notice", "团队公告.yml"),
            Map.entry("logs", "团队日志.yml"),
            Map.entry("settings", "基础设置.yml"),
            Map.entry("logo", "队标设置.yml"),
            Map.entry("confirm", "操作确认.yml"),
            Map.entry("help", "玩法说明.yml"),
            Map.entry("team-tasks", "团队任务.yml"));
    private static final Set<String> MENU_FILES = Set.copyOf(MENU_FILE_KEYS.values());

    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        List<Path> files;
        try (var stream = Files.list(directory)) {
            files = stream.filter(path -> path.toString().endsWith(".yml"))
                    .sorted()
                    .toList();
        }
        if (files.size() != MENU_FILES.size()) {
            throw new AssertionError("菜单数量不符：" + files.size());
        }
        for (Path file : files) {
            if (!MENU_FILES.contains(file.getFileName().toString())) {
                throw new AssertionError("未登记菜单：" + file.getFileName());
            }
            verifyMenu(file);
        }
        verifyProfessionNames(files);
        verifyCreateCapacity(menu(directory, "create"));
        verifyDynamicTemplates();
        verifyNoEmptyTeamPlaceholder(menu(directory, "main"));
        verifyAlignedMenus(directory);
        verifyMenuOwnership(directory);
        verifyCreationConfig(directory.getParent().resolve("config/team-creation.yml"));
        verifyTeamNameRules(directory.getParent().resolve("config/team-name-rules.yml"));
        System.out.println("CloudTeam menus OK: " + files.size());
    }

    private static void verifyMenu(Path file) throws Exception {
        Object root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = new Yaml().load(stream);
        }
        if (!(root instanceof Map<?, ?> menu)) {
            throw new AssertionError(file + " 根节点不是 Map");
        }
        int size = number(menu.get("size"), file + " size");
        if (size != 27 && size != 45 && size != 54) {
            throw new AssertionError(file + " 菜单格数异常：" + size);
        }
        if (number(menu.get("resource-version"),
                file + " resource-version") < 1) {
            throw new AssertionError(file + " 缺少有效的资源版本");
        }
        requireString(menu.get("title"), file + " title");
        if (!(menu.get("filler") instanceof Map<?, ?> filler)) {
            throw new AssertionError(file + " 缺少 filler");
        }
        if (!(menu.get("sounds") instanceof Map<?, ?> sounds)) {
            throw new AssertionError(file + " 缺少独立菜单音效");
        }
        for (String key : List.of(
                "open", "click", "success", "error", "page", "close")) {
            Object value = sounds.get(key);
            if (!(value instanceof String spec)
                    || !spec.matches("[A-Z0-9_]+(?::[0-9.]+:[0-9.]+)?")) {
                throw new AssertionError(file + " 音效格式错误：" + key + "=" + value);
            }
        }
        if (!"WHITE_STAINED_GLASS_PANE".equals(filler.get("material"))) {
            throw new AssertionError(file + " 边框材质错误");
        }
        verifyValue(menu, file);
        if (!(menu.get("items") instanceof Map<?, ?> items)) {
            throw new AssertionError(file + " 缺少 items");
        }
        boolean hasTopAnchor = false;
        for (Map.Entry<?, ?> entry : items.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> item)) {
                throw new AssertionError(file + " 物品不是 Map：" + entry.getKey());
            }
            if (item.containsKey("slot")) {
                int slot = number(item.get("slot"), file + " slot");
                verifySlot(slot, size, file);
                if (slot == 4) hasTopAnchor = true;
            }
            if (item.get("slots") instanceof List<?> slots) {
                for (Object slot : slots) {
                    int resolvedSlot = number(slot, file + " slots");
                    verifySlot(resolvedSlot, size, file);
                    if (resolvedSlot == 4) hasTopAnchor = true;
                }
            }
        }
        if (!hasTopAnchor) {
            throw new AssertionError(file + " 缺少顶部中轴摘要槽位 4");
        }
    }

    private static void verifyProfessionNames(List<Path> files) throws Exception {
        Path select = files.stream()
                .filter(path -> path.getFileName().toString()
                        .equals(MENU_FILE_KEYS.get("profession-select")))
                .findFirst()
                .orElseThrow();
        String text = Files.readString(select);
        if (!text.contains("请选择你的职业")) {
            throw new AssertionError("职业选择菜单标题未使用“请选择你的职业”");
        }
        for (String profession : PROFESSIONS) {
            if (!text.contains(profession)) {
                throw new AssertionError("职业选择菜单缺少：" + profession);
            }
        }
        if (text.contains("行商人") || text.contains("生意人")) {
            throw new AssertionError("职业选择菜单仍包含旧职业名");
        }
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(select)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        for (String id : List.of(
                "architect", "fisher", "miner", "farmer", "hunter",
                "chef", "blacksmith", "enchanter", "merchant", "explorer")) {
            if (!(items.get(id) instanceof Map<?, ?> item)
                    || !"SELECT_PROFESSION".equals(item.get("action"))
                    || !(item.get("profession") instanceof String profession)
                    || profession.isBlank()) {
                throw new AssertionError("职业选择缺少有效 profession 参数：" + id);
            }
        }
    }

    private static void verifyDynamicTemplates() {
        if (!DynamicMenuItemRegistry.isTemplate("main", "team-entry")) {
            throw new AssertionError("团队列表模板未被登记为动态物品");
        }
        for (String menu : List.of(
                "team-view", "members", "invitations",
                "applications", "invite-player", "logs")) {
            if (!DynamicMenuItemRegistry.isTemplate(menu, "entry")
                    && !DynamicMenuItemRegistry.isTemplate(menu, "member-entry")) {
                throw new AssertionError("动态列表模板未登记：" + menu);
            }
        }
        if (DynamicMenuItemRegistry.shouldRenderStatic(
                "main", "team-entry", 20, Set.of())) {
            throw new AssertionError("空团队列表不能显示空白团队模板");
        }
    }

    private static void verifyNoEmptyTeamPlaceholder(Path file) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        if (!(root.get("items") instanceof Map<?, ?> items)) {
            throw new AssertionError("main.yml 缺少 items");
        }
        if (items.containsKey("empty")) {
            throw new AssertionError("main.yml 不应保留空团队占位物品");
        }
        if (!(items.get("team-entry") instanceof Map<?, ?> teamEntry)
                || !(teamEntry.get("slots") instanceof List<?> slots)
                || slots.size() != 10) {
            throw new AssertionError("团队大厅必须保留 10 个动态团队槽位");
        }
    }

    private static void verifyCreateCapacity(Path file) throws Exception {
        Map<?, ?> menu;
        try (InputStream stream = Files.newInputStream(file)) {
            menu = (Map<?, ?>) new Yaml().load(stream);
        }
        if (number(menu.get("size"), "create.yml size") != 45) {
            throw new AssertionError("创建团队菜单必须使用 45 格对称布局");
        }
        Map<?, ?> items = (Map<?, ?>) menu.get("items");
        verifyCapacityItem(items, "capacity-three", 20, "SELECT_TEAM_CAPACITY:3", "1000");
        verifyCapacityItem(items, "capacity-four", 22, "SELECT_TEAM_CAPACITY:4", "5000");
        verifyCapacityItem(items, "capacity-five", 24, "SELECT_TEAM_CAPACITY:5", "10000");
    }

    private static void verifyCapacityItem(
            Map<?, ?> items, String key, int expectedSlot, String expectedAction, String expectedPrice) {
        if (!(items.get(key) instanceof Map<?, ?> item)) {
            throw new AssertionError("create.yml 缺少档位：" + key);
        }
        if (number(item.get("slot"), key + " slot") != expectedSlot) {
            throw new AssertionError(key + " 槽位错误");
        }
        if (!expectedAction.equals(item.get("action"))) {
            throw new AssertionError(key + " 动作错误");
        }
        String itemText = String.valueOf(item);
        if (!itemText.contains(expectedPrice)) {
            throw new AssertionError(key + " 未包含价格：" + expectedPrice);
        }
    }

    private static void verifyTeamNameRules(Path file) throws Exception {
        if (!Files.exists(file)) {
            throw new AssertionError("缺少队名规则配置：" + file);
        }
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        if (!(root.get("team-name") instanceof Map<?, ?> nameRules)) {
            throw new AssertionError("队名规则缺少 team-name 节点");
        }
        if (number(nameRules.get("max-visible-length"), "max-visible-length") != 6) {
            throw new AssertionError("队名最大可见长度必须为 6");
        }
        if (!Boolean.FALSE.equals(nameRules.get("color-codes-count-toward-length"))) {
            throw new AssertionError("颜色代码不能计入队名长度");
        }
        if (!(nameRules.get("blocked-characters") instanceof List<?> blocked)
                || !blocked.contains("%")) {
            throw new AssertionError("队名规则必须拦截百分号占位符");
        }
        if (!(nameRules.get("banned-word") instanceof Map<?, ?> bannedWord)
                || !Boolean.TRUE.equals(bannedWord.get("enabled"))) {
            throw new AssertionError("违规词检查未启用");
        }
        if (!(bannedWord.get("words") instanceof List<?> words) || words.isEmpty()) {
            throw new AssertionError("违规词列表不能为空");
        }
    }

    private static void verifyCreationConfig(Path file) throws Exception {
        if (!Files.exists(file)) {
            throw new AssertionError("缺少团队创建配置：" + file);
        }
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        if (!(root.get("team-creation") instanceof Map<?, ?> creation)
                || !(creation.get("tiers") instanceof Map<?, ?> tiers)) {
            throw new AssertionError("团队创建配置缺少 tiers");
        }
        verifyCreationTier(tiers, "3", 3, 1000);
        verifyCreationTier(tiers, "4", 4, 5000);
        verifyCreationTier(tiers, "5", 5, 10000);
    }

    private static void verifyAlignedMenus(Path directory) throws Exception {
        verifyMenuSlots(menu(directory, "team-main"), Map.of(
                "team-info", 4,
                "details", 19,
                "checkin", 21,
                "management", 23,
                "tasks", 25,
                "back", 40));
        verifyMenuSlots(menu(directory, "management"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("applications", 20),
                Map.entry("members", 21),
                Map.entry("invite", 22),
                Map.entry("notice", 23),
                Map.entry("logs", 24),
                Map.entry("settings", 29),
                Map.entry("logo", 30),
                Map.entry("team-tier", 31),
                Map.entry("recruiting", 32),
                Map.entry("disband", 33),
                Map.entry("back", 49)));
        verifyMenuSlots(menu(directory, "member-manage"), Map.of(
                "member", 4,
                "transfer", 21,
                "kick", 23,
                "back", 40));
        verifyMenuSlots(menu(directory, "logo"), Map.ofEntries(
                Map.entry("current", 4),
                Map.entry("held-item", 20),
                Map.entry("selection", 22),
                Map.entry("confirm", 24),
                Map.entry("back", 40)));
        verifyMenuSlots(menu(directory, "team-checkin"), Map.of(
                "summary", 4,
                "current-reward", 20,
                "checkin", 22,
                "rules", 24,
                "back", 40));
        verifyMenuSlots(menu(directory, "settings"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("rename", 20),
                Map.entry("description", 21),
                Map.entry("invite-mode", 22),
                Map.entry("friendly-fire", 23),
                Map.entry("team-chat", 24),
                Map.entry("back", 40)));
        verifyMenuSlots(menu(directory, "team-tasks"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("task-1", 20),
                Map.entry("task-2", 22),
                Map.entry("task-3", 24),
                Map.entry("back", 40)));
        verifyMenuSlots(menu(directory, "team-details"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("team-level", 19),
                Map.entry("professions", 21),
                Map.entry("members", 23),
                Map.entry("leave", 25),
                Map.entry("back", 40)));
        verifyMenuSlots(menu(directory, "team-tier"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("upgrade-four", 21),
                Map.entry("upgrade-five", 23),
                Map.entry("back", 40)));
        verifyMenuSlots(menu(directory, "notice"), Map.of(
                "summary", 4,
                "notice", 20,
                "edit", 24,
                "back", 40));
        verifyMenuSlots(menu(directory, "help"), Map.ofEntries(
                Map.entry("summary", 4),
                Map.entry("profession", 20),
                Map.entry("uniqueness", 22),
                Map.entry("safety", 31),
                Map.entry("team-level", 24),
                Map.entry("checkin", 29),
                Map.entry("team-chat", 33),
                Map.entry("back", 40)));
        verifyHelpIconsUnique(menu(directory, "help"));
        verifyMenuSlots(menu(directory, "main"), Map.of(
                "invitations", 46,
                "previous", 47,
                "search", 48,
                "game-menu", 49,
                "my-team-or-create", 50,
                "next", 51,
                "help", 52));
    }

    private static void verifyMenuOwnership(Path directory) throws Exception {
        Map<String, String> logoEntries = new HashMap<>();
        for (Map.Entry<String, String> menuEntry : MENU_FILE_KEYS.entrySet()) {
            String fileName = menuEntry.getValue();
            String text = Files.readString(directory.resolve(fileName));
            if (text.contains("副队长") || text.contains("队长或管理员")) {
                throw new AssertionError(fileName + " 仍包含已移除的管理职位文案");
            }
        }
        Map<?, ?> memberManageItems = items(menu(directory, "member-manage"));
        if (memberManageItems.containsKey("role")) {
            throw new AssertionError("成员管理菜单不应再包含职位调整功能");
        }
        Map<?, ?> taskItems = items(menu(directory, "team-tasks"));
        for (Map.Entry<?, ?> entry : taskItems.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> item)) continue;
            Object action = item.get("action");
            if ("ACCEPT_TEAM_TASK:CHECKIN".equals(action)) {
                throw new AssertionError("团队任务菜单不应再混入签到任务");
            }
        }
        for (int tier = 1; tier <= 3; tier++) {
            if (!DynamicMenuItemRegistry.isTemplate("team-tasks", "task-" + tier)
                    || !taskItems.containsKey("task-" + tier)) {
                throw new AssertionError("职业任务缺少动态档位：" + tier);
            }
        }
        if (taskItems.containsKey("task-chat") || taskItems.containsKey("task-online")) {
            throw new AssertionError("职业任务仍混入旧通用聊天/在线任务");
        }
        for (Map.Entry<String, String> menuEntry : MENU_FILE_KEYS.entrySet()) {
            String key = menuEntry.getKey();
            Map<?, ?> menuItems = items(menu(directory, key));
            for (Map.Entry<?, ?> entry : menuItems.entrySet()) {
                if (!(entry.getValue() instanceof Map<?, ?> item)) continue;
                if ("OPEN_LOGO".equals(item.get("action"))) {
                    logoEntries.put(key, String.valueOf(entry.getKey()));
                }
            }
        }
        if (!Map.of("management", "logo").equals(logoEntries)) {
            throw new AssertionError("队标入口必须且只能出现在团队管理菜单：" + logoEntries);
        }
    }

    private static Path menu(Path directory, String key) {
        String fileName = MENU_FILE_KEYS.get(key);
        if (fileName == null) throw new AssertionError("未登记菜单键：" + key);
        return directory.resolve(fileName);
    }

    private static Map<?, ?> items(Path file) throws Exception {
        try (InputStream stream = Files.newInputStream(file)) {
            Map<?, ?> root = (Map<?, ?>) new Yaml().load(stream);
            if (!(root.get("items") instanceof Map<?, ?> items)) {
                throw new AssertionError(file + " 缺少 items");
            }
            return items;
        }
    }

    private static void verifyMenuSlots(Path file, Map<String, Integer> expected) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        for (Map.Entry<String, Integer> entry : expected.entrySet()) {
            if (!(items.get(entry.getKey()) instanceof Map<?, ?> item)
                    || number(item.get("slot"), file + " " + entry.getKey()) != entry.getValue()) {
                throw new AssertionError(file.getFileName() + " 槽位未对齐：" + entry.getKey());
            }
        }
    }

    private static void verifyHelpIconsUnique(Path file) throws Exception {
        Map<?, ?> root;
        try (InputStream stream = Files.newInputStream(file)) {
            root = (Map<?, ?>) new Yaml().load(stream);
        }
        Map<?, ?> items = (Map<?, ?>) root.get("items");
        Set<Object> materials = new java.util.HashSet<>();
        for (String id : List.of(
                "profession", "uniqueness", "safety", "team-level",
                "checkin", "team-chat")) {
            if (!(items.get(id) instanceof Map<?, ?> item)
                    || !materials.add(item.get("material"))) {
                throw new AssertionError("玩法说明图标重复或缺失：" + id);
            }
        }
    }

    private static void verifyCreationTier(
            Map<?, ?> tiers, String key, int expectedMembers, int expectedCost) {
        if (!(tiers.get(key) instanceof Map<?, ?> tier)) {
            throw new AssertionError("缺少团队档位：" + key);
        }
        if (number(tier.get("member-limit"), key + " member-limit") != expectedMembers) {
            throw new AssertionError("团队档位人数错误：" + key);
        }
        if (number(tier.get("cost"), key + " cost") != expectedCost) {
            throw new AssertionError("团队档位价格错误：" + key);
        }
    }

    private static void verifyValue(Object value, Path file) {
        if (value instanceof Map<?, ?> map) {
            map.values().forEach(child -> verifyValue(child, file));
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            iterable.forEach(child -> verifyValue(child, file));
            return;
        }
        if (value instanceof String text) {
            if (LEGACY_COLOR.matcher(text).find()) {
                throw new AssertionError(file + " 仍包含传统颜色代码：" + text);
            }
            MINI_MESSAGE.deserialize(text);
        }
    }

    private static void verifySlot(int slot, int size, Path file) {
        if (slot < 0 || slot >= size) {
            throw new AssertionError(file + " 槽位越界：" + slot);
        }
    }

    private static int number(Object value, String field) {
        if (!(value instanceof Number number)) {
            throw new AssertionError(field + " 不是数字");
        }
        return number.intValue();
    }

    private static void requireString(Object value, String field) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new AssertionError(field + " 不是非空字符串");
        }
    }
}
