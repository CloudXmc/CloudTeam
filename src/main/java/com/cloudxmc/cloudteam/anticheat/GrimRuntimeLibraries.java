package com.cloudxmc.cloudteam.anticheat;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
import java.util.jar.*;

/** 在异步准备阶段校验官方发行包，只提取第三方依赖；上游引擎字节码不参与执行。 */
public final class GrimRuntimeLibraries {
    public static final String VERSION = "2.3.74";
    private static final String URL = "https://cdn.modrinth.com/data/LJNGWSvH/versions/baDrVvfo/grimac-bukkit-2.3.74.jar";
    private static final String SHA512 = "3ac8793dccccc05b6ed671cdaea0fdc3309240ceb9fd6d6dee1c35a6aa8ea58be95e0e929278e56a604a6ce3dd1db4ac882510d473b09a91e9635fdb934b424a";
    private GrimRuntimeLibraries() { }

    public static Path prepare(Path directory, java.util.function.BooleanSupplier cancelled) throws Exception {
        if (cancelled.getAsBoolean()) throw new IOException("Grim startup cancelled");
        Files.createDirectories(directory);
        Path original = directory.resolve("grimac-libraries-source-" + VERSION + ".jar");
        if (!valid(original)) {
            Path temporary = directory.resolve("grim-download.part");
            try {
                var connection = (HttpURLConnection) URI.create(URL).toURL().openConnection();
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(30_000);
                connection.setRequestProperty("User-Agent", "CloudTeam/embedded-grim");
                try (InputStream input = connection.getInputStream(); OutputStream output = Files.newOutputStream(temporary)) {
                    byte[] buffer = new byte[65536]; int count, total = 0;
                    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
                    while ((count = input.read(buffer)) >= 0) {
                        if (cancelled.getAsBoolean() || System.nanoTime() > deadline || (total += count) > 32 * 1024 * 1024)
                            throw new IOException("Grim download cancelled or exceeded limit");
                        output.write(buffer, 0, count);
                    }
                } finally { connection.disconnect(); }
                if (!valid(temporary)) throw new IOException("Grim library SHA-512 mismatch");
                Files.move(temporary, original, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
        }
        Path result = directory.resolve("grim-runtime-libraries-" + VERSION + ".jar");
        Path temporary = directory.resolve("grim-libraries.part");
        // 每次由已校验的源重新生成，不执行缓存中未经校验的 class。
        try (JarFile source = new JarFile(original.toFile());
             JarOutputStream output = new JarOutputStream(Files.newOutputStream(temporary))) {
            var entries = source.entries();
            while (entries.hasMoreElements()) {
                if (cancelled.getAsBoolean()) throw new IOException("Grim preparation cancelled");
                var entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !dependencyEntry(name)) continue;
                byte[] data;
                try (var input = source.getInputStream(entry)) { data = input.readAllBytes(); }
                // 上游 relocation 名含连字符，Java 源使用相同长度的下划线名称。
                replaceNamespace(data);
                output.putNextEntry(new JarEntry(name.replace("discord-webhooks", "discord_webhooks")));
                output.write(data); output.closeEntry();
            }
        } catch (Exception error) { Files.deleteIfExists(temporary); throw error; }
        Files.move(temporary, result, StandardCopyOption.REPLACE_EXISTING);
        return result;
    }

    public static boolean dependencyEntry(String name) {
        if (name.startsWith("META-INF/maven/") || name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA")) return false;
        boolean allowed = name.startsWith("ac/grim/grimac/shaded/") || name.startsWith("ac/grim/grimac/api/")
                || name.startsWith("ac/grim/grimac/internal/") || !name.startsWith("ac/grim/");
        return allowed && (name.endsWith(".class") || name.startsWith("assets/") || name.startsWith("META-INF/services/") || name.startsWith("META-INF/native/"));
    }

    private static boolean valid(Path path) throws Exception {
        if (!Files.isRegularFile(path)) return false;
        MessageDigest digest = MessageDigest.getInstance("SHA-512");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[65536]; int count;
            while ((count = input.read(buffer)) >= 0) digest.update(buffer, 0, count);
        }
        return SHA512.equals(HexFormat.of().formatHex(digest.digest()));
    }

    private static void replaceNamespace(byte[] bytes) {
        byte[] old = "discord-webhooks".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (int i = 0; i <= bytes.length - old.length; i++) {
            boolean match = true;
            for (int j = 0; j < old.length; j++) if (bytes[i + j] != old[j]) { match = false; break; }
            if (match) bytes[i + 7] = '_';
        }
    }
}
