$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.6'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot -Force | Out-Null

foreach ($file in @('target/CloudTeam-0.12.6.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.6.md','target/verification-results-0.12.6.txt','target/lore-restyle-0.12.6.json','target/lore-preview-browser-0.12.6.json')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/menus') -Destination $releaseRoot -Recurse -Force
New-Item -ItemType Directory -Path (Join-Path $releaseRoot 'config') -Force | Out-Null
foreach ($config in @('menu-interactions.yml','profession-tasks.yml','team-chat.yml')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/config/' + $config)) -Destination (Join-Path $releaseRoot 'config')
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
foreach ($preview in @('CloudTeam-Lore-Preview-0.12.6.html','CloudTeam-Lore-Preview-0.12.6.png')) {
    Copy-Item -LiteralPath (Join-Path $outputRoot $preview) -Destination $releaseRoot
}

$installText = @'
# 团队系统 0.12.6 安装

1. 停服并备份 plugins/CloudTeam，移除旧 CloudTeam Jar。
2. 将 CloudTeam-0.12.6.jar 放入 plugins。任务侧栏另需独立的 packetevents-spigot-2.14.0.jar，已有兼容版本时不要重复安装。
3. 正常启动。保留数据库和配置；插件会先备份旧菜单，再升级本版 25 份菜单资源。备份位于 plugins/CloudTeam/upgrade-backups/0.12.6/menus。

本版参考 LiPet 实际菜单，重写 25 菜单、151 个物品的 Lore。普通按钮精简描述，成长页分组显示经验、进度与奖励，保留服主指定的白色分隔板。菜单标题、布局、图标、动作和业务逻辑保持；成员移出文案与实际清空等级行为一致。

有自定义菜单的服务器请保留停服备份，升级后按需合并。包内 menus/config/messages-default-reference.yml 为默认配置参考，不需要覆盖数据库或整套旧配置。原创建广播保持服主指定格式。

CloudTeam-Lore-Preview-0.12.6.html 可在浏览器切换查看全部菜单文字，PNG 为精选条目预览。预览使用演示数值，不是游戏截图。

四项菜单检查、非 Lore 配置一致性、浏览器遍历和 Folia 1.21.11-14 / 529aabc 启停检查通过。实际备份升级 25 份菜单，加载 25/25，SQLite 就绪。本轮未验证图形客户端、经济扣款、全部职业事件或双服 MySQL。

具体检查见 REVIEW_0.12.6.md；原 0.12.5 的空团队点击修复、广播格式以及职业每日分档任务规则保留。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.6.jar','packetevents-spigot-2.14.0.jar')) {
    $jarHash = Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256
    $jarHash.Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8

foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','REVIEW_0.12.6.md','REVIEW_0.12.5.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse -Force
}
$verificationRoot = Join-Path $sourceRoot 'verification'
New-Item -ItemType Directory -Path $verificationRoot -Force | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
foreach ($script in @('ReadCloudTeamMenuText.js','RestyleCloudTeamMenus0126.js','BuildCloudTeamLorePreview0126.js','CheckCloudTeamLorePreview0126.js')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $script) -Destination $verificationRoot
}
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.6.txt') -Destination $verificationRoot
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip')) -Force
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip')) -Force
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length
