# 0.13.3 三轮审查与验证记录

目标核心：Folia 1.21.11-14 / 529aabc。修改前调用链与所有权记录见REVIEW_0.13.3_WORK.md。

## 功能和范围

- 准星圈地仅修改a、b、inner-a、inner-b，wait/spectator/spawn继续使用站立位置与朝向。
- 新增独立ArenaBlockSelection短射线工具，未选中不覆盖已有选点，读取方块前检查整段射线经过区块所有权。
- 每队统一出生点，旧附属YML只读取spawn1；不用的spawn2～spawn5不再干扰场地就绪判断。三参spawn公开入口保留兼容。
- 圈地保存取消旧红蓝各五点前提；v6二进制显式存点数量，兼容v1～v5，无空数组导致的分片错位。
- 复活回统一点后锁定3秒，阻止位移、击退、伤害及操作；复用既有fighting守卫。看向允许，未使用动作栏。
- 修正实际死亡的巡检迟到后把已复活玩家重新送观战区的风险；仍使用实体巡检，不新增不触发事件的监听。
- 精确默认迁移带一次性规则版本，保留管理员后续自定义5秒，提示/说明集中在语言文件。
- 插件名、主类、权限、原命令名称、成员人数上限及经济行为未改。

## Folia与性能

- 新逻辑未直接调用传统BukkitScheduler、同步teleport、Future.get/join。
- 方块射线在玩家Entity上下文内且拥有全部候选区块；出生和背包处理复用SchedulerUtil与teleportAsync。
- 传送完成后的锁定发布回到玩家Entity，比赛状态容器并发安全。锁定发布先于移除待复活票据，无操作空隙。
- 使用原有一秒比赛tick，不新增常驻轮询或强制加载世界区块；到期资格按毫秒判断，提示在下一次tick发送。
- 没有新增PlayerRespawnEvent、PlayerTeleportEvent、PlayerChangedWorldEvent、WorldLoadEvent、WorldUnloadEvent监听。当前项目这些名字只出现在说明注释。

## 生命周期和资源

- 复活、锁定状态只有UUID、坐标和时间；不保存Player或Inventory引用。
- 退服淘汰remove、结束close、reload/end、disable/release清除锁定和票据。
- 传送防重入用独立Object票据、条件删除，上一局迟到回调不能解除下一局同玩家的锁。
- beginStun验证原票据和round.open，禁止淘汰、结束后的迟到回调重新加锁。
- IO继续异步串行，文件句柄try-with-resources，临时文件finally删除；无新增执行器或HTTP客户端。

## 验证结果

- Maven Java21目标打包成功，成品0.13.3只含项目自身代码，未包含测试Probe或公共依赖类。
- Respawn0133Audit：804项通过，100轮并发、每轮16个锁定提交；覆盖3秒边界、床被拆后已预留复活、退服/关闭清理和配置迁移幂等。
- BedWarsResourceAudit：51份YML严格重复键检查、158处比赛消息引用检查通过。
- 真实Folia隔离服：26项检查通过，errors为空。覆盖四点准星坐标/无目标保留、无旧出生点保存、v1～v6读取、v6空出生数组读回、旧多点兼容、队长队员同点出生、锁定移动/击退/伤害/商店守卫、到期恢复、锁定退服、第二次死亡及锁定中热加载恢复。
- 日志未见Folia所有权错误或事件异常，隔离服正常停止，未访问MySQL。
- 真实运行报告：work/verify/runtime-client/bedwars-0133-report.json；日志同目录bedwars-0133-server.log。

本轮静态检查范围为修改链路；上述运行覆盖不等于全部第三方插件组合验证。原床选择器等非本轮链路风险仍标defer，不作安全保证。快照v6降级须使用旧备份。
