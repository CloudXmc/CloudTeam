import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.model.TeamBrowseFilter;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public final class CloudTeamPaginationVerification {

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cloudteam-pagination");
        var mysql = new StorageSettings.MysqlSettings(
                "127.0.0.1", 3306, "cloudteam", "root", "", false, 5000,
                "lib/mariadb.jar", "https://example.invalid/mariadb.jar");
        var storage = new StorageSettings(
                StorageSettings.Type.SQLITE, "pagination.db", mysql, 1, 3000L);
        DatabaseManager database = new DatabaseManager(
                directory, Logger.getAnonymousLogger(), storage);
        database.initialize();
        var settings = new TeamSettings(
                10, 2, List.of(100L, 160L, 240L, 340L, 460L,
                600L, 760L, 940L, 1140L, 0L), true);
        TeamRepository repository = new TeamRepository(database, settings);

        for (int index = 0; index < 12; index++) {
            UUID leader = UUID.randomUUID();
            String name = "团队" + index;
            int limit = 3 + index % 3;
            var reservation = repository.reserveTeam(
                    leader, "Leader" + index, name, name,
                    new TeamTier(limit, 0L), 0L);
            require(reservation.success(), "团队预留失败：" + index);
            repository.activateReservedTeam(
                    reservation.teamId(), reservation.paymentId(),
                    leader, "Leader" + index);
        }

        require(repository.countActiveTeams(TeamBrowseFilter.ALL) == 12,
                "全部团队数量错误");
        require(repository.countActiveTeams(TeamBrowseFilter.RECRUITING) == 12,
                "有空位团队数量错误");
        require(repository.countActiveTeams(TeamBrowseFilter.THREE) == 4,
                "3 人团队筛选错误");
        require(repository.countActiveTeams(TeamBrowseFilter.FOUR) == 4,
                "4 人团队筛选错误");
        require(repository.countActiveTeams(TeamBrowseFilter.FIVE) == 4,
                "5 人团队筛选错误");
        require(repository.countActiveTeams(TeamBrowseFilter.FULL) == 0,
                "满员团队筛选错误");
        require(repository.listActiveTeams(
                10, 0, TeamBrowseFilter.ALL).size() == 10,
                "团队第一页数量错误");
        require(repository.listActiveTeams(
                10, 10, TeamBrowseFilter.ALL).size() == 2,
                "团队第二页数量错误");

        var stopped = repository.listActiveTeams(1, 0, TeamBrowseFilter.ALL).getFirst();
        repository.addTeamExperience(stopped.id(), 100L, settings);
        require(repository.updateRecruiting(stopped.id(), stopped.leaderUuid(), false).success(),
                "关闭招募失败");
        var firstPage = repository.listActiveTeams(10, 0, TeamBrowseFilter.ALL);
        var lastPage = repository.listActiveTeams(10, 10, TeamBrowseFilter.ALL);
        require(firstPage.stream().allMatch(team -> team.recruiting()),
                "停止招募团队不应排在第一页招募团队之前");
        require(lastPage.getLast().id().equals(stopped.id()),
                "停止招募团队未排在最后一页末尾");
        require(repository.countActiveTeams(TeamBrowseFilter.RECRUITING) == 11,
                "招募筛选仍包含停止招募团队");
        require(repository.listActiveTeams(1, 0).getFirst().id().equals(stopped.id()),
                "等级榜错误地受招募排序影响");
        database.close();
        System.out.println("CloudTeam pagination OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
