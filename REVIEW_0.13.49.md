# CloudTeam 0.13.49 修改前检查

目标 Folia 1.21.11，开发者 xWtree / CloudXmc。范围：搭桥蛋、救援平台、追踪罗盘，以及观战绕过 SweetFlight。

- must_fix：菜单商品→PlayerInteractEvent（Player Entity）→库存扣除。新道具只能在RUNNING存活且非复活锁定时使用；主手右键一次，副手/重复包不得原版使用或重复扣费，新增冷却与比赛身份复核。规则2、6、8。
- must_fix：搭桥轨迹→小圈方块写入（目标Region）。采用无服务端实体的飞行轨迹与鸡蛋物品粒子，不产生鸡、投射物掉落或残留实体；轨迹每次至少1tick，坐标不可变快照跨区；仅空气生成本队羊毛，限制长度、并发和全局生成额度，保护原地图/床/出生/资源点。规则1、2、3、6、7、8。
- must_fix：救援平台→在Player拥有的脚下Region先生成中心方块→其余方块各自Region；平台到期回Region只删除仍属本次租约的方块。正常拆除/替换会使旧租约失效，避免删除后来玩家放置的同材质方块。区域任务可取消，赛后取消旧任务后沿用原小圈快照重置。规则1、2、6、7、8。
- must_fix：罗盘→读取目标位置。已有对战tick在各Player Entity采样位置/名字/比赛UUID，发布不可变快照；使用时只读同局短期快照，排除队友、观战、退出、复活等待；仅修改使用者CompassMeta，不读其他Region玩家位置，不改玩家全局指南针目标。规则2、6、8。
- must_fix：SweetFlight在CloudTeam热重载后仍持有旧类加载器，instanceof新CloudTeamPlugin可能失败；地区DENY及canPlayerFlyAt可能再关闭生存模式观战飞行。CloudTeam在所属Player Entity发布临时Metadata字符串状态，SweetFlight校验当前启用插件实例所有权后读取（不依赖CloudTeam类加载器）。观战优先于Residence/时长/世界限制；准备和实战仍不放行，退场/退出清除，不写永久绕过权限。规则2、6、8。
- must_fix：新增商品自动合并可能挤爆原有10项分类；沿用分类满额不补入的保护。配置/消息均中文注释且只补齐缺失项，异步读取后发布不可变快照。规则6、8。
- defer：不改其他比赛事件、奖励、商店分类和规则；不测试MySQL。
- must_fix：用户追加禁止宠物生物入圈。CreatureSpawnEvent / EntityTeleportEvent在实体Region取消外来Mob进入大圈XZ；复用已有玩家附近已加载区块扫描，在每个Mob实体调度器检查跟随走入、异步传送或热加载遗留，返回上一处圈外快照；没有圈外记录则在最近圈外已加载Region寻找地面后交回Entity teleportAsync。最多2048个跟踪，5tick间隔，离开附近或实体退休显式清理，disable取消所有任务。比赛自带PDC标记NPC放行，不删除宠物。规则1、2、3、4、6、7、8。LiPet桌面参考目录已不存在，插件专用收回API属于uncertain，本版采用原生Mob隔离，不宣称能关闭纯客户端虚拟宠物。
- must_fix：手持自定义物品→MenuService.previewHeldLogo（Player Entity）→appearanceOnly只复制少数ItemMeta字段→数据库保存→菜单反序列化重建，损失CraftEngine等使用的原生数据组件/PDC/损伤等模型判定数据，显示载体。改为完整clone保留组件，只清空图标自己的名称/Lore并隐藏属性附魔提示；后续菜单覆盖展示名称/Lore，不覆盖队标模型数据。不读写原手持物。所有ItemStack操作仍在查看者Entity；异步数据库只接收已有序列化字符串。规则6、8。已按旧算法保存并丢失的外观数据不能凭空恢复，需要重新选取原物品保存一次。
- uncertain：实服粒子观感及SweetFlight/Residence6.0.1.8的最终交互仍需目标服核验；本地Residence仅有6.0.0.1编译API，不宣称实服验证。

新增事件均为Bukkit原生交互/退出事件，没有新增用户所列世界/复活/传送事件。Entity/Region调度只通过SchedulerUtil，处于已拥有的事件/回调内允许同步完成该拥有区域的操作。

## 修改后三轮复核

1. 功能与范围：本轮只新增三件已确认的战术道具、观战飞行兼容、队标完整模型组件保留、外来Mob赛场隔离。插件名称、主类、既有命令、权限、公开API和其他比赛规则保留。商品缺失时自动补齐，已满10项的自定义分类不被强行挤入。旧队标已丢失的模型数据必须重新选择原物品保存。
2. Folia与性能（目标1.21.11）：新Entity/Region调度均经SchedulerUtil官方API且至少1tick；无反射调度、legacy业务调度或同步teleport。道具仅在目标owner区域写方块，罗盘只读不可变位置快照；宠物巡检在Mob Entity、寻找圈外落点在目标Region、返回再交回Entity，未同步等待跨区/数据库/网络。新功能没有新增PlayerRespawnEvent、PlayerTeleportEvent、PlayerChangedWorldEvent、WorldLoadEvent或WorldUnloadEvent监听。
3. 生命周期：单局道具任务显式取消；临时平台UUID租约防旧回调删除新块；生成额度/桥并发/宠物跟踪均有上限；退出/结束清理快照与冷却；宠物close取消巡检和返回任务，回调检查closed及Watch身份；SweetFlight只接受当前启用CloudTeam实例的观战标记，不授予永久权限。

## 本地产物验证

- CloudTeam 0.13.49 Maven离线clean package成功，SweetFlight 1.1.5 build.ps1成功。
- 针对当前构建离线回归共268项通过：战术道具106、模型与观战飞行25、宠物隔离17、原观战隔离64、商店布局14、SweetFlight/SQLite42。
- 所有测试位于work/verify或SweetFlight/verify，未打进业务JAR；未新增打入第三方依赖。
- 没有启动真实Folia服务器，没有测试MySQL。Residence实际6.0.1.8与实服资源包、粒子/音效观感仍需目标服验证。
- 宠物限制覆盖服务端Mob：生成/传送入口立即拦截，跟随由已有附近已加载区块扫描加5tick实体检查处理，存在检测间隔；插件专用收回API和纯客户端虚拟宠物未验证，不宣称完全覆盖。不删除或杀死宠物，比赛自带标记NPC放行。
