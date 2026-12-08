# CloudTeam 0.12.34 审查记录

## 离线服结论

- 离线 UUID 由名称派生，玩家改名会产生新 UUID；比赛玩家封禁按 UUID 持久化，改名后需重新处理新 UUID。
- Mojang 无法用离线 UUID 反查正版皮肤。默认队标现在会在玩家上线时缓存当前 `PlayerProfile` 的皮肤纹理，队长离线后继续显示缓存；首次从未上线、无皮肤插件或 profile 没有纹理时只能显示默认头颅。
- 自定义队标使用已保存物品数据，不依赖玩家在线或正版 UUID。

## 本轮修复

- 修复默认队标异步加载不适合离线 UUID 的问题：在线 profile 优先缓存，远程 profile 只作为可用时的补充，菜单更新仍回到查看者 Entity 上下文。
- 皮肤缓存限制 256 条、待处理请求 128 条、单条 6 小时；重载会取消旧请求代次，但保留有界缓存，避免离线玩家头像闪回默认。
- 比赛奖励配置增加 1 万亿单项上限，启动数据库初始化时清理 180 天前奖励账本，避免金额异常和无限增长。
- 保持比赛封禁、每日次数和奖励账本的异步 SQL 路径；SQLite/MySQL 均不在 Region 线程阻塞。

## 审查发现与边界

- Vault 经济交易与 SQL 账本不能组成跨系统事务。当前策略是先写防重账本再入账，经济服务拒绝时不会重复自动入账，日志包含比赛和玩家 UUID，需管理员人工核对。
- 玩家/团队封禁不强制终止已经开赛的比赛，只阻止发起、邀请接受和每日名额预留。
- 未发现本轮新增对 `PlayerRespawnEvent`、`PlayerTeleportEvent`、`PlayerChangedWorldEvent`、`WorldLoadEvent` 或 `WorldUnloadEvent` 的监听；这些事件在 Folia 层不可用。

## 验证

- `build.ps1` Maven clean package 成功。
- 未配置可执行单元测试，未在真实离线 Folia 服务器、SkinRestorer、MySQL 群组服和 Vault 经济服务上联调。
