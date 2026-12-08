import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.model.TeamTaskType;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamTaskRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public final class CloudTeamTaskVerification {

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cloudteam-tasks");
        var mysql = new StorageSettings.MysqlSettings(
                "127.0.0.1", 3306, "cloudteam", "root", "", false, 5000,
                "lib/mariadb.jar", "https://example.invalid/mariadb.jar");
        var storage = new StorageSettings(
                StorageSettings.Type.SQLITE, "tasks.db", mysql, 1, 3000L);
        DatabaseManager database = new DatabaseManager(
                directory, Logger.getAnonymousLogger(), storage);
        database.initialize();
        TeamTaskRepository repository = new TeamTaskRepository(database);

        UUID player = UUID.randomUUID();
        UUID team = UUID.randomUUID();
        long now = System.currentTimeMillis();
        var created = repository.create(
                player, team, TeamTaskType.CHECKIN, now);
        require(created.isPresent(), "任务创建失败");
        require(repository.create(
                player, team, TeamTaskType.ONLINE, now).isEmpty(),
                "允许同时接受多个任务");

        var updated = repository.addProgress(
                player, TeamTaskType.CHECKIN, 1L, now + 1000L);
        require(updated.completed(), "签到任务未完成");
        require(updated.task().completedAt() != null, "任务完成时间未记录");
        require(repository.findActive(
                player, now + 2000L).isEmpty(), "完成任务仍在进行中");

        var online = repository.create(
                player, team, TeamTaskType.ONLINE, now + 3000L);
        require(online.isPresent(), "在线任务创建失败");
        repository.addProgress(
                player, TeamTaskType.ONLINE, 60L, now + 4000L);
        var restored = repository.findActive(
                player, now + 5000L);
        require(restored.isPresent() && restored.get().progress() == 60L,
                "活动任务进度错误");
        repository.abandonActiveBefore(player, now + 5000L);
        require(repository.findActive(
                player, now + 5500L).isEmpty(),
                "退服后仍恢复活动任务");
        var replacement = repository.create(player, team, TeamTaskType.ONLINE, now + 5501L).orElseThrow();
        repository.abandonActiveBefore(player, now + 5000L);
        require(repository.findActive(player, now + 5600L).orElseThrow().id().equals(replacement.id()),
                "迟到的退出清理取消了新会话任务");
        require(repository.addProgress(player, online.orElseThrow().id(), TeamTaskType.ONLINE,
                600L, now + 5700L).status() == TeamTaskRepository.ProgressStatus.NONE,
                "旧任务进度写入了新任务");
        require(repository.findActive(player, now + 5800L).orElseThrow().progress() == 0L,
                "新会话继承了旧任务进度");
        require(repository.abandonTask(replacement.id(), player, now + 5900L), "定向放弃失败");
        require(!repository.abandonTask(replacement.id(), player, now + 5901L), "任务重复终结");
        try (var connection = database.openConnection();
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM cloudteam_tasks WHERE task_status = 'ABANDONED'")) {
            require(rows.next() && rows.getInt(1) == 2, "中途退出历史未保留");
        }

        repository.deleteForPlayer(player);
        require(repository.findActive(
                player, now + 6000L).isEmpty(), "离队后任务未清理");

        require(repository.create(
                player, team, TeamTaskType.PROFESSION, now + 7000L).isPresent(),
                "并发测试任务创建失败");
        try (var pool = Executors.newFixedThreadPool(10)) {
            var futures = java.util.stream.IntStream.range(0, 10)
                    .mapToObj(index -> pool.submit(() -> {
                        try {
                            return repository.addProgress(
                                    player, TeamTaskType.PROFESSION,
                                    10L, now + 8000L + index);
                        } catch (Exception exception) {
                            throw new RuntimeException(exception);
                        }
                    }))
                    .toList();
            long completed = 0L;
            for (var future : futures) {
                var result = future.get(10, TimeUnit.SECONDS);
                if (result.completed()) completed++;
            }
            require(completed == 1L,
                    "并发任务完成次数错误：" + completed);
        }
        require(repository.findActive(
                player, now + 9000L).isEmpty(),
                "并发任务达到目标后仍处于活动状态");

        database.close();
        System.out.println("CloudTeam task OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
