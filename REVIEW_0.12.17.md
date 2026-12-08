# CloudTeam 0.12.17 任务计分板进度条

基准Folia 1.21.11；开发者xWtree / CloudXmc。

## 修改前记录

- suggested_fix：TeamTaskService.display → SchedulerUtil.runAtEntity → PacketTaskSidebar.show → TaskSidebarPresentation.values → MessageService组件 → PacketEvents玩家私有侧栏。当前上下文与所有者均为该玩家Entity；跨边界只携带不可变任务快照，不异步读取Player/Inventory。旧侧栏仍是十段斜块，与本次要求的竖条不一致。只改纯数据渲染与消息配置，保留十二行五空行、分数隐藏、倒计时和任务规则。命中规则1/2/6/7/8；无新调度、缓存或数据库操作，退出/任务结束/重载清理沿用原链路。
- suggested_fix：MessageService.load → TaskSidebarStyleMigration → ConfigDefaults。增加0.12.16旧默认快照，精确默认整段迁移；只改过标题/行序但仍使用旧内置条时，仅升级条形键，保留文案与行序。真正自定义条保留字符/颜色，缺少段数时补原十段，避免升级改变其宽度。配置阶段只处理文件与不可变文本，不访问live state；写前备份、临时文件finally清除。规则2/8。
- defer：菜单成长条、经济、任务目标和经验曲线本次不改。没有新增规则5列出的监听。第三方经济/MySQL和客户端资源包字体不属于本轮协议检查范围。

## 修改后三轮复核

1. 功能与范围：只更改任务侧栏纯渲染、消息默认值和旧配置迁移，新增段数配置5～40；菜单默认资源、API签名、权限、命令、任务奖励、退出规则及数据库不改。保留12行5处留白与原objective增量更新。沿用旧条但改了标题/行序的文件只替换条形键；真正自定义条补原十段宽度，二次迁移不再写文件。
2. Folia与性能：目标Folia 1.21.11-14 / 529aabc，新增逻辑不读写Player/Inventory/World；没有新调度、同步传送、反射调度、Future阻塞、跨区live state或事件。仍由原Entity调用链发私有数据包。纯局部字符串/数值，无共享可变集合；配置快照沿用现有volatile发布。
3. 生命周期与资源：没有新增任务、执行器、网络客户端或常驻缓存；旧objective在任务结束、重载、退出/停服按原流程清除，配置迁移写前备份、临时文件finally清理。隔离测试队已解散、prepareupdate完成后正常停服，开发探针禁用，不进入成品Jar。

## 验证范围

- Maven package通过，Java release21；4组相关验证通过：侧栏条形专项38项覆盖0/1/4/50/95/99/100和深灰组件、旧完整默认/自定义标题/真正自定义条迁移及幂等、段数边界；既有侧栏布局/时限/行数、菜单进度80项及任务会话生命周期验证通过。
- Folia1.21.11-14 /529aabc与PacketEvents2.14.0隔离协议40项通过：真实发送侧栏在0/4/50/95/99/100时25段与灰色剩余部分正确、12行与5空行不变、分数隐藏、刷新不重建objective；满条两端RGB存在。真实接受职业任务使用新条；重载清除objective且数据库ACTIVE任务结束；重载后新条仍生效。报告release-01217-runtime.json与成品Jar SHA256绑定。
- 验证是客户端协议文本/颜色组件，不是用户资源包图形客户端像素截图；正式Vault/XConomy、MySQL和长期压力本次未重新实测。开发探针编译曾因从根目录解析相对classpath失败，补绝对target/classes后通过，不涉及业务代码问题。folia-supported标记仅允许加载，不证明所有第三方组合线程安全。
