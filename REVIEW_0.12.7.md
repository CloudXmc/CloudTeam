# 0.12.7 修改前检查

目标 Folia 1.21.11-14 / 529aabc。范围：权限身份中文 Lore、隐藏成书“原稿”、职业委托差异化与提高难度。

|分类|入口与完整调用链|当前上下文 / 所有者|跨界值与终结|规则|
|---|---|---|---|---|
|suggested_fix|MenuService.open → 异步 viewData → runAtEntity → render → item|玩家 Entity / Inventory|组名、配置字符串；沿用菜单关闭/退出/重载清理|6/8：显示名称不替换 LP 真实组 ID，不更改倍率；BookMeta 仅在所有者上下文隐藏附加提示。|
|suggested_fix|ProfessionEventListener/CookeryEventListener → ProfessionProgressionService.award → TeamTaskService.recordProfessionActivity → TaskSession.submit → Repository.addProgress|事件所属 Region/Entity → Async SQL → Entity 显示|在事件入口捕获来源、材料/实体/群系和消耗等级的不可变快照；不向 SQL 传事件或活物件|1/6/7/8：保留调度封装、至少 1 tick 和任务 ID/时间校验；筛选任务而不更改职业经验来源。|
|must_fix|PlayerMove → discoverBiome 首次发现 → 原任务累计|玩家 Entity → Async DB → Entity|此前仅首次发现能做每日任务，会耗尽可发现群系|2/8：任务内独立去重，与永久探索成长拆分；去重集合只属于活动任务，有界并在终结清理。|
|suggested_fix|ProfessionTaskSettings.load → 旧默认升级 → 不可变 definitions|启用/既有配置加载入口|YAML 文件与不可变规则；升级前备份，保留自定义旧配置|8：只升级完整旧默认，IO 不进入新增 Region 回调。|
|defer|旧有其他成长监听、经济、跨服等链路|本轮不改变|没有新增全局 Player/Entity 引用|不对无运行证据的外部插件、MySQL 或全量旧逻辑作安全结论。|

## 修改后三遍检查

1. 功能与范围：版本 0.12.7，仅身份 Lore、成书附加提示、30 职业委托及必要事件快照/筛选/探索去重链路。中文名称在 messages.yml 中配置，LP 原始组与倍率保持；只给 BookMeta 增加标准 Bukkit HIDE_ADDITIONAL_TOOLTIP。保留公共旧方法重载、命令、权限、任务 ID、每日档位与经济逻辑；两个菜单资源版本增加，默认白玻璃、标题与布局保持。
2. Folia 与性能：新筛选代码是不可变字符串/数字快照，没有异步持有事件、物品、实体或世界。猎杀与烹饪来源在事件入口捕获，再用既有 Entity 调度及任务 ID/时间快照；数据库仍经 TaskSession 有界队列异步更新，侧栏仍回 Entity。群系去重在会话同步方法内读写，最多 1024 键，IO 不在锁内；失败移除本次标记以便重试。未新增传统调度、同步传送、Future 等待或 0 tick 调度。
3. 生命周期与资源：去重仅绑定当前活动任务；更换任务/完成/放弃/close/invalidate 清理。继承原有退出、重载、停服终结路径；没有新增常驻任务/线程/客户端。配置升级流均 try-with-resources，临时文件 finally 删除。测试服已停服，临时 OP 撤销。

## 验证与边界

- 七项检查：30 不同目标及规则来源/材料/附魔级别/维度隔离、群系并发去重/换任务/退出、旧默认与自定义升级边界、每日三档/午夜/换队/并发、任务队列与四项菜单审查通过。
- 目标实服 Folia 1.21.11-14 / 529aabc：0.12.7 启动加载 25/25，旧任务默认配置实际备份升级。最终 Jar 再启停并执行 17 项协议检查通过：default 中文身份与两档收益标签、成书隐藏附加提示且 Lore 保留、三档目标、侧栏、真实泥土不计数、石头从 0/384 到 1/384。
- 1.21.11 协议 written_book_content 组件 ID 为 53，实际成书 tooltip_display.hiddenComponents 包含 53，hideTooltip=false；这是协议验证，未作图形客户端像素验收。
- 退出后只读 SQLite 检查 ABANDONED 与 1/384；旧菜单/任务升级日志与协议 JSON 随包提供。
- 森罗事件 API 仅编译与规则验证；未安装森罗测试真实出餐。未逐项实服完成全部 30 委托、测试经济扣款或 MySQL 群组服。原生矿石/瓜果防刷仍是已有内存过期追踪，并非跨重启/跨服防刷保证；本轮不修改这套机制。
- 未新增用户列出的不可用事件；事件可用性结论仅限此次涉及的 Folia 1.21.11 事件，未声称对其他版本已验证。
