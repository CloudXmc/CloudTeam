package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.config.ConfigDefaults;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import com.cloudxmc.cloudteam.util.PermissionUtil;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

/** 管理员模板编辑器；复制背包道具而不收走原物，模板不允许取出，避免复制和热更遗留。 */
public final class CompetitionLootMenu implements Listener {
    private static final String HOLDER = "com.cloudxmc.cloudteam.competition.CompetitionLootMenu$Holder";
    public static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final long revision;
        private final List<String> fixedItems;
        private final List<String> randomItems;
        private boolean saving;
        private boolean random;
        private final ConfigurationSection style;
        private Holder(CompetitionLoot.State state, ConfigurationSection style) {
            this.style = style;
            revision = state.revision(); fixedItems = new ArrayList<>(state.fixedItems()); randomItems = new ArrayList<>(state.randomItems());
        }
        @Override public Inventory getInventory() { return inventory; }
    }
    private final CloudTeamPlugin plugin;
    private final NamespacedKey selector;
    private final CompetitionSelectionParticles particles;
    private final Map<UUID, Holder> sessions = new ConcurrentHashMap<>();
    private volatile ConfigurationSection config;
    private volatile boolean closed;
    private static final List<Integer> FIXED_SLOTS = List.of(12, 13, 14, 21, 22, 23, 30, 31, 32);
    private static final List<Integer> RANDOM_SLOTS = List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34);
    public CompetitionLootMenu(CloudTeamPlugin plugin, com.cloudxmc.cloudteam.config.CompetitionSettings settings) {
        this.plugin = plugin; selector = new NamespacedKey(plugin, "arena-barrel-selector");
        particles = new CompetitionSelectionParticles(plugin, selector, settings);
    }
    public void startParticles() { particles.start(); }
    public void configure(com.cloudxmc.cloudteam.config.CompetitionSettings settings) { particles.configure(settings); }
    public CompletableFuture<Void> reload() {
        return SchedulerUtil.supplyAsync(() -> ConfigDefaults.load(plugin, "menus/比赛物资管理.yml"))
                .thenAccept(loaded -> {
                    var used = new HashSet<Integer>();
                    for (String key : List.of("fixed-label", "summary", "random-label", "save", "back", "clear")) {
                        int slot = loaded.getInt("items." + key + ".slot", -1);
                        boolean top = key.equals("fixed-label") || key.equals("summary") || key.equals("random-label");
                        if (slot < (top ? 0 : 45) || slot >= (top ? 9 : 54) || !used.add(slot))
                            throw new IllegalArgumentException("比赛物资管理按钮须在对应顶栏或底栏且不能重叠：" + key);
                    }
                    if (!closed) config = loaded;
                });
    }
    private CompetitionService service() { return plugin.competitionService(); }
    public static boolean isMenu(Inventory inventory) {
        return inventory.getHolder() != null && HOLDER.equals(inventory.getHolder().getClass().getName());
    }
    public void open(Player player) {
        if (closed || config == null || service() == null || !PermissionUtil.isAdmin(player) || !service().arenas().canEditSupplies()) { tell(player, "busy"); return; }
        var holder = new Holder(service().arenas().loot().state(), config);
        holder.inventory = Bukkit.createInventory(holder, 54, MiniMessage.miniMessage().deserialize(holder.style.getString("title", "比赛物资管理")));
        paint(holder); player.openInventory(holder.inventory); sessions.put(player.getUniqueId(), holder);
        player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.35f);
    }
    public void giveSelector(Player player) {
        if (closed || config == null || !PermissionUtil.isAdmin(player)) return;
        var tool = icon(config.getConfigurationSection("selector"), Material.BLAZE_ROD);
        var meta = tool.getItemMeta(); meta.getPersistentDataContainer().set(selector, PersistentDataType.BYTE, (byte) 1); tool.setItemMeta(meta);
        if (!player.getInventory().addItem(tool).isEmpty()) tell(player, "inventory-full");
        else tell(player, "selector-given");
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false) public void select(PlayerInteractEvent event) {
        if (event.getItem() == null || !event.getItem().hasItemMeta()
                || !event.getItem().getItemMeta().getPersistentDataContainer().has(selector, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        var player = event.getPlayer(); var block = event.getClickedBlock();
        if (closed || service() == null || !PermissionUtil.isAdmin(player) || block == null || service().restricted(player.getUniqueId())) return;
        if (!service().arenas().canEditSupplies()) { tell(player, "busy"); return; }
        var arena = service().arenas().arena();
        if (arena == null || !arena.resetContains(block.getLocation()) || block.getType() != Material.BARREL) { tell(player, "barrel-invalid"); return; }
        var point = new CompetitionLoot.BarrelPoint(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        var state = service().arenas().loot().state(); Set<CompetitionLoot.BarrelPoint> points = new HashSet<>(state.barrels());
        boolean removing = player.isSneaking();
        if (!removing && points.contains(point)) { tell(player, "barrel-already-selected"); return; }
        if (removing && !points.contains(point)) { tell(player, "barrel-not-selected"); return; }
        if (removing) points.remove(point); else points.add(point);
        if (points.size() > 256) { tell(player, "barrel-limit"); return; }
        service().arenas().editSupplies(new CompetitionLoot.State(state.revision() + 1, points, state.fixedItems(), state.randomItems()))
                .whenComplete((v, error) -> tell(player, error == null ? removing ? "barrel-removed" : "barrel-added" : "supplies-failed"));
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false) public void click(InventoryClickEvent event) {
        if (!isMenu(event.getView().getTopInventory())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof Holder holder) || sessions.get(player.getUniqueId()) != holder || closed) return;
        if (!PermissionUtil.isAdmin(player) || holder.saving || service() == null || !service().arenas().canEditSupplies()) return;
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
        int slot = event.getRawSlot();
        player.playSound(player, Sound.UI_BUTTON_CLICK, 0.55f, 1.2f);
        if (slot >= event.getView().getTopInventory().getSize() && slot < event.getView().countSlots()) {
            var item = event.getCurrentItem();
            if (item != null && !item.getType().isAir()) {
                var target = holder.random ? holder.randomItems : holder.fixedItems;
                int limit = holder.random ? RANDOM_SLOTS.size() : FIXED_SLOTS.size();
                if (target.size() < limit) { target.add(CompetitionLoot.encode(item.clone())); paint(holder); }
            }
        } else if ((holder.random ? RANDOM_SLOTS : FIXED_SLOTS).contains(slot)) {
            var slots = holder.random ? RANDOM_SLOTS : FIXED_SLOTS;
            var target = holder.random ? holder.randomItems : holder.fixedItems;
            int index = slots.indexOf(slot); if (index < target.size()) { target.remove(index); paint(holder); }
        } else if (slot == slot(holder, "fixed-label")) { holder.random = false; paint(holder); }
        else if (slot == slot(holder, "random-label")) { holder.random = true; paint(holder); }
        else if (slot == slot(holder, "clear")) { (holder.random ? holder.randomItems : holder.fixedItems).clear(); paint(holder); }
        else if (slot == slot(holder, "back")) SchedulerUtil.runAtEntity(player, () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() == holder) player.closeInventory();
        });
        else if (slot == slot(holder, "save")) {
            holder.saving = true;
            var state = service().arenas().loot().state();
            var updated = new CompetitionLoot.State(holder.revision + 1, state.barrels(),
                    List.copyOf(holder.fixedItems), List.copyOf(holder.randomItems));
            service().arenas().editSupplies(updated).whenComplete((v, error) -> SchedulerUtil.runAtEntity(player, () -> {
                tell(player, error == null ? "supplies-saved" : "supplies-failed");
                if (player.getOpenInventory().getTopInventory().getHolder() == holder) player.closeInventory();
            }));
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false) public void drag(InventoryDragEvent event) {
        if (isMenu(event.getView().getTopInventory())) event.setCancelled(true);
    }
    @EventHandler public void close(InventoryCloseEvent event) { if (isMenu(event.getInventory()) && event.getInventory().getHolder() instanceof Holder holder) sessions.remove(event.getPlayer().getUniqueId(), holder); }
    @EventHandler public void quit(PlayerQuitEvent event) { sessions.remove(event.getPlayer().getUniqueId()); }
    private void paint(Holder holder) {
        holder.inventory.clear();
        var filler = icon(holder.style.getConfigurationSection("filler"), Material.WHITE_STAINED_GLASS_PANE);
        for (int i = 0; i < holder.inventory.getSize(); i++)
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) holder.inventory.setItem(i, filler.clone());
        for (String key : List.of("fixed-label", "summary", "random-label", "save", "back", "clear")) {
            var item = icon(holder.style.getConfigurationSection("items." + key), Material.PAPER);
            var meta = item.getItemMeta();
            var replacements = Map.of("<fixed_count>", String.valueOf(holder.fixedItems.size()),
                    "<random_count>", String.valueOf(holder.randomItems.size()),
                    "<pool_name>", holder.style.getString(holder.random ? "labels.random" : "labels.fixed", ""),
                    "<fixed_state>", holder.style.getString(holder.random ? "labels.switch" : "labels.selected", ""),
                    "<random_state>", holder.style.getString(holder.random ? "labels.selected" : "labels.switch", ""));
            var section = holder.style.getConfigurationSection("items." + key);
            var mini = MiniMessage.miniMessage();
            meta.displayName(mini.deserialize(replace(section.getString("name", ""), replacements)).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.lore(section.getStringList("lore").stream().map(line -> mini.deserialize(replace(line, replacements)).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)).toList());
            item.setItemMeta(meta); holder.inventory.setItem(slot(holder, key), item);
        }
        var slots = holder.random ? RANDOM_SLOTS : FIXED_SLOTS;
        var items = holder.random ? holder.randomItems : holder.fixedItems;
        for (int i = 0; i < items.size() && i < slots.size(); i++) holder.inventory.setItem(slots.get(i), CompetitionLoot.decode(items.get(i)));
    }
    private static int slot(Holder holder, String key) { return holder.style.getInt("items." + key + ".slot"); }
    private static String replace(String text, Map<String, String> values) {
        for (var entry : values.entrySet()) text = text.replace(entry.getKey(), entry.getValue());
        return text;
    }
    private ItemStack icon(ConfigurationSection section, Material fallback) {
        if (section == null) return new ItemStack(fallback);
        Material material = Material.matchMaterial(section.getString("material", fallback.name()));
        var item = new ItemStack(material == null ? fallback : material); var meta = item.getItemMeta();
        var mini = MiniMessage.miniMessage(); meta.displayName(mini.deserialize(section.getString("name", "")));
        meta.lore(section.getStringList("lore").stream().map(mini::deserialize).toList()); item.setItemMeta(meta); return item;
    }
    private void tell(Player player, String key) { if (service() != null) service().tell(player, key); }
    public void close() {
        closed = true;
        particles.close();
        for (var id : sessions.keySet()) {
            var player = Bukkit.getPlayer(id); if (player != null && plugin.isEnabled()) SchedulerUtil.runAtEntity(player, () -> {
                if (isMenu(player.getOpenInventory().getTopInventory())) player.closeInventory();
            });
        }
        sessions.clear();
    }
}
