package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 仅补齐缺失配置；写入前保留原文件，解析失败时绝不覆盖。 */
public final class ConfigDefaults {
    private ConfigDefaults() { }

    public static YamlConfiguration load(JavaPlugin plugin, String resource) {
        Path file = plugin.getDataFolder().toPath().resolve(resource);
        if (!Files.exists(file)) plugin.saveResource(resource, false);
        try (var stream = plugin.getResource(resource)) {
            if (stream == null) throw new IllegalStateException("缺少内嵌配置：" + resource);
            YamlConfiguration current = new YamlConfiguration();
            current.options().parseComments(true);
            current.load(file.toFile());
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.options().parseComments(true);
            defaults.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            List<String> added = supplement(current, defaults, resource);
            if (!added.isEmpty()) {
                Path directory = plugin.getDataFolder().toPath().resolve("upgrade-backups")
                        .resolve(plugin.getDescription().getVersion()).resolve("config");
                Files.createDirectories(directory);
                Path backup = Files.createTempFile(directory, file.getFileName() + "-", ".bak");
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                Path pending = Files.createTempFile(file.getParent(), "cloudteam-config-", ".tmp");
                try {
                    current.save(pending.toFile());
                    Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(pending);
                }
                plugin.getLogger().info("已补齐配置 " + resource + "：" + String.join("、", added));
            }
            return current;
        } catch (Exception error) {
            throw new IllegalStateException("配置读取或补齐失败，请检查 " + resource + "：" + error.getMessage(), error);
        }
    }

    public static List<String> supplement(YamlConfiguration current, YamlConfiguration defaults,
                                           String resource) {
        List<String> added = new ArrayList<>();
        // 已删除赛后主城传送：无论旧值是否自定义，都停止执行，写前由load统一备份。
        String removed = resource.equals("config/team-competition.yml") ? "finish-return.command"
                : resource.equals("messages.yml") ? "competition.bedwars.finish-teleport-failed" : null;
        if (removed != null && current.contains(removed, true)) {
            current.set(removed, null);
            added.add(removed + "（移除赛后主城传送）");
        }
        if (resource.equals("config/team-competition.yml")) {
            for (String key : List.of("finish-celebration.fireworks", "finish-return")) {
                if (!current.getComments(key).equals(defaults.getComments(key))) {
                    current.setComments(key, defaults.getComments(key));
                    added.add(key + "（更新说明）");
                }
            }
        }
        if (resource.equals("messages.yml")) {
            // 只迁移被替换的旧接入提示，自定义内容保留。
            Map<String, String> oldGrim = Map.of(
                    "integration.grim.ready", "已接入 GrimAC：仅赛场大圈 XZ 范围启用，圈外和观战自动豁免。",
                    "integration.grim.missing", "未启用 GrimAC，旧基础反作弊已移除；请安装随包 GrimAC 2.3.74 后重启。",
                    "integration.grim.failed", "GrimAC 大圈接入失败，请核对前置版本并重启：{reason}");
            oldGrim.forEach((key, value) -> {
                if (value.equals(current.getString(key))) {
                    current.set(key, defaults.get(key));
                    added.add(key + "（内置团队赛引擎）");
                }
            });
        }
        CompetitionParticipationMigration.migrate(current, defaults, resource, added);
        migrateCompetitionMenus(current, defaults, resource, added);
        if (resource.equals("config/team-competition.yml")) migrateArenaLimit(current, defaults, added);
        if (resource.equals("config/team-competition.yml") && current.getInt("duration-rule-version", 0) < 1) {
            if (current.getInt("duration-seconds", 600) == 600) {
                current.set("duration-seconds", 1200);
                current.setComments("duration-seconds", defaults.getComments("duration-seconds"));
                added.add("duration-seconds（旧默认10分钟调整为20分钟）");
            }
            current.set("duration-rule-version", 1);
            current.setComments("duration-rule-version", defaults.getComments("duration-rule-version"));
            added.add("duration-rule-version");
        }
        if (resource.equals("messages.yml")) migrateCompetitionSidebar(current, defaults, added);
        if (resource.equals("messages.yml") && "<green>场地已保存，可以发起比赛了。</green>".equals(current.getString("competition.saved"))) {
            current.set("competition.saved", defaults.get("competition.saved"));
            added.add("competition.saved（保存后继续设置出生点）");
        }
        if (resource.equals("messages.yml")
                && "<yellow>本局资源不足，请先收集商店所需的铁锭、金锭、钻石或绿宝石。</yellow>"
                .equals(current.getString("competition.bedwars.insufficient-resources"))) {
            current.set("competition.bedwars.insufficient-resources",
                    defaults.get("competition.bedwars.insufficient-resources"));
            added.add("competition.bedwars.insufficient-resources（缩短提示）");
        }
        if (resource.equals("messages.yml")) migrateShortCompetitionMessages(current, defaults, added);
        if (resource.equals("messages.yml")) CompetitionMessageMigration.migrate(current, defaults, added);
        if (resource.equals("config/bedwars.yml") && !current.contains("lobby.start-rule-version", true)) {
            // 本次要求至少三队启动；只抬高旧值2，保留三队以上的自定义开赛人数。
            for (String key : List.of("lobby.minimum-teams", "lobby.maximum-teams")) {
                if (current.contains(key, true) && current.getInt(key) < 3) {
                    current.set(key, 3);
                    added.add(key + "（至少三队启动倒计时）");
                }
            }
            for (String key : List.of("lobby.registration-seconds", "lobby.minimum-teams",
                    "lobby.maximum-teams", "lobby.members-per-team")) {
                current.setComments(key, defaults.getComments(key));
            }
            current.set("lobby.start-rule-version", 1);
            current.setComments("lobby.start-rule-version", defaults.getComments("lobby.start-rule-version"));
            added.add("lobby.start-rule-version");
        }
        // 本轮改变复活冷却的含义：只迁移旧默认5秒；自定义时长保留。
        if (resource.equals("config/bedwars.yml") && !current.contains("respawn-rule-version", true)
                && current.getInt("respawn-seconds", -1) == 5) {
            current.set("respawn-seconds", defaults.get("respawn-seconds"));
            current.setComments("respawn-seconds", defaults.getComments("respawn-seconds"));
            added.add("respawn-seconds（出生点锁定3秒）");
        }
        if (resource.equals("messages.yml")) for (String key : List.of(
                "competition.inner-invalid", "competition.points-missing", "competition.arena-help",
                "competition.bedwars.setup-incomplete", "competition.bedwars.respawning", "competition.bedwars.command-usage")) {
            String old = switch (key) {
            case "competition.inner-invalid" -> "<red>小圈必须完整位于大圈内，并包含红蓝双方全部出生点；请同时设置 inner-a 与 inner-b。</red>";
            case "competition.points-missing" -> "<yellow>请先设置大圈 A/B、小圈 inner-a/inner-b、准备、观战，以及红蓝各 5 个出生点。</yellow>";
            case "competition.arena-help" -> "<gray>大圈封锁：</gray><white>/cloudteam arena a|b</white><newline><gray>小圈备份/重置：</gray><white>/cloudteam arena inner-a|inner-b</white><newline><gray>准备/观战：</gray><white>/cloudteam arena wait|spectator</white><newline><gray>出生点：</gray><white>/cloudteam arena red|blue 1～5</white><newline><gray>虚空/搭建高度：</gray><white>/cloudteam arena void 0 · height 128</white><newline><gray>保存：</gray><white>/cloudteam arena save 场地英文名</white><newline><gray>木桶/物资池：</gray><white>/cloudteam arena selector|rewards</white><newline><gray>取消/重置：</gray><white>/cloudteam arena cancel|reset</white>";
            case "competition.bedwars.setup-incomplete" -> "<yellow>起床战争场地尚未设置完整：至少两个基地，每队床、5个出生点、村民商店、末影人强化、基础资源点及公共钻石/绿宝石点。</yellow>";
            case "competition.bedwars.respawning" -> "<aqua>你的床仍在，{seconds}秒后复活；背包与资源清空，永久护甲和团队强化保留。</aqua>";
            case "competition.bedwars.command-usage" -> "<yellow>/cloudteam arena bedtool|bed|shop|upgrades 阵营；spawn 阵营 1～5；generator|generatortool 阵营|diamond|emerald [编号]；remove-generator 资源点ID</yellow>";
                default -> null;
            };
            if (old != null && old.equals(current.getString(key))) {
                current.set(key, defaults.get(key)); added.add(key + "（统一出生点与准星圈地）");
            }
        }
        // 仅修正旧内置名称；保留服主自定义名称及原有价格、物品功能。
        if (resource.equals("menus/起床物资商店.yml")
                && "<aqua>烈焰蛋</aqua>".equals(current.getString("products.fireball.name"))) {
            current.set("products.fireball.name", defaults.get("products.fireball.name"));
            added.add("products.fireball.name（火焰弹名称修正）");
        }
        if(resource.equals("messages.yml") && "<green>绿队</green>".equals(current.getString("bedwars.sides.green"))) {
            current.set("bedwars.sides.green",defaults.get("bedwars.sides.green"));
            added.add("bedwars.sides.green（黄绿色阵营）");
        }
        // 仅将未改动过的旧小团队默认档位迁移为新版 5/7/10；自定义人数或价格均保留。
        String largeTierMigration = "team-creation.large-teams.migration-version";
        if (resource.equals("config/team-creation.yml") && !current.contains(largeTierMigration, true)) {
            if (!current.getBoolean("team-creation.large-teams.enabled", false)
                    && hasLegacyTeamTiers(current)) {
                current.set("team-creation.large-teams.enabled", true);
                current.setComments("team-creation.large-teams.enabled",
                        defaults.getComments("team-creation.large-teams.enabled"));
                added.add("team-creation.large-teams.enabled（默认档位切换为5、7、10人）");
            }
            current.set(largeTierMigration, defaults.get(largeTierMigration, 1));
            current.setComments(largeTierMigration, defaults.getComments(largeTierMigration));
            added.add(largeTierMigration);
        }
        // 仅升级旧内置的一分钟邀请；其余自定义时长不覆盖，load 会先备份再写回。
        String invitationKey = "team-creation.invitation-validity-seconds";
        if (resource.equals("config/team-creation.yml") && current.contains(invitationKey, true)
                && current.getLong(invitationKey) == 60L) {
            current.set(invitationKey, defaults.get(invitationKey));
            current.setComments(invitationKey, defaults.getComments(invitationKey));
            added.add(invitationKey + "（旧默认邀请改为三天）");
        }
        if (resource.equals("messages.yml") && "<green>{player} 已在线，邀请将在 60 秒后失效。</green>"
                .equals(current.getString("team.target-online"))) {
            current.set("team.target-online", defaults.get("team.target-online"));
            added.add("team.target-online（移除固定时长）");
        }
        // 只迁移已发布默认曲线，自定义曲线保持原样；迁移前 load 会备份整个配置文件。
        if (resource.equals("config.yml") && isLegacyProfessionCurve(
                current.getIntegerList("professions.level-required-experience"))) {
            current.set("professions.level-required-experience", defaults.get("professions.level-required-experience"));
            current.setComments("professions.level-required-experience", defaults.getComments("professions.level-required-experience"));
            added.add("professions.level-required-experience（升级难度提高）");
        }
        if (resource.equals("config.yml") && isLegacyTeamCurve(
                current.getIntegerList("team.level-required-experience"))) {
            current.set("team.level-required-experience", defaults.get("team.level-required-experience"));
            current.setComments("team.level-required-experience", defaults.getComments("team.level-required-experience"));
            added.add("team.level-required-experience（升级难度提高）");
        }
        if (resource.equals("config/team-name-rules.yml") && current.getStringList("team-name.banned-word.words")
                .equals(List.of("示例违规词", "badword_example"))) {
            current.set("team-name.banned-word.words", defaults.get("team-name.banned-word.words"));
            current.setComments("team-name.banned-word.words", defaults.getComments("team-name.banned-word.words"));
            added.add("team-name.banned-word.words（移除占位示例词）");
        }
        merge(current, defaults, "", resource, added);
        // 只替换旧内置选择器说明，保留服主自定义文本；避免更新后仍提示重复点击取消。
        if (resource.equals("menus/比赛物资管理.yml")) {
            var lore = new ArrayList<>(current.getStringList("selector.lore"));
            if (lore.remove("<gray>再次右键即可取消标记</gray>")) {
                int index = Math.min(2, lore.size());
                lore.add(index, "<gray>Shift＋右键取消，重复选择不会添加</gray>");
                lore.add(index + 1, "<gray>手持时，已选木桶显示金色轮廓粒子</gray>");
                current.set("selector.lore", lore); added.add("selector.lore（更新选择方式）");
            }
        }
        if (resource.equals("messages.yml") && "<green>已获得木桶选择器，右键小圈内木桶切换标记；先用 arena a 进入场地编辑模式。</green>"
                .equals(current.getString("competition.selector-given"))) {
            current.set("competition.selector-given", defaults.get("competition.selector-given"));
            added.add("competition.selector-given（更新选择方式）");
        }
        if (resource.equals("messages.yml")) removeLanguageDiamonds(current, "", added);
        if (resource.equals("messages.yml")) {
            String ranking = current.getString("competition.bedwars.ranking.entry", "");
            if (ranking.contains("{players}")) {
                current.set("competition.bedwars.ranking.entry",
                        ranking.replace("{players}", "{kills}").replace("存活", "击杀"));
                added.add("competition.bedwars.ranking.entry（修复击杀占位符）");
            }
        }
        return List.copyOf(added);
    }

    private static void removeLanguageDiamonds(ConfigurationSection section, String parent, List<String> changed) {
        for (String key : section.getKeys(false)) {
            String path = parent.isEmpty() ? key : parent + "." + key;
            if (section.isConfigurationSection(key)) {
                removeLanguageDiamonds(section.getConfigurationSection(key), path, changed);
                continue;
            }
            Object value = section.get(key);
            if (value instanceof String text && text.contains("◆")) {
                section.set(key, cleanLanguageText(text));
                changed.add(path + "（移除装饰符）");
            } else if (value instanceof List<?> values && values.stream()
                    .anyMatch(item -> item instanceof String text && text.contains("◆"))) {
                section.set(key, values.stream().map(item -> item instanceof String text
                        ? cleanLanguageText(text) : item).toList());
                changed.add(path + "（移除装饰符）");
            }
        }
    }

    private static String cleanLanguageText(String text) {
        return text.replaceAll("<dark_gray>\\s*◆\\s*</dark_gray>\\s*", "").replace("◆", "");
    }

    private static void migrateShortCompetitionMessages(YamlConfiguration current,
                                                          YamlConfiguration defaults,
                                                          List<String> added) {
        Map<String, String> oldDefaults = Map.ofEntries(
                Map.entry("competition.selector-given", "<green>已获得木桶选择器：右键添加，Shift＋右键取消；手持时显示已选木桶粒子。管理员可直接进入封锁区。</green>"),
                Map.entry("competition.barrel-already-selected", "<yellow>这个木桶已经选择过了，无需重复选择；Shift＋右键可取消。</yellow>"),
                Map.entry("competition.supplies-failed", "<yellow>保存未完成：场地正在使用或配置已被其他管理员更新，请重新打开后操作。</yellow>"),
                Map.entry("competition.inner-invalid", "<red>小圈必须完整位于大圈内；出生点、床、商店和资源点须在小圈内且高于虚空线。</red>"),
                Map.entry("competition.build-height-set", "<green>本次场地最高搭建高度已设置为 Y={y}，保存场地后生效。</green>"),
                Map.entry("competition.target-block-required", "<yellow>请对准 6 格内可选中的方块；若位于区块边缘，请靠近目标重试。原选点保持不变。</yellow>"),
                Map.entry("competition.points-missing", "<yellow>请先设置大圈 A/B、小圈 inner-a/inner-b、准备大厅 wait 和观战大厅 spectator；保存场地后再设置各队统一出生点。</yellow>"),
                Map.entry("competition.invalid-region", "<red>选区无效：所有点须在同一世界；准备、观战在大圈内，出生点在小圈内且高于虚空线。仅小圈方块数受配置上限限制。</red>"),
                Map.entry("competition.arena-volume-limit", "<red>小圈有 {volume} 方块（含空气），超过当前上限 {limit}。请缩小小圈，或检查比赛配置的 max-arena-blocks。</red>"),
                Map.entry("competition.arena-slice-limit", "<red>小圈横跨的区块分片过多，请缩短过长的一边，再重新保存。</red>"),
                Map.entry("competition.saved", "<green>场地已保存；请确认床位、出生点、商店与资源点均已设置后再发起比赛。</green>"),
                Map.entry("competition.map-edit-enabled", "<green>地图编辑模式已开启。结束后执行 /cloudteam arena edit off 保存地图快照。</green>"),
                Map.entry("competition.input-opponent", "<aqua>已到准备大厅，请在聊天框输入对方队长的玩家名。</aqua><newline><gray>输入 T 取消；输入内容不会发送到公屏。</gray>"),
                Map.entry("competition.invalid-opponent", "<yellow>对方必须是另一支团队的在线队长，且不能正在参赛。请重新输入玩家名，或输入 T 取消。</yellow>"),
                Map.entry("competition.invited", "<green>已向</green> <white>{team}</white> <green>的队长发送比赛邀请。</green>"),
                Map.entry("competition.invitation", "<white>{team}</white> <aqua>邀请你的团队参加比赛，{seconds} 秒内有效。</aqua><newline><click:run_command:''/cloudteam competition accept {id}''><green><bold>[➥ 接受比赛]</bold></green></click> <click:run_command:''/cloudteam competition decline {id}''><red>[拒绝比赛]</red></click><newline><gray>接受后双方所有在线队员都会传送到准备大厅。</gray>"),
                Map.entry("competition.preparing", "<aqua>参赛团队已集结，请准备，倒计时结束后传送至各自出生点。</aqua>"),
                Map.entry("competition.started", "<green>起床战争开始！保护本队床、收集资源，拆床并淘汰其他团队。</green>"),
                Map.entry("competition.bed-exit-cancelled", "<yellow>你已使用退出床，本场比赛邀请或集结已取消，所有参赛者正在返回原位置。</yellow>"),
                Map.entry("competition.admin-not-found", "<yellow>找不到目标；玩家或团队必须曾在本服数据中出现，也可直接填写 UUID。</yellow>"),
                Map.entry("competition.entry-no-safe-return", "<yellow>你位于受保护的比赛场地内，且没有可用的场外返回位置。请联系管理员设置场外出生点。</yellow>"),
                Map.entry("competition.bedwars.lobby-full", "<yellow>本场报名团队已满，最多8队，且不能超过已设置的基地数量。</yellow>"),
                Map.entry("competition.bedwars.roster-full", "<yellow>本队本场参赛人数已满，最多5人，包含队长。</yellow>"),
                Map.entry("competition.bedwars.setup-incomplete", "<yellow>起床战争场地尚未设置完整：至少两个基地，每队床、一个统一出生点、村民商店、末影人强化、基础资源点及公共钻石/绿宝石点。</yellow>"),
                Map.entry("competition.bedwars.ranking.header", "<dark_gray>──────── <gradient:#FFD36E:#FF8A65><bold>本场团队战排行榜</bold></gradient> ────────</dark_gray>"),
                Map.entry("competition.bedwars.ranking.entry", "<gray>第</gray> <gold>#{rank}</gold> <gray>名</gray> <white>{team}</white> <dark_gray>·</dark_gray> {side} <dark_gray>·</dark_gray> <aqua>{kills} 击杀</aqua>"),
                Map.entry("competition.bedwars.kill-feedback", "<green>击杀确认：</green><white>{player}</white> <gray>已被你击败。</gray>"),
                Map.entry("competition.bedwars.respawned", "<dark_gray>◆</dark_gray> {side} <white>{player}</white> <yellow>已倒下，正在复活。</yellow>"),
                Map.entry("competition.bedwars.team-member-respawned", "<yellow>队友 <white>{player}</white> 已倒下，床仍在，可以复活。</yellow>"),
                Map.entry("competition.bedwars.target-bed", "<yellow>请看向6格内完整的床，或使用bedtool工具选择床头床尾。</yellow>"),
                Map.entry("competition.bedwars.too-many-generators", "<yellow>资源点已达到配置上限，请先删除不用的资源点。</yellow>"),
                Map.entry("competition.bedwars.respawn-stunned", "<yellow>已回到本队出生点，锁定 {seconds} 秒，暂时不能移动或操作。</yellow>"),
                Map.entry("competition.bedwars.respawning", "<aqua>床未被摧毁，{seconds}秒后复活。</aqua>"),
                Map.entry("competition.bedwars.beds-destroyed", "<red>决战开始！所有团队的床已摧毁，此后死亡将最终淘汰。</red>"),
                Map.entry("competition.bedwars.own-bed", "<yellow>不能破坏自己的床；复活保护期间也不能拆床。</yellow>"),
                Map.entry("competition.bedwars.bed-broken", "<red>{side}的床被</red> <white>{player}</white> <red>摧毁！该队接下来死亡将无法复活。</red>"),
                Map.entry("competition.bedwars.shop-unavailable", "<yellow>只能在对战存活时使用本队商店。</yellow>"),
                Map.entry("competition.bedwars.generator-tool-given", "<green>已获得资源点选择器：右键小圈内地面方块，上1格生成资源，上2格显示刷新倒计时；选择后自动保存。</green>"),
                Map.entry("competition.bedwars.generator-invalid", "<yellow>请选择小圈内实心地面方块，上方两格需留空，且均在小圈高度范围内。</yellow>"),
                Map.entry("competition.bedwars.bed-tool-given", "<green>已获得床位选择器：左键床头、右键床尾，两点完成后自动校验保存。</green>"),
                Map.entry("competition.bedwars.wrong-bed-part", "<yellow>左键请选择床头，右键请选择床尾；床头与床尾必须属于同一张床。</yellow>"),
                Map.entry("competition.bedwars.bed-pair-ready", "<aqua>床头床尾校验通过，正在保存，请等待保存成功提示。</aqua>"),
                Map.entry("competition.bedwars.invalid-bed-pair", "<red>两点不是同一张完整的床，请重新选择相邻、方向一致的床头和床尾。</red>")
        );
        for (var entry : oldDefaults.entrySet()) {
            if (!entry.getValue().equals(current.getString(entry.getKey()))) continue;
            current.set(entry.getKey(), defaults.get(entry.getKey()));
            added.add(entry.getKey() + "（缩短比赛提示）");
        }
    }

    private static void migrateArenaLimit(YamlConfiguration current, YamlConfiguration defaults, List<String> changes) {
        String key = "max-arena-blocks";
        long limit = current.getLong(key, -1);
        int revision = current.getInt("arena-limit-version", 0);
        if ((revision < 1 && limit == 262144L) || (revision < 2 && limit == 3000000L)) {
            current.set(key, defaults.get(key));
            changes.add(key + "（旧默认上限提升至500万）");
        }
        if (revision == 1) {
            current.set("arena-limit-version", defaults.get("arena-limit-version"));
            current.setComments("arena-limit-version", defaults.getComments("arena-limit-version"));
            changes.add("arena-limit-version");
        }
        if (revision < 2 && current.contains(key, true)) current.setComments(key, defaults.getComments(key));
    }

    private static void migrateCompetitionSidebar(YamlConfiguration current, YamlConfiguration defaults, List<String> added) {
        String key = "bedwars.sidebar.lines";
        if (current.getStringList(key).equals(List.of("", "<gray>阶段</gray> <white>{phase}</white>",
                "<gray>剩余</gray> <yellow>{time}</yellow>", "", "{side0}", "{side1}", "{side2}", "{side3}",
                "{side4}", "{side5}", "{side6}", "{side7}", "", "<gray>资源升级</gray> <aqua>{next_upgrade}</aqua>", ""))) {
            current.set(key, defaults.get(key));
            added.add(key);
        }
        key = "bedwars.sidebar.title";
        if ("<gradient:#8DEBFF:#B9A7FF><bold>团队起床战争</bold></gradient>".equals(current.getString(key))) {
            current.set(key, defaults.get(key));
            added.add(key);
        }
    }

    private static boolean hasLegacyTeamTiers(YamlConfiguration config) {
        ConfigurationSection tiers = config.getConfigurationSection("team-creation.tiers");
        if (tiers == null || !tiers.getKeys(false).equals(java.util.Set.of("3", "4", "5"))) return false;
        return tiers.getInt("3.member-limit", -1) == 3 && tiers.getLong("3.cost", -1L) == 1000L
                && tiers.getInt("4.member-limit", -1) == 4 && tiers.getLong("4.cost", -1L) == 5000L
                && tiers.getInt("5.member-limit", -1) == 5 && tiers.getLong("5.cost", -1L) == 10000L;
    }

    /** 只迁移旧内置布局，不改变商品、强化价格及已保存的物资模板。 */
    private static void migrateCompetitionMenus(YamlConfiguration current, YamlConfiguration defaults,
                                                 String resource, List<String> changed) {
        if (resource.equals("menus/起床物资商店.yml") && current.getInt("resource-version",1)<2) {
            current.set("menu-version",2); current.set("resource-version",2);
            changed.add("物资商店（商品居中布局，价格与商品定义保留）");
        }
        if (resource.equals("menus/起床团队强化.yml") && current.getInt("resource-version", 1) < 2) {
            var keys = List.of("sharpness", "protection", "haste", "forge", "heal_pool", "trap");
            var slots = List.of(12, 13, 14, 21, 22, 23);
            boolean original = true;
            for (int i = 0; i < keys.size(); i++)
                original &= current.getInt("upgrades." + keys.get(i) + ".slot", -1) == slots.get(i);
            if (original) for (String key : keys) {
                String base = "upgrades." + key;
                current.set(base + ".slot", defaults.get(base + ".slot"));
            }
            var names = List.of("锋利附魔", "护甲保护", "挖掘急迫", "资源熔炉", "基地治疗", "基地陷阱");
            for (int i = 0; i < keys.size(); i++) {
                String base = "upgrades." + keys.get(i);
                if (("<light_purple><bold>" + names.get(i) + "</bold></light_purple>").equals(current.getString(base + ".name")))
                    current.set(base + ".name", defaults.get(base + ".name"));
                var lore = current.getStringList(base + ".lore");
                if (!lore.isEmpty() && lore.getFirst().equals("<dark_gray>◆ 同伴共享</dark_gray>"))
                    current.set(base + ".lore", defaults.get(base + ".lore"));
            }
            current.set("menu-version", 2); current.set("resource-version", 2);
            changed.add("团队强化（旧默认布局居中，自定义槽位与费用保留）");
        }
        if (resource.equals("menus/比赛物资管理.yml") && current.getInt("resource-version", 2) < 3) {
            // 旧分区标签位于内容区；改为顶栏，清空按钮合为当前标签操作。
            current.set("items.fixed-label.slot", 2); current.set("items.random-label.slot", 6);
            for (String key : List.of("fixed-label", "random-label", "summary", "save", "back")) {
                current.set("items." + key + ".lore", defaults.get("items." + key + ".lore"));
            }
            current.set("items.clear-fixed", null); current.set("items.clear-random", null);
            current.set("menu-version", 3); current.set("resource-version", 3);
            changed.add("物资管理（固定/随机标签布局，选择器与物资池数据保留）");
        }
    }

    private static boolean isLegacyProfessionCurve(List<Integer> curve) {
        return curve.equals(List.of(100, 160, 240, 340, 460, 600, 760, 940, 1140, 0))
                || curve.equals(List.of(1000, 2000, 4000, 7000, 11000,
                16000, 22000, 29000, 38000, 0));
    }

    private static boolean isLegacyTeamCurve(List<Integer> curve) {
        return curve.equals(List.of(100, 160, 240, 340, 460, 600, 760, 940, 1140, 0))
                || curve.equals(List.of(1000, 2000, 4000, 7000, 11000,
                16000, 22000, 29000, 38000, 0));
    }

    private static void merge(YamlConfiguration current, ConfigurationSection defaults,
                              String parent, String resource, List<String> added) {
        for (String key : defaults.getKeys(false)) {
            String path = parent.isEmpty() ? key : parent + "." + key;
            // 旧自定义任务缺少 rule 表示统计所有有效行为，不能静默追加默认筛选条件。
            if (resource.equals("config/profession-tasks.yml") && path.matches("professions\\.[^.]+\\.tasks\\.[^.]+\\.rule")) continue;
            boolean missing = !current.contains(path, true);
            // 自定义分类已满时不强塞本版新商品，避免更新导致整个商店加载失败。
            if (missing && resource.equals("menus/起床物资商店.yml") && parent.equals("products")
                    && java.util.Set.of("shield", "crossbow", "healing", "regeneration", "resistance", "cobweb", "bridge-egg", "rescue-platform", "tracking-compass").contains(key)) {
                String category = defaults.getString(key + ".category", "");
                var products = current.getConfigurationSection("products");
                if (products != null && products.getKeys(false).stream()
                        .filter(id -> category.equals(products.getString(id + ".category"))).count() >= 10) continue;
            }
            if (defaults.isConfigurationSection(key)) {
                if (missing) current.createSection(path);
                if (current.isConfigurationSection(path)) {
                    merge(current, defaults.getConfigurationSection(key), path, resource, added);
                }
            } else if (missing) {
                current.set(path, defaults.get(key));
                added.add(path);
            }
            if (missing) {
                current.setComments(path, defaults.getComments(key));
                current.setInlineComments(path, defaults.getInlineComments(key));
            }
        }
    }
}
