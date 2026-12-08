$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.17'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
$yamlRoot = Join-Path $outputRoot ($releaseName + '-YML')
foreach ($directory in @($releaseRoot, $sourceRoot, $yamlRoot)) {
    if (Test-Path -LiteralPath $directory) { throw ('发行目录已存在：' + $directory) }
}
$jarPath = Join-Path $teamRoot ('target/' + $releaseName + '.jar')
$runtimePath = Join-Path $PSScriptRoot 'runtime-client/release-01217-runtime.json'
$runtime = Get-Content -Raw -Encoding UTF8 $runtimePath | ConvertFrom-Json -AsHashtable
$hash = (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash.ToLowerInvariant()
if ($runtime.errors.Count -ne 0 -or $runtime.checks.Count -ne 40 -or $runtime.jarSha256 -ne $hash) { throw '本版协议报告或Jar哈希不符' }
$reportPath = Join-Path $teamRoot 'target/verification-results-0.12.17.txt'
$report = Get-Content -Raw -Encoding UTF8 $reportPath
if (!$report.Contains('Sidebar bar: 38 checks PASS') -or !$report.Contains('CloudTeam task session OK')) { throw '缺少本版相关验证' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($jarPath)
try {
    $foreignClasses = @($archive.Entries | Where-Object { $_.FullName.EndsWith('.class') -and !$_.FullName.StartsWith('com/cloudxmc/cloudteam/') })
    if ($foreignClasses.Count -ne 0) { throw 'Jar混入非业务class' }
    if (!$archive.GetEntry('defaults/task-sidebar-0.12.16.yml')) { throw 'Jar缺少旧侧栏迁移快照' }
} finally { $archive.Dispose() }
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot, $yamlRoot | Out-Null
foreach ($file in @('target/CloudTeam-0.12.17.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.17.md','配置说明.md','任务说明.md','target/verification-results-0.12.17.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach ($directory in @('menus','config')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/' + $directory)) -Destination $releaseRoot -Recurse
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath $runtimePath -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
$instructions = @'
团队系统 0.12.17：右侧任务计分板进度条

停服备份plugins/CloudTeam，移走旧CloudTeam Jar，放入CloudTeam-0.12.17.jar再启动；保留数据库。PacketEvents有兼容版本不用重复安装。第三方热卸载先执行/cloudteam admin prepareupdate并等清理完成。

本轮改的是右侧任务计分板：25段竖线，完成部分薄荷青蓝渐变，剩余深灰，右边灰色百分比。12行和5处留白、倒计时、离线放弃保持。新段数需要新版Jar，只替换YML不能生效。

升级Jar后，旧内置侧栏自动备份迁移；只改过标题/行序但条形仍为旧默认时，只替换条形设置。真正自定义字符/颜色会保留。如果你需要主动采用新默认，推荐将“计分板片段-合并到messages.yml.yml”中的team-task.sidebar合并到现有messages.yml（替换同名段，不要重复添加team-task键）。该片段不是独立加载配置。

也附完整默认messages.yml可直接替换，但会覆盖你的其他自定义消息，请先备份。只从0.12.16升级不需要替换菜单YML或config/menu-progress.yml；它们仍控制菜单内成长条。

messages.yml的bar-segments范围5～40默认25，bar-filled为已完成单段样式，bar-empty为剩余样式，bar为整个条形行。修改后/cloudteam reload，按原规则结束本服进行中任务。不要覆盖数据库，不要把验证探针装正式服。

4组相关验证通过（侧栏专项38项、菜单进度80项等）；Folia1.21.11-14/529aabc上40项协议检查通过，验证文本与颜色组件，不代表资源包像素截图或正式经济/MySQL联调。
'@
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot '安装说明.txt') -Value $instructions
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination $yamlRoot
# 直接保留原中文注释，输出可合并片段；该文件不会装入Jar或被插件当成独立配置加载。
$messageLines = Get-Content -Encoding UTF8 -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml')
$start = [Array]::IndexOf($messageLines, '  sidebar:')
$end = $start + 1
while ($end -lt $messageLines.Length -and ($messageLines[$end] -eq '' -or $messageLines[$end] -match '^\s')) { $end++ }
if ($start -lt 0) { throw '找不到侧栏段' }
@('# 只合并到现有messages.yml的同名段，不是独立加载文件。','team-task:') + $messageLines[$start..($end - 1)] |
    Set-Content -Encoding UTF8 -LiteralPath (Join-Path $yamlRoot '计分板片段-合并到messages.yml.yml')
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $yamlRoot '替换说明.txt') -Value $instructions
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','配置说明.md','任务说明.md','REVIEW_0.12.17.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse
}
$verifyRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verifyRoot 'runtime-client'
New-Item -ItemType Directory -Path $verifyRoot, $protocolRoot | Out-Null
foreach ($file in @('CloudTeamSidebarBarVerification.java','CloudTeamSidebarVerification.java','CloudTeamMenuProgressVerification.java','CloudTeamTaskSessionVerification.java','Release01214RuntimeFixture.java','VerifyCloudTeam01217.ps1','PackageCloudTeam01217.ps1')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $file) -Destination $verifyRoot
}
Copy-Item -LiteralPath $reportPath -Destination $verifyRoot
foreach ($file in @('release-01217-test.js','release-01217-runtime.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $file)) -Destination $protocolRoot
}
$hashLines = foreach ($file in @('CloudTeam-0.12.17.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $file) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $file
}
$hashLines | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot 'SHA256.txt')
foreach ($directory in @($releaseRoot, $sourceRoot, $yamlRoot)) {
    Compress-Archive -Path (Join-Path $directory '*') -DestinationPath ($directory + '.zip')
}
Get-Item ($releaseRoot + '.zip'), ($sourceRoot + '.zip'), ($yamlRoot + '.zip') | Select-Object Name, Length
