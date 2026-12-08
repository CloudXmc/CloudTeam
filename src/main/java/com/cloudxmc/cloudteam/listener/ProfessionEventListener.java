package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.ProfessionActivity;
import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.MerchantInventory;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ProfessionEventListener implements Listener {

    private static final Set<Material> ORES = EnumSet.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE,
            Material.ANCIENT_DEBRIS);
    private static final Set<Material> INSTANT_CROPS = EnumSet.of(
            Material.PUMPKIN, Material.MELON);

    private final CloudTeamPlugin plugin;
    private final ConcurrentHashMap<UUID, Long> mendCooldowns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, String> lastBiomes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> biomeCheckTimes = new ConcurrentHashMap<>();

    public ProfessionEventListener(CloudTeamPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        // 普通建筑材料不参与矿石/瓜果防刷，不占用共享放置记录容量。
        Material material = event.getBlockPlaced().getType();
        var antiFarm = plugin.antiFarmService();
        var progression = plugin.professionProgressionService();
        if (antiFarm == null || progression == null) return;
        if (ORES.contains(material) || INSTANT_CROPS.contains(material)) {
            antiFarm.markPlaced(event.getBlockPlaced());
        }
        if (!event.getBlockPlaced().getType().isSolid()) return;
        progression.award(
                event.getPlayer(), ProfessionType.ARCHITECT,
                ProfessionActivity.of("place", event.getBlockPlaced().getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        var antiFarm = plugin.antiFarmService();
        if (antiFarm == null) return;
        boolean playerPlaced = antiFarm.consumePlayerPlaced(block);
        if (playerPlaced && (ORES.contains(block.getType()) || INSTANT_CROPS.contains(block.getType()))) return;
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        if (ORES.contains(block.getType())) {
            progression.award(
                    event.getPlayer(), ProfessionType.MINER,
                    ProfessionActivity.of("mine", block.getType().name()));
            return;
        }
        if (isMatureCrop(block)) {
            progression.award(
                    event.getPlayer(), ProfessionType.FARMER,
                    ProfessionActivity.of("harvest", block.getType().name()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        var progression = plugin.professionProgressionService();
        if (progression != null && event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            progression.award(
                    event.getPlayer(), ProfessionType.FISHER,
                    ProfessionActivity.of("fish", event.getCaught() instanceof org.bukkit.entity.Item item
                            ? item.getItemStack().getType().name() : ""));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Enemy)) return;
        var tasks = plugin.teamTaskService();
        var progression = plugin.professionProgressionService();
        if (tasks == null || progression == null) return;
        long occurredAt = System.currentTimeMillis();
        UUID uuid = killer.getUniqueId();
        UUID taskId = tasks.activityTaskId(uuid, ProfessionType.HUNTER);
        ProfessionActivity activity = ProfessionActivity.of("kill", entity.getType().name());
        SchedulerUtil.runAtEntity(killer, () -> {
            if (plugin.professionProgressionService() == progression && killer.isOnline())
                progression.award(uuid, killer.getName(), ProfessionType.HUNTER, occurredAt, taskId, activity);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        progression.award(
                event.getEnchanter(), ProfessionType.ENCHANTER,
                new ProfessionActivity("enchant", event.getItem().getType().name(),
                        event.getExpLevelCost(), ""));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getAction() == org.bukkit.event.inventory.InventoryAction.NOTHING
                || event.getClick().isCreativeAction()) return;
        Material result = event.getRecipe().getResult().getType();
        if (!isEquipment(result)) return;
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        progression.award(
                player, ProfessionType.BLACKSMITH, ProfessionActivity.of("craft", result.name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMend(PlayerItemMendEvent event) {
        if (event.getRepairAmount() <= 0) return;
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        long now = System.currentTimeMillis();
        long previous = mendCooldowns.getOrDefault(event.getPlayer().getUniqueId(), 0L);
        if (now - previous < 2000L) return;
        mendCooldowns.put(event.getPlayer().getUniqueId(), now);
        progression.award(
                event.getPlayer(), ProfessionType.BLACKSMITH,
                ProfessionActivity.of("mend", event.getItem().getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFurnaceExtract(FurnaceExtractEvent event) {
        if (!event.getItemType().isEdible()) return;
        Player player = event.getPlayer();
        var tasks = plugin.teamTaskService();
        var progression = plugin.professionProgressionService();
        if (tasks == null || progression == null) return;
        // 跨越下一 tick 只携带行为快照，不在回调继续读取旧事件。
        int amount = Math.max(1, Math.min(64, event.getItemAmount()));
        long occurredAt = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        UUID taskId = tasks.activityTaskId(uuid, ProfessionType.CHEF);
        ProfessionActivity activity = ProfessionActivity.of("furnace", event.getItemType().name());
        SchedulerUtil.runAtEntity(player, () -> {
            if (plugin.professionProgressionService() != progression || !player.isOnline()) return;
            for (int index = 0; index < amount; index++) {
                progression.award(
                        uuid, player.getName(), ProfessionType.CHEF, occurredAt, taskId, activity);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMerchantTake(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory() instanceof MerchantInventory)) return;
        if (event.getRawSlot() != 2 || event.getCurrentItem() == null) return;
        if (event.getCurrentItem().getType().isAir()
                || event.getAction() == org.bukkit.event.inventory.InventoryAction.NOTHING
                || event.getClick().isCreativeAction()) return;
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        progression.award(
                player, ProfessionType.MERCHANT,
                ProfessionActivity.of("trade", event.getCurrentItem().getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        var taskService = plugin.teamTaskService();
        var teamService = plugin.teamService();
        var progressionService = plugin.professionProgressionService();
        // 插件异步初始化或 PlugMan 重载期间，移动事件可能早于业务服务就绪。
        if (taskService == null || teamService == null || progressionService == null) return;
        long now = System.currentTimeMillis();
        UUID playerUuid = event.getPlayer().getUniqueId();
        long previous = biomeCheckTimes.getOrDefault(playerUuid, 0L);
        if (now - previous < 1000L) return;
        biomeCheckTimes.put(playerUuid, now);
        String biome = event.getTo().getBlock().getBiome().getKey().toString();
        String oldBiome = lastBiomes.put(playerUuid, biome);
        if (biome.equals(oldBiome)) return;
        String playerName = event.getPlayer().getName();
        UUID taskId = taskService.activityTaskId(playerUuid, ProfessionType.EXPLORER);
        // 每日委托按本任务到访去重，永久“首次发现”只控制职业经验。
        ProfessionActivity activity = new ProfessionActivity("visit", biome, 0,
                event.getTo().getWorld().getEnvironment().name());
        taskService.recordProfessionActivity(playerUuid, taskId,
                ProfessionType.EXPLORER, now, 1, activity);
        teamService.discoverBiome(playerUuid, biome)
                .whenComplete((firstDiscovery, throwable) -> {
                    if (throwable != null || !Boolean.TRUE.equals(firstDiscovery)) return;
                    Player player = plugin.getServer().getPlayer(playerUuid);
                    if (player == null) return;
                    SchedulerUtil.runAtEntity(player, () -> {
                        if (plugin.professionProgressionService() != progressionService) return;
                        progressionService.award(
                                playerUuid, playerName, ProfessionType.EXPLORER, now, null);
                    });
                });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var progression = plugin.professionProgressionService();
        if (progression == null) return;
        progression.refresh(
                event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerUuid = event.getPlayer().getUniqueId();
        var progression = plugin.professionProgressionService();
        if (progression != null) progression.clear(playerUuid);
        mendCooldowns.remove(playerUuid);
        lastBiomes.remove(playerUuid);
        biomeCheckTimes.remove(playerUuid);
    }

    private boolean isMatureCrop(Block block) {
        if (INSTANT_CROPS.contains(block.getType())) return true;
        return block.getBlockData() instanceof Ageable ageable
                && ageable.getAge() >= ageable.getMaximumAge();
    }

    private boolean isEquipment(Material material) {
        String name = material.name();
        return name.endsWith("_SWORD")
                || name.endsWith("_PICKAXE")
                || name.endsWith("_AXE")
                || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE")
                || name.endsWith("_HELMET")
                || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS")
                || name.endsWith("_BOOTS");
    }
}
