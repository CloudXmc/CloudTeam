// 逐项编写展示文案，仅替换 Lore 与资源版本；功能、槽位、名称及分隔板原样保留。
const fs=require('fs'),path=require('path'),{root,read}=require('./ReadCloudTeamMenuText');
const dir=path.join(root,'src/main/resources/menus');
const h=t=>`<dark_gray>◆ ${t}</dark_gray>`;
const g=t=>`<gray>${t}</gray>`;
const r=(label,value,color='white')=>`<gray>${label}：</gray><${color}>${value}</${color}>`;
const accent={mint:'gradient:#69F0AE:#40C4FF',blue:'gradient:#8DEBFF:#B9A7FF',gold:'gradient:#FFD180:#FF8A65',purple:'gradient:#80DEEA:#B388FF',rose:'gradient:#FF8A80:#FFD180'};
const paint=(t,c='mint')=>`<${accent[c]||c}>${t}</${(accent[c]||c).split(':')[0]}>`;
const section=(t,c='mint')=>paint('◆ '+t,c);
const hint=(t,c='mint')=>paint('➥ '+t,c);
const b=(title,lines,cta,color='mint')=>[h(title),...lines,'',hint(cta,color)];
const s=(title,lines)=>[h(title),...lines];
const menus={
 '主菜单.yml':{
  intro:s('三五好友 · 一起生活',[g('找一个合拍的小队，一起安家'),g('也可以创建属于你们的团队')]),
  'team-entry':s('团队档案',[r('队长','<leader_name>'),r('人数','<member_count>/<member_limit>','yellow')+' <dark_gray>·</dark_gray> '+r('等级','<team_level>/10','aqua'),r('招募','<recruiting_state>'),r('加入','<join_mode>'),'',g('<team_description>'),hint('点击查看团队','blue')]),
  search:b('寻找同伴',[r('当前','<team_filter>'),r('下一个','<next_filter>')],'点击切换筛选','blue'),
  'my-team-or-create':b('你的团队',[g('<primary_action_description>')],'点击<primary_action>','gold'),
  invitations:b('好友来信',[r('待处理','<invitation_count> 条','yellow'),g('查看邀请你的团队')],'点击查看邀请','purple'),
  help:b('初来乍到',[g('了解组队、职业与成长规则'),g('和朋友一起开始新的生活')],'点击查看玩法说明','purple')
 },
 '我的团队.yml':{
  'team-info':[section('团队档案','blue'),r('队长','<leader_name>'),r('成员','<member_count>/<member_limit>','yellow'),r('等级','<team_level>/10','aqua'),'',section('团队福利','rose'),r('等级上限','<member_level_cap> 级','yellow'),r('额外生命','+<health_bonus>','red'),'',g('<team_description>')],
  details:b('一路成长',[g('查看团队等级和成员档案'),g('一起解锁更多成长空间')],'点击查看团队详情','blue'),
  checkin:b('每日相聚',[r('今日','<checkin_status>'),r('可获成长','<actual_team_level_progress>','aqua')],'点击前往签到','gold'),
  management:b('队长专属',[g('照看成员，安排团队大小事'),g('只有队长可以进入')],'点击打开团队管理','rose'),
  tasks:b('今日委托',[g('领取属于当前职业的任务'),g('每档每日一次，完成后次日重置')],'点击查看职业任务','purple')
 },
 '团队详情.yml':{
  summary:[section('团队档案','blue'),r('队长','<leader_name>'),r('成员','<member_count>/<member_limit>','yellow'),r('等级','<team_level>/10','aqua'),'',section('成长福利','rose'),r('等级上限','<member_level_cap> 级','yellow'),r('额外生命','+<health_bonus>','red'),'',g('<team_description>')],
  'team-level':b('共同成长',[r('团队等级','<team_level>/10','aqua'),r('成长值','<team_experience>/<team_required>'),paint('<team_progress_bar>','mint')],'点击查看等级福利'),
  professions:b('你的拿手好戏',[r('主职业','<profession_name>'),r('职业等级','<profession_level>/10','aqua')],'点击查看职业养成','purple'),
  members:b('身边的同伴',[r('成员','<member_count>/<member_limit>','yellow'),r('在线','<online_member_count> 人','green')],'点击查看成员档案','gold'),
  leave:b('离开团队',[g('离开前请再想一想'),'<red>成员与全部职业等级会清空</red>'],'点击进入退出确认','yellow')
 },
 '团队浏览.yml':{
  'team-info':[section('团队档案','blue'),r('队长','<leader_name>'),r('成员','<member_count>/<member_limit>','yellow'),r('等级','<team_level>/10','aqua'),'',section('加入方式','mint'),r('招募','<recruiting_state>'),r('方式','<join_mode>'),'',g('<team_description>')],
  'member-entry':s('同伴档案',[r('身份','<member_role>'),r('成员等级','<member_level>/<member_level_cap>','aqua'),r('职业','<profession_name>'),r('职业等级','<profession_level>/10','yellow'),r('状态','<online_status>')]),
  'request-join':b('结识新同伴',[r('团队','<team_name>'),r('空位','<available_slots> 人','yellow'),r('状态','<join_button_status>'),g('提交申请，等待队长同意')],'点击申请加入')
 },
 '团队管理.yml':{
  summary:s('照看你的小队',[r('队长','<leader_name>'),r('成员','<member_count>/<member_limit>','yellow'),r('待审批','<application_count> 条','aqua')]),
  applications:b('新的相遇',[r('待处理','<application_count> 条','yellow'),g('看看谁想加入你们')],'点击审批入队申请','rose'),
  members:b('同伴名册',[g('查看成员的等级与在线状态'),g('转让队长或移出成员')],'点击管理成员','gold'),
  invite:b('邀友同行',[g('邀请在线玩家成为新同伴'),g('对方需在 60 秒内接受')],'点击挑选邀请对象'),
  notice:b('捎句话给大家',[g('发布团队成员都能看到的公告'),g('记录计划，分享近况')],'点击查看或修改公告','purple'),
  logs:b('一路走来的记录',[g('查看团队加入、退出与设置记录'),g('这里的记录仅供查阅')],'点击查看团队日志','purple'),
  settings:b('按你们的习惯来',[g('修改队名、描述与加入方式'),g('设置友伤和团队聊天')],'点击打开基础设置','blue'),
  logo:b('属于你们的标记',[g('用手持物品装点团队'),g('空手选择时使用自己的头颅')],'点击设置队标','blue'),
  'team-tier':b('多一个好友的位置',[r('当前上限','<member_limit> 人','yellow'),g('补齐差价，扩展成员空位')],'点击查看档位升级','gold'),
  recruiting:b('等候新的同伴',[r('当前','<recruiting_state>'),g('停止后暂停新申请与邀请'),g('团队将排在列表后方')],'点击切换招募状态'),
  disband:b('最后的告别',[g('解散后所有成员都会离开'),'<red>成员与全部职业等级会清空</red>'],'点击进入解散确认','red')
 },
 '团队签到.yml':{
  summary:[section('今天也来见个面','gold'),r('今日状态','<checkin_status>'),r('当前身份','<lp_group>','yellow'),r('下次签到','<next_checkin_time>')],
  'current-reward':[section('身份加成','purple'),r('当前身份','<lp_group>','yellow'),r('当前倍率','<checkin_bonus>','aqua'),'',section('每日成长','mint'),r('普通成员','<default_team_level_progress>'),r('VIP','<vip_team_level_progress>','aqua'),r('SVIP','<svip_team_level_progress>','light_purple')],
  checkin:b('为团队添一份成长',[r('今日','<checkin_status>'),r('基础成长','<base_team_level_progress>'),r('身份加成','<checkin_bonus>','yellow'),r('本次获得','<actual_team_level_progress>','aqua')],'点击完成今日签到','gold'),
  rules:s('签到小贴士',[g('每名成员每天可以签到一次'),g('奖励计入团队等级成长'),g('VIP / SVIP 享有对应加成'),g('成员与职业经验不随签到增加')])
 },
 '团队等级.yml':{
  summary:[section('一起成长','mint'),r('团队等级','<team_level>/10','aqua'),r('成长值','<team_experience>/<team_required>'),paint('<team_progress_bar>','mint')+' '+g('<team_progress_percent>%'),'',section('当前福利','rose'),r('等级上限','<member_level_cap> 级','yellow'),r('额外生命','+<health_bonus>','red')],
  level:[section('距离下一步','mint'),r('等级','<team_level>/10','aqua'),r('成长','<team_experience>/<team_required>'),paint('<team_progress_bar>','mint')+' '+g('<team_progress_percent>%'),'',r('还需成长','<team_remaining_experience>','yellow')],
  'member-cap':[section('个人成长空间','purple'),r('当前上限','<member_level_cap>/100','aqua'),'',g('团队每升 1 级'),g('成员等级上限增加 10 级'),g('10 级团队可成长至 100 级')],
  health:[section('同伴的祝福','rose'),r('当前加成','+<health_bonus> 生命','red'),r('最高加成','+20 生命','gold'),'',g('团队每升 1 级，增加 2 点生命'),g('离开团队后不再享有加成')],
  source:[section('每份活跃都有意义','blue'),g('有效职业活动可带来团队成长'),g('每日签到也能积累成长值'),'',g('和同伴一起，慢慢把家经营好')]
 },
 '团队档位.yml':{
  summary:s('给好友留个位置',[r('当前档位','<tier_current> 人','yellow'),r('已有成员','<member_count>/<member_limit>'),g('升级只补差价，不支持降档')]),
  'upgrade-four':b('四人小队',[r('成员上限','4 人'),r('需补差价','<upgrade_four_cost> 金币','gold'),r('当前状态','<tier_four_status>')],'点击支付并升级','gold'),
  'upgrade-five':b('五人小队',[r('成员上限','5 人'),r('需补差价','<upgrade_five_cost> 金币','gold'),r('当前状态','<tier_five_status>')],'点击支付并升级')
 },
 '团队任务.yml':{
  summary:[section('正在进行的委托','gold'),r('职业','<profession_name>'),r('任务','<task_active_name>'),r('状态','<task_active_status>'),r('进度','<task_active_progress>','aqua'),'',section('委托时限','purple'),r('剩余','<task_active_remaining>','yellow'),r('截止','<task_active_deadline>'),g('退服即放弃，本次进度不保留'),'',hint('点击进入放弃确认','red')]
 },
 '团队公告.yml':{
  summary:s('捎句话给同伴',[r('团队','<team_name>'),r('发布人','<notice_author>'),r('更新于','<notice_updated_at>')]),
  notice:[section('想和大家说的话','purple'),g('<team_notice>'),'',r('发布人','<notice_author>'),r('更新于','<notice_updated_at>')],
  edit:b('分享新的安排',[g('在聊天框输入公告，最多 64 字'),g('输入 T 可以取消')],'点击开始编辑公告')
 },
 '团队日志.yml':{
  intro:s('一路同行的足迹',[g('记下加入、离开和团队变更'),g('回顾团队发生过的大小事')]),
  entry:s('团队足迹',[r('操作者','<log_actor>'),r('相关成员','<log_target>'),r('发生于','<log_time>'),'',g('<log_detail>')])
 },
 '成员列表.yml':{
  intro:s('同伴名册',[r('成员','<member_count>/<member_limit>','yellow'),r('在线','<online_count> 人','green'),r('等级上限','<member_level_cap> 级','aqua')]),
  entry:[h('同伴档案'),r('身份','<member_role>'),r('等级','<member_level>/<member_level_cap>','aqua'),r('职业','<profession_name>'),r('职业等级','<profession_level>/10','yellow'),r('状态','<online_status>'),'',r('加入于','<joined_at>'),r('上次在线','<last_seen>'),g('<member_action_hint>')]
 },
 '成员管理.yml':{
  member:s('同伴档案',[r('身份','<member_role>'),r('职业','<profession_name>'),r('职业等级','<profession_level>/10','aqua'),r('状态','<online_status>')]),
  transfer:b('把小队交给这位同伴',[r('新队长','<member_name>'),g('转让后你将成为普通成员')],'点击进入转让确认','gold'),
  kick:b('与这位同伴道别',[r('目标成员','<member_name>'),'<red>对方成员与职业等级会清空</red>'],'点击进入移出确认','red')
 },
 '入队申请.yml':{
  intro:s('新的同伴在等你',[r('待处理','<application_count> 条','yellow'),g('看看申请，再决定是否同行')]),
  entry:[h('一份入队申请'),r('职业','<profession_name>'),r('职业等级','<profession_level>/10','aqua'),r('申请于','<applied_at>'),'',g('<application_message>'),'',hint('左键 · 同意申请','green'),hint('右键 · 拒绝申请','red')]
 },
 '团队邀请.yml':{
  intro:s('有人想和你同行',[g('邀请有效期为 60 秒'),g('接受前请先选择主职业')]),
  entry:[h('一封组队邀请'),r('邀请人','<inviter_name>'),r('队长','<leader_name>'),r('成员','<member_count>/<member_limit>','yellow'),r('有效期','<expires_in> 秒','gold'),'',hint('左键 · 接受邀请','green'),hint('右键 · 婉拒邀请','red')]
 },
 '邀请成员.yml':{
  intro:s('邀请好友同行',[r('成员','<member_count>/<member_limit>','yellow'),g('挑选一位在线玩家发出邀请'),g('对方需在 60 秒内接受')]),
  entry:b('邀他成为同伴',[r('职业','<profession_name>'),r('职业等级','<profession_level>/10','aqua'),r('团队状态','<team_status>')],'点击发送邀请')
 },
 '创建团队.yml':{
  summary:s('准备你们的小队',[r('队名','<pending_team_name>'),r('职业','<profession_name>'),r('余额','<player_balance> 金币','gold'),g('选择下方档位后将立即创建')]),
  'name-summary':s('这个名字属于你们',[r('团队名称','<pending_team_name>'),g('选择人数档位即可完成创建'),g('创建成功后进入“我的团队”')]),
  cancel:b('再想一想',[g('放弃本次创建，返回团队大厅'),g('此时不会收取金币')],'点击取消创建','red')
 },
 '基础设置.yml':{
  summary:s('按你们的习惯来',[r('团队','<team_name>'),r('队长','<leader_name>'),g('在这里调整团队的公开信息')]),
  rename:b('给小队换个名字',[r('当前队名','<team_name>'),g('最多 6 个可见字符，支持颜色'),g('名称需唯一，并通过违规词检查')],'点击输入新队名'),
  description:b('写下你们的故事',[g('<team_description>'),g('新描述最多 48 个可见字符')],'点击输入新描述','gold'),
  'friendly-fire':b('友好相处',[r('队友伤害','<friendly_fire_state>'),g('关闭后拦截队友间的直接伤害')],'点击切换队友伤害','rose'),
  'invite-mode':b('欢迎新同伴',[r('当前方式','<join_mode>'),g('仅邀请：由队长发出邀请'),g('公开申请：等待队长同意')],'点击切换加入方式','purple'),
  'team-chat':b('只说给同伴听',[r('团队频道','<team_chat_state>'),g('控制团队频道是否可用'),g('成员可用 /cloudteam chat 切换')],'点击切换团队频道','aqua')
 },
 '队标设置.yml':{
  current:s('属于你们的标记',[r('名称','<logo_name>'),r('来源','<logo_current_source>'),r('更新于','<logo_updated_at>')]),
  'held-item':b('选一件喜欢的物品',[g('手持物品，点击生成队标预览'),g('空手时使用你自己的头颅'),g('只记录外观，不会消耗物品')],'点击预览当前选择'),
  selection:s('保存前看一眼',[r('当前队标','<logo_name>'),r('本次选择','<logo_preview_name>'),r('选择状态','<logo_selection_status>'),'',g('<logo_pending_hint>')]),
  confirm:b('就是这个模样',[r('准备保存','<logo_preview_name>'),g('确认后更新团队的菜单队标')],'点击确认更换','green')
 },
 '操作确认.yml':{
  summary:s('执行前再看一眼',[g('<confirm_description>')]),
  confirm:b('请确认你的决定',['<red><confirm_warning></red>',g('确认后将立即执行此操作')],'点击确认执行','red'),
  cancel:b('保留当前状态',[g('不执行本次操作'),g('返回刚才的页面')],'点击取消并返回','green')
 },
 '职业确认.yml':{
  summary:s('你的成长方向',[r('选择职业','<profession_name>'),r('成长方式','<profession_metric>')]),
  confirm:b('从这里开始',[r('主职业','<profession_name>'),g('确认后继续创建或加入团队')],'点击确认并继续'),
  cancel:b('再看看其他方向',[g('保留当前流程，返回职业选择')],'点击重新选择职业','green')
 },
 '职业选择.yml':{
  intro:s('选一件喜欢做的事',[g('让日常爱好成为自己的拿手好戏'),g('同队可以选择相同职业')])
 },
 '职业总览.yml':{
  intro:s('你的十种可能',[r('主职业','<current_profession>'),g('十个职业，各自记录成长'),'<red>离队后全部职业成长会清空</red>'])
 },
 '职业详情.yml':{
  summary:[section('成长档案','mint'),r('职业','<profession_name>'),r('等级','<level>/10','aqua'),r('经验','<experience>/<required_experience>'),paint('<progress_bar>','mint')+' '+g('<progress_percent>%'),'',section('当前方向','purple'),r('主职业','<is_primary>'),r('成长','<profession_source>')],
  progress:[section('下一步的期待','mint'),r('当前等级','<level>/10','aqua'),r('经验','<experience>/<required_experience>'),paint('<progress_bar>','mint')+' '+g('<progress_percent>%'),'',r('升级还需','<remaining_experience> 经验','yellow')],
  source:[section('把爱好慢慢练好','blue'),g('<profession_source>'),'',r('每次获得','<experience_per_action> 经验','aqua'),r('每日上限','<daily_cap> 经验','yellow')],
  milestones:[section('走过的每一步','purple'),'<milestone_bar>',r('已达等级','<unlocked_levels>','aqua'),r('下一目标','<milestone_next_level>'),'',section('成长奖励','gold'),g('<reward_summary>'),g('配置的等级奖励在升级时发放')]
 },
 '玩法说明.yml':{
  summary:s('三五好友 · 慢慢生活',[g('创建一个只属于你们的小团队'),r('三人团队','<three_player_cost> 金币','gold'),r('四人团队','<four_player_cost> 金币','gold'),r('五人团队','<five_player_cost> 金币','gold'),'',g('人数档位可由队长补差价升级'),g('创建或加入成功后冷却 1 小时')]),
  profession:[section('各有热爱','purple'),g('创建或加入前先选择主职业'),g('同队允许重复职业'),r('职业最高','10 级','aqua'),'', '<red>离队、被踢或解散后</red>','<red>成员与全部职业等级会清空</red>'],
  uniqueness:s('独一份的名字',[g('最多 6 个可见字符'),g('颜色代码不计入名字长度'),g('名称不能重复，也不能含违规词'),g('英文名称不区分大小写')]),
  safety:s('安心经营你的小队',[g('重要操作会先请你确认'),g('有效职业活动才计入成长'),g('职业经验有每日获取上限'),g('队名与公告输入不会发到公屏')]),
  'team-level':[section('一起变得更好','mint'),r('团队最高','10 级','aqua'),r('成员上限','团队等级 × 10','yellow'),r('额外生命','最高 +20','red'),'',g('在线时间与职业活动积累成长'),g('离队后个人成长重新开始')],
  checkin:s('每天都来见个面',[g('每人每天可签到一次'),g('签到奖励用于团队等级成长'),g('VIP / SVIP 可获得身份加成')]),
  'team-chat':s('只说给同伴听',[g('/cloudteam chat 切换团队频道'),g('发言请留出间隔，避免刷屏'),g('管理员可按权限开启聊天监听')])
 }
};
const jobs=[
 ['architect','建筑师','建造专精','放置方块','用方块搭起你们理想中的家','gold'],
 ['fisher','钓鱼佬','垂钓专精','成功钓获','在湖边守候下一次惊喜','blue'],
 ['miner','采矿家','矿业专精','挖掘自然矿石','从岩层深处带回珍贵矿藏','purple'],
 ['farmer','农场主','农耕专精','收获成熟作物','把四季的收获带回餐桌','mint'],
 ['hunter','狩猎者','狩猎专精','击杀敌对生物','守护营地，踏入旷野','rose'],
 ['chef','料理师','烹饪专精','完成料理与烹饪','为同伴准备一桌热乎饭菜','gold'],
 ['blacksmith','锻造师','锻造专精','制作与修复装备','让每一件装备都值得信赖','blue'],
 ['enchanter','附魔师','附魔专精','成功附魔物品','为寻常物品赋予新的力量','purple'],
 ['merchant','杂货商','交易专精','完成村民交易','让村庄与物资热闹起来','mint'],
 ['explorer','探险家','探索专精','首次发现新群系','去看看地图之外的风景','blue']
];
for(const[id,name,specialty,source,description,color]of jobs){
 menus['职业选择.yml'][id]=b(specialty,[g(description),r('成长方式',source),r('最高等级','10 级','aqua'),...(id==='chef'?[g('支持森罗料理与原版烹饪')]:[])],'点击选择'+name,color);
 menus['职业总览.yml'][id]=[h(specialty),r('等级','<level>/10','aqua'),r('经验','<experience>/<required_experience>'),paint('<progress_bar>',color)+' '+g('<progress_percent>%'),'',r('升级还需','<remaining_experience> 经验','yellow'),hint('点击查看'+name,color)];
}
for(const[tier,cost,key,color]of [[3,1000,'three','blue'],[4,5000,'four','gold'],[5,10000,'five','mint']])
 menus['创建团队.yml']['capacity-'+key]=b(tier+' 人小队',[r('成员上限',tier+' 人'),r('创建费用',cost+' 金币','gold'),r('支付状态','<'+key+'_player_affordable>'),g('点击即扣款，并创建团队')],'点击创建 '+tier+' 人团队',color);
for(const[tier,color]of [[1,'mint'],[2,'gold'],[3,'purple']])
 menus['团队任务.yml']['task-'+tier]=[h('<profession_name> · <task_tier>'),r('目标','<task_objective>'),r('限时','<task_minutes> 分钟','yellow'),r('今日','<task_daily_status>'),'',g('每档每日一次 · 北京时间 00:00 重置'),'', '<task_click_hint>'];
const backTo={'主菜单.yml':'团队大厅','我的团队.yml':'团队大厅','团队详情.yml':'我的团队','团队浏览.yml':'团队大厅','团队管理.yml':'我的团队','团队签到.yml':'我的团队','团队等级.yml':'团队详情','团队档位.yml':'团队管理','团队任务.yml':'我的团队','团队公告.yml':'团队管理','团队日志.yml':'团队管理','成员列表.yml':'上一级菜单','成员管理.yml':'成员列表','入队申请.yml':'团队管理','团队邀请.yml':'团队大厅','邀请成员.yml':'团队管理','基础设置.yml':'团队管理','队标设置.yml':'团队管理','操作确认.yml':'上一级菜单','职业确认.yml':'上一级菜单','职业选择.yml':'上一级菜单','职业总览.yml':'团队详情','职业详情.yml':'职业列表','玩法说明.yml':'团队大厅'};
const reports=[];
for(const file of fs.readdirSync(dir).filter(f=>f.endsWith('.yml'))){
 const menu=read(path.join(dir,file)),definitions=menus[file];
 if(!definitions)throw Error('Missing menu '+file);
 for(const[id,item]of Object.entries(menu.items)){
  if(id==='back')definitions[id]=b('界面导航',[g('返回'+backTo[file]),...(file==='队标设置.yml'?[g('未保存的预览将被放弃')]:[])],'点击返回','green');
  if(['previous','next'].includes(id))definitions[id]=[h('翻阅列表'),r('当前页','<page>/<pages>'),'',id==='previous'?'<previous_page_hint>':'<next_page_hint>'];
  if(id==='close')definitions[id]=b('暂时告别',[g('关闭当前菜单')],'点击关闭','red');
  if(!definitions[id])throw Error('Missing lore '+file+' '+id);
 }
 let output=menu.raw;
 const marker=output.indexOf('\nitems:')+7,prefix=output.slice(0,marker);
 let sectionText=output.slice(marker)+'\n  __end:\n';
 sectionText=sectionText.replace(/^  ([\w-]+):\r?\n([\s\S]*?)(?=^  [\w-]+:\r?$)/gm,(whole,id,block)=>{
  const lore=definitions[id];
  const replacement='    lore:\n'+lore.map(line=>"      - '"+line.replaceAll("'","''")+"'").join('\n')+'\n';
  const changed=block.replace(/^    lore:[^\r\n]*\r?\n(?:      -[^\r\n]*\r?\n)*/m,replacement);
  if(!/^    lore:/m.test(block))throw Error('Missing lore block '+file+' '+id);
  return '  '+id+':\n'+changed;
 });
 output=(prefix+sectionText.replace(/\n  __end:\n$/,'')).replace(/^(menu-version|resource-version): (\d+)/gm,(_,key,value)=>key+': '+(Number(value)+1));
 fs.writeFileSync(path.join(dir,file),output,'utf8');
 reports.push({file,items:Object.keys(menu.items).length,beforeLines:Object.values(menu.items).reduce((n,i)=>n+i.lore.length,0),afterLines:Object.values(definitions).reduce((n,l)=>n+l.length,0)});
}
fs.writeFileSync(path.join(root,'target/lore-restyle-0.12.6.json'),JSON.stringify(reports,null,2));
console.log('Rewrote '+reports.length+' menus, '+reports.reduce((n,r)=>n+r.items,0)+' item Lore blocks.');
