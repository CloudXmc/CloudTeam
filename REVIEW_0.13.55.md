# 0.13.55 内置 Grim 源码：修改前审查（Folia 1.21.11）

当前授权：将 Grim 反作弊源码集成进 CloudTeam，只有团队赛生效。撤销0.13.54外置插件/大圈权限桥接方案；不更改其他团队和比赛玩法。不测试MySQL。

- must_fix：原0.13.54外置Grim监听 → Bukkit实体事件/轮询 → 临时权限。删除这条桥接，改成宿主内置源代码模块，运行时只加载公共库，不注册第二个插件。
- must_fix：Grim网线程 → Check.flag / shouldModifyPackets / SetbackTeleportUtil / MovementCheckRunner → 通过只含UUID的比赛作用域检查。只有RUNNING、存活且不在复活等待、恢复中的参赛者允许执法。准备、普通生存、观战、结束立即失效。跨线程只传布尔/UUID，规则2/6/8。
- must_fix：Grim官方JavaPlugin入口改成宿主适配器，启动/关闭由CloudTeam管理。移除整服命令、观战控制、更新检查、遥测和TAB自动接入；独立配置写入 anticheat/grim，避免覆盖CloudTeam配置。
- must_fix：复用上游平台调度包装；Folia实体/区域延迟至少1tick，移除同步teleport回退与反射调度风险。使用宿主已有Folia检测结果。规则1/3/4/7。
- must_fix：停用时先使比赛作用域失效，再停止引擎、自有任务、监听器、HTTP/线程池和类加载器。不能取消宿主其他业务任务；上游cancelTasks宿主全取消必须替换为模块级句柄清理。规则8。
- must_fix：最终插件不包含公共依赖。运行库单独下载/保存lib，校验官方来源哈希；引擎类确实由保留的Grim源码编译，不拿官方完整插件改名充当内置源码。
- must_fix：保留GPLv3及上游署名，分发对应源码和重现构建步骤。
- uncertain：Grim上游模拟引擎及公共库的完整Folia线程契约需要真实服务器验证。不会把静态检查或离线模拟称为实服验收。
- defer：不对无关经济、团队等级、菜单进行改写。不新增用户列出的争议事件；若源码中出现则按目标核心核对后记录。


## 修改后三轮审查（目标 Folia 1.21.11-14 / 529aabc）

1. 功能与范围：实际从上游611份 Java 源码派生编译引擎；宿主不再加载外置桥接，没有第二个 JavaPlugin。正式 RUNNING + alive + 非复活等待/眩晕 + 非 restoring 才允许执法。比赛开关和 updatePrepared 再次约束所有违规、处罚、回拉与拦包入口。准备、普通生存、观战、庆祝和退出后失效。原比赛合法道具、禁飞、边界、mcMMO/GSit 保护保留。未改公开API/命令/玩法。新增报名就绪门控，不让缺少协议历史的热加载连接参赛。
2. Folia与性能：复用上游平台调度封装、缓存宿主Folia判定、实体/区域至少1tick、移除未使用的反射Unsafe tick注入和同步传送回退。背包/坐标/世界/权限所有者采样，Netty使用快照，重同步按区块分别投递。不可变静态查找表保留；UUID/会话/任务共享表使用并发集合；预测集合限于连接网络上下文。原世界缓存/第三方协议库完整并发契约仍属 uncertain，不由有限测试推导完全安全。下载异步，60秒/32MiB上限、连接/读取超时和关闭谓词。禁用独立违规存储，未测试MySQL。
3. 生命周期与资源：关闭先撤销谓词，取消模块句柄、终止独立PacketEvents、关闭HTTP客户端/BukkitAudiences，清理玩家和快照任务并关闭URLClassLoader。不取消宿主其他任务。新到的模块句柄在关闭后立即取消；旧处罚/回拉回调再核验作用域。配置重载复用同一引擎，只刷新总开关。初次启动失败保持报名关闭，日常生存不中断。

## 验证结果

- Maven clean package / 增量 package 成功，Java21目标、插件版本0.13.55。
- 33项离线断言通过：全部Phase、复活/眩晕/观战/恢复、维护更新、总开关、无UUID、引擎未就绪与未跟踪连接、停用幂等、过期任务取消、依赖提取过滤与映射保留。
- Folia 1.21.11-14实服11项检查通过：从源码构建的引擎启动、仅CloudTeam+PacketEvents安装、离线玩家登录与连接跟踪、直接调用实际Reach违规入口得到 outside=false / match=true / after=false、配置重载单引擎且仍可检测、关闭scope=false且任务0、普通连接继续在线，正常停服无插件或Region所有权异常。
- 实服违规入口测试使用仅测试服探针切换UUID谓词，验证实际引擎门控；完整比赛状态机通过独立状态测试验证。没有假称使用外挂或完整多队实战验收。
- 严格解析52个YAML；374条直接消息引用、286组替换映射、514条消息检查通过，无缺失/变量不匹配/MiniMessage格式错误。
- 成品检查确认嵌入引擎包含新编译的GrimPlayer/预测检查等业务代码，无上游shade/API/internal依赖class，无第二个plugin.yml；宿主Jar不含第三方class及旧桥接/旧粗略反作弊。
- 未新增用户列出的争议Bukkit事件；模块中无 PlayerRespawnEvent / PlayerTeleportEvent / PlayerChangedWorldEvent / WorldLoadEvent / WorldUnloadEvent 监听，不对这些事件作跨版本不可用结论。
- uncertain：全部外挂、旧协议/Via、基岩、群组服及高并发战斗组合，未完成运行时验收。火焰弹/风弹/击退需要部署服实际道具链复核。未测试MySQL。

## 来源与分发

基于GrimAC2.3.74 commit f31ba923100d9a991939d7ea24fde541d6fa2929，保留GNU GPLv3及作者署名。对应CloudTeam及修改后的Grim源码、编译依赖和构建步骤一并提供；未在线公开发布。运行依赖源来自已校验Modrinth发行文件，实际引擎来自本次源码编译。
