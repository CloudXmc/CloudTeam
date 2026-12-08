# 0.13.3 修改前检查

目标核心：Folia 1.21.11-14（529aabc）。不测试 MySQL。

|分类|入口及调用链|当前/实际所有者|跨边界数据|结束清理|规则|
|---|---|---|---|---|---|
|must_fix|CompetitionCommand → CompetitionArenaManager.select → 四个圈地点|玩家 Entity / 射线经过的 Region|仅坐标快照；读取目标方块前检查整个短射线经过区块的所有权|选区取消、保存、退出、关闭清理|1、6、7|
|must_fix|ArenaManager.save → ArenaStorage.capture/write/load|Entity → 各 Region → Async|坐标及结构字节快照|IO关闭、临时文件finally清理；关闭标记阻断回调|4、6、8|
|must_fix|比赛开局/BedWarsRuntime.tick复活 → LayoutStore.spawn → Players.start|Global数据 / Entity背包与传送|统一出生坐标；旧数据只取第一点|round.close/remove；既有任务停止路径|1、2、4、6、8|
|must_fix|伤害/虚空死亡 → Global死亡状态 → Entity异步传送 → 出生点锁定 → move拦截|Global纯状态 / 玩家Entity|复活票据、坐标、截止时间；不保存Player引用|退服淘汰、结束、reload、disable清理；使用原有tick，无新增循环任务|1、2、4、6、7、8|
|defer|原有床选择器射线、其他模块线程风险|非本轮调用链|本轮不扩展重构|保留后续审查|范围限制|

新快照必须使用带出生点计数的v6格式，兼容v1～v5，避免空点数组造成后续分片错位。既有公开三参spawn方法保留但返回本队统一点。四个圈地点之外的站立坐标行为保持。复活冷却替代旧观战等待，默认出生点锁定3秒。
