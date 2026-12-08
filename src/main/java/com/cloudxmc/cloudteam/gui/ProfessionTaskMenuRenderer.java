package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.config.MessageService;
import com.cloudxmc.cloudteam.config.ProfessionTaskSettings;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/** 只在玩家 Entity 渲染上下文内调用，三档委托共用对齐的菜单模板。 */
public final class ProfessionTaskMenuRenderer {
    private final ProfessionTaskSettings settings;
    private final MessageService messages;
    public ProfessionTaskMenuRenderer(ProfessionTaskSettings settings, MessageService messages) {
        this.settings = settings;
        this.messages = messages;
    }
    public Set<Integer> render(Inventory inventory, MenuDefinition menu, CloudTeamMenuHolder holder,
                              MenuContext context,
                              BiFunction<MenuItemDefinition, Map<String, String>, ItemStack> items) {
        Set<Integer> used = new HashSet<>();
        for (var task : settings.forProfession(context.profile().profession())) {
            var template = menu.itemsBySlot().values().stream()
                    .filter(item -> item.id().equals("task-" + task.type().tier())).findFirst().orElse(null);
            if (template == null) continue;
            boolean completed = Boolean.parseBoolean(context.extra().get("task_daily_" + task.type().tier()));
            Map<String, String> values = Map.of(
                    "task_name", task.name(), "task_tier", task.tierName(),
                    "task_objective", task.description(task.target()),
                    "task_minutes", String.valueOf(task.durationSeconds() / 60),
                    "task_daily_status", messages.plain(completed
                            ? "team-task.menu-completed" : "team-task.menu-available", Map.of()),
                    "task_click_hint", messages.plain(completed
                            ? "team-task.menu-wait" : "team-task.menu-accept", Map.of()));
            for (int slot : template.slots()) {
                ItemStack stack = items.apply(template, values);
                Material material = completed ? Material.GRAY_DYE : Material.matchMaterial(task.material());
                if (material != null && material.isItem() && !material.isAir()) stack.setType(material);
                inventory.setItem(slot, stack);
                // 仍绑定真实类型；每日限制由数据库权威校验，不能靠旧菜单绕过。
                holder.bindAction(slot, ClickType.LEFT, "ACCEPT_TEAM_TASK:" + task.type().id());
                holder.bindAction(slot, ClickType.RIGHT, "ACCEPT_TEAM_TASK:" + task.type().id());
                used.add(slot);
            }
        }
        return used;
    }
}
