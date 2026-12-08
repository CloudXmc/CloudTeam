package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerTextures;

import java.nio.file.Path;
import java.net.URI;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** 默认队标优先使用服务器皮肤；缺失时按配置进行限速的正版名称查询。 */
public final class TeamLogoRenderer {
    private static final ConcurrentHashMap<UUID, CompletableFuture<PlayerSkinStore.Skin>> PENDING = new ConcurrentHashMap<>();
    private static final AtomicLong EPOCH = new AtomicLong();
    private static volatile PlayerSkinStore store;
    private static volatile OfflineSkinResolver resolver;
    private TeamLogoRenderer() { }

    public static void initialize(Path dataFolder) {
        clearCache(); store = new PlayerSkinStore(dataFolder.resolve("skin-cache"));
    }

    public static void configure(com.cloudxmc.cloudteam.config.SkinLookupSettings settings) {
        OfflineSkinResolver previous = resolver;
        if (previous != null) previous.close();
        resolver = store == null ? null : new OfflineSkinResolver(store, settings);
    }

    /** 调用方位于查看者 Entity 上下文，自定义物品始终只生成副本。 */
    public static ItemStack create(String serialized, UUID creatorUuid) {
        if (serialized != null && !serialized.isBlank()) {
            try {
                ItemStack custom = ItemStack.deserializeBytes(Base64.getDecoder().decode(serialized));
                if (!custom.getType().isAir()) return appearanceOnly(custom);
            } catch (RuntimeException ignored) { }
        }
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        PlayerSkinStore current = store;
        if (current != null) applyTexture(head, creatorUuid, current.cached(creatorUuid));
        return head;
    }

    /** 保留完整原生组件及自定义物品标识；只替换菜单文字并隐藏物品属性提示。 */
    static ItemStack appearanceOnly(ItemStack source) {
        // CraftEngine等资源包可能同时依赖PDC、损伤和非ItemMeta组件，不能只靠材质重建。
        var icon = source.clone();
        icon.setAmount(1);
        var display = icon.getItemMeta();
        if (display == null) return icon;
        display.displayName(null);
        display.lore(null);
        display.setEnchantmentGlintOverride(false);
        display.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_STORED_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_DYE, ItemFlag.HIDE_ARMOR_TRIM);
        icon.setItemMeta(display);
        return icon;
    }

    public static void requestDefaultSkin(Player viewer, Inventory inventory, int slot, UUID ownerUuid, String ownerName) {
        PlayerSkinStore current = store;
        if (current == null) return;
        long epoch = EPOCH.get();
        ItemStack expected = inventory.getItem(slot);
        if (expected == null) return;
        ItemStack expectedCopy = expected.clone();
        CompletableFuture<PlayerSkinStore.Skin> future;
        synchronized (PENDING) {
            if (current.contains(ownerUuid)) future = CompletableFuture.completedFuture(current.cached(ownerUuid));
            else {
                future = PENDING.get(ownerUuid);
                if (future == null) {
                    if (PENDING.size() >= 128) return;
                    future = SchedulerUtil.supplyAsync(() -> {
                        try { return current.load(ownerUuid); }
                        catch (Exception error) { current.remember(ownerUuid, null); return null; }
                    }).orTimeout(15, TimeUnit.SECONDS);
                    PENDING.put(ownerUuid, future);
                    var request = future;
                    future.whenComplete((v, e) -> PENDING.remove(ownerUuid, request));
                }
            }
        }
        // 所有查看者都订阅同一次磁盘读取，不能只刷新首个菜单。
        OfflineSkinResolver lookup = resolver;
        future.thenCompose(skin -> skin != null || lookup == null || epoch != EPOCH.get()
                ? CompletableFuture.completedFuture(skin) : lookup.resolve(ownerUuid, ownerName)).thenAccept(skin -> {
            if (skin == null || epoch != EPOCH.get()) return;
            SchedulerUtil.runAtEntity(viewer, () -> {
                if (epoch != EPOCH.get() || !viewer.isOnline()
                        || viewer.getOpenInventory().getTopInventory() != inventory) return;
                ItemStack item = inventory.getItem(slot);
                if (item == null || !item.equals(expectedCopy)) return;
                applyTexture(item, ownerUuid, skin); inventory.setItem(slot, item);
            });
        }).exceptionally(error -> null);
    }

    /** 必须从玩家所属 Entity 上下文采集，空纹理不覆盖以前的有效皮肤。 */
    public static void cacheOnlineProfile(Player player) {
        PlayerSkinStore current = store;
        if (current == null) return;
        var textures = player.getPlayerProfile().getTextures();
        if (textures.getSkin() == null) return;
        UUID id = player.getUniqueId();
        var snapshot = new PlayerSkinStore.Skin(textures.getSkin().toExternalForm(), textures.getSkinModel() == PlayerTextures.SkinModel.SLIM);
        current.remember(id, snapshot);
        SchedulerUtil.runAsync(() -> {
            try { current.save(id); }
            catch (Exception error) { java.util.logging.Logger.getLogger("CloudTeam").warning("玩家皮肤缓存保存失败：" + id); }
        });
    }

    private static void applyTexture(ItemStack item, UUID id, PlayerSkinStore.Skin skin) {
        if (skin == null || !(item.getItemMeta() instanceof SkullMeta meta)) return;
        try {
            var profile = Bukkit.createPlayerProfile(id);
            var textures = profile.getTextures();
            textures.setSkin(URI.create(skin.url()).toURL(), skin.slim() ? PlayerTextures.SkinModel.SLIM : PlayerTextures.SkinModel.CLASSIC);
            profile.setTextures(textures); meta.setOwnerProfile(profile); item.setItemMeta(meta);
        } catch (Exception ignored) { }
    }

    /** 菜单重建废弃旧回调；磁盘快照和有界内存缓存仍可复用。 */
    public static void clearCache() { synchronized (PENDING) { EPOCH.incrementAndGet(); PENDING.clear(); } }
    public static void close() {
        clearCache();
        OfflineSkinResolver previous = resolver;
        resolver = null; if (previous != null) previous.close(); store = null;
    }
}
