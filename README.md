# CloudTeam 0.12.3（团队系统）

CloudTeam（团队系统）是面向养老生存服的 3-5 人小型团队插件，基准目标为
Bukkit 标准 API、Paper/Folia 1.21.11 和 Java 21。

开发者：xWtree  
项目组织：https://github.com/CloudXmc

## 当前已实现

- Folia 调度封装：业务代码不直接调用传统 BukkitScheduler。
- 25 个独立中文 YAML 菜单，支持重载、MiniMessage、边框、槽位、Lore 和点击动作。
- 每份菜单独立配置打开、点击、成功、失败、翻页和关闭音效。
- `PLAYER_HEAD` 支持玩家皮肤、队长/成员头像、`head` 动态引用和 `headBase` 材质。
- 团队列表默认显示创建者头颅，转让队长不会改变团队图标归属。
- SQLite 默认存储与自动建表。
- MySQL 配置预留：切换到 `storage.type: mysql` 时自动下载 MariaDB JDBC 单 Jar。
- Vault 经济接入；XConomy 通过 Vault 提供经济服务。
- LuckPerms 主组读取，VIP / SVIP 签到倍率。
- 主职业选择与保存。
- 3 / 4 / 5 人团队档位创建。
- 队名可见长度 6、颜色代码不计入长度、违规词检查、危险字符拦截。
- 创建团队时的唯一索引保护、玩家创建锁、支付日志和失败退款。
- 每日团队签到，只增加团队等级成长值。
- 团队等级、成长值和成员等级上限计算。
- 团队等级额外生命上限应用与退出清理。
- 聊天输入队名强制拦截，不会广播到公共聊天栏。
- 动态团队列表、成员列表、邀请、申请和团队日志。
- 队长独占邀请、审批、成员移出与团队设置权限；普通成员只能查看公开信息。
- 公告、描述、队名和队标持久化。
- 友伤、加入方式和团队聊天设置实际生效。
- `/cloudteam chat` 个人公共/团队频道切换。
- 同队成员友伤根据团队设置自动拦截。
- 十个职业独立等级、经验和每日经验上限。
- 建造、钓鱼、采矿、农耕、狩猎、烹饪、锻造、附魔、村民交易与群系探索成长。
- 切换主职业后保留各职业独立进度。
- 玩家放置的方块不会为采矿或农耕重复提供经验。
- PlaceholderAPI 团队、职业、等级、人数与权限组变量。
- 原版 `TextDisplay` 团队实时榜，可配置位置、视距与刷新间隔。
- 成员个人等级从在线时间与职业活动累计。
- 团队任务支持团队聊天、职业经验和在线时长目标，使用实时积分板展示进度与时间。
- 任务只在本次在线期间进行；退出游戏即中途放弃，重新上线必须重新接受，离队或解散也会清理任务。
- Folia 任务侧栏通过 PacketEvents 2.14.0 数据包接口显示，不调用该核心禁用的 Bukkit Scoreboard API。
- 成员等级受“团队等级 × 10”和总等级 100 双重限制。
- 成员每日经验上限与可配置升级公式。
- 退出、被踢或解散会清空成员等级、全部职业进度和群系发现记录。
- 职业等级奖励命令与数据库一次性里程碑领取。
- 森罗物语厨房锅、高汤锅、烤肉架、磨盘和镰刀专用事件。
- MySQL 跨服事件表与每服 ACK，防止事件重复处理。
- 跨服团队聊天、成员变更、团队设置和等级更新同步。
- 收到其他子服事件后刷新在线成员缓存、属性、PAPI 和团队榜。
- `/cloudteam menu [玩家]` 管理员代开菜单。
- Tab 补全、热重载、SQLite/队名规则逻辑验证。

## 命令

```text
/cloudteam
/cloudteam menu [玩家]
/cloudteam create <3|4|5> <队名>
/cloudteam profession <职业ID>
/cloudteam checkin
/cloudteam chat
/cloudteam invite <在线玩家>
/cloudteam apply <团队名> [留言]
/cloudteam accept|decline <团队名>
/cloudteam approve|reject <玩家>
/cloudteam transfer|kick <成员>
/cloudteam leave
/cloudteam disband confirm
/cloudteam notice|description <文本>
/cloudteam holo set|remove|refresh
/cloudteam reload
```

## 前置与软依赖

- 必需：Paper 或 Folia 1.21.11。
- 创建付费团队：Vault 与一个已注册到 Vault 的经济插件。
- 权限加成：LuckPerms；未安装时使用默认组。
- 可选：PlaceholderAPI、CraftEngine、KaleidoscopeCookeryPlugin。
- SQLite 驱动由 Paper 在首次启动时自动下载。
- MySQL 驱动仅在启用 MySQL 后延迟下载。

## PlaceholderAPI

```text
%cloudteam_team_name%
%cloudteam_team_name_plain%
%cloudteam_team_name_bracketed%
%cloudteam_show_name%
%cloudteam_leader_name%
%cloudteam_member_count%
%cloudteam_member_limit%
%cloudteam_team_level%
%cloudteam_team_required%
%cloudteam_member_level%
%cloudteam_member_level_cap%
%cloudteam_health_bonus%
%cloudteam_profession%
%cloudteam_profession_name%
%cloudteam_profession_level%
%cloudteam_profession_experience%
%cloudteam_lp_group%
%cloudteam_checkin_status%
```

`team_name_bracketed` 与 `show_name` 使用同一套显示配置：

```yaml
placeholders:
  # 没有团队时的显示内容。
  default: ''
  # 有团队时的前缀与后缀，支持 & 与 MiniMessage 颜色。
  prefixBrackets: '&7[&f'
  suffixBrackets: '&7]'
```

普通 `team_name` 与 `team_name_plain` 默认不带方括号。

## 菜单音效与头颅

每份菜单位于 `plugins/CloudTeam/menus/`，可以独立配置：

```yaml
sounds:
  open: 'BLOCK_NOTE_BLOCK_PLING:0.55:1.35'
  click: 'UI_BUTTON_CLICK:0.55:1.2'
  success: 'ENTITY_EXPERIENCE_ORB_PICKUP:0.55:1.35'
  error: 'BLOCK_ANVIL_LAND:0.35:1.55'
  page: 'ITEM_BOOK_PAGE_TURN:0.7:1.2'
  close: 'UI_BUTTON_CLICK:0.45:0.9'
```

音效格式为 `音效名:音量:音调`。留空或填写无效音效时自动使用内置默认值。

玩家头颅支持与 PlayerGuild 相同的习惯：

```yaml
material: PLAYER_HEAD
head: '${player}'
```

还支持 `head: '${leader}'`、`head: 'uuid:玩家UUID'`、玩家名，以及：

```yaml
material: PLAYER_HEAD
headBase: '玩家皮肤 Base64 或 64 位材质哈希'
```

团队列表、成员、申请、邀请和在线玩家列表会自动使用对应玩家皮肤，不需要重复配置。

## 数据库

默认生成：

```text
plugins/CloudTeam/cloudteam.db
```

当前核心表：

```text
cloudteam_teams
cloudteam_members
cloudteam_player_profiles
cloudteam_profession_progress
cloudteam_discovered_biomes
cloudteam_profession_milestones
cloudteam_checkins
cloudteam_creation_payments
cloudteam_invitations
cloudteam_applications
cloudteam_logs
cloudteam_sync_events
cloudteam_sync_acks
```

## 跨服同步

主配置中的相关节点：

```yaml
server-id: survival

storage:
  type: mysql

cross-server-sync:
  enabled: true
  poll-interval-seconds: 2
  retention-hours: 24
```

部署要求：

- 所有子服必须连接同一个 MySQL 数据库。
- 每个子服的 `server-id` 必须不同，只能使用字母、数字、下划线和短横线。
- SQLite 只适合单服；即使多个子服放在同一台机器上，也不要共用 SQLite 文件。
- 事件由每个子服独立 ACK；发布服在写入事件的同一事务内确认自身事件，不会重复处理。
- 过期事件由 `maintenance-server: true` 的主城服定期清理。
- 跨服团队聊天会保留已校验的队名颜色，同时转义玩家名和聊天正文。

## 构建

在 Windows PowerShell 运行：

```powershell
.\build.ps1
```

成品：

```text
target/CloudTeam-0.12.3.jar
```

## 验证

本轮已完成：

- Maven Java 21 编译通过。
- Folia 1.21.11 实际启动并启用插件。
- 25/25 菜单加载成功。
- SQLite 自动建表成功。
- 队名长度、颜色、违规词和注入字符逻辑测试通过。
- SQLite 核心表、职业成长表和跨服同步表结构测试通过。
- 邀请、申请、职位、转让、踢出、退出和解散的临时 SQLite 生命周期测试通过。
- 两台逻辑子服独立读取、独立 ACK、发布服不重复读取自身事件的测试通过。
- 最终 Jar 在 Folia 1.21.11 二次启动通过，25/25 菜单加载成功。
- `0.8.1` 修复空团队列表错误渲染空白团队模板、头颅皮肤缺失和菜单无音效。
- `0.8.2` 移除空团队占位物品，固定功能按钮改用普通图标，仅返回/关闭使用导航头颅，并持久化团队创建者头像。
- `0.8.3` 将玩法说明重构为标准 5×2 共 10 个信息格，并确保 10 个功能图标不重复。
- `0.8.4` 完成全部菜单视觉审查：统一“团队”术语、清除动态列表占位纸张、修复重复图标和团队详情加入按钮槽位冲突。
- `0.8.5` 将玩法说明中重复的两个职业列表替换为团队权限和团队聊天说明。
- `0.8.6` 创建团队改为先关闭菜单并安全输入队名，再进入“请选择你的职业”，输入内容不会进入公屏。
- `0.9.0` 补齐团队大厅筛选与全部列表分页，接通职业详情、转让队长成员选择和所有菜单动作闭环。
- `0.9.1` 补齐分页边界提示、加入团队/接受邀请的职业前置自动续接和操作失败音效。
- `0.9.2` 修复职业选择按钮未传递职业 ID，点击时错误显示“未知职业”。
- `0.9.3` 移除创建成功提示，并新增数据库持久化的一小时创建/加入冷却。
- `0.10.0` 新增团队任务、实时积分板、截止时间、退服恢复和任务进度持久化。
- `0.10.1` 完成返回链路、任务并发唯一性、积分板生命周期和跨服清理专项审查。
- `0.10.2` 修复邀请入队后的返回父页面，并将“我的团队”关闭按钮统一改为返回团队大厅。
- `0.10.3` 恢复创建团队全服公屏公告，新增配置开关，并保持无个人动作栏提示。
- `0.10.4` 将创建团队全服公告标签统一为“团队系统”。
- `0.10.5` 创建团队公告按档位显示三人、四人或五人团队。
- `0.10.6` 点击团队人数档位后立即创建，并直接跳转“我的团队”。
- `0.10.7` 完成功能完整性审查，补齐任务并发约束、积分板生命周期、返回链路和跨服任务清理。
- `0.10.8` 修复签到页和队标页因父页面指向自身造成的返回循环。
- `0.10.9` 将任务进度改为数据库原子累加，并完成返回链路与并发专项审查。
- `0.10.10` 新增菜单资源版本升级：旧菜单会先备份，再自动替换为新版模板。
- `0.10.11` 参考玩家示例重构队标设置菜单，并修复取消预览后状态未清除。
- `0.10.12` 将默认队标按钮和默认预览图标统一改为画。
- `0.10.13` 队标原样预览；空手设置时使用玩家自己的头颅，选择后再确认保存。
- `0.10.14` 重构菜单归属：“我的团队”只保留四个主入口，队标只能从团队管理进入，任务页移除签到并改为团队聊天任务。
- `0.10.15` 团队管理收敛为队长唯一权限；移除副队长职位与职位调整，补齐成员只读列表、后端越权校验、返回文案、团队详情在线人数和等级里程碑排版。
- `0.11.0` 全部菜单改为中文文件名并统一 LiPet 分层样式；分隔板保留原风格；职业活动正式提供团队等级成长；职业里程碑支持手动补领；团队任务支持确认后放弃；菜单标题统一使用无颜色默认样式。
- `0.11.1` 旧英文菜单迁移后自动归档，菜单目录只保留中文 YAML 文件。
- `0.12.0` 新增团队招募开关与停止招募后排展示；停止期间禁止新申请和邀请；新增队长付费团队档位升级。

## 升级说明

- 数据库表、字段和索引会在启动时自动幂等迁移。
- `messages.yml` 缺失的新消息键会自动读取插件内置默认值。
- `config/team-creation.yml` 缺失的新配置项会使用代码默认值。
- 菜单通过 `resource-version` 判断是否需要升级。
- 升级旧菜单前会备份到 `plugins/CloudTeam/upgrade-backups/版本号/menus/时间/`。
- 备份完成后才会写入新版菜单模板，不会直接覆盖到不可恢复的位置。

尚未进行：

- 两台真实 Folia 子服连接同一 MySQL 的联网联调。
- 安装可用的 Vault 经济实现后，对真实玩家执行扣款与退款测试。

### 0.12.1 菜单精简

- 团队管理改为九个实际功能：申请、成员、邀请、公告、设置、队标、日志、档位、解散；转让在成员管理中操作。
- 普通成员从团队详情退出；队长需要先转让或解散。
- 队标只保留手持选择、预览和确认，空手使用自己的头颅；默认队标使用创建者头颅。
- 移除手工补领职业奖励、重复的下一等级/联动信息卡、重复任务状态与重复返回。配置的升级奖励继续自动发放。
- 职业详情、团队等级、队标设置和玩法说明收紧为 45 格；保留原有白玻璃分隔板与无颜色菜单标题。
- 返回保存原父页面、页码及页面参数；动态物品数据优先于页面默认值。
- 菜单升级时自动备份旧配置；菜单目录仍为 25 个独立中文 YAML。

### 0.12.2 菜单与在线任务

- 团队管理恢复为中间两排五列的十个功能，招募开关放在第二排；基础设置移除重复开关。
- 团队大厅与团队档案删除“职业构成”；列表点击提示上方减少一行，全部菜单统一跳过空动态内容、合并连续空行及移除尾部空行。白玻璃分隔板保持原样。
- 接受任务后右侧显示任务名、目标、进度条、剩余时间、开始时间和截止时间，完成或放弃后移除；提示使用普通聊天消息。
- 退出游戏、掉线、被服务器踢出均中止任务，数据库保留 ABANDONED 记录，重新登录不恢复旧进度。
- 每次在线会话拥有独立且有界的异步 SQL 队列；退出后拒绝新进度，快速重连先等待旧清理，旧任务 ID 不能影响新任务。
- 在线任务只按接受之后的实际整秒累计，不再通过成员经验的整分钟定时器提前增加一分钟。
- 安装包额外提供独立的 `packetevents-spigot-2.14.0.jar`，和 CloudTeam 一起放入 `plugins/` 后重启。已有兼容 PacketEvents 时不要重复安装。
- 未安装 PacketEvents 时，CloudTeam 会异步下载固定版本并校验 SHA256；下载后需重启加载，期间拒绝接受新任务并给出中文说明。前置代码未打入 CloudTeam Jar。
- 任务侧栏文本在 `messages.yml` 的 `team-task.sidebar` 中配置，旧消息文件缺失的键自动使用内置默认值。

### 0.12.3 菜单交互与在线计时

- 异步菜单结果绑定打开请求序号与菜单持有者；过期查询、已关闭页面和重载前的结果不会重开或覆盖当前页面。
- 聊天输入有可配置的主动超时，默认 60 秒（范围 15～300 秒）；到期返回原菜单。支持 T、取消、cancel，取消词可在 `config/menu-interactions.yml` 修改。
- 成员在线经验按当前在线会话的实际整分钟结算；重连、离队、总开关关闭均不继承未结算时间。仍受原成员每日经验与等级上限限制。
- 放弃任务确认绑定当时任务 ID，确认期间任务变化不会误放弃新任务；慢数据库下单个任务会话最多只有一个状态检查在途。
- 热重载会终结旧菜单输入计时与页面请求，并重新读取在线成员团队状态。

本次验证：15 项独立检查通过；本地 Folia 1.21.11-14 / 529aabc + PacketEvents 2.14.0 上使用协议测试客户端验证导航、输入超时与取消、内容不泄漏到公屏、任务侧栏建立/清除、重载清理和菜单关闭。在线经验的整分钟边界另以真实服务器、SQLite 数据前后读数检查。未进行真实图形客户端像素检查、双服 MySQL 联调或长时间压力测试。
