# 0.13.56 修改前记录（目标 Folia 1.21.11-14 / 529aabc）

- must_fix：finish(Global) → returnAfterMatch → players.restore(Entity/teleportAsync) → lobbyReturn.send(Entity) 再执行 PlayerWarp。第二次传送和600tick观察器是本次删除范围；只保留持久化参赛前坐标、背包与飞行恢复。删除观察器及其所有任务/旧提示，旧配置备份后移除命令。
- must_fix：finish → celebration.begin/tick(Global) → Player Entity，仅播放粒子且覆盖全部参赛者。传递胜利团队UUID，Entity检查在线/当前队伍/位置，复制Location后投递对应Region生成真实Firework。仅传递坐标快照和UUID，所有元数据操作在Owner。平局不生成胜利烟花。
- must_fix：真实烟花需要独立伤害隔离、有限寿命及关停移除。采用PDC标记、事件内无伤害客户端真实爆裂，所有实体移除回Owner；Global不读取实体位置。配置重载/结束取消待生成任务；关停清空实体表。热卸载后的最后一次移除使用仍启用的PacketEvents调度所有者，回调仅持有实体，不持有旧服务。
- defer：既有比赛状态机、Grim实现及其他事件不在本次重构范围；未新增用户列出的争议事件。现有事件跨版本可用性不从本次有限验证推导。
- uncertain：本次不测试MySQL；完整多队实战与所有外部传送/飞行插件组合尚未验收。
