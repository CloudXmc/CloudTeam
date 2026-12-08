# CloudTeam 公共 API

CloudTeam 启动后会通过 Bukkit `ServicesManager` 注册只读服务 `CloudTeamApi`。
接口返回不可变数据快照，所有数据库读取均通过 `CompletableFuture` 异步完成；不要在回调中阻塞等待结果。

## 获取服务

```java
import com.cloudxmc.cloudteam.api.CloudTeamApi;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;

RegisteredServiceProvider<CloudTeamApi> registration = Bukkit.getServicesManager()
        .getRegistration(CloudTeamApi.class);
if (registration == null) {
    // CloudTeam 未安装或尚未启用
    return;
}
CloudTeamApi cloudTeam = registration.getProvider();
```

## 查询玩家职业和团队

```java
cloudTeam.getPlayerData(playerUuid).thenAccept(data -> {
    data.profession().ifPresent(profession -> {
        String id = profession.id();
        String name = profession.name();
        int level = profession.level();
    });
    data.team().ifPresent(team -> {
        String teamName = team.name();
        int level = team.level();
    });
}).exceptionally(error -> {
    // 数据库暂不可用时记录或忽略错误
    return null;
});
```

也可以只读取一个部分：

```java
cloudTeam.getProfession(playerUuid); // CompletableFuture<Optional<ProfessionData>>
cloudTeam.getTeam(playerUuid);       // CompletableFuture<Optional<TeamData>>
```

`ProfessionData`、`TeamData` 和 `PlayerData` 都是只读 record。玩家没有选择职业或没有加入团队时，对应的 `Optional` 为空。API 不提供绕过 CloudTeam 业务校验的写入方法。
