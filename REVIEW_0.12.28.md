# CloudTeam 0.12.28：团队比赛、双选区与随机物资

## 修改前记录

- suggested_fix：我的团队按钮 → OPEN_TEAM_TASKS → MenuService.open → 异步 loadViewData → SchedulerUtil.runAtEntity → 渲染背包。新增 team-task-hub 分类页、team-competition 比赛说明页；team-tasks 保留原职业委托逻辑。点击和 Inventory 操作始终由玩家 Entity 上下文负责，异步只传 UUID、名称和不可变数据快照。沿用请求票据、退出状态清理和菜单关闭生命周期，无新任务或缓存。适用规则 1、2、6、7、8。
- must_fix（新增页面的必要约束）：分类页与比赛页必须加入 TEAM_REQUIRED_PAGES 和 MenuNavigation，防止离队后旧页面继续打开、返回跳过分类页。委托接受失败或放弃后重开也必须指向分类页父级。生命周期与上条一致。
- 用户追加授权比赛玩法：队长邀请、在线成员集结、红蓝各十个出生点、每队 1～10 人、观战/准备点、虚空高度、搭建上限、大圈封锁/小圈重置、随机木桶、全服 Boss 条、指令/菜单限制和 mcMMO 隔离；不加经济奖励。
- must_fix：邀请/接受/退出 → 全局比赛状态机。场地从邀请到重置全程独占，队伍和成员不能重复报名；跨 Region 仅传 UUID/不可变参赛快照。实际背包、Boss 条、传送回写均回到 Entity；场地保存/恢复按区块分片在 Region 处理，文件 IO 在 Async。生命周期停止后不再接受新比赛，背包/位置恢复记录保留磁盘直到玩家恢复成功，离线重进继续恢复。涉及规则 1～4、6～8。
- 初步核心核验（已在运行测试后纠正）：本机 Luminol 1.21.11 源码中确实存在 PlayerRespawnEvent 构造代码，但 Folia 实际走异步 respawn → placeInAsync 分支，未经过此事件。仅发现事件构造代码不足以证明实际调用链可用。
- 修改前 uncertain：比赛需真实 Folia 运行验证；本次已使用隔离 Folia 1.21.11-14 /529aabc 与 mcMMO 2.3.002 进行真实客户端验证，结果见下文。

## 修改后检查

### 第一遍：功能与范围

- 仅新增比赛分类、比赛玩法及其必要接线，原团队、职业、日常委托、公有 API、权限节点保持兼容。新增管理员场地子命令均有补全。
- 大圈只封锁，不遍历方块；小圈保存三维快照，包含方块实体 NBT。红蓝各 10 个出生点，准备/观战大厅可在小圈外。
- 木桶坐标和道具模板原子保存；模板池最多 21 个、木桶最多 256 个。管理员点击背包复制模板，不扣原物，模板不可取出。旧编辑修订号不能覆盖新数据。
- 一场独占，掉线淘汰，入场前持久化背包/位置，退场恢复；重置完成并冷却至少 60 秒后开放。手动 reset 可恢复失败后锁定状态。

### 第二遍：Folia 与性能

- 比赛代码没有直接 BukkitScheduler 入口或同步 teleport；Entity/Region 调度沿用 wrapper、延迟至少 1 tick，不阻塞 Future。
- 方块结构捕获/放置与木桶补货在所属 Region；Inventory、Boss 条、权限 attachment、个人状态在 Entity；磁盘操作在 Async。状态机在 Global，跨边界传坐标、UUID、文本或已序列化快照。
- 共享集合采用 ConcurrentHashMap / 并发 Set / CopyOnWriteArrayList；分片捕获链串行组合，不并发写本地 slices。
- 修复实测性能问题：mcMMO 原逐叶 setPermission 每次触发全量权限重算，20 人集结触发 watchdog。改为注册统一的叶子拒绝节点，每人一次 attachment；修复后的完整 20 人测试没有该 watchdog 报错。
- 规则 5 明确披露：CompetitionListener 原 respawn(PlayerRespawnEvent) 在 Folia 1.21.11-14 实际重生调用链不可用，已删除。按用户要求的“死亡转观战”功能，改为玩家 Entity 调度器内等待恢复存活状态再观战/恢复；轮询在退出、停止时取消。
- PlayerTeleportEvent：CompetitionListener.teleport 使用。Folia 1.21.11-14 实际 teleportAsync 调用路径触发，已实测外部传送封锁；与规则 5 泛化描述不同，以该版本实际运行结果为准。不可外推到其他核心版本。

### 第三遍：生命周期与资源

- ticker、死亡检查任务可取消；退出清理编辑会话、Boss 条、权限 attachment、传送令牌。停止清理所有内存引用，保留必要的磁盘恢复日志。
- prepareupdate 在插件仍启用时完成 Entity 归还。强制卸载时不提交已被禁止的调度，恢复日志供下一次启用/登录恢复。
- 热更新菜单守卫识别旧 Holder 完整类名；拖拽、Shift、数字键、副手、丢弃、创造克隆不可拿出模板和边框。编辑器关闭放弃未保存数据。
- 静态检查不是所有组合下的运行保证；Folia 1.21.11 之外的核心、mcMMO 2.3.002 之外的版本及第三方强制卸载器列为 uncertain，需另测。

### 验证记录

- Maven Java 21 编译、打包通过；成品只含自身业务类及资源，没有 mcMMO/Paper/SQLite 等依赖类。
- CompetitionResourceVerification：全部 YAML 和 2520 段 MiniMessage 解析通过，小圈体积与溢出保护通过；菜单返回与动作处理闭合审查通过。
- `work/verify/runtime-client/competition-final-report.json`：43 项通过，含 10 对 10、20 个独立出生点、无关在线玩家 Boss 条、mcMMO 权限/技能事件隔离、菜单/指令、小圈边界与限高、原背包恢复、木桶随机补货、大圈方块不重置、掉线登录恢复、冷却归零和权限恢复。
- `work/verify/runtime-client/competition-recovery-report.json`：14 项通过、0 错误，包含配置 reload、真实死亡/客户端重生后观战、Y0 虚空移动事件淘汰、判胜、死亡/虚空玩家返回及生存状态恢复、下一次冷却后参赛、prepareupdate 归还准备中的队长并完成清理。
- 测试边界：边界/放置高度/mcMMO 技能与虚空移动事件由隔离测试插件在所属 Entity 上下文触发；死亡和重生使用真实服务端死亡、客户端重生包，20 人邀请/入场/掉线/恢复为真实网络客户端。尚未覆盖人工实际移动的全部碰撞情况、第三方强制卸载和断电事务组合，不能宣称“所有情况下无 bug”。

## 追加需求修改前检查（2026-11-18）

- must_fix：选区 save → ArenaStorage.capture/reset，原实现遍历大圈；Region 拥有方块，只允许小圈坐标快照跨线程，Async 写文件，完成或关闭后释放链。大圈只做坐标封锁，不扫描区块。规则 6、7、8。
- must_fix：木桶工具交互 → 坐标标记 → Async 原子落盘 → Region 补货；物资菜单点击 → Entity 序列化模板 → Async 保存。共享状态为不可变快照，管理器 busy 与比赛 reserve 共用互斥；关闭清空会话，禁止旧类加载器 GUI 移动道具。规则 1、2、6、7、8。
- must_fix：quit → eliminate → joined 恢复，离线淘汰者不能留在参赛集合重回比赛；reset 失败后管理员 reset 必须同时恢复状态机并释放占用。跨线程仅 UUID，个人恢复在 Entity，退出移除会话。规则 2、4、6、8。
- must_fix（实际死亡测试发现）：死亡 → ServerPlayer.respawn → placeInAsync，不经过 findRespawnPositionAndUseSpawnBlock0 内的 PlayerRespawnEvent。CompetitionListener.respawn 回调实际未执行，观战缺失。删除该监听，CompetitionPlayers.afterDeath 每 5 tick 在 Entity 检查；只传玩家调度句柄，退出/停止取消并清空，符合用户明确要求的死亡转观战功能。规则 5～8。核对材料为本地目标 folia-1.21.11.jar 的 javap -c 输出 `work/verify/folia-serverplayer-bytecode.txt`，不能只根据另一分支中的事件构造语句判断可用性。
