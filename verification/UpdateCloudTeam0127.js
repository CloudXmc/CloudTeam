const fs=require('fs'),path=require('path');
const root=path.resolve(__dirname,'../CloudTeam');
const rule=(sources,keys=[],extra={})=>({sources:sources.split(','),keys,...extra});
const equipment=prefix=>['SWORD','PICKAXE','AXE','SHOVEL','HOE','HELMET','CHESTPLATE','LEGGINGS','BOOTS'].map(s=>prefix+'_'+s);
// 名称、目标、数量、分钟、图标和筛选必须一一对应；不增加额外经济奖励。
const tasks={
 architect:[
 ['石筑基业','放置 {goal} 个石材建筑方块',384,45,'STONE_BRICKS',rule('place',['STONE','COBBLESTONE','STONE_BRICKS','MOSSY_STONE_BRICKS','DEEPSLATE_BRICKS','DEEPSLATE_TILES','POLISHED_ANDESITE','POLISHED_DIORITE','POLISHED_GRANITE'])],
 ['木作长廊','放置 {goal} 个木板方块',512,60,'OAK_PLANKS',rule('place',['OAK','SPRUCE','BIRCH','JUNGLE','ACACIA','DARK_OAK','MANGROVE','CHERRY','BAMBOO','PALE_OAK','CRIMSON','WARPED'].map(k=>k+'_PLANKS'))],
 ['精装匠心','放置 {goal} 个砖、石英或玻璃装饰方块',640,90,'QUARTZ_BLOCK',rule('place',['BRICKS','QUARTZ_BLOCK','SMOOTH_QUARTZ','QUARTZ_BRICKS','QUARTZ_PILLAR','GLASS',...['WHITE','ORANGE','MAGENTA','LIGHT_BLUE','YELLOW','LIME','PINK','GRAY','LIGHT_GRAY','CYAN','PURPLE','BLUE','BROWN','GREEN','RED','BLACK'].map(c=>c+'_STAINED_GLASS')])]],
 fisher:[
 ['河鲜满篓','钓获 {goal} 条鳕鱼或鲑鱼',32,40,'COD',rule('fish',['COD','SALMON'])],
 ['奇鱼寻踪','钓获 {goal} 条河豚或热带鱼',16,75,'PUFFERFISH',rule('fish',['PUFFERFISH','TROPICAL_FISH'])],
 ['水底遗珍','钓获 {goal} 件宝藏类渔获',6,120,'NAUTILUS_SHELL',rule('fish',['ENCHANTED_BOOK','NAME_TAG','SADDLE','BOW','FISHING_ROD','NAUTILUS_SHELL'])]],
 miner:[
 ['矿灯初耀','挖掘 {goal} 块自然煤矿或铜矿',96,40,'COAL_ORE',rule('mine',['COAL_ORE','DEEPSLATE_COAL_ORE','COPPER_ORE','DEEPSLATE_COPPER_ORE'])],
 ['深岩冶金','挖掘 {goal} 块自然铁、金、红石或青金石矿',128,60,'IRON_ORE',rule('mine',['IRON_ORE','GOLD_ORE','REDSTONE_ORE','LAPIS_ORE'].flatMap(k=>[k,'DEEPSLATE_'+k]))],
 ['珍矿勘探','挖掘 {goal} 块自然钻石、绿宝石矿或远古残骸',32,90,'DIAMOND_ORE',rule('mine',['DIAMOND_ORE','DEEPSLATE_DIAMOND_ORE','EMERALD_ORE','DEEPSLATE_EMERALD_ORE','ANCIENT_DEBRIS'])]],
 farmer:[
 ['麦浪千重','收获 {goal} 株成熟小麦',256,35,'WHEAT',rule('harvest',['WHEAT'])],
 ['根茎丰收','收获 {goal} 株成熟胡萝卜或马铃薯',384,50,'CARROT',rule('harvest',['CARROTS','POTATOES'])],
 ['田园百味','收获 {goal} 株成熟甜菜、可可或天然瓜果',512,70,'COCOA_BEANS',rule('harvest',['BEETROOTS','COCOA','MELON','PUMPKIN'])]],
 hunter:[
 ['清剿尸潮','击败 {goal} 只僵尸、尸壳或溺尸',64,35,'ROTTEN_FLESH',rule('kill',['ZOMBIE','HUSK','DROWNED'])],
 ['断箭巡夜','击败 {goal} 只骷髅、流浪者或沼骸',80,50,'BONE',rule('kill',['SKELETON','STRAY','BOGGED'])],
 ['险境镇守','击败 {goal} 只高危敌对生物',48,75,'BLAZE_ROD',rule('kill',['WITCH','ENDERMAN','PILLAGER','VINDICATOR','RAVAGER','EVOKER','BLAZE','WITHER_SKELETON','PIGLIN_BRUTE'])]],
 chef:[
 ['田园备餐','取出 {goal} 份烤马铃薯、干海带或森罗研磨产物',128,40,'BAKED_POTATO',rule('furnace,millstone',['BAKED_POTATO','DRIED_KELP','MILLSTONE_PRODUCT'])],
 ['鲜鱼上桌','取出 {goal} 份熟鳕鱼或熟鲑鱼',192,60,'COOKED_SALMON',rule('furnace',['COOKED_COD','COOKED_SALMON'])],
 ['宴席主理','取出 {goal} 份熟肉或森罗锅具、烤架料理',256,90,'COOKED_BEEF',rule('furnace,pot,stockpot,shawarma',['COOKED_BEEF','COOKED_PORKCHOP','COOKED_CHICKEN','COOKED_MUTTON','COOKED_RABBIT','COOKERY_DISH'])]],
 blacksmith:[
 ['铁器成列','制作 {goal} 次铁质工具或防具',16,40,'IRON_PICKAXE',rule('craft',equipment('IRON'))],
 ['钻石精工','制作 {goal} 次钻石工具或防具',12,70,'DIAMOND_CHESTPLATE',rule('craft',equipment('DIAMOND'))],
 ['旧器焕新','有效触发 {goal} 次经验修补（间隔至少 2 秒）',32,90,'ANVIL',rule('mend')]],
 enchanter:[
 ['魔纹练习','完成 {goal} 次附魔台附魔',12,40,'LAPIS_LAZULI',rule('enchant',[],{'minimum-level':1})],
 ['秘法淬炼','完成 {goal} 次要求至少 15 级的附魔',10,60,'ENCHANTING_TABLE',rule('enchant',[],{'minimum-level':15})],
 ['星辉铭刻','完成 {goal} 次要求 30 级的附魔',8,90,'ENCHANTED_BOOK',rule('enchant',[],{'minimum-level':30})]],
 merchant:[
 ['物资换金','完成 {goal} 次获得绿宝石的村民交易',48,40,'EMERALD',rule('trade',['EMERALD'])],
 ['集市备粮','完成 {goal} 次购买食物的村民交易',64,60,'BREAD',rule('trade',['BREAD','APPLE','COOKED_PORKCHOP','COOKED_CHICKEN','COOKIE','CAKE','GOLDEN_CARROT','PUMPKIN_PIE','RABBIT_STEW','SUSPICIOUS_STEW'])],
 ['珍品采购','完成 {goal} 次购买钻石装备或附魔书的交易',24,90,'DIAMOND_SWORD',rule('trade',[...equipment('DIAMOND'),'ENCHANTED_BOOK'])]],
 explorer:[
 ['踏遍乡野','到访 {goal} 种不同的主世界群系',5,45,'MAP',rule('visit',[],{environment:'NORMAL',distinct:true})],
 ['下界勘路','到访 {goal} 种不同的下界群系',4,60,'COMPASS',rule('visit',[],{environment:'NETHER',distinct:true})],
 ['山海行记','到访 {goal} 种不同群系（维度不限）',12,100,'SPYGLASS',rule('visit',[],{distinct:true})]]
};
const q=t=>"'"+t.replaceAll("'","''")+"'";
let y=`# 职业委托：主职业提供三种不同目标，每档每天完成一次，北京时间 0:00 重置。
# 一次仅可接受一个；退出/掉线/被踢即放弃，换职业或团队不刷新已完成次数。
# 不新增金币或物品奖励，职业原有成长保持；主城成长开关关闭时不累计。
# 探险任务只在本次任务内对群系去重，永久首次发现仍单独用于职业升级。
# 制作、村民交易按有效操作计次，Shift 批量操作计一次；烹饪按取出份数计数。
# 森罗事件按实际成功出餐/研磨事件计次，不假设第三方批量份数；未装森罗也有原版完成路径。
# 已接受的数量与时限不因修改配置改变；重载/重启后旧在线任务按原规则终止。
# 原版放置矿石/瓜果沿用内存过期追踪，不提供重启或长期跨服防刷保证。
# tiers：固定 1/2/3 档名称，MiniMessage，建议 2～8 个可见字符。
tiers:
  1: '日常委托'
  2: '进阶委托'
  3: '挑战委托'
# professions：固定职业 ID；unit 为计数单位，建议 1～3 字。
# tasks：固定 1/2/3；name 建议 2～8 字；objective 中 {goal} 替换目标数量。
# target：1～1000000；duration-minutes：1～1440；material：有效原版物品 ID。
# rule.sources：行为来源白名单；空列表不限。允许 place/mine/harvest/fish/kill/enchant/craft/mend/furnace/trade/visit/pot/stockpot/shawarma/millstone/sickle。
# rule.keys：目标白名单，空列表不限；材料/实体用 Bukkit 枚举名，群系用命名空间 ID。
# 森罗厨房目标键 COOKERY_DISH，研磨目标键 MILLSTONE_PRODUCT；镰刀事件缺少逐株材料时不计指定作物委托。
# rule.minimum-level：附魔台要求等级下限 0～100，30 级指选项要求等级，不是扣掉 30 级。
# rule.environment：空字符串不限，NORMAL/NETHER/THE_END 分别为主世界/下界/末地。
# rule.distinct：true 每个目标键只计一次，false 可重复；建议仅群系任务启用，单任务上限 1024 键。
# 每档 objective 必须与 rule 同步调整，避免说明与真实计数不符；移除 rule 即旧式职业总行为计数。
professions:
`;
for(const [profession,choices] of Object.entries(tasks)){
 const units={architect:'个',fisher:'件',miner:'块',farmer:'株',hunter:'只',chef:'份',explorer:'种'};
 y+='  '+profession+':\n    unit: '+q(units[profession]||'次')+'\n    tasks:\n';
 choices.forEach(([name,objective,target,minutes,material,filter],i)=>{
  y+=`      ${i+1}:\n        name: ${q(name)}\n        objective: ${q(objective)}\n        target: ${target}\n        duration-minutes: ${minutes}\n        material: ${material}\n        rule:\n`;
  for(const [k,v] of Object.entries(filter)) y+='          '+k+': '+(Array.isArray(v)?'['+v.map(q).join(', ')+']':typeof v==='string'?q(v):v)+'\n';
 });
}
fs.writeFileSync(path.join(root,'src/main/resources/config/profession-tasks.yml'),y);
const jobNames={architect:'建筑师',fisher:'钓鱼佬',miner:'采矿家',farmer:'农场主',hunter:'狩猎者',chef:'料理师',blacksmith:'锻造师',enchanter:'附魔师',merchant:'杂货商',explorer:'探险家'};
let guide='# 0.12.7 职业团队任务\n\n每个职业三种不同目标；每档每天完成一次，北京时间 00:00 重置。一次只可接受一个任务，退出游戏即放弃；换职业或团队不刷新次数。\n\n|职业|日常委托|进阶委托|挑战委托|\n|---|---|---|---|\n';
for(const [job,choices] of Object.entries(tasks))guide+='|'+jobNames[job]+'|'+choices.map(([name,objective,target,minutes])=>name+'：'+objective.replace('{goal}',target)+'，限时 '+minutes+' 分钟').join('|')+'|\n';
guide+='\n料理师保留森罗出餐联动，也有原版完成途径。锻造、交易按有效操作次数统计，Shift 批量操作算一次；经验修补至少间隔 2 秒；附魔要求指选项所需等级。探险委托内同一群系只计一次，允许再次到访过去发现过的群系，但不会因此重复获得首次发现的职业经验。\n\n不新增任务金币或物品奖励，职业行为仍按原配置成长。旧默认任务配置升级前自动备份，自定义配置保留；如需采用新版目标，可备份后替换 config/profession-tasks.yml，再重启或重载。完整规则见配置中文注释。\n';
fs.writeFileSync(path.join(root,'任务说明.md'),guide);
for(const file of ['团队签到.yml','玩法说明.yml']){
 const p=path.join(root,'src/main/resources/menus',file);
 let s=fs.readFileSync(p,'utf8');
 // 脚本可重复运行；只在仍含旧文案时提升资源版本。
 if(s.includes('<lp_group>')||s.includes('VIP / SVIP'))s=s.replace(/^(menu-version|resource-version): (\d+)/gm,(_,k,n)=>k+': '+(Number(n)+1));
 s=s.replaceAll('<lp_group>','<lp_group_display>').replaceAll('普通成员：</gray>','普通玩家：</gray>').replaceAll('VIP：</gray>','会员玩家：</gray>').replaceAll('SVIP：</gray>','永久会员：</gray>').replaceAll('VIP / SVIP','会员玩家 / 永久会员');
 // 先替换 SVIP 再 VIP，防止子串匹配留下 S。
 s=s.replaceAll('S会员玩家：</gray>','永久会员：</gray>');
 fs.writeFileSync(p,s);
}
console.log('0.12.7: 30 distinct tasks and group Lore updated.');
