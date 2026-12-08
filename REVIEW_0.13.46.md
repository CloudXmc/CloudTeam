# CloudTeam 0.13.46 自家床摧毁 Title：修改前检查

目标：Folia 1.21.11。开发者：xWtree / CloudXmc。

| 分类 | 入口和调用链 | 上下文 / 所有者 | 跨界值 / 清理 | 规则 |
| --- | --- | --- | --- | --- |
| must_fix | 床破坏最终事件 → BedWarsRuntime.confirmBreak → BedWarsRound.breakBed → 局内通知 | 挖床玩家 Entity；接收者各自 Entity | 目前只有聊天与音效，缺自家床 Title。只在原子拆床成功后派发，携带 round / side / UUID；回调校验局号、阶段、成员和在线状态，不重复结算 | 1、2、6、7、8 |
| must_fix | CompetitionService.tick → BedWarsRuntime.tick → 自动拆床 | Global；接收者各自 Entity | 复用同一通知方法，自动拆床原子成功时调用；比赛结束或停用后回调失效 | 1、6、7、8 |
| defer | 其他历史 Title、床拆除逻辑与其他比赛功能 | 原调用链 | 本次只补床摧毁反馈，保留已有局内聊天与音效 | 范围 |

预期：仅被拆床阵营的当前在线参赛者看到 Title（含该队仍在本局的观战成员）；不向其他队或普通玩家发送。复用 SchedulerUtil，至少一 tick 后在接收者 Entity 上显示；短期回调，不增加长期任务或集合。语言从 messages.yml 读取，缺失键由既有补齐机制自动写入，保留自定义内容。

## 修改后三轮复核

1. 功能和范围：仅在人工拆床的原子结算成功后新增本队 Title；自动拆床复用同一入口。已有局内聊天和拆床音效保留，未改菜单、命令、权限、商店、胜负或物品结算。版本提升为 0.13.46。
2. Folia / 性能：只遍历并发参赛者表，跨界传 round 引用（并发纯数据）、阵营、UUID 与不可变成员记录；显示在 SchedulerUtil.runAtEntity 的接收者实体上下文内，至少一 tick 延迟。回调核对在线状态、局号、原 round 身份、RUNNING 阶段、成员记录，防止退出或下一局串提示。无 IO、同步等待、反射调度或跨玩家 live state 读取。
3. 生命周期：无新增周期任务、缓存、线程或资源。仅短期实体回调；比赛结束关闭 round，停用使 current=false，因此旧回调不会再显示。使用既有插件调度清理。

## 验证

- Maven 离线 clean package 通过：target/CloudTeam-0.13.46.jar。
- BedDestroyed0146Audit 执行真实 CompetitionService.showBedDestroyedTitle、BedWarsRuntime.confirmBreak 和自动拆床 tick 方法，24 项断言通过：仅本队收件、三秒 Title 文本、退出 / 离线 / 换队 / 换局 / 结算 / round 关闭的回调失效、重复拆床一次通知、禁止自拆、自动拆床一次通知、缺失语言节点补齐与自定义保留。
- 测试的 Bukkit、玩家和调度使用 Mockito；独立测试没有 Minecraft Sound 注册表，使用同包测试音效输出桩。测试类不进入成品。没有运行真实 Folia 1.21.11 客户端，也未测试 MySQL。
- messages.yml 的两个新节点自动补齐，无需整份覆盖服务器原有语言配置。
