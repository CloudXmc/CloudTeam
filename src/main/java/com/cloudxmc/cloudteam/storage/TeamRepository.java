package com.cloudxmc.cloudteam.storage;

import com.cloudxmc.cloudteam.config.ProfessionSettings;
import com.cloudxmc.cloudteam.config.MemberSettings;
import com.cloudxmc.cloudteam.config.TeamSettings;
import com.cloudxmc.cloudteam.config.TeamProgression;
import com.cloudxmc.cloudteam.config.TeamProgression;
import com.cloudxmc.cloudteam.model.CheckinResult;
import com.cloudxmc.cloudteam.model.PlayerProfile;
import com.cloudxmc.cloudteam.model.ProfessionGainResult;
import com.cloudxmc.cloudteam.model.ProfessionProgress;
import com.cloudxmc.cloudteam.model.MemberGainResult;
import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamActionResult;
import com.cloudxmc.cloudteam.model.TeamApplication;
import com.cloudxmc.cloudteam.model.TeamInvitation;
import com.cloudxmc.cloudteam.model.TeamLogEntry;
import com.cloudxmc.cloudteam.model.TeamMember;
import com.cloudxmc.cloudteam.model.TeamRecord;
import com.cloudxmc.cloudteam.model.TeamRole;
import com.cloudxmc.cloudteam.model.TeamExperienceResult;
import com.cloudxmc.cloudteam.model.TeamSettingsSnapshot;
import com.cloudxmc.cloudteam.model.TeamTier;
import com.cloudxmc.cloudteam.model.TeamBrowseFilter;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class TeamRepository {

    private final DatabaseManager database;
    private final TeamSettings teamSettings;

    public TeamRepository(DatabaseManager database, TeamSettings teamSettings) {
        this.database = database;
        this.teamSettings = teamSettings;
    }

    public PlayerProfile findProfile(UUID playerUuid, String playerName) throws SQLException {
        String sql = """
                SELECT profession, profession_level, profession_experience
                FROM cloudteam_player_profiles WHERE player_uuid = ?
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return PlayerProfile.empty(playerUuid, playerName);
                ProfessionType profession = ProfessionType
                        .byId(result.getString("profession"))
                        .orElse(null);
                return new PlayerProfile(
                        playerUuid,
                        playerName,
                        profession,
                        result.getInt("profession_level"),
                        result.getLong("profession_experience"));
            }
        }
    }

    public void saveProfession(UUID playerUuid, String playerName, ProfessionType profession)
            throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                boolean member = ProfessionChangeRepository.lockMember(connection, playerUuid);
                String current = null;
                try (var query = connection.prepareStatement(
                        "SELECT profession FROM cloudteam_player_profiles WHERE player_uuid=?"
                                + (database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL ? " FOR UPDATE" : ""))) {
                    query.setString(1, playerUuid.toString());
                    try (var rows = query.executeQuery()) { if (rows.next()) current = rows.getString(1); }
                }
                if (current != null && current.equals(profession.id())) { connection.commit(); return; }
                if (member || professionChangePending(connection, playerUuid)) {
                    throw new SQLException("团队成员更换职业需要通过付费确认菜单");
                }
                ensureProfessionProgress(connection, playerUuid, profession);
                int level = 1;
                long experience = 0L;
                try (PreparedStatement progress = connection.prepareStatement("""
                        SELECT profession_level, profession_experience
                        FROM cloudteam_profession_progress
                        WHERE player_uuid = ? AND profession = ?
                        """)) {
                    progress.setString(1, playerUuid.toString());
                    progress.setString(2, profession.id());
                    try (ResultSet result = progress.executeQuery()) {
                        if (result.next()) {
                            level = result.getInt("profession_level");
                            experience = result.getLong("profession_experience");
                        }
                    }
                }
                String sql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? """
                          INSERT INTO cloudteam_player_profiles
                              (player_uuid, player_name, profession, profession_level,
                               profession_experience, updated_at)
                          VALUES (?, ?, ?, ?, ?, ?)
                          ON DUPLICATE KEY UPDATE
                              player_name = VALUES(player_name),
                              profession = VALUES(profession),
                              profession_level = VALUES(profession_level),
                              profession_experience = VALUES(profession_experience),
                              updated_at = VALUES(updated_at)
                          """
                        : """
                          INSERT INTO cloudteam_player_profiles
                              (player_uuid, player_name, profession, profession_level,
                               profession_experience, updated_at)
                          VALUES (?, ?, ?, ?, ?, ?)
                          ON CONFLICT(player_uuid) DO UPDATE SET
                              player_name = excluded.player_name,
                              profession = excluded.profession,
                              profession_level = excluded.profession_level,
                              profession_experience = excluded.profession_experience,
                              updated_at = excluded.updated_at
                          """;
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setString(1, playerUuid.toString());
                    statement.setString(2, playerName);
                    statement.setString(3, profession.id());
                    statement.setInt(4, level);
                    statement.setLong(5, experience);
                    statement.setLong(6, System.currentTimeMillis());
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public ProfessionProgress findProfessionProgress(
            UUID playerUuid, ProfessionType profession
    ) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT profession_level, profession_experience, daily_experience
                     FROM cloudteam_profession_progress
                     WHERE player_uuid = ? AND profession = ?
                     """)) {
            statement.setString(1, playerUuid.toString());
            statement.setString(2, profession.id());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return new ProfessionProgress(profession, 1, 0L, 0L);
                }
                return new ProfessionProgress(
                        profession,
                        result.getInt("profession_level"),
                        result.getLong("profession_experience"),
                        result.getLong("daily_experience"));
            }
        }
    }

    public ProfessionGainResult gainProfessionExperience(
            UUID playerUuid,
            String playerName,
            ProfessionType profession,
            long amount,
            LocalDate date,
            ProfessionSettings settings
    ) throws SQLException {
        return gainProfessionExperience(playerUuid, playerName, profession, amount, date, settings, System.currentTimeMillis());
    }

    public ProfessionGainResult gainProfessionExperience(UUID playerUuid, String playerName,
            ProfessionType profession, long amount, LocalDate date, ProfessionSettings settings,
            long occurredAt) throws SQLException {
        if (amount <= 0L) {
            return new ProfessionGainResult(
                    ProfessionGainResult.Status.SUCCESS, 0L, 1, 1, 0L, 0L);
        }
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                ProfessionChangeRepository.lockMember(connection, playerUuid);
                boolean selected = false;
                try (var query = connection.prepareStatement(
                        "SELECT profession, profession_changed_at FROM cloudteam_player_profiles WHERE player_uuid=?"
                                + (database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL ? " FOR UPDATE" : ""))) {
                    query.setString(1, playerUuid.toString());
                    try (var rows = query.executeQuery()) {
                        selected = rows.next() && profession.id().equals(rows.getString(1)) && occurredAt > rows.getLong(2);
                    }
                }
                if (!selected || professionChangePending(connection, playerUuid)) {
                    connection.rollback();
                    return new ProfessionGainResult(ProfessionGainResult.Status.NOT_SELECTED, 0, 0, 0, 0, 0);
                }
                ensureProfessionProgress(connection, playerUuid, profession);
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? """
                          SELECT profession_level, profession_experience, daily_date,
                                 daily_experience
                          FROM cloudteam_profession_progress
                          WHERE player_uuid = ? AND profession = ? FOR UPDATE
                          """
                        : """
                          SELECT profession_level, profession_experience, daily_date,
                                 daily_experience
                          FROM cloudteam_profession_progress
                          WHERE player_uuid = ? AND profession = ?
                          """;
                int oldLevel;
                int level;
                long experience;
                long dailyExperience;
                String storedDate;
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, playerUuid.toString());
                    select.setString(2, profession.id());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new ProfessionGainResult(
                                    ProfessionGainResult.Status.STORAGE_ERROR,
                                    0L, 1, 1, 0L, 0L);
                        }
                        oldLevel = result.getInt("profession_level");
                        level = oldLevel;
                        experience = result.getLong("profession_experience");
                        storedDate = result.getString("daily_date");
                        dailyExperience = result.getLong("daily_experience");
                    }
                }
                if (level >= settings.maxLevel()) {
                    connection.rollback();
                    return new ProfessionGainResult(
                            ProfessionGainResult.Status.MAX_LEVEL,
                            0L, level, level, experience, dailyExperience);
                }
                if (!date.toString().equals(storedDate)) {
                    storedDate = date.toString();
                    dailyExperience = 0L;
                }
                long remaining = Math.max(0L,
                        settings.dailyExperienceCap() - dailyExperience);
                if (remaining <= 0L) {
                    connection.rollback();
                    return new ProfessionGainResult(
                            ProfessionGainResult.Status.DAILY_CAP_REACHED,
                            0L, level, level, experience, dailyExperience);
                }
                long gained = Math.min(amount, remaining);
                experience += gained;
                dailyExperience += gained;
                while (level < settings.maxLevel()) {
                    long required = settings.requiredExperience(level);
                    if (required <= 0L || experience < required) break;
                    experience -= required;
                    level++;
                }
                if (level >= settings.maxLevel()) {
                    level = settings.maxLevel();
                    experience = 0L;
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_profession_progress
                        SET profession_level = ?, profession_experience = ?,
                            daily_date = ?, daily_experience = ?, updated_at = ?
                        WHERE player_uuid = ? AND profession = ?
                        """)) {
                    update.setInt(1, level);
                    update.setLong(2, experience);
                    update.setString(3, storedDate);
                    update.setLong(4, dailyExperience);
                    update.setLong(5, System.currentTimeMillis());
                    update.setString(6, playerUuid.toString());
                    update.setString(7, profession.id());
                    update.executeUpdate();
                }
                try (PreparedStatement profile = connection.prepareStatement("""
                        UPDATE cloudteam_player_profiles
                        SET player_name = ?, profession_level = ?,
                            profession_experience = ?, updated_at = ?
                        WHERE player_uuid = ? AND profession = ?
                        """)) {
                    profile.setString(1, playerName);
                    profile.setInt(2, level);
                    profile.setLong(3, experience);
                    profile.setLong(4, System.currentTimeMillis());
                    profile.setString(5, playerUuid.toString());
                    profile.setString(6, profession.id());
                    profile.executeUpdate();
                }
                connection.commit();
                return new ProfessionGainResult(
                        ProfessionGainResult.Status.SUCCESS,
                        gained, oldLevel, level, experience, dailyExperience);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    private boolean professionChangePending(Connection connection, UUID uuid) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT payment_state FROM cloudteam_profession_changes WHERE player_uuid=?
                """)) {
            query.setString(1, uuid.toString());
            try (var rows = query.executeQuery()) {
                return rows.next() && !java.util.Set.of("COMMITTED", "CANCELLED", "REFUNDED").contains(rows.getString(1));
            }
        }
    }

    public boolean discoverBiome(UUID playerUuid, String biomeKey) throws SQLException {
        String sql = database.type()
                == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? "INSERT IGNORE INTO cloudteam_discovered_biomes"
                  + " (player_uuid, biome_key, discovered_at) VALUES (?, ?, ?)"
                : "INSERT OR IGNORE INTO cloudteam_discovered_biomes"
                  + " (player_uuid, biome_key, discovered_at) VALUES (?, ?, ?)";
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            statement.setString(2, biomeKey);
            statement.setLong(3, System.currentTimeMillis());
            return statement.executeUpdate() > 0;
        }
    }

    public boolean claimProfessionMilestone(
            UUID playerUuid,
            ProfessionType profession,
            int level
    ) throws SQLException {
        String sql = database.type()
                == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? "INSERT IGNORE INTO cloudteam_profession_milestones"
                  + " (player_uuid, profession, milestone_level, claimed_at)"
                  + " VALUES (?, ?, ?, ?)"
                : "INSERT OR IGNORE INTO cloudteam_profession_milestones"
                  + " (player_uuid, profession, milestone_level, claimed_at)"
                  + " VALUES (?, ?, ?, ?)";
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            statement.setString(2, profession.id());
            statement.setInt(3, level);
            statement.setLong(4, System.currentTimeMillis());
            return statement.executeUpdate() > 0;
        }
    }

    public MemberGainResult addMemberExperience(
            UUID playerUuid,
            long amount,
            LocalDate date,
            MemberSettings settings
    ) throws SQLException {
        return addMemberExperience(playerUuid, amount, date, settings, null, Long.MAX_VALUE);
    }

    public MemberGainResult addMemberExperience(
            UUID playerUuid, long amount, LocalDate date, MemberSettings settings,
            UUID expectedTeam, long joinedBefore
    ) throws SQLException {
        if (amount <= 0L) {
            return new MemberGainResult(
                    MemberGainResult.Status.SUCCESS, 0L, 1, 1, 0L, 0, "");
        }
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? """
                          SELECT m.team_id, m.joined_at, m.member_level, m.member_experience, m.daily_date,
                                 m.daily_experience, t.team_level, t.name AS team_name
                          FROM cloudteam_members m
                          JOIN cloudteam_teams t ON t.id = m.team_id
                          WHERE m.player_uuid = ? FOR UPDATE
                          """
                        : """
                          SELECT m.team_id, m.joined_at, m.member_level, m.member_experience, m.daily_date,
                                 m.daily_experience, t.team_level, t.name AS team_name
                          FROM cloudteam_members m
                          JOIN cloudteam_teams t ON t.id = m.team_id
                          WHERE m.player_uuid = ?
                          """;
                int oldLevel;
                int level;
                long experience;
                long dailyExperience;
                String storedDate;
                int teamLevel;
                String teamName;
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, playerUuid.toString());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new MemberGainResult(
                                    MemberGainResult.Status.NOT_IN_TEAM,
                                    0L, 1, 1, 0L, 0, "");
                        }
                        oldLevel = result.getInt("member_level");
                        // 已赚取的在线时间只属于原来的入队记录，不能补给退出后重入的新记录。
                        if (expectedTeam != null && (!expectedTeam.toString().equals(result.getString("team_id"))
                                || result.getLong("joined_at") > joinedBefore)) {
                            connection.rollback();
                            return new MemberGainResult(MemberGainResult.Status.NOT_IN_TEAM,
                                    0L, 1, 1, 0L, 0, "");
                        }
                        level = oldLevel;
                        experience = result.getLong("member_experience");
                        storedDate = result.getString("daily_date");
                        dailyExperience = result.getLong("daily_experience");
                        teamLevel = result.getInt("team_level");
                        teamName = result.getString("team_name");
                    }
                }
                int cap = Math.min(
                        settings.maxLevel(),
                        teamLevel * settings.levelsPerTeamLevel());
                if (level >= cap) {
                    connection.rollback();
                    return new MemberGainResult(
                            MemberGainResult.Status.TEAM_LEVEL_CAP_REACHED,
                            0L, level, level, experience, cap, teamName);
                }
                if (!date.toString().equals(storedDate)) {
                    storedDate = date.toString();
                    dailyExperience = 0L;
                }
                long remaining = Math.max(0L,
                        settings.dailyExperienceCap() - dailyExperience);
                if (remaining <= 0L) {
                    connection.rollback();
                    return new MemberGainResult(
                            MemberGainResult.Status.DAILY_CAP_REACHED,
                            0L, level, level, experience, cap, teamName);
                }
                long gained = Math.min(amount, remaining);
                experience += gained;
                dailyExperience += gained;
                while (level < cap) {
                    long required = settings.requiredExperience(level);
                    if (experience < required) break;
                    experience -= required;
                    level++;
                }
                if (level >= cap) {
                    level = cap;
                    experience = 0L;
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_members
                        SET member_level = ?, member_experience = ?,
                            daily_date = ?, daily_experience = ?
                        WHERE player_uuid = ?
                        """)) {
                    update.setInt(1, level);
                    update.setLong(2, experience);
                    update.setString(3, storedDate);
                    update.setLong(4, dailyExperience);
                    update.setString(5, playerUuid.toString());
                    update.executeUpdate();
                }
                connection.commit();
                return new MemberGainResult(
                        MemberGainResult.Status.SUCCESS,
                        gained, oldLevel, level, experience, cap, teamName);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public Optional<TeamRecord> findTeamByPlayer(UUID playerUuid) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                JOIN cloudteam_members m ON m.team_id = t.id
                WHERE m.player_uuid = ? AND t.status = 'ACTIVE'
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    public Optional<TeamRecord> findTeamById(UUID teamId) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                WHERE t.id = ? AND t.status = 'ACTIVE'
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    public List<TeamRecord> listActiveTeams(int limit, int offset) throws SQLException {
        // 全息榜维持等级排序，招募状态只影响大厅浏览排序。
        return listActiveTeams(limit, offset, TeamBrowseFilter.ALL, false);
    }

    public List<TeamRecord> listActiveTeams(
            int limit,
            int offset,
            TeamBrowseFilter filter
    ) throws SQLException {
        return listActiveTeams(limit, offset, filter, true);
    }

    private List<TeamRecord> listActiveTeams(
            int limit, int offset, TeamBrowseFilter filter, boolean recruitmentFirst
    ) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                WHERE t.status = 'ACTIVE'
                """ + filterCondition(filter)
                + (recruitmentFirst ? " ORDER BY t.recruiting DESC, " : " ORDER BY ") + """
                t.team_level DESC, t.created_at ASC, t.id ASC
                LIMIT ? OFFSET ?
                """;
        List<TeamRecord> teams = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, Math.max(1, limit));
            statement.setInt(2, Math.max(0, offset));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) teams.add(readTeam(result));
            }
        }
        return List.copyOf(teams);
    }

    public int countActiveTeams(TeamBrowseFilter filter) throws SQLException {
        String sql = "SELECT COUNT(*) FROM cloudteam_teams t WHERE t.status = 'ACTIVE'"
                + filterCondition(filter);
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            return result.next() ? result.getInt(1) : 0;
        }
    }

    public Optional<TeamExperienceResult> addTeamExperience(
            UUID teamId,
            long progress,
            TeamSettings settings
    ) throws SQLException {
        if (progress <= 0L) return Optional.empty();
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? """
                          SELECT name, team_total_experience
                          FROM cloudteam_teams WHERE id = ? FOR UPDATE
                          """
                        : """
                          SELECT name, team_total_experience
                          FROM cloudteam_teams WHERE id = ?
                          """;
                String teamName;
                int oldLevel;
                long totalExperience;
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, teamId.toString());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return Optional.empty();
                        }
                        teamName = result.getString("name");
                        totalExperience = result.getLong("team_total_experience");
                    }
                }
                oldLevel = settings.progression(totalExperience).level();
                long updatedTotal = settings.cappedTotalExperience(totalExperience > Long.MAX_VALUE - progress
                        ? Long.MAX_VALUE : totalExperience + progress);
                TeamProgression newProgression = settings.progression(updatedTotal);
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET team_level = ?, team_experience = ?, team_total_experience = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setInt(1, newProgression.level());
                    update.setLong(2, newProgression.experience());
                    update.setLong(3, updatedTotal);
                    update.setLong(4, System.currentTimeMillis());
                    update.setString(5, teamId.toString());
                    update.executeUpdate();
                }
                connection.commit();
                return Optional.of(new TeamExperienceResult(
                        teamId, teamName, progress, oldLevel, newProgression.level()));
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public List<TeamMember> listMembers(UUID teamId) throws SQLException {
        String sql = """
                SELECT m.*, COALESCE(p.profession, '') AS profession,
                       COALESCE(p.profession_level, 1) AS profession_level
                FROM cloudteam_members m
                LEFT JOIN cloudteam_player_profiles p ON p.player_uuid = m.player_uuid
                WHERE m.team_id = ?
                ORDER BY CASE m.team_role
                    WHEN 'LEADER' THEN 0
                    ELSE 1
                END, m.joined_at ASC
                """;
        List<TeamMember> members = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) members.add(readMember(result));
            }
        }
        return List.copyOf(members);
    }

    public Optional<TeamMember> findMember(UUID teamId, UUID playerUuid) throws SQLException {
        String sql = """
                SELECT m.*, COALESCE(p.profession, '') AS profession,
                       COALESCE(p.profession_level, 1) AS profession_level
                FROM cloudteam_members m
                LEFT JOIN cloudteam_player_profiles p ON p.player_uuid = m.player_uuid
                WHERE m.team_id = ? AND m.player_uuid = ?
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            statement.setString(2, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readMember(result)) : Optional.empty();
            }
        }
    }

    public TeamActionResult createInvitation(
            UUID teamId,
            UUID inviterUuid,
            UUID targetUuid,
            String targetName,
            long expiresAt
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember inviter = member(connection, teamId, inviterUuid).orElse(null);
                if (inviter == null) return rollback(connection, TeamActionResult.Status.NOT_IN_TEAM);
                if (inviter.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                TeamRecord team = team(connection, teamId).orElse(null);
                if (team == null) return rollback(connection, TeamActionResult.Status.NOT_FOUND);
                if (!team.recruiting()) {
                    return rollback(connection, TeamActionResult.Status.RECRUITING_CLOSED);
                }
                if (team.memberCount() >= team.memberLimit()) {
                    return rollback(connection, TeamActionResult.Status.TEAM_FULL);
                }
                if (hasMember(connection, targetUuid)) {
                    return rollback(connection,
                            TeamActionResult.Status.TARGET_ALREADY_IN_TEAM);
                }
                if (hasPendingInvitation(connection, teamId, targetUuid)) {
                    return rollback(connection, TeamActionResult.Status.DUPLICATE_PENDING);
                }
                long now = System.currentTimeMillis();
                String id = UUID.randomUUID().toString();
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO cloudteam_invitations
                            (id, team_id, inviter_uuid, target_uuid, invitation_status,
                             created_at, expires_at, resolved_at)
                        VALUES (?, ?, ?, ?, 'PENDING', ?, ?, NULL)
                        """)) {
                    insert.setString(1, id);
                    insert.setString(2, teamId.toString());
                    insert.setString(3, inviterUuid.toString());
                    insert.setString(4, targetUuid.toString());
                    insert.setLong(5, now);
                    insert.setLong(6, expiresAt);
                    insert.executeUpdate();
                }
                log(connection, teamId, inviterUuid, inviter.playerName(),
                        "INVITE", "邀请 " + targetName);
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public List<TeamInvitation> listInvitations(UUID targetUuid, long now) throws SQLException {
        String sql = """
                SELECT i.*, t.name AS team_name, m.player_name AS inviter_name,
                       t.leader_name, t.member_limit,
                       (SELECT COUNT(*) FROM cloudteam_members members WHERE members.team_id = t.id) AS member_count
                FROM cloudteam_invitations i
                JOIN cloudteam_teams t ON t.id = i.team_id
                JOIN cloudteam_members m ON m.player_uuid = i.inviter_uuid AND m.team_id = i.team_id
                WHERE i.target_uuid = ? AND i.invitation_status = 'PENDING'
                  AND i.expires_at > ? AND t.status = 'ACTIVE'
                ORDER BY i.created_at DESC
                """;
        List<TeamInvitation> invitations = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, targetUuid.toString());
            statement.setLong(2, now);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    invitations.add(new TeamInvitation(
                            UUID.fromString(result.getString("id")),
                            UUID.fromString(result.getString("team_id")),
                            result.getString("team_name"),
                            result.getString("inviter_name"),
                            UUID.fromString(result.getString("target_uuid")),
                            result.getLong("created_at"),
                            result.getLong("expires_at"), result.getString("leader_name"),
                            result.getInt("member_count"), result.getInt("member_limit")));
                }
            }
        }
        return List.copyOf(invitations);
    }

    public TeamActionResult resolveInvitation(
            UUID invitationId,
            UUID targetUuid,
            String targetName,
            boolean accept
    ) throws SQLException {
        return resolveInvitation(
                invitationId, targetUuid, targetName, accept, 0L);
    }

    public TeamActionResult resolveInvitation(
            UUID invitationId,
            UUID targetUuid,
            String targetName,
            boolean accept,
            long cooldownMillis
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                InvitationRow invitation = invitation(connection, invitationId);
                if (invitation == null || !invitation.targetUuid().equals(targetUuid)) {
                    return rollback(connection, TeamActionResult.Status.NOT_FOUND);
                }
                long now = System.currentTimeMillis();
                if (!"PENDING".equals(invitation.status()) || invitation.expiresAt() <= now) {
                    return rollback(connection, TeamActionResult.Status.EXPIRED);
                }
                if (accept) {
                    TeamActionResult join = joinTeam(
                            connection, invitation.teamId(), targetUuid, targetName,
                            cooldownMillis);
                    if (!join.success()) {
                        connection.rollback();
                        return join;
                    }
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_invitations
                        SET invitation_status = ?, resolved_at = ?
                        WHERE id = ? AND invitation_status = 'PENDING'
                        """)) {
                    update.setString(1, accept ? "ACCEPTED" : "DECLINED");
                    update.setLong(2, now);
                    update.setString(3, invitationId.toString());
                    update.executeUpdate();
                }
                log(connection, invitation.teamId(), targetUuid, targetName,
                        accept ? "JOIN_ACCEPT" : "INVITE_DECLINE",
                        accept ? "接受团队邀请" : "拒绝团队邀请");
                TeamRecord detailTeam = team(connection, invitation.teamId()).orElse(null);
                connection.commit();
                return new TeamActionResult(
                        TeamActionResult.Status.SUCCESS,
                        invitation.teamId(),
                        detailTeam == null ? null : detailTeam.name());
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult createApplication(
            UUID teamId,
            UUID playerUuid,
            String playerName,
            String message,
            long expiresAt
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamRecord team = team(connection, teamId).orElse(null);
                if (team == null) return rollback(connection, TeamActionResult.Status.NOT_FOUND);
                if (!team.recruiting()) {
                    return rollback(connection, TeamActionResult.Status.RECRUITING_CLOSED);
                }
                if (team.settings().joinMode()
                        != com.cloudxmc.cloudteam.model.TeamSettingsSnapshot.JoinMode.APPLICATION) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                if (team.memberCount() >= team.memberLimit()) {
                    return rollback(connection, TeamActionResult.Status.TEAM_FULL);
                }
                if (hasMember(connection, playerUuid)) {
                    return rollback(connection,
                            TeamActionResult.Status.TARGET_ALREADY_IN_TEAM);
                }
                if (hasPendingApplication(connection, teamId, playerUuid)) {
                    return rollback(connection, TeamActionResult.Status.DUPLICATE_PENDING);
                }
                PlayerProfile profile = profile(connection, playerUuid, playerName);
                long now = System.currentTimeMillis();
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO cloudteam_applications
                            (id, team_id, player_uuid, player_name, profession,
                             profession_level, message, application_status,
                             created_at, expires_at, resolved_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, NULL)
                        """)) {
                    insert.setString(1, UUID.randomUUID().toString());
                    insert.setString(2, teamId.toString());
                    insert.setString(3, playerUuid.toString());
                    insert.setString(4, playerName);
                    insert.setString(5,
                            profile.profession() == null ? "" : profile.profession().id());
                    insert.setInt(6, profile.professionLevel());
                    insert.setString(7, trim(message, 255));
                    insert.setLong(8, now);
                    insert.setLong(9, expiresAt);
                    insert.executeUpdate();
                }
                log(connection, teamId, playerUuid, playerName,
                        "APPLICATION", trim(message, 255));
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public List<TeamApplication> listApplications(UUID teamId, long now) throws SQLException {
        String sql = """
                SELECT * FROM cloudteam_applications
                WHERE team_id = ? AND application_status = 'PENDING'
                  AND expires_at > ?
                ORDER BY created_at ASC
                """;
        List<TeamApplication> applications = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            statement.setLong(2, now);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    applications.add(new TeamApplication(
                            UUID.fromString(result.getString("id")),
                            UUID.fromString(result.getString("team_id")),
                            UUID.fromString(result.getString("player_uuid")),
                            result.getString("player_name"),
                            result.getString("profession"),
                            result.getInt("profession_level"),
                            result.getString("message"),
                            result.getLong("created_at"),
                            result.getLong("expires_at")));
                }
            }
        }
        return List.copyOf(applications);
    }

    public List<TeamLogEntry> listLogs(UUID teamId, int limit) throws SQLException {
        return listLogs(teamId, limit, 0);
    }

    public List<TeamLogEntry> listLogs(UUID teamId, int limit, int offset) throws SQLException {
        String sql = """
                SELECT * FROM cloudteam_logs
                WHERE team_id = ?
                ORDER BY created_at DESC
                LIMIT ? OFFSET ?
                """;
        List<TeamLogEntry> logs = new ArrayList<>();
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            statement.setInt(2, Math.max(1, limit));
            statement.setInt(3, Math.max(0, offset));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    logs.add(new TeamLogEntry(
                            UUID.fromString(result.getString("id")),
                            UUID.fromString(result.getString("team_id")),
                            result.getString("actor_name"),
                            result.getString("action_type"),
                            result.getString("detail"),
                            result.getLong("created_at")));
                }
            }
        }
        return List.copyOf(logs);
    }

    public int countLogs(UUID teamId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM cloudteam_logs WHERE team_id = ?")) {
            statement.setString(1, teamId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }

    public TeamActionResult resolveApplication(
            UUID applicationId,
            UUID actorUuid,
            boolean accept
    ) throws SQLException {
        return resolveApplication(applicationId, actorUuid, accept, 0L);
    }

    public TeamActionResult resolveApplication(
            UUID applicationId,
            UUID actorUuid,
            boolean accept,
            long cooldownMillis
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                ApplicationRow application = application(connection, applicationId);
                if (application == null) {
                    return rollback(connection, TeamActionResult.Status.NOT_FOUND);
                }
                TeamMember actor = member(connection,
                        application.teamId(), actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                long now = System.currentTimeMillis();
                if (!"PENDING".equals(application.status())
                        || application.expiresAt() <= now) {
                    return rollback(connection, TeamActionResult.Status.EXPIRED);
                }
                if (accept) {
                    TeamActionResult join = joinTeam(connection, application.teamId(),
                            application.playerUuid(), application.playerName(),
                            cooldownMillis);
                    if (!join.success()) {
                        connection.rollback();
                        return join;
                    }
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_applications
                        SET application_status = ?, resolved_at = ?
                        WHERE id = ? AND application_status = 'PENDING'
                        """)) {
                    update.setString(1, accept ? "ACCEPTED" : "DECLINED");
                    update.setLong(2, now);
                    update.setString(3, applicationId.toString());
                    update.executeUpdate();
                }
                log(connection, application.teamId(), actorUuid, actor.playerName(),
                        accept ? "APPLICATION_ACCEPT" : "APPLICATION_DECLINE",
                        application.playerName());
                connection.commit();
                return new TeamActionResult(
                        TeamActionResult.Status.SUCCESS,
                        application.teamId(),
                        application.playerName());
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult transferLeader(
            UUID teamId,
            UUID actorUuid,
            UUID targetUuid
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                TeamMember target = member(connection, teamId, targetUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                if (targetUuid.equals(actorUuid)) {
                    return rollback(connection, TeamActionResult.Status.INVALID_TARGET);
                }
                if (target == null) {
                    return rollback(connection, TeamActionResult.Status.TARGET_NOT_MEMBER);
                }
                long now = System.currentTimeMillis();
                try (PreparedStatement team = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET leader_uuid = ?, leader_name = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    team.setString(1, targetUuid.toString());
                    team.setString(2, target.playerName());
                    team.setLong(3, now);
                    team.setString(4, teamId.toString());
                    team.executeUpdate();
                }
                updateRole(connection, teamId, actorUuid, TeamRole.MEMBER);
                updateRole(connection, teamId, targetUuid, TeamRole.LEADER);
                log(connection, teamId, actorUuid, actor.playerName(),
                        "TRANSFER", target.playerName());
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult kickMember(
            UUID teamId,
            UUID actorUuid,
            UUID targetUuid
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                TeamMember target = member(connection, teamId, targetUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                if (target == null) {
                    return rollback(connection, TeamActionResult.Status.TARGET_NOT_MEMBER);
                }
                if (target.role() == TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                resetPlayerProgression(connection, targetUuid);
                try (PreparedStatement delete = connection.prepareStatement("""
                        DELETE FROM cloudteam_members
                        WHERE team_id = ? AND player_uuid = ?
                        """)) {
                    delete.setString(1, teamId.toString());
                    delete.setString(2, targetUuid.toString());
                    delete.executeUpdate();
                }
                log(connection, teamId, actorUuid, actor.playerName(),
                        "KICK", target.playerName());
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult leaveTeam(
            UUID teamId,
            UUID playerUuid,
            String playerName
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember member = member(connection, teamId, playerUuid).orElse(null);
                if (member == null) {
                    return rollback(connection, TeamActionResult.Status.NOT_IN_TEAM);
                }
                if (member.role() == TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.LEADER_CANNOT_LEAVE);
                }
                resetPlayerProgression(connection, playerUuid);
                try (PreparedStatement delete = connection.prepareStatement("""
                        DELETE FROM cloudteam_members
                        WHERE team_id = ? AND player_uuid = ?
                        """)) {
                    delete.setString(1, teamId.toString());
                    delete.setString(2, playerUuid.toString());
                    delete.executeUpdate();
                }
                log(connection, teamId, playerUuid, playerName, "LEAVE", "主动退出团队");
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult disbandTeam(
            UUID teamId,
            UUID actorUuid
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement members = connection.prepareStatement(
                        "SELECT player_uuid FROM cloudteam_members WHERE team_id = ?")) {
                    members.setString(1, teamId.toString());
                    try (ResultSet result = members.executeQuery()) {
                        while (result.next()) {
                            resetPlayerProgression(
                                    connection,
                                    UUID.fromString(result.getString("player_uuid")));
                        }
                    }
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM cloudteam_teams WHERE id = ?")) {
                    delete.setString(1, teamId.toString());
                    delete.executeUpdate();
                }
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult updateNotice(
            UUID teamId, UUID actorUuid, String notice
    ) throws SQLException {
        return updateTeamText(teamId, actorUuid, "notice", trim(notice, 512), "NOTICE");
    }

    public com.cloudxmc.cloudteam.model.TeamNoticeMetadata noticeMetadata(UUID teamId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT notice_author_name, notice_updated_at FROM cloudteam_teams WHERE id = ?")) {
            statement.setString(1, teamId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? new com.cloudxmc.cloudteam.model.TeamNoticeMetadata(
                        result.getString(1), result.getLong(2)) : com.cloudxmc.cloudteam.model.TeamNoticeMetadata.empty();
            }
        }
    }

    public TeamActionResult updateDescription(
            UUID teamId, UUID actorUuid, String description
    ) throws SQLException {
        return updateTeamText(
                teamId, actorUuid, "description", trim(description, 512), "DESCRIPTION");
    }

    public TeamActionResult updateName(
            UUID teamId,
            UUID actorUuid,
            String name,
            String nameKey
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET name = ?, name_key = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setString(1, name);
                    update.setString(2, nameKey);
                    update.setLong(3, System.currentTimeMillis());
                    update.setString(4, teamId.toString());
                    update.executeUpdate();
                } catch (SQLException exception) {
                    if (isUniqueViolation(exception)) {
                        return rollback(connection, TeamActionResult.Status.NAME_DUPLICATE);
                    }
                    throw exception;
                }
                log(connection, teamId, actorUuid, actor.playerName(), "RENAME", name);
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult updateLogo(
            UUID teamId,
            UUID actorUuid,
            String logoData
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams SET logo_data = ?, updated_at = ? WHERE id = ?
                        """)) {
                    update.setString(1, logoData);
                    update.setLong(2, System.currentTimeMillis());
                    update.setString(3, teamId.toString());
                    update.executeUpdate();
                }
                log(connection, teamId, actorUuid, actor.playerName(), "LOGO",
                        logoData == null ? "默认队标" : "自定义队标");
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult updateSettings(
            UUID teamId,
            UUID actorUuid,
            com.cloudxmc.cloudteam.model.TeamSettingsSnapshot settings
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                // SQLite 在任何 SELECT 前取得写事务，避免旧读快照升级触发 SQLITE_BUSY。
                // 只在异步 SQL 线程等待，沿用连接 busy_timeout；不会占用玩家 Region。
                if (database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.SQLITE) {
                    try (var lock = connection.prepareStatement(
                            "UPDATE cloudteam_teams SET updated_at=updated_at WHERE id=?")) {
                        lock.setString(1, teamId.toString()); lock.executeUpdate();
                    }
                }
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET join_mode = ?, friendly_fire = ?, team_chat = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setString(1, settings.joinMode().name());
                    update.setInt(2, settings.friendlyFire() ? 1 : 0);
                    update.setInt(3, settings.teamChat() ? 1 : 0);
                    update.setLong(4, System.currentTimeMillis());
                    update.setString(5, teamId.toString());
                    update.executeUpdate();
                }
                log(connection, teamId, actorUuid, actor.playerName(),
                        "SETTINGS", settings.toString());
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult updateRecruiting(
            UUID teamId,
            UUID actorUuid,
            boolean recruiting
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET recruiting = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setInt(1, recruiting ? 1 : 0);
                    update.setLong(2, System.currentTimeMillis());
                    update.setString(3, teamId.toString());
                    update.executeUpdate();
                }
                log(connection, teamId, actorUuid, actor.playerName(),
                        "RECRUITING", recruiting ? "开启招募" : "停止招募");
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public TeamActionResult upgradeTier(
            UUID teamId,
            UUID actorUuid,
            int expectedLimit,
            int newLimit
    ) throws SQLException {
        if (expectedLimit < 3 || expectedLimit > 10
                || newLimit > 10 || newLimit <= expectedLimit) {
            return TeamActionResult.failure(TeamActionResult.Status.INVALID_TIER);
        }
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? "SELECT member_limit FROM cloudteam_teams WHERE id = ? FOR UPDATE"
                        : "SELECT member_limit FROM cloudteam_teams WHERE id = ?";
                int currentLimit;
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, teamId.toString());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            return rollback(connection, TeamActionResult.Status.NOT_FOUND);
                        }
                        currentLimit = result.getInt("member_limit");
                    }
                }
                if (currentLimit != expectedLimit || newLimit <= currentLimit) {
                    return rollback(connection, TeamActionResult.Status.INVALID_TIER);
                }
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET member_limit = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setInt(1, newLimit);
                    update.setLong(2, System.currentTimeMillis());
                    update.setString(3, teamId.toString());
                    update.executeUpdate();
                }
                log(connection, teamId, actorUuid, actor.playerName(),
                        "TIER", currentLimit + " -> " + newLimit);
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public Optional<TeamRecord> findTeamByNameKey(String nameKey) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                WHERE t.name_key = ? AND t.status IN ('ACTIVE', 'PAYMENT_PENDING')
                """;
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, nameKey);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    public ReservationResult reserveTeam(
            UUID playerUuid,
            String playerName,
            String name,
            String nameKey,
            TeamTier tier,
            long cost
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (hasMember(connection, playerUuid)) {
                    connection.rollback();
                    return ReservationResult.memberExists();
                }
                long cooldown = cooldownRemaining(
                        connection, playerUuid, System.currentTimeMillis());
                if (cooldown > 0L) {
                    connection.rollback();
                    return ReservationResult.cooldown(cooldown);
                }
                if (nameExists(connection, nameKey)) {
                    connection.rollback();
                    return ReservationResult.duplicateExists();
                }
                UUID teamId = UUID.randomUUID();
                String paymentId = UUID.randomUUID().toString();
                long now = System.currentTimeMillis();
                try (PreparedStatement insertTeam = connection.prepareStatement("""
                        INSERT INTO cloudteam_teams
                            (id, name, name_key, creator_uuid, creator_name,
                             leader_uuid, leader_name, member_limit, team_level,
                             team_experience, team_total_experience, notice, description, logo_data, status,
                             creation_cost, join_mode, friendly_fire, team_chat,
                             created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, 0, 0, '', '', NULL,
                                'PAYMENT_PENDING', ?, 'APPLICATION', 0, 1, ?, ?)
                        """)) {
                    insertTeam.setString(1, teamId.toString());
                    insertTeam.setString(2, name);
                    insertTeam.setString(3, nameKey);
                    insertTeam.setString(4, playerUuid.toString());
                    insertTeam.setString(5, playerName);
                    insertTeam.setString(6, playerUuid.toString());
                    insertTeam.setString(7, playerName);
                    insertTeam.setInt(8, tier.memberLimit());
                    insertTeam.setLong(9, cost);
                    insertTeam.setLong(10, now);
                    insertTeam.setLong(11, now);
                    insertTeam.executeUpdate();
                }
                try (PreparedStatement insertPayment = connection.prepareStatement("""
                        INSERT INTO cloudteam_creation_payments
                            (payment_id, team_id, player_uuid, cost, payment_state,
                             created_at, updated_at)
                        VALUES (?, ?, ?, ?, 'RESERVED', ?, ?)
                        """)) {
                    insertPayment.setString(1, paymentId);
                    insertPayment.setString(2, teamId.toString());
                    insertPayment.setString(3, playerUuid.toString());
                    insertPayment.setLong(4, cost);
                    insertPayment.setLong(5, now);
                    insertPayment.setLong(6, now);
                    insertPayment.executeUpdate();
                }
                connection.commit();
                return ReservationResult.success(teamId, paymentId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public void markPaymentWithdrawn(String paymentId) throws SQLException {
        updatePaymentState(paymentId, "WITHDRAWN");
    }

    public void markPaymentRefunded(String paymentId) throws SQLException {
        updatePaymentState(paymentId, "REFUNDED");
    }

    public void activateReservedTeam(
            UUID teamId,
            String paymentId,
            UUID playerUuid,
            String playerName
    ) throws SQLException {
        activateReservedTeam(teamId, paymentId, playerUuid, playerName, 0L);
    }

    public void activateReservedTeam(
            UUID teamId,
            String paymentId,
            UUID playerUuid,
            String playerName,
            long cooldownMillis
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                try (PreparedStatement team = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET status = 'ACTIVE', updated_at = ?
                        WHERE id = ? AND status = 'PAYMENT_PENDING'
                        """)) {
                    team.setLong(1, now);
                    team.setString(2, teamId.toString());
                    if (team.executeUpdate() != 1) {
                        throw new SQLException("待支付团队不存在或状态已变化");
                    }
                }
                try (PreparedStatement member = connection.prepareStatement("""
                        INSERT INTO cloudteam_members
                            (player_uuid, team_id, player_name, team_role,
                             member_level, member_experience, joined_at)
                        VALUES (?, ?, ?, 'LEADER', 1, 0, ?)
                        """)) {
                    member.setString(1, playerUuid.toString());
                    member.setString(2, teamId.toString());
                    member.setString(3, playerName);
                    member.setLong(4, now);
                    member.executeUpdate();
                }
                try (PreparedStatement payment = connection.prepareStatement("""
                        UPDATE cloudteam_creation_payments
                        SET payment_state = 'ACTIVE', updated_at = ?
                        WHERE payment_id = ?
                        """)) {
                    payment.setLong(1, now);
                    payment.setString(2, paymentId);
                    payment.executeUpdate();
                }
                if (cooldownMillis > 0L) {
                    setCooldown(connection, playerUuid, now + cooldownMillis);
                }
                connection.commit();
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    public void cancelReservation(UUID teamId, String paymentId) {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement payment = connection.prepareStatement(
                        "DELETE FROM cloudteam_creation_payments WHERE payment_id = ?")) {
                    payment.setString(1, paymentId);
                    payment.executeUpdate();
                }
                try (PreparedStatement team = connection.prepareStatement(
                        "DELETE FROM cloudteam_teams WHERE id = ? AND status = 'PAYMENT_PENDING'")) {
                    team.setString(1, teamId.toString());
                    team.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                rollbackQuietly(connection);
            } finally {
                restoreAutoCommit(connection);
            }
        } catch (SQLException ignored) {
            // 清理失败时保留 PAYMENT_PENDING，后续可由管理命令检查。
        }
    }

    public boolean hasCheckedIn(UUID playerUuid, LocalDate date) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM cloudteam_checkins WHERE player_uuid = ? AND checkin_date = ?")) {
            statement.setString(1, playerUuid.toString());
            statement.setString(2, date.toString());
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    public CheckinResult checkIn(
            UUID playerUuid,
            UUID teamId,
            LocalDate date,
            long progress,
            String lpGroup
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement member = connection.prepareStatement("""
                        SELECT 1 FROM cloudteam_members
                        WHERE player_uuid = ? AND team_id = ?
                        """)) {
                    member.setString(1, playerUuid.toString());
                    member.setString(2, teamId.toString());
                    try (ResultSet result = member.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new CheckinResult(
                                    CheckinResult.Status.NOT_IN_TEAM, 0L, 0, 0);
                        }
                    }
                }
                long now = System.currentTimeMillis();
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO cloudteam_checkins
                            (player_uuid, team_id, checkin_date, lp_group,
                             progress_awarded, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
                    insert.setString(1, playerUuid.toString());
                    insert.setString(2, teamId.toString());
                    insert.setString(3, date.toString());
                    insert.setString(4, lpGroup);
                    insert.setLong(5, progress);
                    insert.setLong(6, now);
                    insert.executeUpdate();
                } catch (SQLException duplicate) {
                    connection.rollback();
                    if (isUniqueViolation(duplicate)) {
                        return new CheckinResult(
                                CheckinResult.Status.ALREADY_CHECKED_IN, 0L, 0, 0);
                    }
                    throw duplicate;
                }

                int oldLevel;
                long totalExperience;
                String selectSql = database.type()
                        == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                        ? "SELECT team_total_experience FROM cloudteam_teams WHERE id = ? FOR UPDATE"
                        : "SELECT team_total_experience FROM cloudteam_teams WHERE id = ?";
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    select.setString(1, teamId.toString());
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return new CheckinResult(
                                    CheckinResult.Status.NOT_IN_TEAM, 0L, 0, 0);
                        }
                        totalExperience = result.getLong("team_total_experience");
                    }
                }
                oldLevel = teamSettings.progression(totalExperience).level();
                long updatedTotal = teamSettings.cappedTotalExperience(totalExperience > Long.MAX_VALUE - progress
                        ? Long.MAX_VALUE : totalExperience + progress);
                TeamProgression newProgression = teamSettings.progression(updatedTotal);
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE cloudteam_teams
                        SET team_level = ?, team_experience = ?, team_total_experience = ?, updated_at = ?
                        WHERE id = ?
                        """)) {
                    update.setInt(1, newProgression.level());
                    update.setLong(2, newProgression.experience());
                    update.setLong(3, updatedTotal);
                    update.setLong(4, now);
                    update.setString(5, teamId.toString());
                    update.executeUpdate();
                }
                connection.commit();
                return new CheckinResult(
                        CheckinResult.Status.SUCCESS, progress, oldLevel, newProgression.level());
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    private TeamActionResult updateTeamText(
            UUID teamId,
            UUID actorUuid,
            String column,
            String value,
            String action
    ) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                TeamMember actor = member(connection, teamId, actorUuid).orElse(null);
                if (actor == null || actor.role() != TeamRole.LEADER) {
                    return rollback(connection, TeamActionResult.Status.NO_PERMISSION);
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE cloudteam_teams SET " + column + " = ?, updated_at = ? WHERE id = ?")) {
                    update.setString(1, value);
                    update.setLong(2, System.currentTimeMillis());
                    update.setString(3, teamId.toString());
                    update.executeUpdate();
                }
                if ("NOTICE".equals(action)) {
                    try (PreparedStatement metadata = connection.prepareStatement(
                            "UPDATE cloudteam_teams SET notice_author_name = ?, notice_updated_at = ? WHERE id = ?")) {
                        metadata.setString(1, actor.playerName());
                        metadata.setLong(2, System.currentTimeMillis());
                        metadata.setString(3, teamId.toString());
                        metadata.executeUpdate();
                    }
                }
                log(connection, teamId, actorUuid, actor.playerName(), action, value);
                connection.commit();
                return TeamActionResult.success(teamId);
            } catch (SQLException exception) {
                rollbackQuietly(connection);
                throw exception;
            } finally {
                restoreAutoCommit(connection);
            }
        }
    }

    private void ensureProfessionProgress(
            Connection connection,
            UUID playerUuid,
            ProfessionType profession
    ) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO cloudteam_profession_progress
                    (player_uuid, profession, profession_level, profession_experience,
                     daily_date, daily_experience, updated_at)
                VALUES (?, ?, 1, 0, '', 0, ?)
                """)) {
            insert.setString(1, playerUuid.toString());
            insert.setString(2, profession.id());
            insert.setLong(3, System.currentTimeMillis());
            try {
                insert.executeUpdate();
            } catch (SQLException duplicate) {
                if (!isUniqueViolation(duplicate)) throw duplicate;
            }
        }
    }

    void resetPlayerProgression(
            Connection connection,
            UUID playerUuid
    ) throws SQLException {
        try (PreparedStatement reset = connection.prepareStatement("""
                UPDATE cloudteam_profession_progress
                SET profession_level = 1, profession_experience = 0,
                    daily_date = '', daily_experience = 0, updated_at = ?
                WHERE player_uuid = ?
                """)) {
            reset.setLong(1, System.currentTimeMillis());
            reset.setString(2, playerUuid.toString());
            reset.executeUpdate();
        }
        try (PreparedStatement profile = connection.prepareStatement(
                "DELETE FROM cloudteam_player_profiles WHERE player_uuid = ?")) {
            profile.setString(1, playerUuid.toString());
            profile.executeUpdate();
        }
        try (PreparedStatement biomes = connection.prepareStatement(
                "DELETE FROM cloudteam_discovered_biomes WHERE player_uuid = ?")) {
            biomes.setString(1, playerUuid.toString());
            biomes.executeUpdate();
        }
        try (PreparedStatement milestones = connection.prepareStatement(
                "DELETE FROM cloudteam_profession_milestones WHERE player_uuid = ?")) {
            milestones.setString(1, playerUuid.toString());
            milestones.executeUpdate();
        }
        try (PreparedStatement tasks = connection.prepareStatement(
                "DELETE FROM cloudteam_tasks WHERE player_uuid = ? AND task_status <> 'COMPLETED'")) {
            tasks.setString(1, playerUuid.toString());
            tasks.executeUpdate();
        }
    }

    private TeamActionResult joinTeam(
            Connection connection,
            UUID teamId,
            UUID playerUuid,
            String playerName,
            long cooldownMillis
    ) throws SQLException {
        PlayerProfile profile = profile(connection, playerUuid, playerName);
        if (profile.profession() == null) {
            return TeamActionResult.failure(
                    TeamActionResult.Status.PROFESSION_REQUIRED);
        }
        if (member(connection, teamId, playerUuid).isPresent()) {
            return TeamActionResult.failure(
                    TeamActionResult.Status.TARGET_ALREADY_IN_TEAM);
        }
        TeamRecord team = team(connection, teamId).orElse(null);
        if (team == null) return TeamActionResult.failure(TeamActionResult.Status.NOT_FOUND);
        if (!team.recruiting()) {
            return TeamActionResult.failure(TeamActionResult.Status.RECRUITING_CLOSED);
        }
        if (team.memberCount() >= team.memberLimit()) {
            return TeamActionResult.failure(TeamActionResult.Status.TEAM_FULL);
        }
        long now = System.currentTimeMillis();
        long cooldown = cooldownRemaining(connection, playerUuid, now);
        if (cooldown > 0L) {
            return new TeamActionResult(
                    TeamActionResult.Status.COOLDOWN,
                    teamId,
                    String.valueOf(cooldown));
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO cloudteam_members
                    (player_uuid, team_id, player_name, team_role,
                     member_level, member_experience, joined_at)
                VALUES (?, ?, ?, 'MEMBER', 1, 0, ?)
                """)) {
            insert.setString(1, playerUuid.toString());
            insert.setString(2, teamId.toString());
            insert.setString(3, playerName);
            insert.setLong(4, now);
            insert.executeUpdate();
        } catch (SQLException exception) {
            if (isUniqueViolation(exception)) {
                return TeamActionResult.failure(
                        TeamActionResult.Status.TARGET_ALREADY_IN_TEAM);
            }
            throw exception;
        }
        if (cooldownMillis > 0L) {
            setCooldown(connection, playerUuid, now + cooldownMillis);
        }
        return TeamActionResult.success(teamId);
    }

    private Optional<TeamMember> member(
            Connection connection, UUID teamId, UUID playerUuid
    ) throws SQLException {
        String sql = """
                SELECT m.*, COALESCE(p.profession, '') AS profession,
                       COALESCE(p.profession_level, 1) AS profession_level
                FROM cloudteam_members m
                LEFT JOIN cloudteam_player_profiles p ON p.player_uuid = m.player_uuid
                WHERE m.team_id = ? AND m.player_uuid = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            statement.setString(2, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readMember(result)) : Optional.empty();
            }
        }
    }

    private Optional<TeamRecord> team(Connection connection, UUID teamId) throws SQLException {
        String sql = """
                SELECT t.*,
                       (SELECT COUNT(*) FROM cloudteam_members cm WHERE cm.team_id = t.id)
                           AS member_count
                FROM cloudteam_teams t
                WHERE t.id = ? AND t.status = 'ACTIVE'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teamId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        }
    }

    private PlayerProfile profile(
            Connection connection, UUID playerUuid, String playerName
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT profession, profession_level, profession_experience
                FROM cloudteam_player_profiles WHERE player_uuid = ?
                """)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return PlayerProfile.empty(playerUuid, playerName);
                return new PlayerProfile(
                        playerUuid,
                        playerName,
                        ProfessionType.byId(result.getString("profession")).orElse(null),
                        result.getInt("profession_level"),
                        result.getLong("profession_experience"));
            }
        }
    }

    private boolean hasPendingInvitation(
            Connection connection, UUID teamId, UUID targetUuid
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT 1 FROM cloudteam_invitations
                WHERE team_id = ? AND target_uuid = ? AND invitation_status = 'PENDING'
                  AND expires_at > ?
                """)) {
            statement.setString(1, teamId.toString());
            statement.setString(2, targetUuid.toString());
            statement.setLong(3, System.currentTimeMillis());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean hasPendingApplication(
            Connection connection, UUID teamId, UUID playerUuid
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT 1 FROM cloudteam_applications
                WHERE team_id = ? AND player_uuid = ? AND application_status = 'PENDING'
                  AND expires_at > ?
                """)) {
            statement.setString(1, teamId.toString());
            statement.setString(2, playerUuid.toString());
            statement.setLong(3, System.currentTimeMillis());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private InvitationRow invitation(Connection connection, UUID invitationId)
            throws SQLException {
        String selectSql = database.type()
                == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? "SELECT * FROM cloudteam_invitations WHERE id = ? FOR UPDATE"
                : "SELECT * FROM cloudteam_invitations WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(selectSql)) {
            statement.setString(1, invitationId.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                return new InvitationRow(
                        UUID.fromString(result.getString("team_id")),
                        UUID.fromString(result.getString("target_uuid")),
                        result.getString("invitation_status"),
                        result.getLong("expires_at"));
            }
        }
    }

    private ApplicationRow application(Connection connection, UUID applicationId)
            throws SQLException {
        String selectSql = database.type()
                == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? "SELECT * FROM cloudteam_applications WHERE id = ? FOR UPDATE"
                : "SELECT * FROM cloudteam_applications WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(selectSql)) {
            statement.setString(1, applicationId.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                return new ApplicationRow(
                        UUID.fromString(result.getString("team_id")),
                        UUID.fromString(result.getString("player_uuid")),
                        result.getString("player_name"),
                        result.getString("application_status"),
                        result.getLong("expires_at"));
            }
        }
    }

    private void updateRole(
            Connection connection, UUID teamId, UUID playerUuid, TeamRole role
    ) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("""
                UPDATE cloudteam_members SET team_role = ?
                WHERE team_id = ? AND player_uuid = ?
                """)) {
            update.setString(1, role.name());
            update.setString(2, teamId.toString());
            update.setString(3, playerUuid.toString());
            update.executeUpdate();
        }
    }

    private void log(
            Connection connection,
            UUID teamId,
            UUID actorUuid,
            String actorName,
            String action,
            String detail
    ) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO cloudteam_logs
                    (id, team_id, actor_uuid, actor_name, action_type, detail, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, UUID.randomUUID().toString());
            insert.setString(2, teamId.toString());
            insert.setString(3, actorUuid.toString());
            insert.setString(4, actorName);
            insert.setString(5, action);
            insert.setString(6, trim(detail, 512));
            insert.setLong(7, System.currentTimeMillis());
            insert.executeUpdate();
        }
    }

    private TeamMember readMember(ResultSet result) throws SQLException {
        return new TeamMember(
                UUID.fromString(result.getString("player_uuid")),
                UUID.fromString(result.getString("team_id")),
                result.getString("player_name"),
                "LEADER".equalsIgnoreCase(result.getString("team_role"))
                        ? TeamRole.LEADER : TeamRole.MEMBER,
                result.getInt("member_level"),
                result.getLong("member_experience"),
                result.getString("profession"),
                result.getInt("profession_level"),
                result.getLong("joined_at"));
    }

    private TeamActionResult rollback(
            Connection connection, TeamActionResult.Status status
    ) throws SQLException {
        connection.rollback();
        return TeamActionResult.failure(status);
    }

    private String trim(String value, int maxLength) {
        if (value == null) return "";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private boolean hasMember(Connection connection, UUID playerUuid) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM cloudteam_members WHERE player_uuid = ?")) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean nameExists(Connection connection, String nameKey) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT 1 FROM cloudteam_teams
                WHERE name_key = ? AND status IN ('ACTIVE', 'PAYMENT_PENDING')
                """)) {
            statement.setString(1, nameKey);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private void updatePaymentState(String paymentId, String state) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE cloudteam_creation_payments
                     SET payment_state = ?, updated_at = ?
                     WHERE payment_id = ?
                     """)) {
            statement.setString(1, state);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, paymentId);
            statement.executeUpdate();
        }
    }

    private TeamRecord readTeam(ResultSet result) throws SQLException {
        long totalExperience = result.getLong("team_total_experience");
        TeamProgression progression = teamSettings.progression(totalExperience);
        return new TeamRecord(
                UUID.fromString(result.getString("id")),
                result.getString("name"),
                result.getString("name_key"),
                UUID.fromString(result.getString("creator_uuid")),
                result.getString("creator_name"),
                UUID.fromString(result.getString("leader_uuid")),
                result.getString("leader_name"),
                result.getInt("member_limit"),
                progression.level(),
                progression.experience(),
                progression.totalExperience(),
                result.getString("notice"),
                result.getString("description"),
                result.getString("logo_data"),
                new TeamSettingsSnapshot(
                        "INVITE".equalsIgnoreCase(result.getString("join_mode"))
                                ? TeamSettingsSnapshot.JoinMode.INVITE
                                : TeamSettingsSnapshot.JoinMode.APPLICATION,
                        result.getInt("friendly_fire") != 0,
                        result.getInt("team_chat") != 0),
                result.getInt("recruiting") != 0,
                result.getInt("member_count"),
                result.getLong("created_at"),
                result.getLong("updated_at"));
    }

    public long membershipCooldownRemaining(UUID playerUuid) throws SQLException {
        try (Connection connection = database.openConnection()) {
            return cooldownRemaining(
                    connection, playerUuid, System.currentTimeMillis());
        }
    }

    private long cooldownRemaining(
            Connection connection,
            UUID playerUuid,
            long now
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT allow_after FROM cloudteam_membership_cooldowns
                WHERE player_uuid = ?
                """)) {
            statement.setString(1, playerUuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Math.max(0L, result.getLong("allow_after") - now)
                        : 0L;
            }
        }
    }

    private void setCooldown(
            Connection connection,
            UUID playerUuid,
            long allowAfter
    ) throws SQLException {
        String sql = database.type() == com.cloudxmc.cloudteam.config.StorageSettings.Type.MYSQL
                ? """
                  INSERT INTO cloudteam_membership_cooldowns(player_uuid, allow_after)
                  VALUES (?, ?)
                  ON DUPLICATE KEY UPDATE allow_after = VALUES(allow_after)
                  """
                : """
                  INSERT INTO cloudteam_membership_cooldowns(player_uuid, allow_after)
                  VALUES (?, ?)
                  ON CONFLICT(player_uuid) DO UPDATE SET
                      allow_after = excluded.allow_after
                  """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerUuid.toString());
            statement.setLong(2, allowAfter);
            statement.executeUpdate();
        }
    }

    private String filterCondition(TeamBrowseFilter filter) {
        return switch (filter) {
            case ALL -> "";
            case RECRUITING -> """
                     AND t.recruiting = 1
                     AND (SELECT COUNT(*) FROM cloudteam_members cm
                          WHERE cm.team_id = t.id) < t.member_limit
                    """;
            case FULL -> """
                     AND (SELECT COUNT(*) FROM cloudteam_members cm
                          WHERE cm.team_id = t.id) >= t.member_limit
                    """;
            default -> filter.capacity() > 0
                    ? " AND t.member_limit = " + filter.capacity() + "\n"
                    : "";
        };
    }

    private boolean isUniqueViolation(SQLException exception) {
        return "23505".equals(exception.getSQLState())
                || exception.getMessage() != null
                && exception.getMessage().toLowerCase(java.util.Locale.ROOT)
                .contains("unique");
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private void restoreAutoCommit(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }

    public record ReservationResult(
            boolean success,
            boolean alreadyInTeam,
            boolean duplicateName,
            boolean cooldown,
            long cooldownMillis,
            UUID teamId,
            String paymentId
    ) {
        public static ReservationResult success(UUID teamId, String paymentId) {
            return new ReservationResult(
                    true, false, false, false, 0L, teamId, paymentId);
        }

        public static ReservationResult memberExists() {
            return new ReservationResult(
                    false, true, false, false, 0L, null, null);
        }

        public static ReservationResult duplicateExists() {
            return new ReservationResult(
                    false, false, true, false, 0L, null, null);
        }

        public static ReservationResult cooldown(long remainingMillis) {
            return new ReservationResult(
                    false, false, false, true,
                    Math.max(0L, remainingMillis), null, null);
        }
    }

    private record InvitationRow(
            UUID teamId,
            UUID targetUuid,
            String status,
            long expiresAt
    ) {
    }

    private record ApplicationRow(
            UUID teamId,
            UUID playerUuid,
            String playerName,
            String status,
            long expiresAt
    ) {
    }
}
