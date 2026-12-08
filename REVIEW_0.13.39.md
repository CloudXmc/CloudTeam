# CloudTeam 0.13.39 修改与复核

目标核心：Folia 1.21.11。开发者：xWtree / CloudXmc。

本轮范围：赛后 GSit 禁坐残留、准备时退出连带移除团队、凑齐三支团队才启动倒计时。

## 问题记录与所有权

| 分类 | 入口与调用链 | 当前上下文 / 实际所有者 | 跨界数据与结束清理 | 对应规则 |
| --- | --- | --- | --- | --- |
| must_fix | GSit 前置坐下事件 → GSitCompetitionListener → CompetitionService.restricted | GSit 事件上下文；只查询 UUID、并发参赛表和 volatile 阶段 | 旧逻辑把恢复日志当禁坐依据；新逻辑仅在报名、名单确认、准备、开局和对战阶段限制实际参赛者 | 6、8 |
| must_fix | finish → returnPlayers → CompetitionPlayers.restore → supplyGlobal | 玩家恢复在实体上下文；参赛名单在 Global 修改 | 每人恢复成功立即移除其参赛身份，不再等待其他玩家或地图重置；恢复未完成仍保留物品安全限制 | 1、3、6、7、8 |
| must_fix | 退出床 / 掉线 → eliminateNow → removeBeforeRunning / leaveLobby → CompetitionLobby.leave | 状态机与团队名单在 Global；背包由原有 restore 的实体调度处理 | 只移除退出者，最后一名成员离开才移除队伍；等待该玩家进场 Future 完成再恢复，不让恢复与快照保存竞争 | 1、2、6、8 |
| must_fix | tick → prepare → 异步团队校验 → quotaOperation → PREPARING | tick / 阶段变更在 Global；数据库仍异步 | 三队完成进场才开始报名倒计时；减少到两队不打断，剩一队重新等待；移除队长必须在场的旧校验 | 1、2、6、8 |
| suggested_fix，随无限等待一并处理 | join / leave → 比赛 arrivals Future 列表 | Future 可能异步完成；列表为 CopyOnWriteArrayList | 只保存尚未结束的进退场操作，完成即移除；新增进场表和已广播集合在 clear 中清空，避免长时间等候积累历史引用 | 2、8 |
| uncertain | 用户实际 GSit 与生产核心运行组合 | 没有本次生产服完整复现日志和 GSit 版本 | 确认 CloudTeam 事件拦截条件已修正；未宣称其他插件的坐下限制也已通过实服验证 | 第三方契约边界 |

## 行为和配置

- 默认 config/bedwars.yml 的 lobby.minimum-teams 为 3。
- 更新旧配置时，旧值 2 自动迁移到 3；三队以上的自定义值保留，报名时长保留。迁移沿用现有配置备份流程。
- 未凑齐团队时计分板显示“等待 已报名/所需 队”，持续等待。
- 达到门槛后开始 registration-seconds 报名倒计时；其间仍可报名。
- 名单锁定后使用原有 team-competition.yml 的 preparation-seconds 准备倒计时。
- 倒计时开始后仍有至少两支队伍就继续；仅剩一队时保留玩家并重新等候，全员离开才取消。
- 场地完整阵营数量小于开赛门槛时拒绝启动报名并提示，避免永远凑不齐队伍。
- 没有改动奖励、商店、正式比赛胜负、计时、菜单布局和数据库结构。

## 修改后三轮检查

1. 功能与范围：仅修改本轮相关生命周期、报名配置、提示和版本号；原命令、权限和公开 API 不变。药水清理保留上一版本行为。
2. Folia 与性能：没有新增直接 BukkitScheduler、同步 teleport、Region 阻塞等待或反射调度；阶段和名单变更沿用 Global，玩家状态沿用实体调度；恢复任务只携带 UUID、Future 或玩家调度目标。
3. 生命周期：新增表与集合都有 clear 路径；完成 Future 立即移除；旧报名回调检查 generation，恢复与重开流程沿用比赛票据隔离；没有新增线程池、周期任务或外部客户端。

本轮相关代码未发现用户规则第 5 条列出的五种事件监听器；搜索命中仅为旧版核心行为的注释。

## 验证结果和边界

- Maven clean package 成功，成品 target/CloudTeam-0.13.39.jar。
- 独立回归程序 ../verify/CompetitionLobby0139Audit.java 共 32 项检查通过：直接执行生产状态机与报名代码，覆盖三队门槛、退出只影响本人、倒计时保持、无队长校验、单队等待、单人进场失败、赛后解除限制、恢复记录不单独禁坐、10000 个已完成 Future 清理、配置迁移幂等。
- 调度、玩家、数据库使用 Mockito 桩，音效输出用独立测试桩，不是 Folia 实服测试。
- 现有资源校验程序通过：3035 个字符串、YAML/MiniMessage 与场地几何。
- 未连接或测试 MySQL；未验证生产服 GSit 动画和实际网络退服时序。
