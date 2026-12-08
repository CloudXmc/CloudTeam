# CloudTeam 0.12.33 审查记录

## 修改前检查

- 比赛入口链：`CompetitionCommand.join/respond` → `CompetitionService` 状态机 → `CompetitionArenaManager` / `CompetitionPlayers`；状态迁移在 Global 上下文，玩家和库存由 Entity/Region 调度器处理。
- 数据路径：队伍快照在既有 `TeamService` 异步流程读取；比赛封禁、每日额度、奖励账本经 `CompetitionRepository` 在异步线程操作 SQL，跨服额度由数据库事务与 MySQL 行锁保护。
- 结算路径：只有 `CompetitionService.finish` 的正式胜负/平局结算会生成奖励；赛前取消释放预留额度，进入正式出生点后才保留每日次数。
- 图标路径：`MenuService` 在查看者 Entity 上下文渲染菜单；默认队标头颅按创建者 UUID/名称请求皮肤，远程 profile 更新异步执行，结果返回查看者 Entity 后更新仍打开的原菜单。

## 已修复

- 新增持久化玩家/团队比赛封禁表，新增 `/cloudteam competition ban-player|unban-player` 与 `ban-team|unban-team` 管理子命令，要求 `cloudteam.admin`；目标可用名称或 UUID。
- 新增按北京时间日期分桶的玩家与团队比赛次数。默认双方各 3 场/日，配置范围分别为 1～20 和 1～50。事务中先检查封禁、锁定额度并一次性预留双方团队和全体在线参赛成员，避免 MySQL 群组服并发超额。
- 赛前退出/取消会释放预留次数；对局正式开始后计入当天次数。取消回调重复到达时，先把预留行原子改为 `RELEASING` 再扣减，防止重复返还。
- 新增 Vault 金币奖励配置：胜方 1000、败方参与奖 250、平局 500，均按实际参赛者发放。每个比赛与玩家由唯一奖励账本记录防止重复发放；Vault 交易与 SQL 无跨系统原子事务，若 Vault 拒绝入账只记录错误并保留防重记录，需管理员根据经济流水核查后处理。
- 默认队标的离线皮肤由 Bukkit `PlayerProfile.update()` 异步解析；更新菜单物品只在对应查看者 Entity 上执行。皮肤缓存最多 256 项、请求最多 128 项，6 小时过期并在菜单服务停止/重载时清理缓存代次。
- 比赛配置含完整中文注释；旧配置通过现有 `ConfigDefaults` 只补齐缺失节点，保留服主已有值。

## 三轮检查

1. 功能与范围：新增封禁、次数、奖励和离线创建者皮肤；团队图标仍以创建者为默认头像，自定义队标不被覆盖。正式开赛后即使后续退服或比赛中断仍消耗次数；只有正常胜负/平局发放奖励。
2. Folia 与性能：比赛 SQL 走 `SchedulerUtil.supplyAsync`；皮肤解析使用 Bukkit 异步 profile API；玩家菜单更新使用 `runAtEntity`，在线玩家查询通过 `supplyGlobal`。新增代码没有直接调用传统 BukkitScheduler，也没有引入同步传送。
3. 生命周期：共享 map 为并发集合且有容量上限；菜单服务停止时清理 profile 缓存并使旧回调失效；数据库操作使用 try-with-resources。网络 profile future 本身由 Bukkit 管理，完成后移除 pending 项。

## 验证与限制

- `build.ps1`：Maven clean package 成功，产物 `target/CloudTeam-0.12.33.jar`。
- 项目未配置可执行单元测试，Maven 显示测试跳过；没有在真实 Folia 1.21.11、MySQL 群组服或 Vault 经济服中进行运行时比赛与经济联调。
- Vault 与数据库不能共享事务。为避免重复发奖，奖励账本先登记再调用 Vault；交易失败不会自动重试，日志包含比赛与玩家 UUID，需按经济流水核对。
- 本轮代码未注册 `PlayerRespawnEvent`、`PlayerTeleportEvent`、`PlayerChangedWorldEvent`、`WorldLoadEvent` 或 `WorldUnloadEvent` 监听器。Folia 1.21.11 上述事件不可用；已有比赛复活处理限制见 `REVIEW_0.12.28.md`。
