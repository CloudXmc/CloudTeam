package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.gmail.nossr50.util.player.UserManager;
import com.gmail.nossr50.events.skills.abilities.McMMOPlayerAbilityActivateEvent;
import com.gmail.nossr50.events.skills.secondaryabilities.SubSkillEvent;
import com.gmail.nossr50.events.experience.McMMOPlayerXpGainEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** mcMMO 2.3.002 API：临时禁用技能权限、重置已启动能力，并取消比赛内技能/经验事件。 */
public final class McMmoCompetitionBridge implements Listener {
    private final CloudTeamPlugin plugin;
    private final Map<UUID, PermissionAttachment> attachments = new ConcurrentHashMap<>();
    private final Set<String> deniedPermissions;
    private static final String BLOCK_PERMISSION = "cloudteam.internal.competition.mcmmo-block";
    public McMmoCompetitionBridge(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        Set<String> nodes = new HashSet<>();
        for (var permission : plugin.getServer().getPluginManager().getPermissions()) {
            // 仅收集叶子权限，避免 mcMMO 通配父节点的重复递归展开。
            if (permission.getName().startsWith("mcmmo.") && permission.getChildren().isEmpty()) nodes.add(permission.getName());
            permission.getChildren().keySet().stream().filter(p -> p.startsWith("mcmmo.")).forEach(nodes::add);
        }
        nodes.removeIf(node -> {
            var permission = plugin.getServer().getPluginManager().getPermission(node);
            return permission != null && !permission.getChildren().isEmpty();
        });
        nodes.add("mcmmo.skills.*"); nodes.add("mcmmo.ability.*"); nodes.add("mcmmo.perks.*");
        for (var skill : com.gmail.nossr50.datatypes.skills.PrimarySkillType.values())
            nodes.add("mcmmo.skills." + skill.name().toLowerCase(Locale.ROOT));
        deniedPermissions = Set.copyOf(nodes);
        Map<String, Boolean> children = new HashMap<>(); deniedPermissions.forEach(node -> children.put(node, false));
        var manager = plugin.getServer().getPluginManager();
        if (manager.getPermission(BLOCK_PERMISSION) != null) manager.removePermission(BLOCK_PERMISSION);
        manager.addPermission(new Permission(BLOCK_PERMISSION, PermissionDefault.FALSE, children));
    }
    public void enter(Player player) {
        if (attachments.containsKey(player.getUniqueId())) return;
        var mmo = UserManager.getPlayer(player);
        if (mmo == null) throw new IllegalStateException("mcMMO 玩家数据尚未加载");
        mmo.resetAbilityMode(); mmo.resetToolPrepMode();
        // 一次附加统一拒绝节点，只重算一次权限；禁止逐叶 setPermission 导致集结卡顿。
        var attachment = player.addAttachment(plugin, BLOCK_PERMISSION, true);
        attachments.put(player.getUniqueId(), attachment);
    }
    public void leave(Player player) {
        var attachment = attachments.remove(player.getUniqueId());
        if (attachment != null) attachment.remove();
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void ability(McMMOPlayerAbilityActivateEvent event) {
        if (blocked(event.getPlayer())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void skill(SubSkillEvent event) {
        if (blocked(event.getPlayer())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void experience(McMMOPlayerXpGainEvent event) {
        if (blocked(event.getPlayer())) event.setCancelled(true);
    }
    private boolean blocked(Player player) {
        return plugin.competitionService() != null && plugin.competitionService().restricted(player.getUniqueId());
    }
    public void releaseReferences() { attachments.clear(); plugin.getServer().getPluginManager().removePermission(BLOCK_PERMISSION); }
}
