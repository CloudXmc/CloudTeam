package ac.grim.grimac.platform.bukkit.player;
import ac.grim.grimac.platform.api.player.PlatformInventory;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.item.ItemStack;
import ac.grim.grimac.shaded.io.github.retrooper.packetevents.util.SpigotConversionUtil;
import org.bukkit.entity.Player;
/** Bukkit 背包只在实体上下文采样；网络预测只接收独立 ItemStack 快照。 */
public final class BukkitPlatformInventory implements PlatformInventory {
    private final Player player;
    private record Snapshot(ItemStack[] items, int selected, String open) { }
    private volatile Snapshot snapshot = new Snapshot(new ItemStack[41], 0, "PLAYER");
    public BukkitPlatformInventory(Player player) { this.player = player; }
    public void capture() {
        var inventory = player.getInventory();
        var contents = inventory.getContents();
        ItemStack[] converted = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) converted[i] = SpigotConversionUtil.fromBukkitItemStack(contents[i]).copy();
        snapshot = new Snapshot(converted, inventory.getHeldItemSlot(), player.getOpenInventory().getType().name());
    }
    private boolean owner() {
        return ac.grim.grimac.cloudteam.MatchScope.folia ? org.bukkit.Bukkit.isOwnedByCurrentRegion(player) : org.bukkit.Bukkit.isPrimaryThread();
    }
    private Snapshot current() { if (owner()) capture(); return snapshot; }
    private ItemStack item(Snapshot state, int slot) {
        return slot >= 0 && slot < state.items.length && state.items[slot] != null ? state.items[slot].copy() : ItemStack.EMPTY;
    }
    @Override public ItemStack getItemInHand() { var state = current(); return item(state, state.selected); }
    @Override public ItemStack getItemInOffHand() { return item(current(), 40); }
    @Override public ItemStack getStack(int bukkitSlot, int vanillaSlot) { return item(current(), bukkitSlot); }
    @Override public ItemStack getHelmet() { return item(current(), 39); }
    @Override public ItemStack getChestplate() { return item(current(), 38); }
    @Override public ItemStack getLeggings() { return item(current(), 37); }
    @Override public ItemStack getBoots() { return item(current(), 36); }
    @Override public ItemStack[] getContents() {
        var state = current(); ItemStack[] result = new ItemStack[state.items.length];
        for (int i = 0; i < result.length; i++) result[i] = item(state, i);
        return result;
    }
    @Override public String getOpenInventoryKey() { return current().open; }
}
