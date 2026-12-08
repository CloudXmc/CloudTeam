import com.cloudxmc.cloudteam.service.TaskSession;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** 用可控执行器验证退服/快速重连顺序，不依赖真实 Region 的时序。 */
public final class CloudTeamTaskSessionVerification {
    public static void main(String[] args) {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        Executor executor = queue::addLast;
        List<String> events = new ArrayList<>();
        TaskSession first = new TaskSession(executor);
        require(first.beginInspection() && !first.beginInspection(), "任务巡检重复排队");
        first.endInspection();
        require(first.beginInspection(), "任务巡检结束后未释放占位");
        first.endInspection();
        first.submit(() -> { events.add("accept-old"); return null; });
        first.submit(() -> { events.add("progress-old"); return null; });
        CompletableFuture<Void> cleanup = first.close(() -> events.add("quit-old"));
        require(!first.open(), "退出未立即封闭会话");
        require(first.submit(() -> events.add("late-progress")).isCompletedExceptionally(),
                "退出后仍接受进度");
        require(first.close(() -> events.add("duplicate-cleanup")) == cleanup, "退出清理没有幂等");
        TaskSession second = new TaskSession(executor, first.tail());
        second.submit(() -> { events.add("join-new"); return null; });
        second.submit(() -> { events.add("accept-new"); return null; });
        while (!queue.isEmpty()) queue.removeFirst().run();
        require(events.equals(List.of("accept-old", "progress-old", "quit-old", "join-new", "accept-new")),
                "快速重连的 SQL 顺序错误：" + events);
        TaskSession bounded = new TaskSession(executor);
        for (int i = 0; i < 64; i++) bounded.submit(() -> null);
        require(bounded.submit(() -> null).isCompletedExceptionally(), "SQL 队列没有容量限制");
        var terminal = bounded.close(() -> events.add("bounded-cleanup"));
        while (!queue.isEmpty()) queue.removeFirst().run();
        require(terminal.isDone() && !terminal.isCompletedExceptionally(), "满队列丢失终结清理");
        TaskSession failure = new TaskSession(executor);
        failure.submit(() -> { throw new IllegalStateException("expected"); });
        var recovered = failure.close(() -> events.add("failure-cleanup"));
        while (!queue.isEmpty()) queue.removeFirst().run();
        require(recovered.isDone() && !recovered.isCompletedExceptionally(), "SQL 失败阻断退出清理");
        System.out.println("CloudTeam task session OK");
    }
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
