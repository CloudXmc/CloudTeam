$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.16'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
$yamlRoot = Join-Path $outputRoot ($releaseName + '-YML')
foreach ($directory in @($releaseRoot, $sourceRoot, $yamlRoot)) {
    if (Test-Path -LiteralPath $directory) { throw ('发行目录已存在：' + $directory) }
}
$jarPath = Join-Path $teamRoot ('target/' + $releaseName + '.jar')
$runtimePath = Join-Path $PSScriptRoot 'runtime-client/release-01216-runtime.json'
$runtime = Get-Content -Raw -Encoding UTF8 $runtimePath | ConvertFrom-Json -AsHashtable
$hash = (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash.ToLowerInvariant()
if ($runtime.errors.Count -ne 0 -or $runtime.checks.Count -ne 31 -or $runtime.jarSha256 -ne $hash) { throw '本版协议报告或Jar哈希不符' }
$reportPath = Join-Path $teamRoot 'target/verification-results-0.12.16.txt'
$report = Get-Content -Raw -Encoding UTF8 $reportPath
if (!$report.Contains('Menu progress: 80 checks PASS') -or !$report.Contains('CloudTeam menu action closure OK')) { throw '缺少本版相关验证' }
# 成品只允许业务代码，不包含前置API、运行时下载依赖或测试探针。
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($jarPath)
try {
    $foreignClasses = @($archive.Entries | Where-Object { $_.FullName.EndsWith('.class') -and !$_.FullName.StartsWith('com/cloudxmc/cloudteam/') })
    if ($foreignClasses.Count -ne 0) { throw 'Jar混入非业务class' }
    if (!$archive.GetEntry('config/menu-progress.yml')) { throw 'Jar缺少进度条配置' }
} finally { $archive.Dispose() }
New-Item -ItemType Directory -Path $releaseRoot, $sourceRoot, $yamlRoot | Out-Null
foreach ($file in @('target/CloudTeam-0.12.16.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.16.md','配置说明.md','任务说明.md','target/verification-results-0.12.16.txt')) {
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
团队系统 0.12.16：菜单成长条

请停服备份 plugins/CloudTeam，移走旧 CloudTeam Jar，再放入 CloudTeam-0.12.16.jar；不要覆盖数据库。只有替换YML不能改变代码生成的进度条，必须同时升级Jar。

本轮更新：menus/团队等级.yml、团队详情.yml、职业详情.yml、职业总览.yml，以及config/menu-progress.yml。YML包保持plugins/CloudTeam下的目录结构，可直接替换这五份；如有个人修改先备份或仅合并进度条Lore行。新版Jar启动时也会按resource-version先备份这四份菜单再更新默认，手动使用高资源号配置则需自行合并。大厅和白玻璃不变。

样式为25段竖线，已完成薄荷青蓝渐变，剩余深灰，右边灰色百分比。4%填一段，未完成不提前满格；职业里程碑同样统一。config/menu-progress.yml内可调段数/字符/配色，中文注释齐全；修改后/cloudteam reload。任务侧栏沿用上一版，不改成长曲线和经济。

完整安装包的其他默认配置仅供参考，不要全部覆盖你的现有配置。PacketEvents已有兼容版本不要重复安装。第三方热卸载仍先执行/cloudteam admin prepareupdate，等完成提示。

七组相关验证通过，含80项进度专项；Folia1.21.11-14/529aabc上31项协议检查通过。该证据是文本/颜色组件，不是你资源包的像素截图。未重新实测正式Vault/XConomy及MySQL，详细范围见审查报告。测试探针不在安装包内。
'@
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot '安装说明.txt') -Value $instructions
New-Item -ItemType Directory -Path (Join-Path $yamlRoot 'menus'), (Join-Path $yamlRoot 'config') | Out-Null
foreach ($file in @('团队等级.yml','团队详情.yml','职业详情.yml','职业总览.yml')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/menus/' + $file)) -Destination (Join-Path $yamlRoot 'menus')
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config/menu-progress.yml') -Destination (Join-Path $yamlRoot 'config')
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $yamlRoot '替换说明.txt') -Value $instructions
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','配置说明.md','任务说明.md','REVIEW_0.12.15.md','REVIEW_0.12.16.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse
}
$verifyRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verifyRoot 'runtime-client'
New-Item -ItemType Directory -Path $verifyRoot, $protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verifyRoot
foreach ($file in @('VerifyCloudTeam01216.ps1','PackageCloudTeam01216.ps1')) { Copy-Item -LiteralPath (Join-Path $PSScriptRoot $file) -Destination $verifyRoot }
Copy-Item -LiteralPath $reportPath -Destination $verifyRoot
foreach ($file in @('release-01216-test.js','release-01216-runtime.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $file)) -Destination $protocolRoot
}
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $verifyRoot '验证说明.txt') -Value 'RuntimeFixture只用于本机隔离开发，禁止放正式服。脚本依赖JDK、Maven生成的target/runtime-classpath.txt及验证工作区；运行前应构建当前源码。不会将测试源码或三方依赖打入业务Jar。'
$hashLines = foreach ($file in @('CloudTeam-0.12.16.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $file) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $file
}
$hashLines | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot 'SHA256.txt')
foreach ($directory in @($releaseRoot, $sourceRoot, $yamlRoot)) {
    Compress-Archive -Path (Join-Path $directory '*') -DestinationPath ($directory + '.zip')
}
Get-Item ($releaseRoot + '.zip'), ($sourceRoot + '.zip'), ($yamlRoot + '.zip') | Select-Object Name, Length
