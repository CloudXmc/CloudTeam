import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public final class CloudTeamCooldownVerification {

    private static final long HOUR = 3_600_000L;

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cloudteam-cooldown");
        var mysql = new StorageSettings.MysqlSettings(
                "127.0.0.1", 3306, "cloudteam", "root", "", false, 5000,
                "lib/mariadb.jar", "https://example.invalid/mariadb.jar");
        var storage = new StorageSettings(
                StorageSettings.Type.SQLITE, "cooldown.db", mysql, 1, 3000L);
        DatabaseManager database = new DatabaseManager(
                directory, Logger.getAnonymousLogger(), storage);
        database.initialize();
        var settings = new TeamSettings(
                10, 2, List.of(100L, 160L, 240L, 340L, 460L,
                600L, 760L, 940L, 1140L, 0L), true);
        TeamRepository repository = new TeamRepository(database, settings);

        UUID creator = UUID.randomUUID();
        repository.saveProfession(creator, "Creator", ProfessionType.ARCHITECT);
        var reservation = repository.reserveTeam(
                creator, "Creator", "冷却一", "冷却一",
                new TeamTier(3, 0L), 0L);
        require(reservation.success(), "创建预留失败");
        repository.activateReservedTeam(
                reservation.teamId(), reservation.paymentId(),
                creator, "Creator", HOUR);
        require(repository.membershipCooldownRemaining(creator) > 0L,
                "创建后未写入冷却");
        require(repository.disbandTeam(
                reservation.teamId(), creator).success(), "解散团队失败");
        var retry = repository.reserveTeam(
                creator, "Creator", "冷却二", "冷却二",
                new TeamTier(3, 0L), 0L);
        require(!retry.success() && retry.cooldown(),
                "创建冷却未阻止再次创建");

        UUID leaderA = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        repository.saveProfession(leaderA, "LeaderA", ProfessionType.FISHER);
        repository.saveProfession(member, "Member", ProfessionType.CHEF);
        var teamA = createTeam(repository, leaderA, "LeaderA", "加入甲", 3);
        long expires = System.currentTimeMillis() + 60_000L;
        require(repository.createInvitation(
                teamA, leaderA, member, "Member", expires).success(),
                "创建邀请失败");
        UUID invitation = repository.listInvitations(
                member, System.currentTimeMillis()).getFirst().id();
        require(repository.resolveInvitation(
                invitation, member, "Member", true, HOUR).success(),
                "接受邀请失败");
        require(repository.membershipCooldownRemaining(member) > 0L,
                "加入后未写入冷却");
        require(repository.leaveTeam(teamA, member, "Member").success(),
                "成员退出失败");
        repository.saveProfession(member, "Member", ProfessionType.CHEF);

        UUID leaderB = UUID.randomUUID();
        repository.saveProfession(leaderB, "LeaderB", ProfessionType.MINER);
        var teamB = createTeam(repository, leaderB, "LeaderB", "加入乙", 3);
        require(repository.createInvitation(
                teamB, leaderB, member, "Member",
                System.currentTimeMillis() + 60_000L).success(),
                "创建第二个邀请失败");
        UUID secondInvitation = repository.listInvitations(
                member, System.currentTimeMillis()).getFirst().id();
        var blocked = repository.resolveInvitation(
                secondInvitation, member, "Member", true, HOUR);
        require(blocked.status() == TeamActionResult.Status.COOLDOWN,
                "加入冷却未阻止第二次加入：" + blocked.status()
                        + " detail=" + blocked.detail());

        database.close();
        System.out.println("CloudTeam cooldown OK");
    }

    private static UUID createTeam(
            TeamRepository repository,
            UUID leader,
            String name,
            String teamName,
            int limit
    ) throws Exception {
        var reservation = repository.reserveTeam(
                leader, name, teamName, teamName,
                new TeamTier(limit, 0L), 0L);
        require(reservation.success(), "创建团队预留失败：" + teamName);
        repository.activateReservedTeam(
                reservation.teamId(), reservation.paymentId(), leader, name);
        return reservation.teamId();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
