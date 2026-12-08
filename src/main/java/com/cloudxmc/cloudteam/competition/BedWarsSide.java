package com.cloudxmc.cloudteam.competition;

import org.bukkit.Color;
import org.bukkit.Material;
import java.util.*;

/** 八个独立阵营；团队 UUID 与阵营分开，防止把所有非红队误判为同队。 */
public enum BedWarsSide {
    RED(Color.RED, Material.RED_WOOL), BLUE(Color.BLUE, Material.BLUE_WOOL),
    GREEN(org.bukkit.DyeColor.LIME.getColor(), Material.LIME_WOOL), YELLOW(Color.YELLOW, Material.YELLOW_WOOL),
    AQUA(Color.AQUA, Material.CYAN_WOOL), WHITE(Color.WHITE, Material.WHITE_WOOL),
    PINK(org.bukkit.DyeColor.PINK.getColor(), Material.PINK_WOOL), GRAY(Color.GRAY, Material.GRAY_WOOL);
    private final Color color;
    private final Material wool;
    BedWarsSide(Color color, Material wool) { this.color = color; this.wool = wool; }
    public String id() { return name().toLowerCase(Locale.ROOT); }
    public Color color() { return color; }
    public Material wool() { return wool; }
    public Material bed() { return Material.valueOf((this == GREEN ? "LIME" : this == AQUA ? "CYAN" : name()) + "_BED"); }
    public static BedWarsSide from(String id) {
        try { return valueOf(id.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
    }
    public static List<String> ids() { return Arrays.stream(values()).map(BedWarsSide::id).toList(); }
}
