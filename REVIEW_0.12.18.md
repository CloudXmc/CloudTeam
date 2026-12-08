# CloudTeam 0.12.18 团队累计成长与大型档位

## 修改前记录

- must_fix：签到 `TeamService.checkIn` → `TeamRepository.checkIn` 和职业活动 `TeamService` → `TeamRepository.addTeamExperience` 各自按当前级余量扣门槛，数据库 `team_level/team_experience` 也是权威状态，存在多处等级来源。数据库/事务路径为异步仓储，不读取 Bukkit live state；写入通过原事务和 MySQL 行锁/SQLite 写事务完成。修复命中规则8的数据一致性。
- must_fix：`TeamRepository.readTeam` 将持久化等级直接映射为菜单、Placeholder、全息图、生命加成和成员等级上限的输入；修复后统一从累计成长快照推导。旧库迁移只在新增列时读取并批量回写，不重复折算。
- suggested_fix：档位服务、管理员容量调整和菜单原本写死3/4/5；增加默认关闭的大型档位选项与动态创建/升级按钮，并保持旧服既有档位默认行为。
- defer：正式MySQL服务器与LuckPerms、经济插件联机组合未在本轮环境进行实服测试。

## 修改后三轮复核

1. 功能与范围：团队等级统一按累计成长值推导；数据库保留旧列并同步等级/当前级余量，满级累计值封顶；签到和职业成长跨级汇总后只公告最终等级。管理员 `setlevel` 设置等级起点，`setexp` 设置当前级余量；团队人数档位默认仍为3/4/5，可配置切换5/7/10，创建与升级页面读取当前模式。插件公开命令/权限/API不变；版本0.12.18。
2. Folia与性能：数据库写入仍在既有异步仓储调用路径，事务锁保护累计成长读改写。新增菜单内容只在原玩家实体菜单上下文渲染；没有新增调度器、Bukkit live-state访问、事件监听、共享缓存或跨区回调。没有添加或修改规则5列出的不可用事件。
3. 生命周期与资源：没有新增任务、执行器、客户端或常驻缓存。数据库连接和结果集使用try-with-resources，迁移收集只含字符串/整数/长整型快照后再更新，避免SQLite在打开ResultSet时更新同表。

## 验证与限制

- Maven离线package成功，Java 21编译133个业务源码。
- 纯函数验证覆盖0、升级前1点、精确门槛、多级累计、满级和`Long.MAX_VALUE`封顶。
- 仅静态代码与本地SQLite驱动可用；本轮未启动Folia隔离服，也未验证旧版真实数据库文件迁移及MySQL服务端行为。Folia目标为1.21.11；`folia-supported`只允许加载，不代表第三方经济或数据库组合已经实服验证。
