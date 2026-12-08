# 0.12.37 修改前检查记录

目标：Folia 1.21.11-14 / 529aabc，SQLite；按用户要求跳过 MySQL。所有测试在隔离目录运行。

| 分类 | 入口、完整调用链 | 当前上下文与真实所有者 | 跨边界数据 | 终止与清理 | 命中规则/处理 |
| --- | --- | --- | --- | --- | --- |
| must_fix | `/cloudteam help` / 子命令参数不足 → TeamCommand.help / usage | 玩家 Entity 或控制台 Global；只读配置并发送消息 | 字符串 | 单次调用 | 配置/语言规范：创建帮助硬编码 3/4/5，多个提示没有语言键；按实际档位生成并提取语言 |
| must_fix | holo start → async 查询团队 → Global → Region → ensureDisplay/render | 世界实体属于坐标 Region；配置不能在多线程裸读写 | 团队不可变记录、坐标、文本、配置快照 | stop 目前仅取消定时器，已在途查询仍可能生成实体 | 规则 6/8：增加停用票据，配置封装、异步保存快照，过期回调不得生成实体 |
| must_fix | holo refresh → TextDisplay.setViewRange | 坐标 Region | 数字 | 单次渲染 | API 单位：viewRange 是 64 方块倍率，直接写 20 不是 20 格；换算并加入可配置显示文本 |
| must_fix | CompetitionOneHitAxe.consume(null) | 仅调用者 Entity 上下文；物品属于持有人 | 无跨线程 | 单次调用 | 规则 8：空值分支反而解引用，修复空值保护；保持原公共方法 |
| must_fix | CompetitionPlayers.enter/start → CompetitionExitBed.create；CompetitionLoot.fill → CompetitionOneHitAxe.create | 玩家 Entity / 木桶 Region | 消息字符串不可变快照 | 单次物品创建 | 语言规范：退出床与一击斧 lore 硬编码；提取到 messages.yml，保留旧 API |
| suggested_fix | CompetitionSettings.load → axeMaterial | 启动/重载配置阶段 | 材质名称 | 配置快照生命周期 | 配置说明允许原版斧头，代码却排除 WOODEN_AXE；与说明统一 |
| defer | TaskSidebarStyleMigration.applyStyle 的旧测试 | 纯内存 | YAML | 单次测试 | 旧断言将新增进度条配置误当作覆盖自定义行序；用现行测试验证标题/文案/行序保留，不回退新版迁移 |
| uncertain | Vault/XConomy、LuckPerms、CloudSkin 和 SweetFlight 实际实现 | 第三方线程契约取决于安装版本 | 通过现有接口边界 | 各服务已有停止入口 | 隔离测试验证本插件接口；真实提供者未安装的结果单列，不用模拟器冒充真实集成 |

管理员菜单：普通菜单没有物资管理入口；命令、打开、点击、选择器权限均已校验。保持独立。
