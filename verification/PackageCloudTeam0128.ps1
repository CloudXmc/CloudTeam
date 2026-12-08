$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.8'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot -Force | Out-Null
foreach ($file in @('target/CloudTeam-0.12.8.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.8.md','任务说明.md','target/verification-results-0.12.8.txt','target/folia-state-0.12.8.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/menus') -Destination $releaseRoot -Recurse -Force
New-Item -ItemType Directory -Path (Join-Path $releaseRoot 'config') -Force | Out-Null
foreach ($config in @('menu-interactions.yml','profession-tasks.yml','team-chat.yml')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/config/' + $config)) -Destination (Join-Path $releaseRoot 'config')
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'runtime-client/cache-safety-runtime-0.12.8.json') -Destination $releaseRoot
$installText = @'
# 团队系统 0.12.8 安装

1. 停服并备份 plugins/CloudTeam，移除旧 CloudTeam Jar。
2. 将 CloudTeam-0.12.8.jar 放入 plugins。任务侧栏另需独立 packetevents-spigot-2.14.0.jar，已有兼容版本不要重复安装。
3. 正常启动，保留数据库与配置。从 0.12.7 升级无需替换菜单或配置，也无新增数据库迁移。更早版本沿用已有迁移逻辑；升级默认菜单或默认任务配置前会自动备份。

本版修复旧数据库查询覆盖新状态、退出后缓存恢复、离线成员缓存积累和血量旧查询回写；热重载停止旧服务并刷新在线玩家缓存。

放置防刷记录硬上限为 100000 条，有效期一小时，每次最多清理 64 条；普通建筑材料不记录。溢出时保守暂停相关矿石/瓜果采集成长，避免丢记录后错误发放经验；热重载保留，停服清空。该机制不跨重启/跨服持久化。

继续保留：default 普通玩家 / vip 会员玩家 / svip 永久会员的菜单身份；隐藏成书的“原稿”；30 项不同且较难的职业委托。

中文身份可在 messages.yml 的 menu.group-display 调整，旧文件缺少项会回退内置值，不用覆盖消息文件；原创建广播保持不变。LP 实际主组和签到倍率未改。

新任务目标、数量和时限见任务说明.md。每档每天一次、北京时间 0:00 重置、退出即放弃；不新增金币或物品奖励。任务按材料/实体/附魔等级/维度等真实行为筛选。探险委托内群系去重，过去到过的群系可用于新委托，永久首次发现职业经验不重复发放。

自定义过 config/profession-tasks.yml 的服务器不会被自动覆盖。需要新版目标时先备份，再合并或替换包内同名配置，重启或重载生效。包内 menus/config/messages-default-reference.yml 是默认配置参考，不要覆盖数据库。

13 项独立检查与 Folia 1.21.11-14 / 529aabc 的 25 项协议检查通过，包括实际泥土不计、石头计一次、重载后菜单/职业任务/团队聊天、侧栏及成书提示组件。退出 SQLite 状态 ABANDONED，计数 1/384。未验证真实经济扣款/退款、双服 MySQL、背包满等失败交易计数、全部 30 项任务和森罗真实出餐；详细边界见 REVIEW_0.12.8.md。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.8.jar','packetevents-spigot-2.14.0.jar')) {
    $jarHash = Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256
    $jarHash.Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','任务说明.md','REVIEW_0.12.8.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse -Force
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot -Force | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
foreach ($script in @('cache-safety-test.js','cache-safety-runtime-0.12.8.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $script)) -Destination $protocolRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.8.txt') -Destination $verificationRoot
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip')) -Force
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip')) -Force
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length

