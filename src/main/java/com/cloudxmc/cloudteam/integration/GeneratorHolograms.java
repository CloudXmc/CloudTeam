package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.competition.ArenaPoint;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import java.util.*;

/** 网络显示接口；观看者Entity上下文发送，关闭时仅访问网络Channel。 */
public interface GeneratorHolograms extends AutoCloseable {
    record Label(String id, ArenaPoint point, Component text) { }
    void show(Player player, Collection<Label> labels);
    void forget(UUID player);
    @Override void close();
}
