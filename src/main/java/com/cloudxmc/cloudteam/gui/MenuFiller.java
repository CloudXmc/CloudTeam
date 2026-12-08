package com.cloudxmc.cloudteam.gui;

import org.bukkit.Material;

import java.util.List;

public record MenuFiller(
        Mode mode,
        Material material,
        String displayName,
        List<String> lore,
        int customModelData
) {
    public enum Mode {
        BORDER,
        NONE
    }
}
