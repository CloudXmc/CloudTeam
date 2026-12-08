# 0.12.3 修改前检查

目标：Folia 1.21.11-14 / 529aabc。仅团队系统，不修改银行项目。

| 分类 | 入口及调用链 | 当前上下文 → 所有者 | 跨界数据及清理 | 规则与处理 |
| --- | --- | --- | --- | --- |
| must_fix | 菜单点击/命令 → MenuService.open → TeamService.loadViewData → async callback → render | Entity → Async SQL → Entity | 玩家 UUID、会话对象、查询序号、不可变 extra；quit/reload/close 失效 | 规则 2、6、8：旧结果可覆盖新页或关闭后重开。增加请求序号和 holder 身份校验，关闭/输入/卸载使查询失效；SQL 仍异步。 |
| suggested_fix | 输入菜单 → InputMode → AsyncChatEvent → submitChatInput | Async 文本快照 → Entity | 输入序号和字符串；每玩家最多一个延时任务，取消/退出/停止清理 | 规则 1、6、7、8：已有 60 秒有效期只在下次发言时检查，容易吞掉过期后第一次正常聊天；补齐主动超时和取消返回原页。 |
| must_fix | 全服分钟 ticker → awardOnlineMinute → addMemberExperience | Async SQL；实际在线会话所有者为玩家 | UUID、单调时间及会话令牌；退出丢弃未满分钟时间，reload 不继承旧回调 | 规则 8：原逻辑刚上线即可得到整分钟经验，重连可利用定时边界。改为按每次在线实际整分钟累计，保留原有每日上限/主城总开关。 |
| must_fix | REQUEST_ABANDON_TASK → confirm → abandonActive(UUID) | Entity → Async SQL → Entity | 当前任务 ID 快照，确认后清除 | 规则 8：确认窗口期间任务可能变化；定向放弃确认中的任务，不能放弃后来接受的新任务。 |
| suggested_fix | task ticker → 每秒向同会话队列提交查询 | Async；仅 UUID/不可变任务 | 单会话原子巡检占位，finally 释放；stop/quit 清理 | 规则 8：慢数据库可能积累重复查询；同一会话最多一个巡检在途。 |
| defer | 第三方经济线程契约、双服 MySQL 经济原子性 | 缺少实际经济服与 API 合约 | 不动相关支付流程 | 证据不足，保留原有 uncertain，不扩大本轮修改范围。 |

以上为修改前静态分析，不是运行验证结果。

追加修改前检查（must_fix）：在线计时 → 带团队/入队时间条件的 SQL → NOT_IN_TEAM。异步回调只携带 UUID、计时器与结算令牌，所有数据均为普通快照。若玩家在两次巡检之间退出又加入同一团队，数据库能拒绝旧成员时间，但计时器可能一直保留旧入队截止时间而无法恢复结算。规则 8：收到该拒绝结果后仅在原结算令牌仍有效时重置计时，下次从新成员身份重新累计，不能补发旧分钟；退出/reload 仍清理会话。

追加相关链路（suggested_fix）：reload → rebuildServices → 新 presence/health 服务 → 在线玩家 Entity 调度 → 异步刷新。重载不会触发 PlayerJoinEvent，故初始化时为现有在线玩家补刷新；只跨界传 UUID/名称，旧菜单和输入任务在重建前失效（规则 1、6、7、8）。

## 修改后三轮复核

1. 功能与范围：只处理菜单交互、聊天输入、在线成员经验、任务确认与相关重载初始化。名称、主类、命令、权限、既有菜单布局、职业收益和签到公式保持；新增独立输入配置与两条消息。无数据库破坏性迁移。
2. Folia 与性能：菜单点击动作延后一 tick，在玩家 Entity 上检查当前 holder、服务与请求序号；SQL 继续异步执行，回调携带 UUID/快照并通过 SchedulerUtil 返回 Entity。新增可取消 Entity 延时接口下限一 tick；没有新增反射调度、直接传统调度、同步传送或等待 SQL 的 Region 阻塞。共享会话表为 ConcurrentHashMap，在线计时器内部同步只计算普通数据；每个玩家只有一个在线结算在途、每个任务只有一个巡检在途。
3. 生命周期与资源：关闭菜单使未完成的页面请求失效；输入取消、超时、退出、重开菜单、重载和停用取消输入任务。服务停用先失效状态再清理；在线计时退出即移除，最多保留五分钟待结算积累，过期回调只能访问旧时钟且不能通知新会话。任务确认保存并比较任务 ID；巡检无论成功失败都释放占位。

## 验证证据

- Maven 构建成功，Java 21 字节码。Jar 只含自身业务代码和资源；PacketEvents 为独立前置，SQLite 仍由运行时加载。
- 15 项独立验证通过，详见 verification-results.txt。新增检查包括菜单请求覆盖/关闭、换页 close 事件、输入计时器取消、取消词与时限边界、在线整分钟、重连/离队/开关、失败重试及重复回调。
- SQLite 生命周期新增预期团队 ID、入队时间截止校验；旧成员的在线结算不能写入新成员记录。补充同队重入计时恢复后，交互、生命周期、任务会话三项再次通过。
- 本地 Folia 1.21.11-14 / 529aabc、PacketEvents 2.14.0、Minecraft 1.21.11 协议客户端：八项交互检查通过，覆盖导航替换、15 秒主动超时返回、中文取消返回、输入文本不进入公屏、任务放弃后侧栏删除、重载不再截取聊天/触发旧超时、重载后菜单可用、关闭后不重开。
- 第一轮脚本没有监听 player_chat 数据包，将正常聊天误判成输入未清理；服务端日志已显示该文本在公屏。修正脚本监听后同一流程通过，交付报告为修正后的结果。
- 真实在线计时读取 SQLite：30 秒经验无变化，66 秒增加一次配置收益 5，重连后 30 秒无新增。整分钟代码最终修正后的 Jar 再次启动并重跑同一实测，报告记录各次数据库快照。
- 任务 abandon 确认实际收到 objective CREATE 一次和 REMOVE 一次，无错误；退出中途放弃的规则保留。

## 版本边界与未覆盖

- 所有运行结论限定上述 Folia 构建，不以 folia-supported 声明替代验证。本轮扫描未发现用户列举的 PlayerRespawnEvent、PlayerTeleportEvent、PlayerChangedWorldEvent、WorldLoadEvent、WorldUnloadEvent 监听。
- 使用无图形协议客户端，没有进行真实图形客户端像素验收、多 Region 长时压力、双服 MySQL 或实际 Vault 扣款退款联调；第三方经济契约仍为 uncertain。
- 请求序号保护的是页面加载与菜单 holder 的关联，不声称已覆盖项目内所有历史业务操作的异步回调。在线时间依据本服单调时钟，离线及热重载期间不累计，数据库失败时只保留有界待结算时间。
- 入队截止时间使用数据库 joined_at 毫秒值，防止旧在线奖励写入之后加入的成员；不将其宣传为跨服全局在线时长去重协议。
