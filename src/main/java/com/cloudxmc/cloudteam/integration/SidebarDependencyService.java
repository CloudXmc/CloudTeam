package com.cloudxmc.cloudteam.integration;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;

/** 固定来源和校验值的前置下载器；Folia 不执行插件热加载。 */
public final class SidebarDependencyService implements AutoCloseable {
    private static final String SHA256 =
            "060087c58ec268eae7dd0eb1f17ac3bea1eaadda1693414141ff64e506091bd7";
    private static final String DOWNLOAD =
            "https://api.github.com/repos/retrooper/packetevents/releases/assets/584563631?download=1";
    private final CloudTeamPlugin plugin;
    private volatile boolean closed;
    private volatile HttpClient client;

    public SidebarDependencyService(CloudTeamPlugin plugin) { this.plugin = plugin; }

    public void prepare() {
        if (Bukkit.getPluginManager().getPlugin("packetevents") != null) return;
        Path target = plugin.getDataFolder().toPath().getParent()
                .resolve("packetevents-spigot-2.14.0.jar");
        if (Files.exists(target)) {
            plugin.getLogger().warning("任务计分板前置已下载，请重启服务器加载 PacketEvents。");
            return;
        }
        plugin.getLogger().info("正在异步下载任务计分板前置 PacketEvents 2.14.0，完成后需重启服务器。");
        SchedulerUtil.runAsync(() -> download(target));
    }

    private void download(Path target) {
        Path temporary = target.resolveSibling(target.getFileName() + ".cloudteam-download");
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL).build()) {
            client = http;
            if (closed) return;
            HttpRequest request = HttpRequest.newBuilder(URI.create(DOWNLOAD))
                    .header("Accept", "application/octet-stream")
                    .header("User-Agent", "CloudTeam/0.12.2")
                    .timeout(Duration.ofSeconds(45)).GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofFile(temporary));
            if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(temporary)));
            if (!SHA256.equals(hash)) throw new IllegalStateException("SHA256 校验不匹配");
            synchronized (this) {
                if (closed) return;
                if (!Files.exists(target)) Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            }
            plugin.getLogger().info("PacketEvents 已下载并通过 SHA256 校验，请重启服务器启用任务计分板。");
        } catch (Exception exception) {
            if (!closed) plugin.getLogger().warning("任务计分板前置下载失败，请安装 PacketEvents 2.14.0："
                    + exception.getMessage());
        } finally {
            client = null;
            try { Files.deleteIfExists(temporary); } catch (Exception ignored) { }
        }
    }

    public TaskSidebar createSidebar() {
        if (Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            try {
                return new PacketTaskSidebar(plugin);
            } catch (LinkageError | RuntimeException exception) {
                plugin.getLogger().warning("任务计分板接口加载失败，请检查 PacketEvents 版本："
                        + exception.getMessage());
            }
        }
        return new TaskSidebar() {
            public boolean available() { return false; }
            public void track(UUID uuid) { }
            public void show(Player player, com.cloudxmc.cloudteam.model.TeamTaskRecord task) { }
            public void clear(Player player) { }
            public void forget(UUID uuid) { }
            public void close() { }
        };
    }

    public synchronized void close() {
        closed = true;
        HttpClient current = client;
        if (current != null) current.shutdownNow();
    }
}
