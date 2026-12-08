# 0.13.4 修改前检查

目标：Folia 1.21.11-14 / 529aabc。测试仅使用隔离服 SQLite。

| 分类 | 入口与调用链 | 当前 / 实际所有者 | 跨边界数据及清理 | 规则 |
|---|---|---|---|---|
| must_fix | `CompetitionSettings.load` → `ConfigDefaults.load` → 配置数值校验 → `CompetitionArenaManager.save` | 配置走既有加载流程；选区校验在管理员 Entity 线程 | 配置为不可变 record；选区为 UUID 与坐标；失败保留待保存选点 | 2、6、8 |
| must_fix | `CompetitionCommand` → `CompetitionArenaManager.save` → `ArenaStorage.capture/write/load/reset` | Entity 校验 → Global 世界查询 → Region 分片 → Async 文件写入 | 传递坐标和结构字节；既有异步链、关闭检查和临时文件清理；极狭长场地应在创建分片前拒绝读入端无法加载的数量 | 1、2、6、7、8 |
| defer | 分片读写、赛后重置策略和其他模块 | 保持现有所有权和调度 | 保留既有格式、分片大小与生命周期 | 范围限制 |
| must_fix | `MenuService.previewHeldLogo` → 序列化 → 保存；`TeamLogoRenderer.create` → 大厅或队标预览 | 最初持有物读取和最终菜单写入均在玩家 Entity 上 | 只传独立物品副本和序列化数据；旧记录渲染时清理，预览沿用现有页面生命周期；不新增共享缓存 | 2、6、8 |

修改后审查：新上限和错误提示仅应用于小圈保存；新增预检与快照读取共用分片数量上限，存档格式不变。队标按允许的外观字段重建，旧记录无需重写。无新增线程、调度、缓存、监听器或 IO，复用原有异步链与清理；不新增 Folia 事件依赖。

验证：Folia 1.21.11-14（529aabc）离线 SQLite 隔离服，旧默认上限迁移、旧武器和附魔书图标清理、资源包模型和染色保留通过；3,011,854 方块超限提示正常；1,794,296 方块约 30 秒保存，读回 576 分片，手动重置恢复标记方块。无所有权或事件错误，测试服已停止。51 份 YML 检查通过，MySQL 未测试。
