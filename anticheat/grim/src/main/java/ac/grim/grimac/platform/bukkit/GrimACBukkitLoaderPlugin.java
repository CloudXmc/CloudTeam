package ac.grim.grimac.platform.bukkit;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.plugin.BasicGrimPlugin;
import ac.grim.grimac.api.plugin.GrimPlugin;
import ac.grim.grimac.cloudteam.MatchScope;
import ac.grim.grimac.internal.platform.bukkit.resolver.BukkitResolverRegistrar;
import ac.grim.grimac.platform.api.*;
import ac.grim.grimac.platform.api.command.CommandService;
import ac.grim.grimac.platform.api.manager.*;
import ac.grim.grimac.platform.api.player.PlatformPlayerFactory;
import ac.grim.grimac.platform.api.scheduler.PlatformScheduler;
import ac.grim.grimac.platform.api.sender.SenderFactory;
import ac.grim.grimac.platform.bukkit.manager.*;
import ac.grim.grimac.platform.bukkit.player.BukkitPlatformPlayerFactory;
import ac.grim.grimac.platform.bukkit.scheduler.bukkit.BukkitPlatformScheduler;
import ac.grim.grimac.platform.bukkit.scheduler.folia.FoliaPlatformScheduler;
import ac.grim.grimac.platform.bukkit.sender.BukkitSenderFactory;
import ac.grim.grimac.utils.lazy.LazyHolder;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.PacketEventsAPI;
import ac.grim.grimac.shaded.io.github.retrooper.packetevents.factory.spigot.SpigotPacketEventsBuilder;
import com.cloudxmc.cloudteam.anticheat.MatchAntiCheatEngine;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** CloudTeam 内置宿主适配器，不是第二个 Bukkit 插件。 */
public final class GrimACBukkitLoaderPlugin implements PlatformLoader, MatchAntiCheatEngine {
    public static JavaPlugin HOST;
    public static GrimACBukkitLoaderPlugin LOADER;
    private final LazyHolder<PlatformScheduler> scheduler = LazyHolder.simple(() -> MatchScope.folia ? new FoliaPlatformScheduler() : new BukkitPlatformScheduler());
    private final LazyHolder<PacketEventsAPI<?>> packetEvents = LazyHolder.simple(() -> SpigotPacketEventsBuilder.build(HOST));
    private final LazyHolder<BukkitSenderFactory> senderFactory = LazyHolder.simple(BukkitSenderFactory::new);
    private final LazyHolder<ItemResetHandler> itemResetHandler = LazyHolder.simple(BukkitItemResetHandler::new);
    private final PlatformPlayerFactory players = new BukkitPlatformPlayerFactory();
    private final PlatformPluginManager pluginManager = new BukkitPlatformPluginManager();
    private final PlatformServer server = new BukkitPlatformServer();
    private final MessagePlaceHolderManager messages = new BukkitMessagePlaceHolderManager();
    private final PermissionRegistrationManager permissions = new BukkitPermissionRegistrationManager();
    private GrimPlugin plugin;
    private boolean loaded, closed;
    @Override public void load(JavaPlugin host, Predicate<UUID> active, boolean folia) {
        HOST = host; LOADER = this;
        MatchScope.bind(active, folia);
        for (String permission : ac.grim.grimac.cloudteam.PermissionNames.STATIC) {
            if (org.bukkit.Bukkit.getPluginManager().getPermission(permission) == null)
                org.bukkit.Bukkit.getPluginManager().addPermission(new org.bukkit.permissions.Permission(permission, org.bukkit.permissions.PermissionDefault.FALSE));
        }
        var registrar = new BukkitResolverRegistrar();
        registrar.registerAll(GrimAPI.INSTANCE.getExtensionManager());
        plugin = new BasicGrimPlugin(host.getLogger(), new File(host.getDataFolder(), "anticheat/grim"),
                "CloudTeamGrim", "2.3.74-cloudteam", List.of("GrimAC contributors", "xWtree"));
        GrimAPI.INSTANCE.load(this);
        loaded = true;
    }
    @Override public void start() { GrimAPI.INSTANCE.start(); }
    @Override public boolean tracks(UUID id) {
        var player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(id);
        return !closed && player != null && player.platformPlayer != null && player.platformPlayer.getWorld() != null;
    }
    @Override public PlatformScheduler getScheduler() { return scheduler.get(); }
    @Override public PlatformPlayerFactory getPlatformPlayerFactory() { return players; }
    @Override public PacketEventsAPI<?> getPacketEvents() { return packetEvents.get(); }
    @Override public ItemResetHandler getItemResetHandler() { return itemResetHandler.get(); }
    @Override public CommandService getCommandService() { return () -> {}; }
    @Override public SenderFactory<CommandSender> getSenderFactory() { return senderFactory.get(); }
    public BukkitSenderFactory getBukkitSenderFactory() { return senderFactory.get(); }
    @Override public GrimPlugin getPlugin() { return plugin; }
    @Override public PlatformPluginManager getPluginManager() { return pluginManager; }
    @Override public PlatformServer getPlatformServer() { return server; }
    @Override public MessagePlaceHolderManager getMessagePlaceHolderManager() { return messages; }
    @Override public PermissionRegistrationManager getPermissionManager() { return permissions; }
    @Override public void registerAPIService() { GrimAPIProvider.init(GrimAPI.INSTANCE.getExternalAPI()); }
    @Override public void close() {
        if (closed) return;
        closed = true; MatchScope.close();
        try { if (loaded) GrimAPI.INSTANCE.stop(); }
        finally {
            ac.grim.grimac.cloudteam.ModuleTasks.close();
            cleanup(() -> getPacketEvents().terminate());
            cleanup(() -> ac.grim.grimac.manager.DiscordManager.closeForCloudTeam());
            if (loaded) for (var user : java.util.List.copyOf(GrimAPI.INSTANCE.getPlayerDataManager().getEntries())) {
                cleanup(() -> GrimAPI.INSTANCE.getPlayerDataManager().onDisconnect(user.user));
            }
            cleanup(() -> senderFactory.get().closeForCloudTeam());
            cleanup(() -> ac.grim.grimac.platform.bukkit.player.BukkitPlatformPlayer.closeForCloudTeam());
            ac.grim.grimac.platform.api.player.PlatformPlayerCache.getInstance().clearForCloudTeam();
            HOST = null; LOADER = null;
        }
    }
    private void cleanup(Runnable work) {
        try { work.run(); } catch (Throwable error) { if (HOST != null) HOST.getLogger().warning("Grim cleanup: " + error); }
    }
}
