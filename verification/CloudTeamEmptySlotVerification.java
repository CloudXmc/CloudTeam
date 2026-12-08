import com.cloudxmc.cloudteam.gui.*;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import java.util.*;

/** 验证点击行为，而非只核对模板是否隐藏。 */
public final class CloudTeamEmptySlotVerification {
    public static void main(String[] args) {
        var holder = new CloudTeamMenuHolder("main",null,null);
        var template = new MenuItemDefinition("team-entry",List.of(20,21),Material.PLAYER_HEAD,
                "","","团队",List.of(),0,"OPEN_TEAM_VIEW",Map.of());
        for (var click:ClickType.values())
            require(MenuActionResolver.resolve(holder,template,20,click)==null,"空团队位置有动作："+click);
        String selected="OPEN_TEAM_VIEW:"+UUID.randomUUID();
        holder.bindAction(20,ClickType.LEFT,selected);
        holder.bindAction(20,ClickType.RIGHT,selected);
        for (var click:List.of(ClickType.LEFT,ClickType.RIGHT,ClickType.SHIFT_LEFT,ClickType.SHIFT_RIGHT))
            require(selected.equals(MenuActionResolver.resolve(holder,template,20,click)),"真实团队绑定丢失");
        require(MenuActionResolver.resolve(holder,template,21,ClickType.LEFT)==null,"部分列表空位置仍可点击");
        require(MenuActionResolver.resolve(holder,template,20,ClickType.MIDDLE)==null,"中键回退到无目标动作");
        for(var entry:Map.of("invitations","entry","applications","entry","members","member-entry",
                "team-view","member-entry","team-tasks","task-1").entrySet()) {
            var dynamic=new MenuItemDefinition(entry.getValue(),List.of(20),Material.PAPER,
                    "","","模板",List.of(),0,"UNBOUND",Map.of());
            require(MenuActionResolver.resolve(new CloudTeamMenuHolder(entry.getKey(),null,null),dynamic,20,ClickType.LEFT)==null,
                    "动态列表空位可触发："+entry.getKey());
        }
        var button=new MenuItemDefinition("back",List.of(49),Material.ARROW,"","","返回",List.of(),0,
                "BACK",Map.of(ClickType.RIGHT,"CLOSE"));
        require(MenuActionResolver.resolve(holder,button,49,ClickType.LEFT).equals("BACK"),"静态返回失效");
        require(MenuActionResolver.resolve(holder,button,49,ClickType.RIGHT).equals("CLOSE"),"静态右键失效");
        System.out.println("CloudTeam empty slot: all click types, partial lists, bound teams, other dynamic lists and static navigation PASS");
    }
    static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
}
