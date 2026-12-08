# 0.12.34 修改前调用链核查（目标 Folia 1.21.11）

| 分类 | 入口与调用链 | 当前上下文 / 所有者 | 跨界数据与结束路径 | 规则 |
| --- | --- | --- | --- | --- |
| must_fix | MenuService → TeamLogoRenderer → profile.update → apply | 查看者 Entity → 异步 → 查看者 Entity | 改为纹理 URL/模型快照；异步磁盘；菜单代次校验；请求有界超时；关闭时清理 | 2、6、8 |
| must_fix | PlayerJoinEvent / PlayerQuitEvent → 头像采集 | 玩家 Entity | 仅传 UUID 和纹理字符串到持久化线程；延迟采集至少一 tick | 1、6、7、8 |
| must_fix | respond → reserve → entrants → players.enter | Global 状态机 → SQL Async → 各玩家 Entity | 固定在线 UUID 名单，不能再遍历离线成员发起入场；取消返还名额 | 6、8 |
| must_fix | begin → markPlayed / finish → releaseReservation | Global → SQL Async → Global | 使用顺序异步操作链协调开赛记录和取消返还；stop 等待链完成，不阻塞 Region | 2、8 |
| must_fix | finish → settleRewards → claimPayout → Vault | Global → SQL Async → 支付上下文 | 记录待处理/支付中/成功/失败状态，经济对象在实际支付时读取；不能自动重试不明结果 | 6、8 |
| uncertain | Vault → 实际经济插件 | 第三方实现决定 | 缺少生产经济提供者的 Folia 调用合约；不能声称线程安全已验证 | 6、8 |
| defer | 比赛服务原有场地/背包/移动监听 | 多 Region | 当前补丁只检查必要调用链；保留已有恢复日志，不顺带重构架构 | 8 |

此记录为静态审查，不能替代真实离线 Folia、皮肤插件及经济插件联调。
