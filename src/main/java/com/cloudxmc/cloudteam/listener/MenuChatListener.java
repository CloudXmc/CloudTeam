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
        var service = plugin.menuService();
        PlayerMenuState state = service.inputState(player.getUniqueId());
        if (state == null || state.inputMode() == PlayerMenuState.InputMode.NONE) return;
        long sequence = state.inputSequence();
        // 输入模式期间必须吞掉原聊天消息，不能让队名广播到服务器聊天栏。
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        SchedulerUtil.runAtEntity(player, () -> {
            if (!player.isOnline() || plugin.menuService() != service
                    || !service.currentInput(player.getUniqueId(), state, sequence)) return;
            if (state.inputExpired()) {
                service.inputTimedOut(player, state, sequence);
                return;
            }
            service.submitChatInput(player, text);
        });
    }
}
