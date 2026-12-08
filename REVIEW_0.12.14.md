# CloudTeam 0.12.14 分段任务侧栏与公告菜单

目标 Folia 1.21.11；开发者 xWtree / CloudXmc。

## 修改前记录

- suggested_fix：TeamTaskService.display → SchedulerUtil.runAtEntity → PacketTaskSidebar.show → TaskSidebarPresentation.values/lineKeys → 玩家私有侧栏数据包。当前与所有者均为玩家 Entity；排版层只接收不可变任务快照和消息文本，不读取 live state。默认九行留白不足，改为十二行，任务、进度、时间和离线提示间留白；条形参考桌面 LiPet/gui.yml 的 experience_bar 位置与用户截图，用十段薄荷绿至青蓝的细条及灰色百分比。LiPet 目录未提供实现源码，不能声称复制其内部算法。沿用已有退出、任务结束、reload/disable 的侧栏清理，不新增任务或缓存；规则 1/2/6/7/8。
- suggested_fix：MessageService.load → TaskSidebarStyleMigration → YAML 备份及精确默认迁移。沿用启动/重载配置阶段，只处理文件与配置快照，不访问 Player/Inventory。新增 0.12.13 默认快照，只有整段匹配旧默认才更新，服主自定义行序和文案保留；清理临时文件，无新增执行器。规则 8；本次不改变既有配置加载线程模型。
- suggested_fix：MenuConfigService 资源更新 → MenuService 公告页面 → 玩家 Entity Inventory。用户公告配置公告 21、编辑 23、返回 40，资源号递增以备份更新。只改布局，不改队长权限、聊天拦截或公告存储；跨边界沿用原只读菜单数据与 UUID，生命周期沿用原菜单关闭/退出/重载清理；规则 1/2/6/7/8。
- defer：其他菜单/经济/第三方适配不属于本次排版需求，不做额外业务重构。已有菜单成长条本身已采用十段细条和渐变，不重复修改。

## 修改后三轮复核

待完成构建及专项验证后记录。

## 全菜单审查追加：修改前记录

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
