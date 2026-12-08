package com.cloudxmc.cloudteam.competition;

/** 小圈只约束水平边界，向下延伸至虚空线，避免选区底面提前判负。 */
public record ArenaBoundary(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public boolean contains(double x, double z) {
        return x >= minX && x < (double) maxX + 1 && z >= minZ && z < (double) maxZ + 1;
    }
}
