# 0.13.1 修改前记录

目标核心：Folia 1.21.11-14（529aabc）。只调整三页专用菜单及圈内死亡回传指令拦截；不测试 MySQL。

|分类|入口与完整相关调用链|当前上下文 / 真正所有者|边界数据与终止清理|规则|
|---|---|---|---|---|
|must_fix|NPC交互 → BedWarsShop.show → click → buy/buyUpgrade|玩家 Entity / 玩家 Inventory|显示与点击绑定同一不可变配置及槽位映射；close/quit/reload清理原有集合|1、2、6、7、8|
|must_fix|arena rewards → CompetitionLootMenu.open → paint/click → editSupplies → Entity回调|玩家 Entity → Async文件保存 → Entity|两池序列化快照；标签切换复用原库存；退出删除session，停用清理粒子和session|1、2、6、7、8|
|must_fix|PlayerCommandPreprocessEvent → CompetitionListener.command → 圈地/命令匹配|当前玩家 Entity / 位置及消息同一玩家|仅传递不可变命令字符串、配置列表；无新任务和缓存|2、6、8|
|suggested_fix|ConfigDefaults.load → supplement → 备份并保存|现有Async配置加载 / 纯YML|只迁移旧默认位置和旧物资管理界面；自定义价格与池数据保留|6、8|
|uncertain|第三方死亡插件由控制台或内部API主动发起的传送|缺少第三方源码、插件名与运行契约|本次命令拦截不声称覆盖所有外部内部API传送|边界声明|

本次不新增 PlayerRespawnEvent、PlayerTeleportEvent 等监听；保留现有 Entity 轮询复活路径。按用户要求，既有非本次调用链问题只记录，不进行无关重构。

## 用户追加范围

|分类|入口与调用链|上下文 / 所有者|跨界与清理|规则|
|---|---|---|---|---|
|must_fix|放置/破坏/爆炸 → CompetitionListener → BedWarsRuntime.placed|事件Region / 方块Region|坐标字符串和材质；最终未取消事件才更新记录；每局清空|2、6、8|
|must_fix|generatortool指令 → 选择器交互 → LayoutStore.saveSelection → Async落盘|玩家Entity及点击方块Region|不可变坐标、类型、ID；原有串行写队列，退出不缓存玩家|1、2、6、8|
|must_fix|资源点产出快照 → Region掉落；holo快照 → Entity发送数据包|Global计算、资源点Region、观看者Entity|holo为私有虚拟TextDisplay，不生成服务端实体；退出/离开范围移除，停用仅Channel销毁，无实体残留|1、2、6、7、8|

八阵营沿用red/blue/green/yellow/aqua/white/pink/gray，green使用LIME；本轮补充床颜色一致性。
