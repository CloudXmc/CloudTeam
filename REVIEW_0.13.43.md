# CloudTeam 0.13.43：移除重复队友淘汰提示

开发者：xWtree / CloudXmc。目标：Folia 1.21.11。

## 修改

- 删除比赛淘汰时额外发送给队友的 `competition.bedwars.team-member-eliminated` 提示。
- 保留一次性的 `competition.bedwars.eliminated-broadcast` 全场比赛提示、击杀反馈和队友复活提示。
- 删除默认消息中的废弃淘汰提示节点；已有配置即使保留该节点也不会再被代码调用。

## 验证

- Maven clean package 成功，输出 `target/CloudTeam-0.13.43.jar`。
- 未连接 MySQL，未运行真实 Folia 或第三方比赛服。
