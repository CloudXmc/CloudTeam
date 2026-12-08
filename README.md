# CloudTeam 0.1.0

CloudTeam（云朵小队）是面向养老生存服的 3-5 人小型团队插件，基准目标为
Bukkit 标准 API、Paper/Folia 1.21.11 和 Java 21。

开发者：xWtree  
项目组织：https://github.com/CloudXmc

## 当前已实现

- Folia 调度封装：业务代码不直接调用传统 BukkitScheduler。
- 23 个独立 YAML 菜单，支持重载、MiniMessage、边框、槽位、Lore 和点击动作。
- SQLite 默认存储与自动建表。
- MySQL 配置预留：切换到 `storage.type: mysql` 时自动下载 MariaDB JDBC 单 Jar。
- Vault 经济接入；XConomy 通过 Vault 提供经济服务。
- LuckPerms 主组读取，VIP / SVIP 签到倍率。
- 主职业选择与保存。
- 3 / 4 / 5 人团队档位创建。
- 队名可见长度 6、颜色代码不计入长度、违规词检查、危险字符拦截。
- 创建团队时的唯一索引保护、玩家创建锁、支付日志和失败退款。
- 每日团队签到，只增加团队等级成长值。
- 团队等级、成长值和成员等级上限计算。
- 聊天输入队名强制拦截，不会广播到公共聊天栏。
- `/cloudteam menu [玩家]` 管理员代开菜单。
- Tab 补全、热重载、SQLite/队名规则逻辑验证。

## 命令

```text
/cloudteam
/cloudteam menu [玩家]
/cloudteam create <3|4|5> <队名>
/cloudteam profession <职业ID>
/cloudteam checkin
/cloudteam reload
```

## 前置与软依赖

- 必需：Paper 或 Folia 1.21.11。
- 创建付费团队：Vault 与一个已注册到 Vault 的经济插件。
- 权限加成：LuckPerms；未安装时使用默认组。
- 可选：PlaceholderAPI、CraftEngine、KaleidoscopeCookeryPlugin。
- SQLite 驱动由 Paper 在首次启动时自动下载。
- MySQL 驱动仅在启用 MySQL 后延迟下载。

## 数据库

默认生成：

```text
plugins/CloudTeam/cloudteam.db
```

当前核心表：

```text
cloudteam_teams
cloudteam_members
cloudteam_player_profiles
cloudteam_checkins
cloudteam_creation_payments
```

## 已开放但尚待继续实现

以下菜单与数据结构已建立，业务动作仍在后续迭代中：

- 邀请与入队申请完整审批。
- 成员职位、转让队长、踢出与退出事务。
- 公告修改、团队日志、队标持久化。
- 10 个职业的经验监听器与等级奖励。
- 成员等级升级和团队生命上限实际应用。
- 森罗物语厨房、CraftEngine、PlaceholderAPI 的完整事件与变量联动。
- 全息实时榜、跨服同步事件和群组服消息同步。

## 构建

在 Windows PowerShell 运行：

```powershell
.\build.ps1
```

成品：

```text
target/CloudTeam-0.1.0.jar
```

## 验证

本轮已完成：

- Maven Java 21 编译通过。
- Folia 1.21.11 实际启动并启用插件。
- 23/23 菜单加载成功。
- SQLite 自动建表成功。
- 队名长度、颜色、违规词和注入字符逻辑测试通过。
- SQLite 核心表结构测试通过。
