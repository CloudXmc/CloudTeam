package com.cloudxmc.cloudteam.anticheat;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.GrimArenaSettings;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import java.nio.file.*;
import java.net.URL;
import java.util.*;

/** IO 异步准备、Global 启停；Netty 只读取 UUID 比赛快照，不读取 Bukkit 玩家对象。 */
public final class MatchAntiCheat implements AutoCloseable {
    private final CloudTeamPlugin plugin;
    private volatile boolean enabled, closed, ready;
    private volatile MatchAntiCheatEngine engine;
    private GrimModuleClassLoader loader;

    public MatchAntiCheat(CloudTeamPlugin plugin) {
        this.plugin = plugin;
        reload();
    }
    public void start() {
        if (!GrimStartupGuard.allow(plugin)) return;
        SchedulerUtil.supplyAsync(() -> {
            try {
                Path libraries = GrimRuntimeLibraries.prepare(plugin.getDataFolder().toPath().resolve("lib"), () -> closed);
                if (closed) throw new java.util.concurrent.CancellationException("Grim startup cancelled");
                Path module = plugin.getDataFolder().toPath().resolve("lib/cloudteam-grim-source-" + plugin.getDescription().getVersion() + ".jar");
                try (var input = plugin.getResource("embedded/grim-engine.jar")) {
                    if (input == null) throw new java.io.IOException("Missing embedded/grim-engine.jar");
                    Files.copy(input, module, StandardCopyOption.REPLACE_EXISTING);
                }
                return new Path[] { module, libraries };
            } catch (Exception error) { throw new java.util.concurrent.CompletionException(error); }
        }).whenComplete((paths, error) -> {
            if (closed || !plugin.isEnabled()) return;
            SchedulerUtil.runGlobal(() -> {
                if (closed) return;
                if (error != null) { failure(error); return; }
                try {
                    loader = new GrimModuleClassLoader(new URL[] { paths[0].toUri().toURL(), paths[1].toUri().toURL() }, plugin.getClass().getClassLoader());
                    engine = (MatchAntiCheatEngine) loader.loadClass("ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin").getConstructor().newInstance();
                    engine.load(plugin, this::active, SchedulerUtil.isFolia());
                    engine.start();
                    ready = true;
                    plugin.getLogger().info(plugin.messages().plain("integration.grim.ready", Map.of()));
                } catch (Throwable cause) { failure(cause); closeEngine(); }
            });
        });
    }
    public void reload() { enabled = GrimArenaSettings.load(plugin).enabled(); }
    public boolean active(UUID id) {
        if (id == null || closed || !enabled || !ready || plugin.updatePrepared()) return false;
        var service = plugin.competitionService();
        return service != null && service.fighting(id) && !service.players().restoring(id);
    }
    public boolean canEnter(UUID id) {
        var current = engine;
        return !closed && (!enabled || (ready && current != null && current.tracks(id)));
    }
    private void failure(Throwable error) {
        ready = false;
        plugin.getLogger().log(java.util.logging.Level.FINE, "Embedded Grim diagnostic", error);
        while (error.getCause() != null) error = error.getCause();
        plugin.getLogger().warning(plugin.messages().plain("integration.grim.failed", Map.of("reason", error.toString())));
    }
    private void closeEngine() {
        var old = engine; engine = null;
        try { if (old != null) old.close(); }
        catch (Throwable error) { failure(error); }
        finally {
            var oldLoader = loader; loader = null;
            try { if (oldLoader != null) oldLoader.close(); }
            catch (java.io.IOException error) { failure(error); }
        }
    }
    @Override public void close() { closed = true; ready = false; closeEngine(); }
}
