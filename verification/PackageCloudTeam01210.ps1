$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.10'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
if (Test-Path -LiteralPath $releaseRoot) { throw ('发行目录已存在，请先检查：' + $releaseRoot) }
if (Test-Path -LiteralPath $sourceRoot) { throw ('源码目录已存在，请先检查：' + $sourceRoot) }
New-Item -ItemType Directory -Path $releaseRoot,$sourceRoot | Out-Null
foreach ($file in @('target/CloudTeam-0.12.10.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.10.md','任务说明.md','配置说明.md','target/verification-results-0.12.10.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach ($directory in @('menus','config')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/' + $directory)) -Destination $releaseRoot -Recurse
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination (Join-Path $releaseRoot 'config.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'runtime-client/release-01210-runtime.json') -Destination $releaseRoot
$installText = @'
# 团队系统 0.12.10 安装与更新

1. 推荐停服，备份 plugins/CloudTeam，移走旧 CloudTeam Jar，放入 CloudTeam-0.12.10.jar，保留现有数据库和自定义配置后启动。
2. 如使用第三方热卸载工具：先执行 /cloudteam admin prepareupdate，等待“本服菜单与任务已清理，可以卸载并更新”提示，再卸载并启用新版。准备期间菜单与新业务暂停，新版启用后恢复。不要跳过此步骤直接强制卸载；被卸载的插件不能在无监听空档继续保护背包。
3. 任务侧栏需要独立 PacketEvents 2.14.0，包中已附；已有兼容版本不要重复安装。Vault 与已注册经济服务用于付费创建和人数升级，LuckPerms 为签到组加成，其他软依赖见 README。
4. 新增缺失配置自动写回并备份到 upgrade-backups/0.12.10/config/，已有自定义值与未知项保留。完全匹配旧默认的职业曲线会备份后提高，已有职业等级/经验不清空；自定义曲线不覆盖。
5. 本次仅更新玩法说明、团队档位、团队管理三份菜单资源；更新前自动备份。自定义布局请从 upgrade-backups/0.12.10/menus/ 中合并取回。其余界面与服主白玻璃保留。

职业升级总计 130000 经验，默认每日上限 2000，从一级零经验开始理论至少 65 个满额成长日。每级门槛见配置说明.md，config.yml 中 professions.level-required-experience 可调整。

创建/加入冷却在 config/team-creation.yml，默认 membership-cooldown-seconds: 3600；不是主 config.yml。3→4 人升级 50000，4→5 人 100000，3→5 人 150000；创建原价仍 1000/5000/10000。

/cloudteam reload 会关闭旧团队菜单、停止本服进行中的团队任务并移除侧栏；已完成的每日档位保留。普通退出游戏仍视为中途放弃。

权限仍为 cloudteam.use（普通功能，默认 true）与 cloudteam.admin（管理，默认 OP 并包含 use）。管理员可使用 admin list/info/delete/setlevel/setexp/setcapacity/prepareupdate；具体参数与副作用见配置说明.md。不会赋予普通玩家团队管理权限。

包内主 config.yml、config 文件夹、menus 和消息文件都是默认参考，不要覆盖数据库；保留自己的配置即可自动补缺。数据库连接信息变更需重启。

构建及 16 项独立验证通过；本版专项 126 个断言、日志专项 68 个断言。Folia 1.21.11-14 / 529aabc 上 48 项协议检查通过，包括 25 页打开、真实签到状态、管理员变更、菜单拦截、重载任务/侧栏清理及更新准备。实服测试的 Jar 与发行 Jar SHA256 相同。

本轮未做真实 Vault/XConomy、LuckPerms、森罗、PlayerMenu 或双服 MySQL 联调，未逐项完成全部 30 职业委托；不能据此保证所有第三方组合无问题。详见 REVIEW_0.12.10.md。测试探针只用于隔离测试，不在安装包内。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.10.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','任务说明.md','配置说明.md','REVIEW_0.12.10.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'VerifyCloudTeam01210.ps1') -Destination $verificationRoot
foreach ($script in @('release-01210-test.js','release-01210-runtime.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $script)) -Destination $protocolRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.10.txt') -Destination $verificationRoot
Set-Content -Encoding utf8 -LiteralPath (Join-Path $verificationRoot '验证说明.md') -Value @'
# 开发验证资料

这里的 Java 文件、协议脚本和探针源码仅为开发验证资料，不是运行前置，不要编译后放进正式服务器。
VerifyCloudTeam01210.ps1 默认使用开发工作区 ../CloudTeam 和隔离 Folia 的 target/runtime-classpath.txt；在其他环境需设置正确项目路径、Java 路径并重新生成服务器/API测试类路径。
PackageCloudTeam01210.ps1 同样采用开发工作区布局。源码根目录 Maven package 可独立构建业务 Jar；lib 中保留编译所需 API，运行依赖不打包进业务 Jar。
本版记录只证明报告所列范围；运行 release-01210-test.js 会修改隔离测试团队，不要对正式服运行。
'@
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip'))
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip'))
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length
