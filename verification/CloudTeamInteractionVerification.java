import com.cloudxmc.cloudteam.gui.MenuRequestTracker;
import com.cloudxmc.cloudteam.gui.PlayerMenuState;
import com.cloudxmc.cloudteam.config.MenuInteractionSettings;
import com.cloudxmc.cloudteam.service.OnlineMinuteClock;
import org.bukkit.configuration.file.YamlConfiguration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class CloudTeamInteractionVerification {
    public static void main(String[] args) throws Exception {
        MenuRequestTracker requests = new MenuRequestTracker();
        long first = requests.begin(), second = requests.begin();
        require(!requests.accepts(first) && requests.accepts(second), "旧页面回调覆盖新页");
        requests.replacing(true); requests.closed(); requests.replacing(false);
        require(requests.accepts(second), "正常换页的关闭事件取消了新页");
        requests.closed(); require(!requests.accepts(second), "手动关闭后旧页仍能打开");
        PlayerMenuState state = new PlayerMenuState();
        AtomicInteger cancelled = new AtomicInteger();
        long input = state.beginInput(PlayerMenuState.InputMode.TEAM_NAME, 60);
        state.inputTimeout(cancelled::incrementAndGet);
        long newer = state.beginInput(PlayerMenuState.InputMode.TEAM_NOTICE, 60);
        require(input != newer && cancelled.get() == 1, "重新输入未取消旧计时器");
        state.inputTimeout(cancelled::incrementAndGet);
        state.clearCreation();
        require(state.inputMode() == PlayerMenuState.InputMode.NONE && cancelled.get() == 2,
                "退出未终结输入任务");
        UUID task = UUID.randomUUID(); state.pendingTaskId(task); state.clearCreation();
        require(state.pendingTaskId() == null, "确认上下文遗留旧任务");
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("input-timeout-seconds: 1\ncancel-inputs: [T, 取消, cancel]\n");
        var settings = MenuInteractionSettings.from(yaml);
        require(settings.inputTimeoutSeconds() == 15 && settings.cancels(" t ")
                && settings.cancels("取消") && settings.cancels("CANCEL") && !settings.cancels("普通队名"),
                "输入配置边界错误");
        UUID team = UUID.randomUUID();
        long minute = TimeUnit.MINUTES.toNanos(1);
        OnlineMinuteClock clock = new OnlineMinuteClock(0);
        require(clock.reserve(0, team, true) == null, "上线立即发经验");
        require(clock.reserve(minute - 1, team, true) == null, "未满一分钟发经验");
        var reward = clock.reserve(minute, team, true);
        require(reward != null && reward.minutes() == 1, "满一分钟未计入");
        require(clock.reserve(minute + 1, team, true) == null, "在途分钟重复计入");
        clock.finish(reward, false);
        var retry = clock.reserve(minute + 2, team, true);
        require(retry != null && retry.minutes() == 1, "SQL 失败丢失有效分钟");
        clock.finish(retry, true);
        require(clock.reserve(minute + 3, team, true) == null, "成功发放后重复计入");
        require(clock.reserve(minute * 2, null, true) == null, "离队仍积累");
        require(clock.reserve(minute * 3, team, true) == null, "重入继承旧时间");
        require(clock.reserve(minute * 4, team, false) == null, "总开关未生效");
        require(clock.reserve(minute * 4 + 1, team, true) == null, "重新开启补发关闭时长");
        OnlineMinuteClock reconnect = new OnlineMinuteClock(minute * 4);
        require(reconnect.reserve(minute * 4, team, true) == null
                && reconnect.reserve(minute * 5 - 1, team, true) == null, "重连继承未满分钟");
        var stale = reconnect.reserve(minute * 5, team, true);
        require(stale != null, "成员变更测试未产生结算");
        reconnect.membershipChanged(stale, minute * 5);
        require(reconnect.reserve(minute * 5, team, true) == null
                && reconnect.reserve(minute * 6 - 1, team, true) == null, "成员变更补发旧时间");
        var fresh = reconnect.reserve(minute * 6, team, true);
        require(fresh != null, "重新加入同一团队后无法恢复在线计时");
        reconnect.membershipChanged(stale, minute * 6);
        require(reconnect.reserve(minute * 6 + 1, team, true) == null, "旧拒绝回调清理了新结算");
        reconnect.finish(fresh, true);
        System.out.println("CloudTeam interactions and online minutes OK");
    }
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
