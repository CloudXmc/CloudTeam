# CloudTeam 0.12.29：红蓝比赛护甲

## 修改前记录（目标 Folia 1.21.11）

- must_fix：CompetitionService.begin → CompetitionPlayers.start → 玩家 Entity 调度 → 发放比赛装备。原胸甲未染色，也无头盔；新增不可变阵营布尔值跨 Global/Entity 边界，仅在 Entity 生成并穿戴染色皮革头盔和胸甲。沿用原背包快照恢复，未新增缓存或任务。规则 1、4、6、7、8。
- must_fix：InventoryClick/Drag、右键换装、发射器穿戴 → 比赛护甲锁。当前 Inventory 和 Player 由玩家所属上下文持有；只同步取消事件，不移动物品、不延迟读写背包。护甲标记使用 PDC，防止错误锁定赛前原装备。原生绑定诅咒及不可损坏作为补充，退出恢复原装备后自动解除。规则 2、6、8。
- defer：既有 CompetitionListener.teleport(PlayerTeleportEvent) 不属本次改动；0.12.28 已核验 Folia 1.21.11-14 的实际传送路径可用。未新增规则 5 所列事件。
- must_fix（用户追加）：选择器交互 → 世界 UUID+整数坐标去重 → ArenaManager 编辑锁 → Async 持久化。重复添加必须不改状态，取消必须显式 Shift+右键；修订号拒绝并发覆盖。仅不可变坐标集合跨线程，保存结束释放锁。规则 2、6、8。
- suggested_fix（用户追加）：粒子计时器 → Global 枚举玩家句柄 → Entity 核验管理员与持有工具 → 根据木桶坐标快照发私人粒子。不得读取木桶/区块，不加载区域；近距离最多 16 个（配置上限 32），不向普通玩家广播；停止取消计时器并防止旧回调运行。规则 1、2、6、7、8。

## 修改后三遍检查

待构建与针对性运行验证后补充。
