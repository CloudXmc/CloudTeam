package com.cloudxmc.cloudteam.anticheat;

import com.cloudxmc.cloudteam.CloudTeamPlugin;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** 连接协议历史只能从冷启动建立；拒绝运行期间创建第二份半初始化网络引擎。 */
public final class GrimStartupGuard {
    private static final String BOOT_MARKER = "com.cloudxmc.cloudteam.grim.boot-initialized";
    private static boolean prepared;
    private static volatile boolean allowed;
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private GrimStartupGuard() { }

    /** JVM 生命周期标记仅保存字符串，不持有旧插件/类加载器；完整进程重启自然清除。 */
    public static synchronized boolean prepare() {
        if (!prepared) {
            allowed = System.getProperties().putIfAbsent(BOOT_MARKER, "true") == null;
            prepared = true;
        }
        return allowed;
    }

    public static boolean allow(CloudTeamPlugin plugin) {
        if (allowed && STARTED.compareAndSet(false, true)) return true;
        plugin.getLogger().warning(plugin.messages().plain("integration.grim.restart-required", Map.of()));
        return false;
    }
}
