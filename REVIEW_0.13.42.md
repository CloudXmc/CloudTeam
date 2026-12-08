# CloudTeam 0.13.42：最低队伍数退出后重置倒计时

开发者：xWtree / CloudXmc。目标：Folia 1.21.11。

## 修复

- 报名倒计时期间，最后一名成员退出某支团队后，若团队数低于 `config/bedwars.yml` 的 `lobby.minimum-teams`，立即清零旧倒计时并继续等待。
- 处理退出事件和倒计时 tick 交错的情况：报名阶段每次 tick 都重新校验最低队伍数，旧 `deadline` 不能继续推进。
- 集结/准备前的退出路径也统一使用 `minimum-teams`，不再写死为两队。

## 线程与生命周期复核

- 队伍名单和倒计时状态只在 Global 状态机中读写；没有新增跨区域 Bukkit 对象访问。
- 没有新增定时器、监听器、数据库连接或持久化缓存；原有票据失效和配额释放逻辑保持不变。
- 没有修改比赛奖励、物资、传送或飞行逻辑。

## 验证

- Maven clean package 成功，输出 `target/CloudTeam-0.13.42.jar`。
- 未连接 MySQL，未运行真实 Folia 或第三方比赛服；本次变更为状态机静态检查与编译验证。
