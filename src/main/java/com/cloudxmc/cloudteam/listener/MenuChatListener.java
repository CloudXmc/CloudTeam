package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.gui.PlayerMenuState;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class MenuChatListener implements Listener {

    private final CloudTeamPlugin plugin;

    public MenuChatListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (plugin.menuService() == null) return;
        Player player = event.getPlayer();
        PlayerMenuState state = plugin.menuService().state(player.getUniqueId());
        if (state.inputMode() != PlayerMenuState.InputMode.TEAM_NAME) return;
        // 输入模式期间必须吞掉原聊天消息，不能让队名广播到服务器聊天栏。
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        SchedulerUtil.runAtEntity(player, () -> {
            if (state.inputExpired()) {
                state.clearInput();
                plugin.messages().send(player, "create.input-expired", java.util.Map.of());
                plugin.menuService().open(player, "create", "team-main", java.util.Map.of());
                return;
            }
            plugin.menuService().submitTeamName(player, text);
        });
    }
}
