# CloudTeam 0.13.47 修改前检查

目标 Folia 1.21.11；开发者 xWtree / CloudXmc。

- must_fix：商店配置加载（Async）→ BedWarsShopSettings.products → BedWarsShop.show（玩家 Entity）→ 按分类顺序分配居中槽位。旧配置补齐商品会把锁链甲追加到末尾。修复为同分类 ARMOR 商品按现有 armor-weight 从低到高替换原护甲位置；只处理局部纯配置列表，不跨线程操作菜单 Inventory；商品 ID、费用、购买行为、档位权重不变。规则 2、6、8。
- must_fix：ConfigDefaults.load → CompetitionSettings.load → CompetitionService 开局 deadline。将默认时长和读取 fallback 从600改1200秒；对旧默认600一次性迁移，其他自定义值保留；记录迁移版本防止以后服主手改600被反复覆盖。配置 IO 沿用现有异步加载路径；没有新增任务或资源。规则 6、8。
- defer：自动拆床仍为既有第8分钟，用户只要求比赛总时长20分钟；更新相关中文说明以免仍写第10分钟结算。

## 修改后三轮复核

1. 功能范围：同分类护甲按 armor-weight 升序，锁链→铁→钻石；默认 YAML 同步调整。排序使用原 Product 对象，不改 ID、金额、数量、权重或交易行为，也不挪动其他分类和非护甲商品。比赛时限与 fallback 改1200秒；旧默认600一次性迁移，其他自定义时长及迁移后手动修改保留。自动拆床仍为第8分钟。版本0.13.47。
2. Folia / 性能：排序只在配置加载时操作方法内 ArrayList，完成后已有 List.copyOf 发布不可变结果；没有菜单点击时排序，无共享可变集合新增，无玩家/世界跨区域访问或新增调度。时长沿用既有开局 deadline，不改进行中比赛。
3. 生命周期：无新增监听、线程、缓存或周期任务；配置升级沿用既有备份和落盘流程。旧配置自动生效无需删除菜单。

## 验证

- Maven 离线 clean package 成功，输出 target/CloudTeam-0.13.47.jar。
- ShopOrder0147Audit 共14项检查通过：旧追加顺序修复、排序幂等、非护甲商品位置保留、原商品引用不变、自定义权重、居中槽位、默认20分钟、旧10分钟迁移、标记、其他配置保留、迁移后手改保留、自定义时长保留、缺失配置补齐和新版YAML顺序。
- 未连接 MySQL；未进行 Folia 1.21.11 实服验证。本版包含上一版0.13.46的自家床被毁Title修复。
