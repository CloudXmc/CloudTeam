# 0.12.2 修改前检查

目标核心：本地 Folia 1.21.11-14 / 529aabc，Java 21 字节码。

| 分类 | 入口与完整相关链路 | 当前上下文 / 所有者 | 跨界数据与结束清理 | 规则与处理 |
| --- | --- | --- | --- | --- |
| suggested_fix | 团队管理 YAML → MenuService.render/handleAction → toggleRecruiting → TeamService → TeamRepository | 玩家 Entity → Async SQL → 玩家 Entity | UUID、布尔状态；连接 try-with-resources；没有新增缓存 | 规则 1、6、7：中间两排十格，招募开关移到管理页，操作后返回原页面 |
| must_fix | ACCEPT_TEAM_TASK → accept → showTask → Bukkit ScoreboardManager.getNewScoreboard / Player.setScoreboard | Entity / 玩家网络连接 | 旧实现缓存 Scoreboard 并在 quit/stop 清理 | 规则 6、8：反编译实际核心确认 getNewScoreboard、setPlayerBoard 直接抛 UnsupportedOperationException；使用 PacketEvents 官方数据包 API，不能声称原 Bukkit 计分板可用于此 Folia 版本 |
| must_fix | PlayerQuitEvent → playerQuit → 仅移除内存；PlayerJoinEvent → restore → 再次恢复 SQL ACTIVE | Entity 退出 → Async SQL / 玩家任务会话 | UUID、任务 ID、时间和会话令牌；退出移除会话，数据库标记中途退出；回调必须匹配令牌 | 规则 2、6、8：退出视为放弃，旧回调不得复活任务；以任务 ID、会话时间为条件更新，防止迟到清理删除新任务 |
| must_fix | addProgress / ticker → 异步查询结果 → 完成计分板/清理 | Async → Entity | 不可变任务、UUID、会话令牌；ticker 显式取消 | 规则 1、6、7、8：会话校验、去除动作栏、停用阻止旧回调；任务侧栏独立类负责显示与清理 |
| uncertain | PacketEvents → 网络包发送 → 客户端 SIDEBAR | 仅在玩家 Entity 上下文调用官方 API | 目标播放器上下文传递；不做反射调度 | 安装前固定版本与 SHA256 校验；缺失时异步下载插件并提示重启，不在 Folia 热加载；需包级/实际客户端验证 |

备注：这不是实际玩家测试结果。只处理菜单、任务计分板和退出任务链，其他经济/职业系统保持当前版本。

追加需求检查：团队大厅/团队档案 YAML → MenuService.item → 占位符解析 → ItemMeta.lore，均在玩家 Entity 渲染上下文。职业构成来自两份模板；空描述和多余分隔行共同造成点击提示上方空白。分类 suggested_fix：移除所有菜单的职业构成展示，统一压缩空 Lore 行，空团队描述不再生成空行；仅处理渲染快照，不添加共享缓存（规则 6）。

任务 SQL 相关发现：原 addProgress 更新后再次读取，可能把其他请求的完成状态当成本请求完成；MySQL SET 左到右求值也会提前计算下一次增量。分类 must_fix（规则 8），现改为比较任务 ID、ACTIVE、deadline、旧 progress 后写入完整新快照，成功请求只报告自己的结果；最多重试 32 次，不持有 Region 锁或等待数据库。

## 修改后三轮复核

1. 功能与范围：只修改十格团队管理、招募开关返回、菜单 Lore 排版、任务与侧栏相关链路。插件名称、主类、主命令、权限和既有配置键保持；新增消息与 PacketEvents 软依赖。数据库无需重建，退出任务以 ABANDONED 状态保留历史。
2. Folia 与性能：所有定时/异步/Entity 调度经 SchedulerUtil；没有新增 BukkitScheduler、同步传送或反射调度。TaskSession 锁内只连接 Future，SQL 全部异步；玩家操作回到 Entity 上下文，每次检查服务生命周期与会话身份。每会话排队上限 64，退出清理不受容量限制；计分板仅发送变更行。
3. 生命周期与资源：退服关闭会话，旧队列终结后按身份移除；重连依赖旧队列尾部，清理有时间上限且进度带任务 ID。停止取消 ticker、失效并清空会话、注销 PacketEvents 监听器、清空玩家 UUID 显示缓存；下载器关闭 HTTP 客户端、清理临时文件。正常完成/放弃恢复被观察到的其他侧栏；重载只删除旧 objective，避免旧清理覆盖新侧栏；停服遗留记录在下次上线先终结。

## 验证证据

- Maven Java 21 字节码构建成功；成品 Jar 仅自身业务代码和资源，PacketEvents/SQLite/Vault 等均不内嵌。
- 14 项独立验证通过（Maven 本身未执行测试，不将构建成功等同测试通过）。包括 25 个中文菜单、LiPet 样式、槽位冲突、返回、动作闭环、动态占位符、队名、生命周期、分页、冷却、任务、会话队列、跨服事件与 YAML。
- 任务验证新增：退出终结历史、旧时间清理不取消新任务、旧任务进度不写入新任务、并发完成仅一次、满队列仍执行退出清理、快速重连的旧退出先于新接受、SQL 失败仍进入清理。
- 本地实际运行：Folia 1.21.11-14 / 529aabc + PacketEvents 2.14.0，Minecraft 1.21.11 协议测试客户端，完成“选择团队→我的团队→任务→接受”与十格管理/招募切换；收到 objective、SIDEBAR 位置 1、九行组件、空分值格式、倒计时/进度更新和菜单音效。
- 数据库实际结果：在线任务退出后 ABANDONED（进度 4），重连收到 0 个任务计分板包；聊天任务完成 20/20，收到 objective REMOVE 与普通聊天完成提示。测试过程另一次被原版防刷屏踢出，任务同样记 ABANDONED（进度 11）；改为正常间隔消息后完成通过。
- 服务端正常 stop 并退出，未出现 CloudTeam/PacketEvents 线程越权或计分板异常。详见交付包 runtime-verification.json、folia-smoke-test.log。

## 边界与未覆盖

- 本次实际版本固定为上面的 Folia 构建；不以 folia-supported 声明推断其他版本安全。未新增用户列举的五种受限事件监听，未改动全局事件兼容结论。
- 使用无图形协议客户端验证包内容及菜单数据，没有声称执行真实图形客户端像素测试；未做多 Region 长时压力、双服 MySQL 联调或第三方侧栏插件竞争测试。
- PacketEvents 自动下载的固定来源和 SHA256 已验证，首次缺失后下载并重启的整段流程尚未在本轮单独跑一遍；测试服务器预先安装了同一前置文件。
- 经济跨服支付和第三方经济 API 的线程契约继续保留为前版 uncertain，未扩大本次修改范围。
