package com.cloudxmc.cloudteam.competition;

import com.cloudxmc.cloudteam.config.BedWarsFireballSettings;
import org.bukkit.util.Vector;

/** 纯数学爆炸衰减；不读取任何玩家/世界活体。 */
final class BedWarsBlastImpulse {
    private BedWarsBlastImpulse() { }
    static Vector velocity(ArenaPoint center,ArenaPoint feet,double incomingX,double incomingZ,
                           BedWarsFireballSettings settings) {
        if(!center.world().equals(feet.world()))return null;
        double x=feet.x()-center.x(),y=feet.y()+0.5-center.y(),z=feet.z()-center.z();
        double distance=Math.sqrt(x*x+y*y+z*z);
        if(!Double.isFinite(distance)||distance>=settings.radius())return null;
        double strength=1-distance/settings.radius(),horizontal=Math.hypot(x,z);
        if(horizontal<0.001){
            x=-incomingX;z=-incomingZ;horizontal=Math.hypot(x,z);
            if(horizontal<0.001){x=0;z=0;horizontal=1;}
        }
        return new Vector(x/horizontal*settings.horizontal()*strength,
                settings.vertical()*strength,z/horizontal*settings.horizontal()*strength);
    }
}
