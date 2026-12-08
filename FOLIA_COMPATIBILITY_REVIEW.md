# CloudTeam Folia Compatibility Review

目标版本：Folia 1.21.11，Java 21。

## 调度

- 启动时一次性检测 Folia 并缓存结果。
- 所有调度统一经过 `SchedulerUtil`。
- 业务代码未直接调用 `BukkitScheduler`。
- Region / Entity 调度延迟强制至少 1 tick。
- Teleport 入口保留 `teleportAsync` 封装，本版本未使用传送逻辑。

## 线程与状态

- 玩家菜单状态使用 `ConcurrentHashMap`。
- 创建锁使用 `ConcurrentHashMap`。
- 菜单配置使用 `ConcurrentHashMap` 发布。
- 团队档位与配置读取使用不可变快照或 `volatile` 字段。
- 数据库与 LuckPerms 查询在异步线程执行。
- 玩家对象、Inventory 和菜单渲染只在 Entity 调度上下文访问。
- 聊天事件在异步线程捕获文本，写入菜单前回到玩家 Entity 上下文。

## 事件

当前使用：

- `InventoryClickEvent`
- `InventoryDragEvent`
- `BlockPlaceEvent`
- `BlockBreakEvent`
- `PlayerFishEvent`
- `EntityDeathEvent`
- `EnchantItemEvent`
- `CraftItemEvent`
- `FurnaceExtractEvent`
- `PlayerItemMendEvent`
- `PlayerMoveEvent`
- `PlayerQuitEvent`
- `PlayerJoinEvent`
- `AsyncChatEvent`
- `EntityDamageByEntityEvent`

当前未监听：

- `PlayerRespawnEvent`
- `PlayerTeleportEvent`
- `PlayerChangedWorldEvent`
- `WorldLoadEvent`
- `WorldUnloadEvent`

上述五个事件在 Folia 中不可用，因为 Folia 层不提供对应可调用 API。

## 资源与生命周期

- 数据库每次操作独立获取并关闭连接。
- 玩家退出时清除聊天输入和临时菜单状态。
- 创建锁在异步任务完成或异常后释放。
- 插件禁用时关闭数据库状态。
- 没有常驻计时器、未关闭 Executor 或无界 Future 集合。
- 团队榜异步计时器在插件禁用与重载前显式取消，实体更新回到配置坐标所属 Region。

## 边界

- 本文件是静态代码审查与 Folia 启动烟雾测试结果，不等价于所有玩法功能的运行证明。
- 存储类型和 MySQL 连接参数修改后需要重启服务器。
- MySQL 跨服同步、经济补偿恢复和全息榜将在后续版本继续验证。
