package com.cloudxmc.cloudteam.competition;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import java.util.*;

/** 赛前保存基础战斗属性，赛内恢复原版基准；所有方法仅由所属玩家 Entity 调用。 */
public final class CompetitionPlayerAttributes {
    private static final Map<Attribute,Double> DEFAULTS = Map.of(Attribute.MAX_HEALTH,20D,
            Attribute.ATTACK_DAMAGE,1D,Attribute.ATTACK_SPEED,4D,Attribute.MOVEMENT_SPEED,0.1D,
            Attribute.ARMOR,0D,Attribute.ARMOR_TOUGHNESS,0D,Attribute.KNOCKBACK_RESISTANCE,0D,
            Attribute.ENTITY_INTERACTION_RANGE,3D,Attribute.BLOCK_INTERACTION_RANGE,4.5D,
            Attribute.SCALE,1D);
    private CompetitionPlayerAttributes() { }
    public static Map<String,Object> capture(Player player) {
        Map<String,Object> result = new LinkedHashMap<>();
        DEFAULTS.forEach((type,base) -> { var a = player.getAttribute(type); if (a != null) {
            result.put(type.getKey().toString(),Map.of("base",a.getBaseValue(),"modifiers",a.getModifiers().stream().map(AttributeModifier::serialize).toList()));
        }}); return Map.copyOf(result);
    }
    public static void enter(Player player) {
        DEFAULTS.forEach((type,base) -> { var a = player.getAttribute(type); if (a != null) {
            a.getModifiers().forEach(a::removeModifier); a.setBaseValue(base);
        }}); player.setAbsorptionAmount(0);
    }
    public static void enforce(Player player) {
        var a = player.getAttribute(Attribute.MAX_HEALTH);
        if (a != null) { a.getModifiers().forEach(a::removeModifier); a.setBaseValue(20); if (player.getHealth() > 20) player.setHealth(20); }
    }
    @SuppressWarnings("unchecked")
    public static void restore(Player player, Map<String,Object> saved) {
        DEFAULTS.forEach((type,base) -> {
            var attribute = player.getAttribute(type); if (attribute == null) return;
            Object entry = saved.get(type.getKey().toString());
            // 旧恢复快照可能没有 SCALE；至少清除比赛期间的缩放，避免体型残留。
            if (!(entry instanceof Map<?,?> value)) {
                if (type == Attribute.SCALE) {
                    attribute.getModifiers().forEach(attribute::removeModifier);
                    attribute.setBaseValue(base);
                }
                return;
            }
            attribute.getModifiers().forEach(attribute::removeModifier);
            Object number = value.get("base"); if (number instanceof Number n) attribute.setBaseValue(n.doubleValue());
            Object list = value.get("modifiers"); if (list instanceof List<?> modifiers) for (Object data : modifiers)
                if (data instanceof Map<?,?> map) {
                    var modifier = AttributeModifier.deserialize((Map<String,Object>)map);
                    if (attribute.getModifier(modifier.getKey()) == null) attribute.addModifier(modifier);
                }
        });
    }
}
