package com.cloudxmc.cloudteam.anticheat;

import java.net.*;

/** 内置源码模块与宿主 PacketEvents/其他插件隔离，Bukkit 和宿主接口共用父加载器。 */
final class GrimModuleClassLoader extends URLClassLoader {
    static { registerAsParallelCapable(); }
    GrimModuleClassLoader(URL[] urls, ClassLoader parent) { super(urls, parent); }
    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null && name.startsWith("ac.grim.")) {
                try { loaded = findClass(name); } catch (ClassNotFoundException ignored) { }
            }
            if (loaded == null) loaded = super.loadClass(name, false);
            if (resolve) resolveClass(loaded);
            return loaded;
        }
    }
    @Override public URL getResource(String name) {
        URL own = findResource(name);
        return own == null ? super.getResource(name) : own;
    }
}
