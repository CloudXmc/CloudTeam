import com.cloudxmc.cloudteam.config.TeamChatSettings;
import com.cloudxmc.cloudteam.service.TeamChatRateLimiter;
import java.util.UUID;
import java.util.concurrent.*;

public final class CloudTeamChatVerification {
    public static void main(String[] args) throws Exception {
        var defaults = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                new java.io.File("src/main/resources/messages.yml"));
        var oldMessages = new org.bukkit.configuration.file.YamlConfiguration();
        oldMessages.setDefaults(defaults);
        var messages = new com.cloudxmc.cloudteam.config.MessageService(null);
        var field = messages.getClass().getDeclaredField("messages");
        field.setAccessible(true); field.set(messages, oldMessages);
        require(messages.plain("team-chat.spy-format", java.util.Map.of("team","测试", "player","玩家", "message","内容"))
                .contains("团队监听"), "旧配置屏蔽新增消息默认值");
        require(messages.plain("truly-missing",java.util.Map.of()).equals("truly-missing"),"真正缺少键时未安全回退");
        var settings = new TeamChatSettings(true,1000,8000,4,15000,120,true);
        var guard = new TeamChatRateLimiter(settings);
        UUID uuid = UUID.randomUUID();
        allow(guard,uuid,"第一条",0);
        require(guard.accept(uuid,"第二条",999,false).reason()==TeamChatRateLimiter.Reason.INTERVAL,"间隔可绕过");
        require(guard.accept(uuid," 第 一 条 ",1000,false).reason()==TeamChatRateLimiter.Reason.DUPLICATE,"空格重复未限制");
        allow(guard,uuid,"第二条",1000); allow(guard,uuid,"第三条",2000); allow(guard,uuid,"第四条",3000);
        require(guard.accept(uuid,"第五条",4000,false).reason()==TeamChatRateLimiter.Reason.BURST,"窗口上限失效");
        allow(guard,uuid,"第五条",8000);
        require(guard.accept(uuid,"第五条",9000,false).reason()==TeamChatRateLimiter.Reason.DUPLICATE,"重复限制失效");
        allow(guard,uuid,"第五条",23000);
        UUID other = UUID.randomUUID(); allow(guard,other,"ＡＢＣ",0);
        require(guard.accept(other,"abc",1000,false).reason()==TeamChatRateLimiter.Reason.DUPLICATE,"全角大小写可绕过");
        require(guard.accept(other,"",1000,true).reason()==TeamChatRateLimiter.Reason.EMPTY,"空内容通过");
        require(guard.accept(other,"字".repeat(121),1000,true).reason()==TeamChatRateLimiter.Reason.TOO_LONG,"权限绕过长度");
        require(guard.accept(other,"abc",1000,true).reason()==TeamChatRateLimiter.Reason.ALLOWED,"授权绕过无效");
        guard.clear(uuid); allow(guard,uuid,"第一条",0);
        UUID concurrent = UUID.randomUUID();
        try (var pool = Executors.newFixedThreadPool(8)) {
            var futures = java.util.stream.IntStream.range(0,8).mapToObj(i -> pool.submit(
                    () -> guard.accept(concurrent,"消息"+i,0,false).reason())).toList();
            long allowed=0;
            for (var future:futures) if(future.get()==TeamChatRateLimiter.Reason.ALLOWED) allowed++;
            require(allowed==1,"并发发言绕过间隔");
        }
        guard.clear(); require(guard.trackedPlayers()==0,"限流缓存未清理");
        System.out.println("CloudTeam chat: interval, rolling window, duplicate, normalization, permission, concurrency and cleanup OK");
    }
    private static void allow(TeamChatRateLimiter limiter,UUID uuid,String text,long now) {
        require(limiter.accept(uuid,text,now,false).reason()==TeamChatRateLimiter.Reason.ALLOWED,"正常消息被拦");
    }
    private static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
}
