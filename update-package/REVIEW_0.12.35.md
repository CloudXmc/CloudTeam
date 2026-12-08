# CloudTeam 0.12.35 审查记录

## 离线服头像

离线服务器的 UUID 按名称生成，不能用离线 UUID 向 Mojang 反查皮肤。本版本的头像顺序为：自定义队标物品、服务器已经放入玩家 profile 的纹理、`skin-cache/` 里的纹理、按玩家名查询正版账号得到的纹理，最后才是默认 Steve/Alex 头颅。正版 UUID 不写入团队数据库，改名、封禁和成员关系仍按离线服务器实际 UUID 处理。

没有皮肤插件时，同名正版查询需要服务器访问 Mojang API。查询使用异步 HTTP，只保留 UUID 和纹理 URL，不保存玩家或 Inventory 对象。最多同时 2 个请求、每 2 秒启动 1 个、排队最多 128 个；失败按 `config/skin-cache.yml` 默认 60 分钟负缓存。缓存文件使用临时文件替换，重启后可继续读取。

## 比赛数据库安全

- 玩家/团队封禁、北京时间每日次数、比赛预留和一次性奖励账本继续使用 SQLite/MySQL 异步 SQL。
- 比赛行区分当前子服的赛前预留；启动时只返还本子服遗留的未开赛记录，不触碰共享 MySQL 上其他子服的正式比赛。
- 开赛记录与封禁检查在同一事务内完成；取消、重载和停服的返还操作按比赛队列顺序执行，避免开赛标记与返还竞态。
- 奖励账本增加 `PENDING`、`PAYING`、`PAID`、`UNCERTAIN` 状态。Vault 交易无法和 SQL 组成跨系统事务；支付失败或停服时保留核查记录，启动日志只报告，不自动重付，避免经济刷钱。
- 每场比赛固定实际在线名单快照；离线队员不会在入场阶段再次导致整场取消。

## Folia 检查

状态机在 Global 上下文，数据库和 HTTP 在异步调度，Player、Inventory、BossBar 更新回到 Entity 上下文，调度入口通过 `SchedulerUtil`，延迟至少 1 tick。共享状态使用并发集合；关闭时取消计时器、HTTP 请求、队列和头像回调。没有新增 `PlayerRespawnEvent`、`PlayerTeleportEvent`、`PlayerChangedWorldEvent`、`WorldLoadEvent` 或 `WorldUnloadEvent` 监听。

## 验证结果

- Maven `clean package`：通过，`CloudTeam-0.12.35.jar`。
- `CompetitionSafetyVerification`：25 项 SQLite 事务、并发返还、开赛封禁、支付状态和皮肤快照检查通过。
- `CompetitionResourceVerification`：2555 个配置文本、MiniMessage 和大圈/小圈几何检查通过。
- 离线 Folia 1.21.11：20 人团队仅队长在线可开赛；护甲保护、退出判负、背包恢复通过；两名查看者同时加载离线队长头像、重启后读取快照通过；同名正版 `Notch` 查询通过。

## 边界

未在用户实际经济插件和生产 MySQL 群组服进行联调。Vault 具体实现是否允许在 Entity/Global 上下文入账，取决于第三方经济插件；支付状态不明时需要管理员核对经济流水。
