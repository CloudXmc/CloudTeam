# 0.12.6 修改前检查

参考文件：C:/Users/VOS-User/Desktop/LiPet/gui.yml 的 main / warehouse / info / manage / delete-confirm。目标核心 Folia 1.21.11-14 / 529aabc。

|分类|入口与调用链|上下文 / 所有者|跨界数据与清理|规则及处理|
|---|---|---|---|---|
|suggested_fix|menus/*.yml → MenuConfigService → MenuService.item|启动/重载配置读取 → 玩家 Entity 内显示|不可变菜单定义、字符串；原 quit/reload/stop 清理|规则 6/8：仅重写 25 菜单条目的 Lore，保留动作、槽位、图标、无颜色标题、白玻璃样式；静态配置无新增共享集合。|
|suggested_fix|旧菜单 resource-version → 备份升级 → load|启动或既有异步重载 IO|文件，原备份流程|提高每份资源版本，使既有服务器收到文本；保留原完整菜单备份机制。|
|defer|职业/团队成长与加入等业务逻辑|本轮未修改|仅保留已存在的动态变量|不扩大到业务重构；不对未跑过的职业事件或 MySQL 实服作通过结论。|

排版：短定位行，短句说明，灰色标签＋冒号、白/青色数值；成长页用彩色小节、独立进度条；交互提示与数据分区，团队列表不增加点击提示上方空行；风险只用必要的一至两句。中文文件名、菜单格数、返回链和团队管理十格保持。

## 修改后三遍检查

1. 功能与范围：仅改 25 份菜单的 Lore、资源版本及插件版本号，附加预览与发布说明。151 个物品的文案已整理；移出成员风险说明纠正为清空等级。与修改前快照比较，除 Lore、menu-version/resource-version 外的配置完全一致；未改 Java、指令、权限、业务动作或经济与任务逻辑。
2. Folia 与性能：本轮未新增调度入口、共享状态、实体访问或 IO 调用。现有菜单检查四项通过，启动目标为 Folia 1.21.11-14 / 529aabc；加载菜单 25/25、SQLite 就绪。这个启动检查不等同于全业务线程安全证明。
3. 生命周期与资源：没有新增运行时缓存、监听器或后台任务。原资源升级流程实际生成 25 份旧菜单备份，正常停服完成；预览浏览器在 finally 中关闭，测试服务器已停止。

## 验证证据与边界

- target/verification-results-0.12.6.txt：CloudTeamMenuVerification、MenuStyleAudit、MenuBackNavigationAudit、MenuActionClosureAudit 均通过。
- BuildCloudTeamLorePreview0126.js：非 Lore 配置一致性通过；默认分隔板、标题、槽位、声音与动作保留。
- target/lore-preview-browser-0.12.6.json：浏览器遍历 25 个页签、151 个物品，无页面脚本错误或横向溢出；已查看截图。
- Folia 启停日志：v0.12.6 启用、25 菜单升级备份、25/25 加载、SQLITE 就绪及停服。测试服未安装 Vault 经济服务，因此未验证扣款。
- HTML 和 PNG 是实际 YAML 生成的文字配色预览，示例数值，不是游戏截图。未运行图形客户端、全职业升级、经济交易或跨服 MySQL 测试；历史 0.12.5 的 12 项协议检查不作为本轮重新执行的证据。
