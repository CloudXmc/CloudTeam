# CloudTeam 0.13.48 修改前检查

目标 Folia 1.21.11；开发者 xWtree / CloudXmc。

- must_fix：观战/准备/复活等待玩家 → INTERACT_ENTITY / ANIMATION 入站包（网络线程）→ 原版攻击 → 伤害取消。取消伤害不足以阻止原版攻击音效；新增 PacketEvents 前置拦截。网络侧只读取连接 UUID 和当前 CompetitionService 中并发集合/volatile 比赛状态，不访问 Bukkit Player、Entity、Inventory 或世界。PacketEvents 监听在禁用时显式注销，配置重载通过 Supplier 获取新 service，不持有旧 service。规则 2、6、8。
- must_fix：非战斗参赛者 → 伤害非玩家实体/发射投射物/消耗物品/挥手（所属实体事件）缺少统一兜底；增加独立监听器，仅对 participant && !fighting 拦截，退出床仍走既有右键流程。无调度、集合或持久状态。规则 6、8。
- suggested_fix：配置加载 Async → 商店不可变商品快照 → Entity 上创建/支付/发放物品。新增6项原版道具，沿用已存在的 ITEM/POTION 交易，不新增跨区域实体、临时方块、定时任务。盾牌与弩沿用武器不消耗耐久约定。规则 6、8。
- defer：全部菜单/经济/数据库不属于本次修改链；不将局部检查宣称为全插件审计。不测试 MySQL。
- must_fix：旧服主自定义商店已满10项分类 → ConfigDefaults.merge补齐新商品 → BedWarsShopSettings校验失败。只对本版6个新增商品在分类已满时跳过自动补齐；不删除或覆盖服主商品，空位按默认配置顺序补齐。操作只涉及配置快照，不涉及活体/跨区，规则2、6、8。
- uncertain：客户端自身预测动画/其他插件主动播放声音不由取消服务端攻击包保证消失；需实服和客户端核验。

- must_fix：CompetitionService.eliminateNow / BedWarsRuntime.revived → CompetitionPlayers.spectate → 延迟 Entity 回调原来仅检查 participant。退场或重载后回调可能清掉归还背包、重新开启观战；捕获 service/比赛 UUID 并在 Entity 回调复核实例、比赛、RUNNING、spectating、restoring。跨边界仅携带引用用于身份比较、UUID和不可变ArenaPoint；任务沿用调度器1tick，自然执行完清理。规则 6、7、8。

新增监听只使用 Bukkit 原生事件和现有 PacketEvents 前置；不新增用户所列的特殊世界/复活/传送事件。

## 修改后三轮复核

1. 功能与范围：新增蛛网（24铁/2个）、盾牌（8金）、速装弩（20金）、治疗Ⅱ（2绿宝石）、恢复Ⅰ20秒（2绿宝石）、抗性Ⅰ10秒（3绿宝石）。分类分别沿用实用/近战/远程/药水，最多10项、自动居中；盾和弩沿用本局不消耗耐久，死亡清空。保留原有商品/档位/命令/权限/费用/比赛规则，无公共API变更。新增商品沿用真实支付、背包容量检查、Entity库存提交，不新增免费发放入口。
2. Folia与性能：入站监听只读PacketEvents User UUID、volatile当前service与并发名单/等待集合，不获取Bukkit Player或世界；事件兜底只读取实体身份和并发比赛状态。观战切换仍走既有Entity调度（最少1tick）并执行二次有效性检查。商品构造/支付仍在所属Player Entity回调；不新增跨区访问、legacy调度、同步IO或等待。
3. 生命周期：PacketEvents监听onDisable注销，重复start/close幂等，closed使旧回调无效。Supplier读取当前service，不保存已重载的比赛实例。原生监听由插件生命周期注销；无新增周期任务、实体缓存或持久状态。观战旧任务在退场/重载/比赛结束/恢复中立即退出，避免覆盖归还背包与飞行。

## 验证和边界

- Maven离线clean package成功，成品版本0.13.48，仅自身代码与资源；未包含依赖、测试类。
- Spectator0148Audit：64项通过。覆盖观战/准备动作拦截、正常战斗/普通玩家放行、退出物品包保留、服务缺失、重载更换service、重复注册/注销、禁用旧回调、挥手/非玩家攻击/投射物/饮用兜底、观战延迟回调7种状态、6件商品的配置/真实行为类型/正价格/材质、分类居中唯一槽位、旧配置补齐/幂等、自定义费用保留、分类满额保护。
- ShopOrder0147Audit：14项回归通过，包含护甲排序、原有自定义商品/价格保留、居中布局、20分钟默认和一次性配置迁移。
- 检查使用本地Folia1.21.11核心，攻击入口位于原版音效前，入站包拦截更早；完整服务端攻击音效隔离依赖现有PacketEvents前置。缺失/不兼容时记录中文提示，原生事件兜底保留。
- 未连接MySQL，未做Folia1.21.11实服与客户端音频验证；客户端本地预测音效及其他插件自行播放的声音仍需实际核验。本报告不证明全插件无bug。
