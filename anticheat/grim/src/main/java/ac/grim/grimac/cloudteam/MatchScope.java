package ac.grim.grimac.cloudteam;
import java.util.UUID;
import java.util.function.Predicate;
/** 作用域仅调用宿主并发状态；不读取Bukkit实体。关闭先撤销作用域。 */
public final class MatchScope {
    public static volatile boolean folia;
    private static volatile Predicate<UUID> predicate = id -> false;
    public static void bind(Predicate<UUID> value, boolean isFolia) { folia = isFolia; predicate = value; }
    public static boolean active(UUID id) { return id != null && predicate.test(id); }
    public static boolean active(ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.player.User user) {
        return user != null && active(user.getUUID());
    }
    public static void close() { predicate = id -> false; }
}
