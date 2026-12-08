# CloudTeam 0.12.15 更换职业、菜单功能与侧栏审查

目标 Folia 1.21.11；开发者 xWtree / CloudXmc。

## 修改前记录

- suggested_fix：TeamTaskService.display → SchedulerUtil.runAtEntity → PacketTaskSidebar.show → TaskSidebarPresentation.values/lineKeys → 玩家私有侧栏数据包。当前与所有者均为玩家 Entity；排版层只接收不可变任务快照和消息文本，不读取 live state。默认九行留白不足，改为十二行，任务、进度、时间和离线提示间留白；条形参考桌面 LiPet/gui.yml 的 experience_bar 位置与用户截图，用十段薄荷绿至青蓝的细条及灰色百分比。LiPet 目录未提供实现源码，不能声称复制其内部算法。沿用已有退出、任务结束、reload/disable 的侧栏清理，不新增任务或缓存；规则 1/2/6/7/8。
- suggested_fix：MessageService.load → TaskSidebarStyleMigration → YAML 备份及精确默认迁移。沿用启动/重载配置阶段，只处理文件与配置快照，不访问 Player/Inventory。新增 0.12.13 默认快照，只有整段匹配旧默认才更新，服主自定义行序和文案保留；清理临时文件，无新增执行器。规则 8；本次不改变既有配置加载线程模型。
- suggested_fix：MenuConfigService 资源更新 → MenuService 公告页面 → 玩家 Entity Inventory。用户公告配置公告 21、编辑 23、返回 40，资源号递增以备份更新。只改布局，不改队长权限、聊天拦截或公告存储；跨边界沿用原只读菜单数据与 UUID，生命周期沿用原菜单关闭/退出/重载清理；规则 1/2/6/7/8。
- defer：其他菜单/经济/第三方适配不属于本次排版需求，不做额外业务重构。已有菜单成长条本身已采用十段细条和渐变，不重复修改。

## 修改后三轮复核

1. 功能与范围：保留插件标识、主类、权限、原命令及原配置键；新增独立转职配置/业务/仓储，替换职业详情22槽重复说明；原初选流程保留。职业归零仅针对目标职业，成员/团队等级不改。公告21/23/40、确认21/23/40、大厅服主配置与白玻璃保留。旧构造签名与分页API保留兼容重载。
2. Folia与性能：按Folia 1.21.11-14 / 529aabc检查，业务没有直接BukkitScheduler/同步teleport，没有规则5列出的五类事件监听。新增经济在Entity；数据库在异步；玩家名称由Entity采集快照。Region/Entity调度至少1 tick，不使用get/join阻塞Region。共享状态使用并发容器和不可变快照；SQL转职与经验统一成员→档案锁序，成员支付记录唯一，不在SQL锁内调用经济。MySQL锁和正式经济提供者契约仍为uncertain。
3. 生命周期与资源：菜单回调核对会话/页面代次，旧页不导航，重载旧菜单停止；任务退出/重载终止。转职stop拒绝新请求，inFlight完成即移除；prepareupdate异步等待转职收尾后才允许提示卸载，不阻塞Region。已扣款结果不明保留数据库记录，禁止取消一半支付或盲退款；强制停服边界须人工对账。无需新增执行器、客户端或常驻Player缓存，数据库连接try-with-resources关闭。支付记录每玩家一行复用，没有按点击无限增加的历史表。

## 全菜单审查追加：修改前记录

- must_fix（规则8）：设置点击 → 异步 TeamRepository.updateSettings → SQLite先读成员再写设置，在另一写事务持锁时产生读快照升级失败。真实协议的两秒延迟探针复现。SQLite路径先用无副作用UPDATE取得写事务，再读权限和提交设置，等待只发生在异步SQL线程，受busy_timeout限制；MySQL路径保持原事务。用同一延迟场景复验成功与旧页不重开。

## 付费更换职业：修改前记录

- must_fix：职业详情22 → 职业选择 → 确认 → 独立 ProfessionChangeService。菜单在玩家 Entity；请求只向异步 SQL 传 UUID/name/职业/费用快照，经济 withdraw/deposit 回该玩家 Entity。数据库以 player_uuid 唯一支付记录锁住跨服重入；准备、扣款中、已扣款、提交/补偿逐阶段记录。SQL 与 Vault 无跨系统原子事务，扣款结果或 SQL 提交结果不确定时保留记录并阻止重试，禁止盲目退款。没有 Region 等待；退出、重载前未扣款请求取消，已扣款继续落库或保留核查记录。规则1/2/6/7/8。
- must_fix：旧 saveProfession 可给已入队玩家免费切职并恢复历史进度；锁定成员/档案后禁止不同职业的免费保存。新事务重置所选职业0级0经验、结束 ACTIVE 任务，不删除每日经验、任务完成和里程碑记录。旧职业经验写入在同样的成员/档案锁后核验主职业、转职时间和支付锁，防止旧异步事件污染新职业。规则2/8。
- suggested_fix：0级原升级门槛为0会卡住；0→1采用既有1级门槛，原1～10曲线保持。更换入口所有成员和队长可用，团队等级和成员等级不变，确认菜单明确10000金币及重置规则。

- must_fix（规则 8）：职业确认/设置/队标/签到/创建/邀请/申请/成员操作 → 异步业务 → Entity 回调。旧回调未统一核对 MenuService 停止状态、玩家状态实例及页面代次，存在重载后旧服务回调、取消/换页后强制重开菜单、清理新操作上下文的风险。回调中继续处理已提交的业务刷新，但仅原会话可执行，只有原页面代次可导航/清理临时选项。跨界只传 UUID、名称、任务/团队快照，Player 仅作为 Entity 调度句柄；不增加定时器或持久缓存。
- must_fix（规则 8）：团队邀请/浏览 → 选职业 → 确认；pendingInvitation 与 pendingJoinTeam 未互斥，返回后遗留旧目标可能接受错误邀请。选择目标互斥，退出职业流程清理；随 PlayerMenuState 退出/重载清理。
- suggested_fix：团队详情 REQUEST_LEAVE → confirm → BACK，原代码强制父页 management，普通成员被权限拦回主页。确认父页改实际入口，保留返回参数。
- must_fix（规则 6）：invitePlayer 读取其他 Region 玩家名称。改为目标 Entity 采集 UUID/name 快照，再回发起者 Entity 验证当前页面后提交邀请，通知目标也回目标 Entity。没有同步跨区等待。
- suggested_fix：创建队名验证结果 → 菜单提示，长度文案原来固定 2/6。验证结果携带当次配置的真实限制，菜单提示读取快照，配置更改后不再误报。
- must_fix（规则 6）：邀请列表跨 Region 读取在线玩家名称，改逐 Entity 采集不可变 UUID/name 快照，异步组合后渲染，不阻塞等待；方法局部队列、无全局缓存；退服退休回调完成 Future，旧菜单代次阻止回写。
- suggested_fix：列表 SQL pageSize 固定十条，菜单缩减槽位会跳过数据；MenuConfigService 统计实际动态槽位，向 TeamService 显式传递 1～54 容量，原 loadViewData 签名仍保留。
- suggested_fix：邀请 Lore 的队长和人数沿用浏览者上下文，改邀请查询直接返回所邀请团队的快照；原 TeamInvitation 构造签名保留。
- suggested_fix：公告作者/时间误用当前队长和团队任意更新时间；添加独立公告元数据列，公告更新事务内一同写入，异步加载不可变快照。已有公告缺少可靠历史元数据时显示“-”，不猜测作者；日志七天清理不影响新公告元数据。旧数据库自动添加列，不改名、不删表。
- uncertain：未提供当前正式服 Vault 经济提供者/MySQL 跨服契约，无法证明所有第三方扣款线程及跨服故障恢复安全；保留既有防重入、预留/提交/补偿路径，本轮不据此声称经济绝无漏洞。

## 验证范围

- Maven package，Java release21；25个验证程序通过，含转职真实SQLite的31项事务断言、菜单全部动作闭合/槽位/返回、页面代次、缓存、任务生命周期、每日三档/跨午夜、邀请与公告元数据、配置迁移、十段条RGB组件。
- 隔离服为Folia 1.21.11-14 / 529aabc、PacketEvents2.14.0。两个离线协议客户端检查菜单与实际交互，所有权由调度包装和模拟经济的isOwnedByCurrentRegion断言辅助验证；两个客户端不等于覆盖所有Region拓扑。
- 模拟经济只注入隔离探针，不进入成品Jar。通过真实职业菜单检查10000费用、余额不足、连点、相同职业、切回、取消、成员权限、0级显示、任务清理和指令绕过；正式Vault/XConomy未安装，MySQL多实例未运行，均为uncertain。
- 协议报告与Jar SHA256绑定，最终检查数量/结果见release-01215-runtime.json。这是协议文本/组件/操作验证，不是图形客户端截图或长期压力测试。
- 离线测试账号头像请求遇到Mojang HTTP429，属于外部皮肤服务限流；不据此宣称头颅纹理联网成功，也没有修改正式头像设置。脚本自身修正标题预期、空格识别和发送节奏后才运行最终验收，不把失败报告冒充通过。
- 本报告是静态审查加上述有限隔离运行结果；folia-supported只允许加载，不能据此保证所有第三方组合、强制停服边界或未来服务端版本安全。
