# 0.13.54 修改前审查（目标 Folia 1.21.11）

- must_fix：CompetitionAntiCheatListener → 移动/伤害/异步采样 → 简化手长与悬空判断。用户要求移除，删除监听器、配置读取类和默认旧配置；保留游戏禁飞、边界和观战隔离。
- must_fix：Grim 网线程不得读取 Bukkit 玩家/世界/背包。实体事件及实体调度生成 UUID 范围状态，Grim API 事件只读并发 UUID 集合。命中规则 2、6、8。
- must_fix：大圈按已存在的 containsXZ 判定，含全部 Y；观战、物资恢复与非生存模式豁免。玩家移动即时更新，周期复核负责静止玩家和场地/服务切换。
- must_fix：只取消 FlagEvent 不足以阻止圈外回拉。圈外临时附加 grim.disabled / grim.nomodifypacket / grim.nosetback，通过公开 GrimUser.updatePermissions 刷新；额外取消圈外 Flag 与处罚命令，防止切换期间累计违规。
- must_fix：临时权限仅存在在线会话，离线清除；停用时通过仍启用的 Grim 插件实体调度完成权限移除，不能调用已停用的 CloudTeam 调度。终止采样、注销 API 与 Bukkit 监听，清空集合。规则 1、3、7、8。
- uncertain：Grim 自身异步权限读取由其公开 API 实现承担，已核对正式版 2.3.74 源码；本地测试不代表真实 Folia 网络预测测试。不得声称整服无误报。
- defer：现存比赛传送、边界、死亡、GSit 与 SweetFlight 不作无关重构。本次不新增用户列出的争议事件监听。不测试 MySQL。

官方依据：Grim v2.3.74，提交 f31ba923100d9a991939d7ea24fde541d6fa2929；Modrinth 正式发布同时标注 folia、1.21.11。GrimAPI 1.6.0.13（以发布包字节码核验）。

## 修改后三轮检查

1. 功能/范围：仅替换旧基础反作弊并新增可选 Grim 大圈接入。名字、主类、指令、权限、公开 API、游戏禁飞、边界、击退和物品流程未变。新增 config/competition-grim.yml 与三条接入日志；旧配置留在用户磁盘时不再读取。
2. Folia/性能：网线程只读并发 UUID 集合，不读取 Bukkit 玩家。实体操作在事件/实体调度中执行；不新增争议事件。新增的外部插件清理调度封装在 SchedulerUtil，实体至少1tick；无网络/数据库阻塞及反射调度。默认2tick周期复核；普通移动使用事件目标位置。
3. 生命周期：关闭先封闭 scope，再取消周期任务、注销 Bukkit/API 监听；离线清除会话。关闭时在线权限清理由仍启用的 Grim 实体调度承接一次，幂等 Session 不捕获旧管理器。旧队列回调检查 closed，不能重新激活范围。禁用 CloudTeam 后，独立 Grim 回归其全服规则。

## 验证结果

- Maven 离线 clean package 成功，版本0.13.54，Java21目标。
- 34项离线范围/桥接测试通过：外圈/内圈差异、边界包含、异世界、移动目标位置、观战/恢复/创造豁免、三个临时权限、违规与命令门控、既有取消状态、并发关闭、一次清理。分别使用编译API及实际官方Grim JAR的API运行通过。
- 52个YAML严格解析通过；374条直接消息引用、284组替换映射和513条消息检查无缺失、变量不匹配或MiniMessage格式错误。
- 成品JAR确认不含旧检测类/配置，不含Grim/Bukkit/PacketEvents依赖类。
- 官方GrimAC2.3.74 SHA512与Modrinth发布元数据一致。编译API为1.6.0.13，已核对官方发布JAR所用方法签名。
- 尚未在真实Folia1.21.11服务器运行Grim预测/回拉；不连接、不测试MySQL。第三方Grim内部线程与协议行为仍需实服验证。
