package ac.grim.grimac.platform.bukkit.entity;

import ac.grim.grimac.platform.api.entity.GrimEntity;
import ac.grim.grimac.platform.api.world.PlatformWorld;
import ac.grim.grimac.platform.bukkit.utils.convert.BukkitConversionUtils;
import ac.grim.grimac.platform.bukkit.utils.reflection.PaperUtils;
import ac.grim.grimac.platform.bukkit.world.BukkitPlatformWorld;
import ac.grim.grimac.utils.math.Location;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.PacketEvents;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.manager.server.ServerVersion;
import org.bukkit.entity.Entity;
import ac.grim.grimac.shaded.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class BukkitGrimEntity implements GrimEntity {

    protected static final boolean CAN_USE_DIRECT_GETTERS = PacketEvents.getAPI().getServerManager().getVersion().isNewerThan(ServerVersion.V_1_20_1) && PaperUtils.PAPER;

    private final Entity entity;
    private volatile BukkitPlatformWorld bukkitPlatformWorld;
    private volatile Location position;
    private volatile boolean dead;
    protected boolean owner() {
        return ac.grim.grimac.cloudteam.MatchScope.folia ? org.bukkit.Bukkit.isOwnedByCurrentRegion(entity) : org.bukkit.Bukkit.isPrimaryThread();
    }
    protected void captureEntity() {
        var loc = entity.getLocation();
        if (bukkitPlatformWorld == null || bukkitPlatformWorld.bukkitWorld() != loc.getWorld())
            bukkitPlatformWorld = new BukkitPlatformWorld(loc.getWorld());
        position = new Location(bukkitPlatformWorld, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        dead = entity.isDead();
    }

    public BukkitGrimEntity(Entity entity) {
        this.entity = Objects.requireNonNull(entity, "entity");
        if (owner()) captureEntity();
    }

    public Entity getBukkitEntity() {
        return this.entity;
    }

    @Override
    public UUID getUniqueId() {
        return entity.getUniqueId();
    }

    @Override
    public boolean eject() {
        return entity.eject();
    }

    @Override
    public CompletableFuture<Boolean> teleportAsync(Location location) {
        org.bukkit.Location bLoc = BukkitConversionUtils.toBukkitLocation(location);
        return PaperUtils.teleportAsync(this.entity, bLoc);
    }

    @Override
    @NotNull
    public Entity getNative() {
        return entity;
    }

    @Override
    public boolean isDead() {
        if (owner()) captureEntity();
        return dead;
    }

    // TODO replace with PlayerWorldChangeEvent listener instead of checking for equality for better performance
    @Override
    public PlatformWorld getWorld() {
        if (owner()) captureEntity();
        return bukkitPlatformWorld;
    }

    @Override
    public Location getLocation() {
        if (owner()) captureEntity();
        var current = position;
        return current == null ? new Location(null, 0, 0, 0, 0, 0) : current;
    }

    @Override
    public double distanceSquared(double oX, double oY, double oZ) {
        var current = getLocation();
        double x = current.getX() - oX, y = current.getY() - oY, z = current.getZ() - oZ;
        return x * x + y * y + z * z;
    }
}
