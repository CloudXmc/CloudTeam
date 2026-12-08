$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.4'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot -Force | Out-Null

Copy-Item -LiteralPath (Join-Path $teamRoot 'target/CloudTeam-0.12.4.jar') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'lib/packetevents-spigot-2.14.0.jar') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/menus') -Destination $releaseRoot -Recurse -Force
New-Item -ItemType Directory -Path (Join-Path $releaseRoot 'config') -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config/menu-interactions.yml') -Destination (Join-Path $releaseRoot 'config')
foreach ($config in @('profession-tasks.yml','team-chat.yml')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/config/' + $config)) -Destination (Join-Path $releaseRoot 'config')
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/profession-runtime-database-0.12.4.txt') -Destination $releaseRoot
foreach ($file in @('README.md', 'REVIEW_0.12.4.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.4.txt') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
foreach ($report in @('profession-chat-runtime-0.12.4.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $report)) -Destination $releaseRoot
}

$installText = @'
# 团队系统 0.12.4 安装

1. 停服，备份 plugins/CloudTeam，再删除旧 CloudTeam Jar。
2. 将 CloudTeam-0.12.4.jar 放入 plugins；任务侧栏还需独立的 packetevents-spigot-2.14.0.jar。已有兼容版本时不要重复安装。
3. 正常启动。保留原数据库、配置与 menus 文件夹；本包 menus/config 是默认配置参考，请勿整包覆盖服务器数据。

新增 config/profession-tasks.yml 与 config/team-chat.yml 会自动生成，修改后执行 /cloudteam reload。菜单升级先备份旧版；仅完整匹配旧内置默认值的侧栏样式会升级，自定义样式保留。messages-default-reference.yml 是默认文本参考，不需要覆盖旧消息文件。

本版新增十职业各三档，共 30 项委托；每档每天各完成一次，完成其他档不受影响。北京时间次日 00:00 重置，换队/换职业不重置次数。退出游戏仍为中途放弃任务，任务没有额外经济奖励。

右侧任务栏显示职业、目标、百分比、进度条和时间。团队聊天提供发送间隔、短时刷屏与重复内容限制；管理员 /cloudteam spy [on|off] 开关监听，权限 cloudteam.chat.spy 默认 OP，每次登录或重载后自动关闭。cloudteam.chat.bypass 默认关闭，仅绕过频率与重复限制。

详细变化见 README.md；检查边界见 REVIEW_0.12.4.md。附带 18 项独立检查、16 项实服协议检查及只读数据库终态报告，未做双服 MySQL、全职业/森罗实服验收、真实经济扣款或图形客户端像素验收。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.4.jar', 'packetevents-spigot-2.14.0.jar')) {
    $jarHash = Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256
    $jarHash.Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8

foreach ($source in @('src', 'lib', 'pom.xml', 'build.ps1', 'README.md', 'REVIEW_0.12.4.md', 'REVIEW_0.12.2.md', 'FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse -Force
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot -Force | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'runtime-client') -File | Where-Object { $_.Extension -in @('.js','.json') } | Copy-Item -Destination $protocolRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.4.txt') -Destination $verificationRoot
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip')) -Force
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip')) -Force
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length

