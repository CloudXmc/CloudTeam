package com.cloudxmc.cloudteam.listener;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import com.cloudxmc.cloudteam.competition.CompetitionService;
import com.cloudxmc.cloudteam.competition.CompetitionExitBed;
import com.cloudxmc.cloudteam.competition.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.Location;

/** 比赛隔离入口；不从异步聊天线程读取背包或权限。 */
public final class CompetitionListener implements Listener {
    private final CloudTeamPlugin plugin;
    private final CompetitionEntryGuard entryGuard;
    public CompetitionListener(CloudTeamPlugin plugin, CompetitionEntryGuard entryGuard) {
        this.plugin = plugin;
        this.entryGuard = entryGuard;
    }
    private CompetitionService service() { return plugin.competitionService(); }
    private boolean restricted(Player p) { return service() != null && service().restricted(p.getUniqueId()); }
    private boolean inside(Location l) { return l != null && service() != null && service().arenas().arena() != null && service().arenas().arena().contains(l); }
    private boolean editing(Player p) { return service() != null
            && com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(p)
            && service().arenas().editing(p.getUniqueId()); }
    private boolean blocksKeyPoint(Player player, Location target) {
        if (!restricted(player) || !service().bedwars().protectedBuild(target)) return false;
        service().tell(player, "bedwars.protected-build");
        return true;
    }
    private boolean aboveBuildHeight(Player player, Location target) {
        if (!restricted(player) || service().arenas().arena() == null) return false;
        int maximum = Math.min(service().arenas().arena().buildMaxY(), service().arenas().arena().boundary().maxY());
        if (target.getBlockY() <= maximum) return false;
        service().tell(player, "build-too-high", java.util.Map.of("y", String.valueOf(maximum)));
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST) public void chat(AsyncPlayerChatEvent event) {
        if (service() != null && service().consumeChat(event.getPlayer().getUniqueId(), event.getMessage())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void command(PlayerCommandPreprocessEvent event) {
        // 只拦截仍在本局名单中的玩家；重载留下的恢复记录不能封锁普通指令。
        if (service() != null && service().participant(event.getPlayer().getUniqueId())) {
            event.setCancelled(true); service().tell(event.getPlayer(), "commands-blocked");
            return;
        }
        // 即使是圈内的非参赛管理员，也不能通过死亡回传指令进入或离开场地。
        // 当前事件在玩家 Entity 上，仅读取该玩家的位置与命令注册元数据。
        if (inside(event.getPlayer().getLocation())) {
            String root = event.getMessage().strip().split("\\s+", 2)[0].replaceFirst("^/+", "");
            var command = plugin.getServer().getPluginCommand(root);
            if (DeathReturnCommands.blocked(event.getMessage(), command == null ? null : command.getName(),
                    service().settings().deathReturnCommands())) {
                event.setCancelled(true); service().tell(event.getPlayer(), "death-return-blocked");
            }
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void open(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !restricted(player)) return;
        if(event.getInventory().getHolder() instanceof BedWarsShopHolder holder && service().bedwars().shop().allowed(player,holder))return;
        // 玩家只能在正式对战时打开赛场内原版容器；无世界位置的自定义菜单全部拦截。
        if (!service().fighting(player.getUniqueId()) || !inside(event.getInventory().getLocation())
                || event.getInventory().getHolder() instanceof org.bukkit.entity.Entity) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void click(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player p && restricted(p)) {
            boolean exitBedTouched = CompetitionExitBed.is(event.getCurrentItem(), service().players().exitBedMarker())
                    || CompetitionExitBed.is(event.getCursor(), service().players().exitBedMarker())
                    || (event.getSlotType() == InventoryType.SlotType.QUICKBAR && event.getSlot() == 8);
            if (!service().fighting(p.getUniqueId())
                    || exitBedTouched || event.getHotbarButton() == 8
                    || event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() == 8) event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void drag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !restricted(player)) return;
        boolean movesExitBed = CompetitionExitBed.is(event.getOldCursor(), service().players().exitBedMarker())
                || event.getRawSlots().stream().anyMatch(raw -> event.getView().getInventory(raw) == player.getInventory()
                && event.getView().convertSlot(raw) == 8);
        if (!service().fighting(player.getUniqueId()) || movesExitBed) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void move(PlayerMoveEvent event) {
        if (service() == null || event.getTo() == null) return;
        var player = event.getPlayer(); var id = player.getUniqueId();
        // 重载/死亡恢复期间由 CompetitionPlayers 独占传送控制，避免入口保护回退恢复传送。
        if (service().players().restoring(id)
                || service().players().pending(id) && !service().participant(id)) return;
        if (service().players().allowedTeleport(id, event.getTo())) return;
        if (inside(event.getTo()) && !service().authorized(id)
                && !com.cloudxmc.cloudteam.util.PermissionUtil.isAdmin(player)) {
            event.setCancelled(true); event.setTo(event.getFrom());
            if (!restricted(player)) entryGuard.warnBlocked(player);
            return;
        }
        if (!restricted(player)) return;
        var stun = service().bedwars().stunned(id);
        if (stun != null && event.hasChangedPosition()) {
            var anchor = stun.point().location();
            anchor.setYaw(event.getTo().getYaw()); anchor.setPitch(event.getTo().getPitch());
            event.setTo(anchor);
            return;
        }
        var arena = service().arenas().arena();
        if (arena == null) { event.setCancelled(true); event.setTo(event.getFrom()); return; }
        if (service().fighting(id) && event.getTo().getY() <= arena.voidY()) {
            event.setCancelled(true); event.setTo(event.getFrom()); service().die(id, true); return;
        }
        if (service().fighting(id) && !arena.combatContains(event.getTo())) {
            event.setCancelled(true); event.setTo(event.getFrom()); return;
        }
        if (service().fighting(id) && arena.combatContains(event.getTo())) return;
        if (!inside(event.getTo()) || (service().phase() != CompetitionService.Phase.RUNNING
                && event.hasChangedPosition() && !service().participant(id))) {
            event.setCancelled(true); event.setTo(event.getFrom());
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void stunVelocity(PlayerVelocityEvent event) {
        if (service() != null && service().bedwars().stunned(event.getPlayer().getUniqueId()) != null)
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void villagerTrade(PlayerInteractEntityEvent event) {
        var competition = service();
        Player player = event.getPlayer();
        Entity target = event.getRightClicked();
        if (competition == null || !restricted(player) || !(target instanceof org.bukkit.inventory.Merchant)
                || competition.bedwars().npcs().shop(target.getUniqueId()) != null) return;
        event.setCancelled(true);
        if (event.getHand() == org.bukkit.inventory.EquipmentSlot.HAND)
            competition.tell(player, "bedwars.villager-blocked");
    }

    @EventHandler(priority = EventPriority.HIGHEST) public void damage(EntityDamageEvent event) {
        if(BedWarsNpcs.marked(event.getEntity())){event.setCancelled(true);return;}
        var competition = service();
        if (!(event.getEntity() instanceof Player victim) || competition == null || event.isCancelled()) return;
        Player attacker = event instanceof EntityDamageByEntityEvent byEntity
                ? damagePlayer(byEntity.getDamager(), event.getDamageSource())
                : damagePlayer(event.getDamageSource());
        var victimId = victim.getUniqueId();
        var attackerId = attacker == null ? null : attacker.getUniqueId();
        boolean victimRestricted = competition.restricted(victimId);
        if (attackerId != null && (victimRestricted || competition.restricted(attackerId))
                && (!competition.fighting(attackerId) || !competition.fighting(victimId)
                || competition.sameSide(attackerId, victimId))) {
            event.setCancelled(true);
            return;
        }
        if (!victimRestricted) return;
        if (!competition.fighting(victimId) || competition.bedwars().protectedNow(victimId)) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() > 0 && attackerId != null) competition.bedwars().attacked(attackerId);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void attackFeedback(EntityDamageByEntityEvent event) {
        var competition = service();
        if (competition == null || !(event.getEntity() instanceof Player victim)
                || event.getFinalDamage() <= 0 || !competition.fighting(victim.getUniqueId())) return;
        Player attacker = damagePlayer(event.getDamager(), event.getDamageSource());
        if (attacker == null || !competition.fighting(attacker.getUniqueId())
                || competition.sameSide(attacker.getUniqueId(), victim.getUniqueId())) return;
        competition.rememberDamage(victim.getUniqueId(), attacker.getUniqueId());
        competition.bedwars().attacked(attacker.getUniqueId());
        var location = victim.getLocation().add(0, 1, 0);
        location.getWorld().spawnParticle(org.bukkit.Particle.DAMAGE_INDICATOR,
                location, 5, 0.22, 0.35, 0.22, 0.05);
        com.cloudxmc.cloudteam.scheduler.SchedulerUtil.runAtEntity(victim, () -> {
            if (victim.isOnline() && competition.matchId() != null
                    && competition.fighting(victim.getUniqueId()))
                victim.playSound(victim.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_HURT, 0.4f, 1.0f);
        });
        var match = competition.matchId();
        com.cloudxmc.cloudteam.scheduler.SchedulerUtil.runAtEntity(attacker, () -> {
            if (attacker.isOnline() && match != null && match.equals(competition.matchId())
                    && competition.fighting(attacker.getUniqueId())) attacker.playSound(attacker.getLocation(),
                    org.bukkit.Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.45f, 1.15f);
        });
    }

    private static Player damagePlayer(org.bukkit.damage.DamageSource source) {
        if (source.getCausingEntity() instanceof Player player) return player;
        if (source.getCausingEntity() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    /** 从直接攻击实体或投射物的 shooter 解析真实玩家，避免圈外投射物绕过比赛伤害隔离。 */
    private static Player damagePlayer(Entity damager, org.bukkit.damage.DamageSource source) {
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        if (damager instanceof Player player) return player;
        if (source.getCausingEntity() instanceof Projectile projectile && projectile.getShooter() instanceof Player player)
            return player;
        return damagePlayer(source);
    }

    /** 圈外发射的投射物不能进入赛场 XZ 投影；参赛者自己的合法投射物保留。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void projectileHit(ProjectileHitEvent event) {
        var competition = service();
        var arena = competition == null ? null : competition.arenas().arena();
        if (competition == null || arena == null || !competition.occupied()) return;
        var projectile = event.getEntity();
        if (CompetitionCelebrationFireworkGuard.marked(projectile)) return;
        // 只读取投射物自身位置；ProjectileHitEvent 可能运行在投射物所属区域，
        // 不跨区域读取命中实体的位置，符合 Folia 实体所有权规则。
        boolean entersArena = arena.containsXZ(projectile.getLocation());
        if (!entersArena) return;
        if (projectile.getShooter() instanceof Player shooter && competition.fighting(shooter.getUniqueId())) return;
        projectile.remove();
    }

    /** 火焰弹使用明确的爆炸半径；不点燃方块，但保留视觉和击退/伤害效果。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fireballPrime(ExplosionPrimeEvent event) {
        if (!(event.getEntity() instanceof Fireball fireball)) return;
        var competition = service();
        var round = competition == null ? null : competition.bedwars().round();
        if (competition == null || round == null || !round.open() || competition.phase() != CompetitionService.Phase.RUNNING
                || !BedWarsUtilities.ours(fireball, round.id())) return;
        event.setRadius(2.0f);
        event.setFire(false);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void hunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player p && restricted(p) && !service().fighting(p.getUniqueId())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void itemSpawn(ItemSpawnEvent event) {
        if (inside(event.getLocation())) {
            var round=service().bedwars().round();
            if(round==null||!round.open()||!BedWarsItems.drop(event.getEntity(),round.id()))event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void creature(CreatureSpawnEvent event) {
        if (inside(event.getLocation())&&!BedWarsNpcs.marked(event.getEntity())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void entityPlace(EntityPlaceEvent event) {
        if (inside(event.getEntity().getLocation()) || (event.getPlayer() != null && restricted(event.getPlayer()))) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void bucket(PlayerBucketEmptyEvent event) {
        if (restricted(event.getPlayer()) && service().arenas().arena() != null
                && !service().arenas().arena().resetContains(event.getBlock().getLocation())) { event.setCancelled(true); return; }
        if (aboveBuildHeight(event.getPlayer(), event.getBlock().getLocation())
                || blocksKeyPoint(event.getPlayer(), event.getBlock().getLocation())) { event.setCancelled(true); return; }
        if (restricted(event.getPlayer()) && (!service().fighting(event.getPlayer().getUniqueId())
                || !inside(event.getBlock().getLocation()))) event.setCancelled(true);
        if (inside(event.getBlock().getLocation()) && !service().mayBuild(event.getPlayer().getUniqueId()) && !editing(event.getPlayer())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void hopper(InventoryMoveItemEvent event) {
        if (inside(event.getSource().getLocation()) || inside(event.getDestination().getLocation())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void bucketFill(PlayerBucketFillEvent event) {
        var arena = service() == null ? null : service().arenas().arena();
        if (restricted(event.getPlayer()) && (arena == null || !service().fighting(event.getPlayer().getUniqueId())
                || blocksKeyPoint(event.getPlayer(), event.getBlock().getLocation())
                || !arena.resetContains(event.getBlock().getLocation()))) event.setCancelled(true);
        if (inside(event.getBlock().getLocation()) && !service().mayBuild(event.getPlayer().getUniqueId()) && !editing(event.getPlayer())) event.setCancelled(true);
    }
    // 防止随机物资引发的火焰改动越过小圈，留下未备份的大圈损坏。
    @EventHandler(priority = EventPriority.HIGHEST) public void ignite(BlockIgniteEvent event) { if (inside(event.getBlock().getLocation())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.HIGHEST) public void burn(BlockBurnEvent event) { if (inside(event.getBlock().getLocation())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.HIGHEST) public void spread(BlockSpreadEvent event) {
        if (inside(event.getBlock().getLocation()) || inside(event.getSource().getLocation())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void death(PlayerDeathEvent event) {
        if (!restricted(event.getEntity())) return;
        event.getDrops().clear(); event.setDroppedExp(0); event.setKeepInventory(true); event.setKeepLevel(true);
        event.deathMessage(null);
        Player killer = damagePlayer(event.getDamageSource());
        service().die(event.getEntity().getUniqueId(),
                event.getDamageSource().getDamageType() == org.bukkit.damage.DamageType.OUT_OF_WORLD,
                killer == null ? null : killer.getUniqueId());
        service().players().afterDeath(event.getEntity());
    }
    @EventHandler public void join(PlayerJoinEvent event) { if (service() != null) service().joined(event.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent event) { if (service() != null) service().quit(event.getPlayer()); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void drop(PlayerDropItemEvent event) {
        var player = event.getPlayer();
        if (!restricted(player)) return;
        var item = event.getItemDrop();
        var stack = item.getItemStack();
        var round = service().bedwars().round();
        if (round == null || !round.open() || !service().fighting(player.getUniqueId())
                || !inside(item.getLocation()) || !BedWarsItems.currency(stack, stack.getType(), round.id())) {
            event.setCancelled(true);
            return;
        }
        // 原版随后才把实体加入世界；保留原版扣物与取消回滚流程。
        BedWarsItems.markDrop(item, round.id());
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void pickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && (restricted(p) || inside(event.getItem().getLocation()))) {
            var round=service().bedwars().round();
            if(round==null||!round.open()||!inside(event.getItem().getLocation())||!service().fighting(p.getUniqueId())||!BedWarsItems.drop(event.getItem(),round.id())) event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void interact(PlayerInteractEvent event) {
        var p = event.getPlayer();
        if (service() != null && restricted(p)
                && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)
                && CompetitionExitBed.is(event.getItem(), service().players().exitBedMarker())) {
            event.setCancelled(true);
            service().leaveByBed(p);
            return;
        }
        var arena = service() == null ? null : service().arenas().arena();
        if (restricted(p) && event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && event.getClickedBlock().getBlockData() instanceof org.bukkit.block.data.type.Bed) event.setCancelled(true);
        if (restricted(p) && event.getClickedBlock() != null && (arena == null || !arena.resetContains(event.getClickedBlock().getLocation()))) {
            event.setCancelled(true); return;
        }
        if (restricted(p) && !service().fighting(p.getUniqueId())) { event.setCancelled(true); return; }
        if (event.getClickedBlock() != null && inside(event.getClickedBlock().getLocation())
                && !service().mayBuild(p.getUniqueId()) && !editing(p)) event.setCancelled(true);
        if (restricted(p) && event.getItem() != null && event.getItem().getType().name().contains("ENDER_CHEST")) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void interactEntity(PlayerInteractEntityEvent event) {
        if (restricted(event.getPlayer()) || inside(event.getRightClicked().getLocation())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void place(BlockPlaceEvent event) {
        var arena = service() == null ? null : service().arenas().arena();
        if (restricted(event.getPlayer()) && (arena == null
                || !arena.resetContains(event.getBlockPlaced().getLocation()))) { event.setCancelled(true); return; }
        if (aboveBuildHeight(event.getPlayer(), event.getBlockPlaced().getLocation())
                || blocksKeyPoint(event.getPlayer(), event.getBlockPlaced().getLocation())) { event.setCancelled(true); return; }
        if (event instanceof BlockMultiPlaceEvent multiple && multiple.getReplacedBlockStates().stream().anyMatch(block ->
                aboveBuildHeight(event.getPlayer(), block.getLocation()) || blocksKeyPoint(event.getPlayer(), block.getLocation()) || (restricted(event.getPlayer())
                && (arena == null || !arena.resetContains(block.getLocation()))))) { event.setCancelled(true); return; }
        if (restricted(event.getPlayer()) && !inside(event.getBlock().getLocation())) { event.setCancelled(true); return; }
        if (inside(event.getBlock().getLocation()) && !service().mayBuild(event.getPlayer().getUniqueId()) && !editing(event.getPlayer())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void blockBreak(BlockBreakEvent event) {
        if (restricted(event.getPlayer()) && service().arenas().arena() != null
                && !service().arenas().arena().resetContains(event.getBlock().getLocation())) { event.setCancelled(true); return; }
        if (restricted(event.getPlayer()) && !inside(event.getBlock().getLocation())) { event.setCancelled(true); return; }
        if (inside(event.getBlock().getLocation())) {
            if (!service().mayBuild(event.getPlayer().getUniqueId()) && !editing(event.getPlayer())) event.setCancelled(true);
            else {
                event.setDropItems(false); event.setExpToDrop(0);
                if(restricted(event.getPlayer())&&!service().bedwars().breakBlock(event.getPlayer(),event.getBlock()))event.setCancelled(true);
            }
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void explode(EntityExplodeEvent event) {
        if (inside(event.getLocation())) {
            var r=service().bedwars().round();
            if(r==null||!r.open()||service().phase()!=CompetitionService.Phase.RUNNING||!BedWarsUtilities.ours(event.getEntity(),r.id())){event.setCancelled(true);return;}
            event.setYield(0);
            event.blockList().removeIf(block->!service().arenas().arena().resetContains(block.getLocation())
                    ||block.getType()==org.bukkit.Material.GLASS||block.getType()==org.bukkit.Material.OBSIDIAN||!service().bedwars().placed(block,false));return;
        }
        event.blockList().removeIf(block -> inside(block.getLocation()));
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void blockExplode(BlockExplodeEvent event) {
        if (inside(event.getBlock().getLocation())) { event.setCancelled(true); return; }
        event.blockList().removeIf(block -> inside(block.getLocation()));
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void flow(BlockFromToEvent event) {
        if (inside(event.getBlock().getLocation()) || inside(event.getToBlock().getLocation())) {
            var arena = service().arenas().arena();
            if (service().phase() != CompetitionService.Phase.RUNNING
                    || !arena.resetContains(event.getBlock().getLocation()) || !arena.resetContains(event.getToBlock().getLocation())
                    || service().bedwars().protectedBuild(event.getToBlock().getLocation())) event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void changeBlock(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof FallingBlock && inside(event.getBlock().getLocation())
                && service().bedwars().protectedBuild(event.getBlock().getLocation())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void piston(BlockPistonExtendEvent event) {
        if (inside(event.getBlock().getLocation()) || blocksAtPistonPath(event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void pistonBack(BlockPistonRetractEvent event) {
        if (inside(event.getBlock().getLocation()) || blocksAtPistonPath(event.getBlocks(), event.getDirection().getOppositeFace())) event.setCancelled(true);
    }
    private boolean blocksAtPistonPath(java.util.List<org.bukkit.block.Block> blocks, org.bukkit.block.BlockFace direction) {
        return blocks.stream().anyMatch(block -> inside(block.getLocation())
                || inside(block.getRelative(direction).getLocation())
                || (service() != null && service().bedwars().protectedBuild(block.getRelative(direction).getLocation())));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)public void trackPlacement(BlockPlaceEvent event){
        if(service()!=null&&service().mayBuild(event.getPlayer().getUniqueId())) {
            if (event instanceof BlockMultiPlaceEvent multiple)
                multiple.getReplacedBlockStates().forEach(state -> service().bedwars().placed(state.getBlock()));
            else service().bedwars().placed(event.getBlockPlaced());
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)public void trackBreak(BlockBreakEvent event){
        if (service() != null && service().mayBuild(event.getPlayer().getUniqueId()))
            service().bedwars().confirmBreak(event.getPlayer(), event.getBlock());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)public void trackExplosion(EntityExplodeEvent event){
        if (service()!=null) event.blockList().forEach(block -> service().bedwars().placed(block,true));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)public void craft(CraftItemEvent event){if(event.getWhoClicked() instanceof Player p&&restricted(p))event.setCancelled(true);}
}
