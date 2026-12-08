# CloudTeam 内置 Grim 源码模块

上游：[GrimAnticheat/Grim v2.3.74](https://github.com/GrimAnticheat/Grim/tree/v2.3.74)，提交 `f31ba923100d9a991939d7ea24fde541d6fa2929`。保留 GPLv3 许可证与原作者署名；CloudTeam 对整合后的作品按 GPLv3 提供对应源码。开发者 xWtree，组织 CloudXmc。

本目录保留实际修改后的上游 Java 源码。构建时从源码编译引擎，不使用官方发布包中的引擎 class，也不注册第二个 Bukkit 插件。`lib/` 是编译前置，不打入成品 CloudTeam JAR。运行库从官方发行包校验 SHA-512 后提取到插件数据目录 `lib/`，只包含公共依赖及 PacketEvents 映射资源。API/内部扩展库属于上游公共 GrimAPI 依赖。

## 构建

安装 JDK 21～25 和 Maven 3.9，在 CloudTeam 根目录运行 `mvn clean package`。JDK 23 之后必须显式启用 Lombok，本项目 POM 已配置 `-proc:full`。源码包附带本模块完整 `lib/`，主项目提供的 `lib/repo/` 是本地 Maven 前置；常规 Paper/Vault/PAPI 依赖通过 POM 仓库解析。得到 `target/CloudTeam-0.13.55.jar`，编译目标 Java 21。

`maven-antrun-plugin` 编译 `src/main/java` 与宿主接口，生成 `embedded/grim-engine.jar`。该嵌入模块只含业务 class、配置及许可证，无第三方依赖、无 plugin.yml。上游依赖包原文件的来源、版本及 SHA-512 固定在 `GrimRuntimeLibraries.java`；发行版离线缓存放在 `plugins/CloudTeam/lib/grimac-libraries-source-2.3.74.jar`，不能作为 Bukkit 插件安装。

## 适配改动

- 替换原 JavaPlugin 入口为宿主适配器；删除外置插件桥接路径，命令、更新检查、遥测、TAB 自动接入和独立观战控制不启动。
- UUID 谓词同时约束违规、拦包、处罚命令、回拉、踢出；只允许正式团队赛存活选手，排除复活等待、观战、物资恢复和结束状态。
- 客户端协议状态仍需持续跟踪，以便开局时已有世界/实体/速度快照；非比赛玩家不执法。基础协议解析不是按区域装卸，不能为准备开始才注入。
- 沿用上游平台调度封装并使用宿主缓存的 Folia 判定；实体/区域调度至少 1 tick。只取消本模块句柄，禁止取消宿主其他任务。
- 背包、坐标、世界和权限从实体所有者采样；背包预测在网络上下文，区块重同步按每个区块所属 Region 分别读取。
- 关闭先撤销作用域，再终止 PacketEvents、自有任务、玩家快照、HTTP 客户端和 classloader。启动下载有时间/大小限制及关闭检查。
- 内置模块禁用独立违规数据库，不创建第二套数据库线程池。告警保留控制台输出。CloudTeam 自身存储不变。

## 验证边界

实际测试核心 Folia 1.21.11-14 `529aabc`。隔离测试验证启动、离线玩家连接、真实 Reach 违规入口作用域、配置重载单实例和关闭清理；离线状态测试覆盖全部比赛阶段。并非所有外挂、协议、风弹/火焰弹战斗组合和高并发实战验收；上游引擎不因可加载就自动证明完全线程安全。未测试 MySQL。
