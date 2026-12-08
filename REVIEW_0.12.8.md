# 0.12.8 修改前检查

范围：代码审查与已确认的缓存/生命周期问题。目标 Folia 1.21.11-14 / 529aabc。

|分类|入口、调用链|当前上下文 / 所有者|跨界值、终结|规则与处理|
|---|---|---|---|---|
|must_fix|BlockPlace → AntiFarm.markPlaced → cleanupIfNeeded|玩家 Region / 本区域方块|跨 Region 共享坐标键、时间戳；原来没有明确上限/stop|2/8：100000 只是清理触发值，同一小时仍可无限增长且每放一次全表扫描。改有界分批过期，饱和时保守拒发相关采集成长；只记录有实际防刷需要的矿石/瓜果，重载不丢已有记录，停服清空。|
|must_fix|Join/菜单/跨服更新 → Profession.refresh / Placeholder.refresh / Presence.refresh → 异步 SQL 回调|Entity/Async 发起 → Async 缓存|UUID、名字、不可变快照；quit 清理可能早于旧回调|2/8：使用有终结状态的带票据缓存；退出/新请求/重载后旧结果不可恢复键或覆盖新选择。|
|must_fix|Presence.refresh → findTeam → listMembers → memberships.put 全团队|Async / 在线玩家缓存|此前会插入所有离线成员，键空间可随访问团队增长|2/8：只更新请求且当前在线的玩家，成员名单仍用最多 5 人的不可变快照提供群聊/跨服。|
|must_fix|Health.refresh/refreshTeam → SQL → Entity.apply，退出/离队 → remove|Async → 玩家 Entity|旧团队血量快照没有过期校验|6/8：remove 失效旧票据；回写校验最新查询；refreshTeam 改为逐个查询成员当前团队，旧列表不直接应用旧福利。|
|suggested_fix|管理服务重建/disable → 旧缓存与职业回调|Async/全局停用入口|旧 manager 可被未完成 Future 暂时持有|8：显式 close/stop，阻止旧回调写缓存或调用新服务。|
|uncertain|CraftItemEvent / Merchant InventoryClickEvent → 职业/任务计数|玩家 Entity|现有 MONITOR 按点击计数，部分失败路径需核对核心|待核对真实核心和成功事件；未确认前不声称存在可利用刷取，也不改变计数契约。|
|defer|经济崩溃补偿、跨服 MySQL、持久化矿石防刷|外部经济/数据库契约|现有锁与支付流水保留|此次缺少真实经济和双服环境，不作“绝无刷钱”结论，不扩大为数据库重构。|

已确认菜单数字格式化在 synchronized(NUMBER) 内，无需修改；任务每日档位 SQL 与 UUID 复核保留。未发现列出的五种事件监听。

## 修改后三轮复核

### 1. 功能与范围

- 版本提升至 0.12.8；修改仅涉及放置追踪、职业/PAPI/在线成员缓存、血量回写及相关重载/停用流程。插件名称、主类、指令、权限、配置键、25 份菜单布局、白玻璃分隔板、中文身份及创建广播未改。
- 通用 PlayerSnapshotCache 在锁内只处理 UUID、票据和不可变快照；直接更新、新请求、remove 与 close 都使旧回调失效。只缓存请求的在线玩家，不额外插入离线团队成员。
- PlacedBlockTracker 使用同步保护的有界有序结构，最多 100000 条、有效期一小时、每次过期清理最多 64 条。饱和后会在最近溢出记录有效期内保守拒发矿石/即时瓜果采集成长；不停止服务器和其他职业。普通建筑材料不记录。热重载保留，停服清空。

### 2. Folia 与性能

- 本轮新增玩家操作均经 SchedulerUtil 回到玩家 Entity；缓存和 SQL 只传 UUID/名字/不可变记录，没有在缓存锁内等待 IO。血量属性读写在玩家 Entity 中执行。
- 扫描未发现业务层直接调用 BukkitScheduler、同步 teleport 或五种指定事件监听；封装内传统调度仅用于非 Folia 分支。Folia Region/Entity 官方 run 和 runDelayed 入口最少一 tick，未加入阻塞跨区等待。
- 目标和实测核心均为 Folia 1.21.11-14 / 529aabc，不能将结果外推到其他核心版本。此处为本轮改动及关联调用链复核，不代表全插件每个分支均完成实服验证。

### 3. 生命周期与资源

- 职业/PAPI/在线成员/血量旧服务在重建或关闭时停止并关闭缓存；旧结果无法再次 publish。退出清理票据，快速重连的新票据拒绝旧会话结果。
- 放置缓存不会超过容量；不持有 Block/World/Player 引用，停服清空。缓存票据不额外建立每玩家计数墓碑；close 清空条目并永久拒绝新增。
- 已有任务、菜单、团队同步和聊天 stop/close 路径保留。测试账号临时 OP 已撤销，隔离服正常停服，未更改实际生产服务器。

## 验证证据

- Maven package 成功，Java 21 字节码；Jar 不内嵌第三方依赖。
- 13 项独立检查通过，见 verification-results-0.12.8.txt：缓存并发/旧查询/退出重连/关闭、放置容量与过期、职业任务差异/筛选/迁移、每日次数/午夜/并发、任务会话、生命周期、冷却、分页、空槽、25 菜单样式/返回/动作以及聊天防刷。
- 最终 Jar 在 Folia 1.21.11-14 / 529aabc + PacketEvents 2.14.0 上进行 25 项协议检查，见 cache-safety-runtime-0.12.8.json。真实泥土不计任务，石头计一次；重载后重新接受任务为 0/384，新石头更新为 1/384；团队聊天仍投递给同队在线玩家，菜单中文身份及成书提示组件正常。
- 退出后只读 SQLite 检查：architect_1 为 ABANDONED，进度 1/384，见 folia-state-0.12.8.txt。运行测试 Jar 与交付 Jar SHA256 一致。
- 日志包含离线测试账号 Mojang 头像属性查询超时（核心异步线程），未出现本轮插件异常、跨 Region 线程检查错误或停服异常；不据此宣称头像网络永远可用。

## 待验证及限制

- CraftItemEvent/村民 InventoryClickEvent 在背包满、无效合成、交易失败等情况下的最终成功计数仍为 uncertain，未把静态推测写成已确认漏洞。
- 真实 Vault/XConomy 扣款、退款、进程崩溃恢复与双服 MySQL 需要专门环境联调；本轮没有经济服务，不作“绝无刷金币”的保证。
- 放置记录为本服内存且有一小时过期窗口，不是持久化/跨服防刷；未完成全部 30 项职业委托及森罗真实出餐事件逐项验收、图形客户端像素检查或长期多人压力测试。
- 血量旧查询失效由通用票据测试与代码调用链复核覆盖，未在实服强行制造数据库乱序并离队。folia-supported 标志只允许加载，不代替这些验证。
