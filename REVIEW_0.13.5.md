# 0.13.5 场地快照上限审查

目标核心：Folia 1.21.11-14 / 529aabc。

修改前：`CompetitionSettings.load` → `ConfigDefaults.load` 读取和备份 YAML，随后发布不可变比赛配置；管理员 Entity 中 `CompetitionCommand` → `CompetitionArenaManager.save` 读取本人的选点，验证坐标和体积。硬上限 300 万导致 4104099 格选区无法保存（must_fix）。配置迁移仅传数值，不新增共享对象。保存沿用 `ArenaStorage.capture` 的 Global 查世界、Region 分片、Async 落盘路径，跨线程使用坐标和结构字节；已有取消标记、Future 超时与临时文件清理保持。涉及规则 1、2、6、7、8；分片格式及其他比赛逻辑 defer。

修改后：功能上只提高上限和迁移旧默认值；赛后仍等重置成功和冷却到期，配置键和快照格式不变。Folia 性能方面保留逐分片调度，无新增线程、事件或跨 Region 访问。资源方面继续使用现有回调、取消标记、临时文件清理，无新增常驻状态。

Folia 1.21.11-14（529aabc）SQLite 隔离服实测：旧默认 300 万自动更新；5,012,640 方块超限提示正确；4,104,099 方块保存约 66 秒，读回 1,296 个分片，手动还原约 65 秒并恢复测试方块，无所有权错误。51 份 YAML 检查通过。MySQL 未测试。
