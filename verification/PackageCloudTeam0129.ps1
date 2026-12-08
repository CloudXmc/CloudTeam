$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.9'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot -Force | Out-Null
foreach ($file in @('target/CloudTeam-0.12.9.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.9.md','任务说明.md','target/verification-results-0.12.9.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot -Force
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/menus') -Destination $releaseRoot -Recurse -Force
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config') -Destination $releaseRoot -Recurse -Force
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml') -Force
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log') -Force
foreach ($report in @('team-log-runtime-0.12.9.json','team-admin-runtime-0.12.9.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $report)) -Destination $releaseRoot -Force
}
$installText = @'
# 团队系统 0.12.9 安装

1. 停服并备份 plugins/CloudTeam，移除旧 CloudTeam Jar。
2. 放入 CloudTeam-0.12.9.jar。任务侧栏需要独立 PacketEvents 2.14.0；已有兼容版本不要重复安装。
3. 保留数据库与配置正常启动。日志旧数据无需转换；旧 messages.yml 缺少新键时回退内嵌默认值。
4. 主菜单自动备份后升级，备份位于 plugins/CloudTeam/upgrade-backups/0.12.9/menus/时间/主菜单.yml。自定义内容可从备份中取回合并，其他菜单布局不变。

团队日志修复：招募/档位升级名称、内部设置字段中文化、相关成员识别、颜色标签与转义符显示。旧数据库记录保持原样。

权限统一为两个节点：
- cloudteam.use：普通功能，维持默认 true。
- cloudteam.admin：管理员重载、代开菜单、全息管理、聊天监听；默认 OP，包含 use。不能代替团队队长身份，也不绕过聊天防刷。

旧 command/menu/menu.others/create/checkin/chat.spy/chat.bypass 节点停止参与判断。请将 LP 中相关授权或禁用迁移到新节点；若想禁止某组使用，则显式设置 cloudteam.use false。
示例（将 admin 换成你的管理组）：
/lp group default permission set cloudteam.use true
/lp group admin permission set cloudteam.admin true

大厅 49 格“返回游戏菜单”，直接由玩家执行 playermenu open menu，不主动关闭团队菜单；50 格“我的团队/创建团队”。可在 menus/主菜单.yml 的 items.game-menu.action 修改玩家指令。请确保安装 PlayerMenu 并允许玩家执行相应指令。

包内 menus、config 和 messages-default-reference.yml 是默认参考，不要覆盖数据库；不必直接覆盖已有自定义消息配置。

9 项独立检查（日志专项含 68 个断言）、47 项 Folia 1.21.11-14 / 529aabc 实服检查通过。外部菜单用测试探针验证直接玩家指令，未安装真实 PlayerMenu；本轮也未安装 LuckPerms 实测 LP 管理指令、真实经济或双服 MySQL。详细边界见 REVIEW_0.12.9.md。测试探针不在安装包内。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.9.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','任务说明.md','REVIEW_0.12.9.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse -Force
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot -Force | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot -Force
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot -Force
foreach ($script in @('team-log-test.js','team-admin-test.js','team-log-runtime-0.12.9.json','team-admin-runtime-0.12.9.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $script)) -Destination $protocolRoot -Force
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.9.txt') -Destination $verificationRoot -Force
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip')) -Force
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip')) -Force
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length
