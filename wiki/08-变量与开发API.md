# 变量与开发 API

[返回目录](README.md)

## 1. PlaceholderAPI

安装PlaceholderAPI后CloudTeam注册`cloudteam`内部扩展，不需要下载一个名为cloudteam的eCloud扩展。数据来自在线玩家缓存，刚上线/更新后的异步刷新可能有延迟；未知或未缓存值可能为空。

| 变量 | 内容 |
| --- | --- |
| `%cloudteam_team_name%` | 带颜色团队名，不附带方括号 |
| `%cloudteam_team_name_plain%` | 无颜色纯团队名 |
| `%cloudteam_show_name%` | 带配置前后缀的显示名，无团队时用default |
| `%cloudteam_team_name_bracketed%` | 与show_name同类的带边框显示名 |
| `%cloudteam_leader_name%` | 队长名 |
| `%cloudteam_member_count%` | 当前成员数 |
| `%cloudteam_member_limit%` | 普通团队容量，不是比赛队内人数上限 |
| `%cloudteam_team_level%` | 团队等级 |
| `%cloudteam_team_required%` | 当前团队等级升下一级所需的完整门槛，满级0；不是剩余成长 |
| `%cloudteam_team_total_experience%` | 团队累计成长 |
| `%cloudteam_member_level%` | 个人成员等级 |
| `%cloudteam_member_level_cap%` | 当前团队允许的成员等级上限 |
| `%cloudteam_health_bonus%` | 团队额外生命，单位点 |
| `%cloudteam_profession%` | 当前职业英文ID |
| `%cloudteam_profession_name%` | 当前职业中文名 |
| `%cloudteam_profession_level%` | 当前职业等级 |
| `%cloudteam_profession_experience%` | 当前存储的职业经验进度 |
| `%cloudteam_lp_group%` | 解析得到的LP主组名称 |
| `%cloudteam_checkin_status%` | 当前是“请前往团队签到页查看”的引导文本，不是实时已签到布尔值 |

实时签到状态以签到菜单的数据库查询为准，不要用`%cloudteam_checkin_status%`做发奖条件。

主配置边框：

```yaml
placeholders:
  default: ''
  prefixBrackets: '&7[&f'
  suffixBrackets: '&7]'
```

没有团队默认不显示任何内容。希望不带边框时直接用`team_name`或`team_name_plain`，不要在调用插件里重复套一次方括号。

玩家名后灰色职业名的配置思路：

```text
玩家名 &7[%cloudteam_profession_name%]
```

“玩家名”要换成目标聊天/TAB/排行榜插件自己支持的玩家变量；CloudTeam不会为它创建通用的`%player%`变量。目标插件也需要支持PAPI解析和`&`颜色。

调试示例：

```text
/papi parse me %cloudteam_team_name_plain%
/papi parse me %cloudteam_profession_name%
/papi parse me %cloudteam_profession_level%
```

## 2. 获取只读API

包名：`com.cloudxmc.cloudteam.api`。插件启用时通过Bukkit`ServicesManager`注册`CloudTeamApi`，查询返回`CompletableFuture`和不可变record快照。

在你的插件`plugin.yml`声明：

```yaml
softdepend: [CloudTeam]
```

如果没有CloudTeam就无法提供你的插件功能，可使用`depend: [CloudTeam]`。编译时引用CloudTeam JAR/API，依赖设`provided`或`compileOnly`，不要把CloudTeam类复制、shade进自己的JAR，避免服务接口类身份不一致。

```java
import com.cloudxmc.cloudteam.api.CloudTeamApi;
import org.bukkit.Bukkit;

var registration = Bukkit.getServicesManager()
        .getRegistration(CloudTeamApi.class);
if (registration == null) {
    getLogger().warning("CloudTeam尚未可用");
    return;
}
CloudTeamApi api = registration.getProvider();
```

服务已注册仍可能处于数据库初始化中；调用失败通过Future异常返回。不要只凭“插件启用”假定所有查询都已完成。

## 3. 接口

```java
CompletableFuture<PlayerData> getPlayerData(UUID playerUuid);
CompletableFuture<Optional<ProfessionData>> getProfession(UUID playerUuid);
CompletableFuture<Optional<TeamData>> getTeam(UUID playerUuid);
```

支持按UUID读取包括离线玩家的数据。没有职业/团队时对应Optional为空；不要向接口传null UUID。API目前只读，没有创建团队、加经验、扣款、发奖或改比赛状态的公开写接口。

### 数据结构

| record | 字段 |
| --- | --- |
| `PlayerData` | playerUuid、playerName、profession、team |
| `ProfessionData` | id、name、level、experience |
| `TeamData` | teamId、name、leaderUuid、leaderName、memberCount、memberLimit、level、totalExperience、recruiting |

`TeamData.name()`是团队存储的显示名，可能包含MiniMessage颜色；下游按目标格式转换，避免把标签直接印到只支持`&`颜色的文本框。

## 4. Folia调用示例

本例放在你自己的插件类中，`this`是调用方JavaPlugin。在玩家所属线程先获取UUID，再异步查询；回调仅处理快照，写回玩家时使用其Entity调度器：

```java
UUID uuid = player.getUniqueId();
api.getPlayerData(uuid).thenAccept(data -> {
    String profession = data.profession()
            .map(p -> p.name() + " " + p.level() + "级")
            .orElse("未选择职业");

    player.getScheduler().runDelayed(this, task -> {
        if (!isEnabled() || !player.isOnline()) return;
        player.sendMessage(Component.text("当前职业：" + profession));
    }, null, 1L);
}).exceptionally(error -> {
    getLogger().warning("读取CloudTeam数据失败：" + error.getMessage());
    return null;
});
```

需要导入`java.util.UUID`、`net.kyori.adventure.text.Component`，并将示例接入调用方的生命周期检查。若调用方同时支持非Folia服务器，把调度放进自己的统一包装器；这里展示的是Folia实体线程写回要点，不是完整可直接粘贴的插件工程。

不要在Region/Entity回调中使用`future.get()`、`join()`等待数据库；Future回调中也不要直接读取背包、位置或其他Region实体。跨边界传递record、UUID和文本，访问活体回到归属上下文。

## 5. 重载与缓存

调用方不要长期保留卸载前的provider或无限累计离线玩家Future。监听依赖启停，失效时清理引用，需要时重新从ServicesManager获取。自身关闭后拒绝旧回调写回；缓存设置过期和最大容量。

排行榜若要批量读取，应控制并发和刷新频率，合并相同UUID请求，不要每次渲染一行就重新查询数据库。API没有提供“查询所有团队”或“全职业排行”的公开接口，本页不虚构这些方法；PlayerTop应使用现有只读职业/团队快照或经过确认的专用集成。
