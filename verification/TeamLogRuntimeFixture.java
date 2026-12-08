import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;

/** 仅在停服的 ce-runtime 隔离库中准备旧格式日志，随后可按固定 ID 撤回。 */
public final class TeamLogRuntimeFixture {
    public static void main(String[] args) throws Exception {
        Path file=Path.of("../ce-runtime/plugins/CloudTeam/cloudteam.db").toAbsolutePath().normalize();
        if(!file.endsWith(Path.of("ce-runtime/plugins/CloudTeam/cloudteam.db"))) throw new IllegalArgumentException("Wrong fixture directory");
        Class.forName("org.sqlite.JDBC");
        String player=UUID.nameUUIDFromBytes("OfflinePlayer:VarietyCheck".getBytes(StandardCharsets.UTF_8)).toString();
        String[][] rows={
                {"SETTINGS","TeamSettingsSnapshot[joinMode=INVITE, friendlyFire=false, teamChat=true]"},
                {"RECRUITING","停止招募"}, {"TIER","3 -> 5"},
                {"RENAME","<gradient:#FFD36E:#FF8A65>云朵</gradient>"},
                {"NOTICE","公告 \\<red>原文"}, {"INVITE","邀请 Friend"},
                {"APPLICATION_ACCEPT","Friend"}, {"APPLICATION","一起玩 <red>原文"},
                {"KICK","Friend"}, {"FUTURE_ACTION","InternalRecord[foo=true]"},
                {"DESCRIPTION","§6旧色描述"}, {"LEAVE","主动退出团队"}
        };
        try(var connection=DriverManager.getConnection("jdbc:sqlite:"+file)) {
            String team;
            try(var query=connection.prepareStatement("SELECT team_id FROM cloudteam_members WHERE player_uuid=?")) {
                query.setString(1,player);
                try(var result=query.executeQuery()) {
                    if(!result.next()) throw new IllegalStateException("No isolated test team");
                    team=result.getString(1);
                }
            }
            connection.setAutoCommit(false);
            for(int i=0;i<rows.length;i++) {
                String id=UUID.nameUUIDFromBytes(("CloudTeamLogRuntime:"+i).getBytes(StandardCharsets.UTF_8)).toString();
                try(var delete=connection.prepareStatement("DELETE FROM cloudteam_logs WHERE id=?")) {
                    delete.setString(1,id);delete.executeUpdate();
                }
                if(args.length>0&&args[0].equals("clean")) continue;
                try(var insert=connection.prepareStatement("INSERT INTO cloudteam_logs (id,team_id,actor_uuid,actor_name,action_type,detail,created_at) VALUES (?,?,?,?,?,?,?)")) {
                    insert.setString(1,id);insert.setString(2,team);insert.setString(3,player);insert.setString(4,"VarietyCheck");
                    insert.setString(5,rows[i][0]);insert.setString(6,rows[i][1]);insert.setLong(7,System.currentTimeMillis()-i*1000L);
                    insert.executeUpdate();
                }
            }
            connection.commit();
        }
        System.out.println("Isolated legacy log fixture "+(args.length>0?"cleaned":"ready")+": 12 rows.");
    }
}
