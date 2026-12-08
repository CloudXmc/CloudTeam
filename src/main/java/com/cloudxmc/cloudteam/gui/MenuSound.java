package com.cloudxmc.cloudteam.gui;

import net.kyori.adventure.sound.Sound;
import org.bukkit.entity.Player;

/**
 * 单个可配置菜单音效。
 *
 * <p>配置格式为 {@code 音效名:音量:音调}，后两项可以省略。</p>
 */
public record MenuSound(
        org.bukkit.Sound sound,
        float volume,
        float pitch
) {

    public static MenuSound parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split(":", 3);
        String requested = parts[0].trim();
        org.bukkit.Sound sound = resolveSound(requested);
        if (sound == null) return null;
        float volume = parts.length > 1 ? number(parts[1], 0.6F, 0.0F, 2.0F) : 0.6F;
        float pitch = parts.length > 2 ? number(parts[2], 1.0F, 0.5F, 2.0F) : 1.0F;
        return new MenuSound(sound, volume, pitch);
    }

    private static org.bukkit.Sound resolveSound(String requested) {
        org.bukkit.NamespacedKey key = org.bukkit.NamespacedKey.fromString(
                requested.toLowerCase(java.util.Locale.ROOT));
        if (key != null) {
            org.bukkit.Sound byKey = org.bukkit.Registry.SOUNDS.get(key);
            if (byKey != null) return byKey;
        }
        try {
            java.lang.reflect.Field field = org.bukkit.Sound.class.getField(
                    requested.toUpperCase(java.util.Locale.ROOT));
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && field.getType() == org.bukkit.Sound.class) {
                return (org.bukkit.Sound) field.get(null);
            }
        } catch (ReflectiveOperationException ignored) {
            // 未知音效由调用方回退到默认音效。
        }
        return null;
    }

    public void play(Player player) {
        if (player == null || sound == null || !player.isOnline()) return;
        player.playSound(Sound.sound(sound, Sound.Source.MASTER, volume, pitch));
    }

    private static float number(String raw, float fallback, float min, float max) {
        try {
            return Math.clamp(Float.parseFloat(raw.trim()), min, max);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }
}
