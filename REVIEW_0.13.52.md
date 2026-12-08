# CloudTeam 0.13.52 修改前检查

目标Folia1.21.11；范围：自动赛场重置完成提示、语言文件与消息变量审查。

- must_fix：returnAfterMatch→arenas.reset Future→Global成功回调，目前只有管理员手动reset才发reset-done，自动赛后重置不通知。成功且仍冷却时全服提示真实剩余秒数；场地重置并开放后才提示可以报名，不在重置失败/停服/旧比赛回调宣称开放。规则1、6、8。
- must_fix：competition.draw仍称立即返回原位置，与10秒庆祝和主城命令不符；celebration硬写主城与可自定义传送指令不符。修正默认文本，仅迁移逐字匹配旧默认的值，保留自定义语言并沿用写入前备份。规则6、8。
- must_fix：CompetitionLobby.join（Global）实际容量来自不可变规则与完整基地数，但lobby-full/roster-full写死8队/5人/含队长；把实际limit快照传给消息，不更改报名规则。setup-incomplete去掉过时至少2队，villager-blocked不再误称所有被禁村民都在圈外。规则6。
- suggested_fix：管理员选点反馈直接显示inner-a/red-shop等内部ID；使用独立纯文本标签转换器读取语言快照，原存储ID/命令参数保持不变，不异步读取玩家活体。规则6。
- suggested_fix：补齐所有Phase枚举显示名，避免新阶段用于展示时回退英文键。团队日志和签到等直接消息引用同时做静态契约审查。
- 审查依据：Java语法树对照源码消息入口已检查364处直接引用、274个变量Map、482个消息字符串：缺失键/缺失变量/严格MiniMessage格式错误均为0；旧正则检查器的bedwars前缀候选是tell自动加competition前缀造成的误报，不作为问题修改。
- 生命周期：广播继续走现有Global→Player Entity wrapper，至少1tick；回调确认当前match，stop后不广播。仅新增配置字符串和纯快照逻辑，无新计时器/实体/缓存/依赖。不测试MySQL；实服语言观感未验证。

## 修改后三轮复核

1. 功能与范围：增加自动赛后重置完成、冷却结束开放及重置失败通知；维护锁定时不虚报开放，未开赛取消不刷全服提示。修正平局、庆祝退场、实际人数上限、场地配置及村民拦截文案，补齐阶段与管理员选点中文标签。原命令参数、存储ID、权限、公共API、战斗及经济规则保持原样。仅精确匹配旧默认语言时迁移，用户自定义内容保留，并沿用原文件写入前备份。
2. Folia与性能：目标Folia 1.21.11。广播沿用SchedulerUtil的Global→各Player Entity链路，至少延迟1tick；异步保存仅携带文本快照。未增加跨区活体访问、反射调度、Region阻塞或业务层legacy BukkitScheduler调用。此次未新增或改动事件监听器；不据此声称已完成全部旧监听器的核心版本核验。
3. 生命周期与资源：未新增计时器、实体、缓存或依赖；重置回调继续校验当前比赛、stopped及插件启用状态，旧比赛/停服/重载后的迟到通知被抑制；失败保持报名锁定。

## 验证结果

- Maven离线clean package成功，成品版本0.13.52。
- ResetLanguage0152Audit：125项通过，覆盖真实returnAfterMatch/tick回调、冷却/维护/失败/旧回调/禁用、Global→Entity发送、中文阶段与选点、真实报名上限以及旧默认迁移/自定义保留/备份。
- Celebration0151Audit：118项回归通过，覆盖10秒庆祝、退场/重置顺序及重载；共243项行为检查。
- Java语法树消息契约审查：372处直接引用、285个变量Map、511个消息字符串；缺失键、缺失变量、严格MiniMessage格式错误均为0。最终纯文案调整后再次通过。
- BedWarsResourceAudit：52个YAML严格解析及179个比赛消息引用检查通过，动态阵营/阶段/货币/管理员结果完整。
- 边界：以上为构建、静态审查及离线模拟结果，未进行真实Folia服务器运行测试，未测试MySQL。
