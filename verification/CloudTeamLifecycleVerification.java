import com.cloudxmc.cloudteam.config.StorageSettings;
import com.cloudxmc.cloudteam.config.ProfessionSettings;
import com.cloudxmc.cloudteam.config.MemberSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.storage.DatabaseManager;
import com.cloudxmc.cloudteam.storage.TeamRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

public final class CloudTeamLifecycleVerification {

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cloudteam-lifecycle");
        StorageSettings.MysqlSettings mysql = new StorageSettings.MysqlSettings(
                "127.0.0.1", 3306, "cloudteam", "root", "", false, 5000,
                "lib/mariadb.jar", "https://example.invalid/mariadb.jar");
        StorageSettings storage = new StorageSettings(
                StorageSettings.Type.SQLITE, "test.db", mysql, 1, 3000L);
        DatabaseManager database = new DatabaseManager(
                directory, Logger.getAnonymousLogger(), storage);
        database.initialize();

        TeamSettings teamSettings = new TeamSettings(
                10, 2, List.of(100L, 160L, 240L, 340L, 460L,
                600L, 760L, 940L, 1140L, 0L), true);
        TeamRepository repository = new TeamRepository(database, teamSettings);

        UUID leader = UUID.randomUUID();
        UUID memberA = UUID.randomUUID();
        UUID memberB = UUID.randomUUID();
        repository.saveProfession(leader, "Leader", ProfessionType.ARCHITECT);
        repository.saveProfession(memberA, "MemberA", ProfessionType.FISHER);
        repository.saveProfession(memberB, "MemberB", ProfessionType.FARMER);

        ProfessionSettings professionSettings = new ProfessionSettings(
                true,
                10,
                2000L,
                List.of(100L, 160L, 240L, 340L, 460L,
                        600L, 760L, 940L, 1140L, 0L),
                Map.of("architect", 2L),
                Map.of());
        var professionGain = repository.gainProfessionExperience(
                leader,
                "Leader",
                ProfessionType.ARCHITECT,
                150L,
                LocalDate.now(),
                professionSettings);
        require(professionGain.newLevel() == 2 && professionGain.newExperience() == 50L,
                "职业经验升级失败");
        repository.saveProfession(leader, "Leader", ProfessionType.FISHER);
        repository.saveProfession(leader, "Leader", ProfessionType.ARCHITECT);
        require(repository.findProfile(leader, "Leader").professionLevel() == 2,
                "切换职业后进度未保留");
        require(repository.claimProfessionMilestone(
                leader, ProfessionType.ARCHITECT, 2), "职业里程碑首次领取失败");
        require(!repository.claimProfessionMilestone(
                leader, ProfessionType.ARCHITECT, 2), "职业里程碑重复领取");
        require(repository.discoverBiome(leader, "minecraft:plains"),
                "首次群系发现应成功");
        require(!repository.discoverBiome(leader, "minecraft:plains"),
                "重复群系发现不应再次计数");
        TeamRepository.ReservationResult reservation = repository.reserveTeam(
                leader, "Leader", "云朵", "云朵", new TeamTier(3, 0L), 0L);
        require(reservation.success(), "团队预留失败");
        repository.activateReservedTeam(
                reservation.teamId(), reservation.paymentId(), leader, "Leader");
        var teamGrowth = repository.addTeamExperience(
                reservation.teamId(), 100L, teamSettings).orElseThrow();
        require(teamGrowth.oldLevel() == 1 && teamGrowth.newLevel() == 2,
                "职业活动带来的团队等级成长未生效");
        require(repository.updateRecruiting(
                        reservation.teamId(), leader, false).success(),
                "关闭团队招募失败");
        require(!repository.findTeamById(reservation.teamId())
                        .orElseThrow().recruiting(),
                "团队招募状态未持久化");
        require(repository.createApplication(
                        reservation.teamId(), UUID.randomUUID(), "NoRecruit",
                        "关闭招募后不应可申请",
                        System.currentTimeMillis() + 60_000L).status()
                        == TeamActionResult.Status.RECRUITING_CLOSED,
                "停止招募后仍允许提交申请");
        require(repository.updateRecruiting(
                        reservation.teamId(), leader, true).success(),
                "重新开启团队招募失败");
        require(repository.upgradeTier(
                        reservation.teamId(), leader, 3, 4).success(),
                "团队档位升级失败");
        require(repository.upgradeTier(reservation.teamId(), leader, 4, 6).status()
                        == TeamActionResult.Status.INVALID_TIER,
                "档位不得超过五人");
        require(repository.upgradeTier(reservation.teamId(), leader, 3, 5).status()
                        == TeamActionResult.Status.INVALID_TIER,
                "过期升级请求不得覆盖新档位");
        require(repository.findTeamById(reservation.teamId())
                        .orElseThrow().memberLimit() == 4,
                "团队档位升级后成员上限错误");

        MemberSettings memberSettings = new MemberSettings(
                100, 10, 5L, 600L, 25L, 100L, 25L);
        var memberGain = repository.addMemberExperience(
                leader, 100L, LocalDate.now(), memberSettings);
        require(memberGain.newLevel() == 2, "成员等级升级失败");
        require(repository.addMemberExperience(leader, 10L, LocalDate.now(), memberSettings,
                        UUID.randomUUID(), Long.MAX_VALUE).status()
                        == com.cloudxmc.cloudteam.model.MemberGainResult.Status.NOT_IN_TEAM,
                "旧团队的在线经验发给了新团队");
        require(repository.addMemberExperience(leader, 10L, LocalDate.now(), memberSettings,
                        reservation.teamId(), 0L).status()
                        == com.cloudxmc.cloudteam.model.MemberGainResult.Status.NOT_IN_TEAM,
                "旧入队会话的在线经验发给了重入记录");

        long expires = System.currentTimeMillis() + 60_000L;
        require(repository.createInvitation(
                reservation.teamId(), leader, memberA, "MemberA", expires).success(),
                "邀请创建失败");
        var invitation = repository.listInvitations(memberA, System.currentTimeMillis())
                .getFirst();
        repository.updateRecruiting(reservation.teamId(), leader, false);
        require(repository.resolveInvitation(
                        invitation.id(), memberA, "MemberA", true).status()
                        == TeamActionResult.Status.RECRUITING_CLOSED,
                "停止招募后旧邀请不得绕过开关入队");
        repository.updateRecruiting(reservation.teamId(), leader, true);
        require(repository.resolveInvitation(
                invitation.id(), memberA, "MemberA", true).success(),
                "接受邀请失败");

        require(repository.createApplication(
                reservation.teamId(), memberB, "MemberB", "想加入", expires).success(),
                "申请创建失败");
        var application = repository.listApplications(
                reservation.teamId(), System.currentTimeMillis()).getFirst();
        require(!repository.createInvitation(
                        reservation.teamId(), memberA, UUID.randomUUID(),
                        "Other", expires).success(),
                "普通成员不应能够邀请玩家");
        require(repository.resolveApplication(
                        application.id(), memberA, true).status()
                        == TeamActionResult.Status.NO_PERMISSION,
                "普通成员不应能够审批申请");
        repository.updateRecruiting(reservation.teamId(), leader, false);
        require(repository.resolveApplication(application.id(), leader, true).status()
                        == TeamActionResult.Status.RECRUITING_CLOSED,
                "停止招募后旧申请不得绕过开关入队");
        repository.updateRecruiting(reservation.teamId(), leader, true);
        require(repository.updateNotice(
                        reservation.teamId(), memberA, "越权公告").status()
                        == TeamActionResult.Status.NO_PERMISSION,
                "普通成员不应能够修改公告");
        require(repository.updateLogo(
                        reservation.teamId(), memberA, "").status()
                        == TeamActionResult.Status.NO_PERMISSION,
                "普通成员不应能够修改队标");
        require(repository.kickMember(
                        reservation.teamId(), memberA, memberB).status()
                        == TeamActionResult.Status.NO_PERMISSION,
                "普通成员不应能够移出成员");
        require(repository.resolveApplication(
                application.id(), leader, true).success(),
                "同意申请失败");

        List<TeamMember> members = repository.listMembers(reservation.teamId());
        require(members.size() == 3, "成员数量错误：" + members.size());
        require(members.stream().filter(member ->
                        member.role() == com.cloudxmc.cloudteam.model.TeamRole.LEADER)
                        .count() == 1L,
                "团队应只有一名队长");
        require(members.stream().filter(member ->
                        member.role() == com.cloudxmc.cloudteam.model.TeamRole.MEMBER)
                        .count() == 2L,
                "团队成员应统一为普通成员职位");
        require(repository.transferLeader(
                reservation.teamId(), leader, memberA).success(),
                "转让队长失败");
        var transferredTeam = repository.findTeamById(reservation.teamId()).orElseThrow();
        require(transferredTeam.creatorUuid().equals(leader),
                "转让队长后创建者头像归属被错误修改");
        require(transferredTeam.leaderUuid().equals(memberA),
                "转让队长后队长 UUID 未更新");
        require(repository.kickMember(
                reservation.teamId(), memberA, memberB).success(),
                "移出成员失败");
        require(repository.leaveTeam(
                reservation.teamId(), leader, "Leader").success(),
                "退出团队失败");
        require(repository.disbandTeam(reservation.teamId(), memberA).success(),
                "解散团队失败");
        require(repository.findTeamById(reservation.teamId()).isEmpty(),
                "解散后团队仍然存在");
        require(repository.findProfile(leader, "Leader").profession() == null,
                "解散后应清空主职业");
        require(repository.discoverBiome(leader, "minecraft:plains"),
                "解散后群系发现记录应被清空");
        require(repository.claimProfessionMilestone(
                leader, ProfessionType.ARCHITECT, 2), "解散后职业里程碑应可重新领取");

        database.close();
        System.out.println("CloudTeam lifecycle OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
