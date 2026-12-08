# CloudTeam 0.12.30 审查记录

## 本次修改

- `CompetitionFlightListener` 统一拦截比赛期间的飞行切换和移动兜底，兼容 SweetFlight、SweetFilght 以及 Bukkit 原生飞行状态。玩家进入准备大厅、比赛小圈和观战状态时关闭飞行；退场恢复进入比赛前保存的 `allowFlight` 与 `flying` 状态。
- 比赛移动隔离改为统一处理 `PlayerMoveEvent`，覆盖 Paper 的传送子事件，同时不依赖 Folia 不提供调用路径的 `PlayerTeleportEvent`。
- 比赛聊天改用 Bukkit 原生 `AsyncPlayerChatEvent`，不再依赖 Paper 专属聊天事件。
- 木桶坐标在内存、读取和保存时使用有序去重集合；发现旧物资文件重复坐标时自动去重并记录控制台提示。
- 物资模板保存前校验数量、Base64、大小和 ItemStack 可反序列化性，避免比赛开始时才因坏模板失败。
- 比赛放置、取水和交互事件补上场地尚未加载时的空值保护，防止热更新或恢复失败期间触发空指针。

## Folia 检查

- 所有比赛任务仍通过 `SchedulerUtil`；没有新增直接 BukkitScheduler 调用。
- 飞行、移动、背包和玩家状态只在事件所属 Entity 上下文修改。
- 物资文件读写继续在异步任务执行，木桶库存只在目标 Region 执行。
- 新增监听器不保存 Player/Entity 引用，停服由插件事件注销并由比赛服务清理任务。

## 验证

- Maven 编译：`BUILD SUCCESS`。
- 已保留选择器重复右键不重复添加、Shift 右键取消和管理员粒子轮廓的运行探针。
- 需在实际安装 SweetFlight 的服务器上验证其插件自定义飞行命令是否会再次写入 `allowFlight`；本实现会在下一次移动/飞行切换时立即重新关闭，并在比赛结束后恢复原状态。
