package com.cloudxmc.cloudteam.gui;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

/** 仅保存不可变纹理快照。磁盘方法只允许异步调用，不持有 Bukkit 对象。 */
public final class PlayerSkinStore {
    public record Skin(String url, boolean slim) { }
    private record Cached(Skin skin, long expiresAt, boolean suppressRemote) { }
    private final Path directory;
    private final Map<UUID, Cached> cache = new LinkedHashMap<>(32, .75f, true);
    private final Object diskLock = new Object();
    private static final int CACHE_LIMIT = 256;

    public PlayerSkinStore(Path directory) { this.directory = directory; }

    public synchronized boolean contains(UUID id) {
        Cached value = cache.get(id);
        if (value != null && value.expiresAt > System.currentTimeMillis()) return true;
        cache.remove(id); return false;
    }

    public synchronized Skin cached(UUID id) {
        return contains(id) ? cache.get(id).skin : null;
    }

    public synchronized void remember(UUID id, Skin skin) {
        // 有效皮肤保留到内存淘汰，未找到的文件只负缓存一分钟。
        cache.put(id, new Cached(skin, skin == null ? System.currentTimeMillis() + 60_000 : Long.MAX_VALUE, false));
        while (cache.size() > CACHE_LIMIT) cache.remove(cache.keySet().iterator().next());
    }

    public synchronized void suppressLookup(UUID id, long until) {
        cache.put(id, new Cached(null, until, true));
        while (cache.size() > CACHE_LIMIT) cache.remove(cache.keySet().iterator().next());
    }

    public synchronized boolean mayLookup(UUID id) {
        return !contains(id) || !cache.get(id).suppressRemote;
    }

    public Skin load(UUID id) throws IOException {
        synchronized (diskLock) {
            if (contains(id)) return cached(id);
            Path file = directory.resolve(id + ".properties");
            Skin skin = null;
            long retryAfter = 0;
            if (Files.isRegularFile(file)) {
                Properties data = new Properties();
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { data.load(reader); }
                String url = data.getProperty("skin-url", "");
                try { retryAfter = Long.parseLong(data.getProperty("retry-after", "0")); }
                catch (NumberFormatException ignored) { }
                if (url.startsWith("https://") || url.startsWith("http://"))
                    skin = new Skin(url, Boolean.parseBoolean(data.getProperty("slim", "false")));
            }
            synchronized (this) {
                // 磁盘读取期间玩家可能上线并提交更新，旧文件不能覆盖新皮肤。
                if (!contains(id)) {
                    if (skin == null && retryAfter > System.currentTimeMillis()) suppressLookup(id, retryAfter);
                    else remember(id, skin);
                }
                return cached(id);
            }
        }
    }

    public void save(UUID id) throws IOException {
        synchronized (diskLock) {
            Cached entry;
            synchronized (this) { entry = contains(id) ? cache.get(id) : null; }
            if (entry == null || entry.skin == null && !entry.suppressRemote) return;
            Skin skin = entry.skin;
            Files.createDirectories(directory);
            Path file = directory.resolve(id + ".properties");
            Path temporary = directory.resolve(id + ".tmp");
            Properties data = new Properties();
            if (skin != null) {
                data.setProperty("skin-url", skin.url()); data.setProperty("slim", Boolean.toString(skin.slim()));
            } else data.setProperty("retry-after", Long.toString(entry.expiresAt));
            try {
                try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                    data.store(writer, "CloudTeam skin snapshot - captured from the server profile");
                }
                try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temporary); }
        }
    }
}
