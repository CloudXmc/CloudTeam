package com.cloudxmc.cloudteam.storage;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Driver;
import java.time.Duration;

public final class RuntimeLibraryLoader {

    private RuntimeLibraryLoader() {
    }

    public static Driver loadJdbcDriver(
            Path jarPath,
            String downloadUrl,
            String driverClassName,
            ClassLoader parent
    ) throws Exception {
        if (!Files.exists(jarPath)) {
            download(downloadUrl, jarPath);
        }
        URLClassLoader loader = new URLClassLoader(
                new URL[]{jarPath.toUri().toURL()}, parent);
        Class<?> driverClass = Class.forName(driverClassName, true, loader);
        return (Driver) driverClass.getDeclaredConstructor().newInstance();
    }

    private static void download(String url, Path target) throws IOException, InterruptedException {
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling(target.getFileName() + ".download");
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<Path> response = client.send(
                request, HttpResponse.BodyHandlers.ofFile(temporary));
        if (response.statusCode() != 200) {
            Files.deleteIfExists(temporary);
            throw new IOException("下载 JDBC 驱动失败，HTTP " + response.statusCode());
        }
        try {
            Files.move(temporary, target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
