package com.vaultflow.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 本地启动便捷加载 .env.local / .env 到系统属性，供 application.yml 的 ${VAR:default} 读取。
 * 显式环境变量或 JVM -D 参数优先；仅读取启动目录及向上 4 层内最近的配置文件，不打印任何凭据值。
 */
public final class EnvFileLoader {

    private static final Logger log = LoggerFactory.getLogger(EnvFileLoader.class);
    private static final List<String> FILES = List.of(".env.local", ".env");

    private EnvFileLoader() {}

    public static void load() {
        Path dir = Path.of("").toAbsolutePath().normalize();
        for (int up = 0; up <= 4; up++) {
            for (String name : FILES) {
                Path file = dir.resolve(name);
                if (Files.isRegularFile(file)) {
                    loadFile(file);
                    return;
                }
            }
            dir = dir.getParent();
            if (dir == null) break;
        }
    }

    private static void loadFile(Path file) {
        int count = 0;
        try {
            for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                if (!key.matches("[A-Za-z_][A-Za-z0-9_]*")) continue;
                String value = line.substring(eq + 1).trim();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                if (value.isEmpty()) continue;
                String env = System.getenv(key);
                if (env != null && !env.isBlank()) continue;
                String prop = System.getProperty(key);
                if (prop != null && !prop.isBlank()) continue;
                System.setProperty(key, value);
                count++;
            }
            log.info("[env] 已加载本地配置 {}（{} 项，显式环境变量优先）", file.toAbsolutePath(), count);
        } catch (IOException e) {
            log.warn("[env] 读取本地配置失败 {}: {}", file, e.getMessage());
        }
    }
}
