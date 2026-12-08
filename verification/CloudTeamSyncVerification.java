import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamSyncRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

public final class CloudTeamSyncVerification {

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cloudteam-sync");
        StorageSettings.MysqlSettings mysql = new StorageSettings.MysqlSettings(
                "127.0.0.1", 3306, "cloudteam", "root", "", false, 5000,
                "lib/mariadb.jar", "https://example.invalid/mariadb.jar");
        StorageSettings storage = new StorageSettings(
                StorageSettings.Type.SQLITE, "sync.db", mysql, 1, 3000L);
        DatabaseManager database = new DatabaseManager(
                directory, Logger.getAnonymousLogger(), storage);
        database.initialize();
        TeamSyncRepository repository = new TeamSyncRepository(database);

        UUID teamId = UUID.randomUUID();
        UUID eventId = repository.publish(
                "server-a", teamId, "TEAM_CHAT", "payload",
                System.currentTimeMillis() + 60_000L);
        require(repository.pending("server-a", System.currentTimeMillis(), 10)
                .stream().noneMatch(event -> event.eventId().equals(eventId)),
                "发布服应在同一事务内确认自身事件");
        require(repository.pending("server-b", System.currentTimeMillis(), 10)
                .stream().anyMatch(event -> event.eventId().equals(eventId)),
                "B 服未读取到事件");
        repository.acknowledge(eventId, "server-b");
        require(repository.pending("server-b", System.currentTimeMillis(), 10).isEmpty(),
                "B 服 ACK 后仍重复返回事件");

        database.close();
        System.out.println("CloudTeam sync OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
