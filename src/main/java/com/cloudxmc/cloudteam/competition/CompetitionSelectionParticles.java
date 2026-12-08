package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.CompetitionSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import java.util.Comparator;

/** 仅向手持选择器的管理员发送已选木桶轮廓；不访问方块、不加载区块。 */
public final class CompetitionSelectionParticles {
    private final CloudTeamPlugin plugin;
    private final NamespacedKey selector;
    private volatile CompetitionSettings settings;
    private volatile boolean closed;
    private SchedulerUtil.Cancelable ticker;
    private static final Particle.DustOptions DUST = new Particle.DustOptions(Color.fromRGB(255, 211, 110), 0.85f);

    public CompetitionSelectionParticles(CloudTeamPlugin plugin, NamespacedKey selector, CompetitionSettings settings) {
        this.plugin = plugin; this.selector = selector; this.settings = settings;
    }
    public void start() {
        ticker = SchedulerUtil.runAsyncTimer(() -> {
            if (closed) return;
            SchedulerUtil.runGlobal(() -> {
                if (closed || !settings.selectionParticles()) return;
                for (var player : Bukkit.getOnlinePlayers()) SchedulerUtil.runAtEntity(player, () -> show(player));
            });
        }, 20, 20);
    }
    public void configure(CompetitionSettings settings) { this.settings = settings; }
    private void show(Player player) {
        var service = plugin.competitionService(); var options = settings;
        if (closed || !options.selectionParticles() || !player.isOnline() || service == null
                || service.restricted(player.getUniqueId()) || !PermissionUtil.isAdmin(player)) return;
        var tool = player.getInventory().getItemInMainHand();
        if (!tool.hasItemMeta() || !tool.getItemMeta().getPersistentDataContainer().has(selector, PersistentDataType.BYTE)) return;
        var origin = player.getLocation(); var world = origin.getWorld().getUID();
        double maximum = (double) options.selectionRange() * options.selectionRange();
        service.arenas().loot().state().barrels().stream().filter(point -> point.world().equals(world))
                .filter(point -> distance(point, origin) <= maximum)
                .sorted(Comparator.comparingDouble(point -> distance(point, origin)))
                .limit(options.selectionMaximum()).forEach(point -> outline(player, point));
    }
    private double distance(CompetitionLoot.BarrelPoint point, Location location) {
        double x = point.x() + 0.5 - location.getX(), y = point.y() + 0.5 - location.getY(), z = point.z() + 0.5 - location.getZ();
        return x*x + y*y + z*z;
    }
    private void outline(Player player, CompetitionLoot.BarrelPoint point) {
        // 每桶 32 个粒子，构成立方体边线；只有观察管理员本人收到这些包。
        for (int x = 0; x <= 1; x++) for (int y = 0; y <= 1; y++) for (int z = 0; z <= 1; z++)
            dot(player, point.x()+x, point.y()+y, point.z()+z);
        for (double along : new double[]{1.0/3, 2.0/3}) for (int a = 0; a <= 1; a++) for (int b = 0; b <= 1; b++) {
            dot(player, point.x()+along, point.y()+a, point.z()+b);
            dot(player, point.x()+a, point.y()+along, point.z()+b);
            dot(player, point.x()+a, point.y()+b, point.z()+along);
        }
    }
    private void dot(Player player, double x, double y, double z) { player.spawnParticle(Particle.DUST, x,y,z,1,0,0,0,0,DUST); }
    public void close() { closed = true; if (ticker != null) ticker.cancel(); }
}
