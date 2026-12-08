# CloudTeam 0.13.50 修改前检查

目标 Folia 1.21.11；范围仅火焰弹爆炸弹飞反馈。开发者 xWtree / CloudXmc。

- must_fix：BedWarsUtilities.fireball（发射者Entity）→Fireball命中/ExplosionPrimeEvent（投射物Region）→CompetitionListener.damage（受击者Entity）把自己也纳入sameSide而取消伤害。本地Folia1.21.11 ServerExplosion.hurtEntities字节码确认：lastDamageCancelled后直接跳过push；另有disableExplosionKnockback世界设置。不能靠设置爆炸半径保证弹飞。保留无自伤/队友保护，新增独立击退通路，不取消其他插件的事件。规则6、8。
- must_fix：爆炸入口只取火焰弹自身中心/方向、发射者UUID和本局UUID，给各在线参赛者安排至少1tick Entity任务。只在玩家所属Entity读取位置、遮挡、写velocity；任务二次验证同局/存活/非复活/非队友/在圈内，原生爆炸仍沿用原地图保护。规则1、2、3、6、7、8。
- must_fix：玩家原生velocity本局下一tick可能已包含爆炸推力，自定义通路使用有界明确速度覆盖，避免两套击退相加；敌方击退记录伤害来源，虚空击杀归属沿用15秒标记。遮挡检查只读已加载且当前拥有的方块，不能跨Region射线。规则6、8。
- 生命周期：只保留单tick可取消任务，设置并发上限，完成/实体退休移除；end/release取消并以epoch阻止旧回调。配置异步读取后发布不可变快照，数值有限且有上下限。规则2、8。
- defer：不更改风弹、TNT、队友伤害、血量、场地或其他道具规则；不测试MySQL。
- uncertain：未取得用户实服其他保护插件的配置，不能证明它们是否取消ExplosionPrimeEvent或PlayerVelocityEvent；不强行恢复第三方取消事件。静态/模拟验证不等同实服效果验证。

未新增用户列出的复活/传送/世界事件监听。核心依据来自本地versions/1.21.11/folia-1.21.11.jar，不把其他版本行为外推到本目标。

## 修改后三轮复核

1. 功能与范围：保留CompetitionListener原生爆炸半径、伤害与地图方块过滤；新增独立火球击退监听/纯数学速度计算/不可变配置类。支持自己火球跳、敌方击退，排除队友、观战、复活保护、圈外及恢复中玩家。敌方有效击退仍记入现有15秒虚空击杀来源；没有修改风弹/TNT、经济、商店、指令权限或其他API。
2. Folia与性能（1.21.11）：投射物所属上下文仅采集火球位置、方向、发射者UUID；玩家位置/遮挡/velocity只在Entity任务读取写入，至少1tick。Bukkit.getPlayer(UUID)仅查询实体句柄；本地CraftServer.getPlayer及PlayerList构造字节码确认底层playersByUUID是ConcurrentHashMap，不在查询时读取玩家Region状态。遮挡线先检查所属Region及已加载chunk，遇到非所属区域保守停止，不同步等待其他Region。配置值拒绝NaN/Infinity并限幅；最多1024个待执行短任务。不引入反射调度、业务legacy调度、同步teleport或IO等待。
3. 生命周期：每个投射物以本身PDC防重复触发；pending任务完成/退休即移除，end/release显式取消，epoch+round身份+match UUID阻止旧局/关闭后的回调作用到玩家。不存在按投射物UUID长期增长的缓存。监听器close注销，不新增外部依赖。

## 验证

- Maven离线clean package成功，成品CloudTeam-0.13.50.jar，plugin.yml随Maven资源过滤同步版本。
- 火球专项210项检查通过：真实监听器和速度逻辑、自己弹飞且自伤仍取消、敌方击退、友军/观战/保护/死亡/退出/恢复隔离、距离衰减/极端数值、同弹防重复、Entity所有权、墙体/未加载/跨Region保护、迟到任务、实体退休、原地图/玻璃/黑曜石保护及玩家放置方块可正常爆破。
- 相关回归：战术道具106、观战隔离64项通过；本轮共380项离线检查。测试及字节码分析输出仅保留在work/verify，不打入业务JAR。
- 未启动Folia实服，未测试MySQL。原生爆炸粒子/音效维持原有逻辑，第三方若取消ExplosionPrimeEvent或PlayerVelocityEvent仍保留其取消结果，未宣称第三方配置全部实服验证通过。
