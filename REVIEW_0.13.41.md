# CloudTeam 0.13.41：离圈飞行恢复

目标核心：Folia 1.21.11。开发者：xWtree / CloudXmc。

## 修改前问题记录

| 分类 | 入口及调用链 | 当前上下文 / 真正所有者 | 跨界数据及清理 | 对应规则 |
| --- | --- | --- | --- | --- |
| must_fix | CompetitionFlightListener.move / toggle → restricted → disable | PlayerMoveEvent / PlayerToggleFlightEvent 的玩家实体上下文 | 旧限制只看参赛者或恢复日志，可能在快照前或恢复后关闭飞行；需以实际保存的比赛状态、阶段及恢复流程确认禁飞 | 6、8 |
| must_fix | 退出准备 / 观战 / finish → CompetitionPlayers.restore → restoreOnEntity → store.restore → 异步返回 → 身份移除 | 状态还原和传送在实体上下文；背包日志 IO 异步；名单在 Global | 原逻辑只恢复旧 allowFlight/flying，没有统一在安全离圈后开启；新增有界实体调度恢复，传递原飞行布尔值和比赛票据 | 1、2、4、6、7、8 |
| must_fix | finish → CompetitionLobbyReturn.send → observe | 玩家实体上下文 | 原额外飞行恢复依赖回城有明显跳转，准备退出和观战退出无此流程；统一离场恢复不能以大幅位移作为条件 | 6、8 |
| suggested_fix | 新的离圈恢复等待 → 玩家退休 / quit / close | EntityScheduler；退出和停用清理并发句柄 | 等待必须有截止、可取消、退休回调，不保留离线玩家或旧插件引用 | 1、2、7、8 |
| uncertain | SweetFlight 在生产服的额外周期规则 | 未提供该插件版本、源码或运行时配置 | 本轮修复 CloudTeam 原生飞行状态及限制；第三方插件主动再次关闭飞行的行为不作无依据保证 | 第三方契约边界 |

## 约束

- 只处理 CloudTeam 比赛状态恢复的玩家，不向其他普通玩家批量授予飞行。
- 继续使用 finish-return.enable-flight；默认true时离场并到达大圈外后自动开启，false时保留赛前飞行状态。
- 恢复物品尚未完成、仍是参赛者、人在大圈内或玩家已参加下一局时，不能提前开启飞行。
- 不新增 PlayerTeleportEvent 等用户规则列出的事件；所有实体调度沿用 SchedulerUtil，至少一tick。
- 准备、对战和观战隔离规则保留；物资、归属、战绩和奖励不改。

## 修改后三轮复核

1. 功能与范围：新增只处理离场飞行的 CompetitionFlightRecovery；所有有快照的状态归还路径（包含恢复标记已落盘后的重登确认）都挂接该恢复器；只有恢复物资成功且离开大圈、解除参赛身份后才生效。原有回城指令与传送完成观察逻辑保留，未改商店、奖励、归属和比赛规则。
2. Folia 与性能：所有新玩家位置、模式、飞行读写均在其实体调度内；只跨上下文传递UUID、恢复布尔值和比赛服务票据。SchedulerUtil 新增保留退休清理回调的重载，旧签名保留，两端均至少延迟一tick；没有反射调度、同步传送或Region阻塞等待。
3. 生命周期：每人最多一个恢复请求，同人新请求取消旧任务；最多等待600tick。quit、close、退休及离线均清除请求；旧服务或玩家参加下一局时拒绝旧恢复。集合为ConcurrentHashMap，没有额外线程池或持续全服轮询。

相关变更没有新增用户规则第5条列出的事件监听器。SweetFlight 的原生观战飞行豁免保留；本轮未取得实际 SweetFlight 版本，未改动其内部状态或调用未经证实的API。

## 验证

- Maven clean package 成功，版本0.13.41；成品target/CloudTeam-0.13.41.jar。
- CompetitionFlight0141Audit 的28项检查通过：安全离场无需位移即可开启、实体上下文读写、至少一tick调度、物资和身份等待、圈内保护、关闭自动开启时恢复原标记、掉线/退休/退出/停用/超时清理、下一局隔离、重复恢复请求替换、原生观战飞行、快照前/恢复中/恢复后的禁飞监听行为。
- 15秒击杀归属135项回归和报名/禁坐32项回归均再次通过，总计195项离线检查。
- 回归使用逐tick模拟队列、Mockito玩家与服务桩；未连接MySQL、未运行生产Folia或SweetFlight服务器。
