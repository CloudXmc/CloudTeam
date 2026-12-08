package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.scheduler.SchedulerUtil;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

enum CompetitionSounds {
    PREPARE(Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 1.05f),
    PREPARATION_COUNTDOWN(Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.0f),
    START(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.55f, 1.25f),
    BED_BROKEN(Sound.ENTITY_WITHER_DEATH, 0.6f, 1.35f),
    ELIMINATED(Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.65f, 0.9f),
    RESPAWN(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.25f),
    SHOP_SUCCESS(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.65f),
    SHOP_ERROR(Sound.BLOCK_NOTE_BLOCK_BASS, 0.45f, 0.8f),
    FINISH(Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.65f, 1.05f);

    private final Sound sound;
    private final float volume;
    private final float pitch;

    CompetitionSounds(Sound sound, float volume, float pitch) {
        this.sound = sound; this.volume = volume; this.pitch = pitch;
    }

    void play(Player player) {
        SchedulerUtil.runAtEntity(player, () -> {
            if (player.isOnline()) player.playSound(player.getLocation(), sound, volume, pitch);
        });
    }

    void play(Player player, int countdownSecond) {
        SchedulerUtil.runAtEntity(player, () -> {
            if (player.isOnline()) player.playSound(player.getLocation(), sound, volume,
                    Math.min(2.0f, pitch + (6 - countdownSecond) * 0.12f));
        });
    }
}
