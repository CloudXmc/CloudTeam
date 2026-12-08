$ErrorActionPreference='Stop'
$teamRoot=(Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot=(Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName='CloudTeam-0.12.13'
$releaseRoot=Join-Path $outputRoot $releaseName
$sourceRoot=Join-Path $outputRoot ($releaseName+'-sources')
if((Test-Path -LiteralPath $releaseRoot) -or (Test-Path -LiteralPath $sourceRoot)){throw '发行目录已存在，避免混入旧文件。'}
$runtime=Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'runtime-client/release-01213-runtime.json') | ConvertFrom-Json
$hash=(Get-FileHash -LiteralPath (Join-Path $teamRoot 'target/CloudTeam-0.12.13.jar') -Algorithm SHA256).Hash.ToLowerInvariant()
if($runtime.errors.Count -ne 0 -or $runtime.checks.Count -ne 25 -or $runtime.jarSha256 -ne $hash){throw '本版实服结果或 Jar 校验未通过'}
New-Item -ItemType Directory -Path $releaseRoot,$sourceRoot | Out-Null
foreach($file in @('target/CloudTeam-0.12.13.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.13.md','配置说明.md','任务说明.md','target/verification-results-0.12.13.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach($directory in @('menus','config')) {Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/'+$directory)) -Destination $releaseRoot -Recurse}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'runtime-client/release-01213-runtime.json') -Destination $releaseRoot
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value @'
# 团队系统 0.12.13

停服备份 plugins/CloudTeam，移走旧 Jar，放入 CloudTeam-0.12.13.jar，保留数据库和原配置启动。PacketEvents 2.14.0 仍为侧栏前置，已装兼容版本不要重复安装。第三方热卸载仍先执行 /cloudteam admin prepareupdate，等待清理完成。

本版签到按钮按服主配置显示“状态：”；确认菜单以最后一份为准，确认 21、取消 23、返回 40。只升级 我的团队.yml（资源 10）和 操作确认.yml（资源 5），其他菜单布局不变；旧文件先备份到 upgrade-backups/0.12.13/menus/时间/。

计分板改为浅青/淡紫、白灰配字的简约九行，保留任务、职业档位、数字进度、十二格进度条百分比、剩余/截止时间和离线规则。去掉默认上下横线、重复目标和开始时刻。messages.yml 的 team-task.sidebar.lines 可自定义顺序，最多十五行，target/started 可按需添加。

完整匹配旧内置计分板才先备份 messages.yml 再更新。自定义计分板保留颜色与文字，缺少 lines 时补原十三行顺序；若希望主动换新默认，只合并包内消息参考的 team-task.sidebar 段再 /cloudteam reload。重载依旧终止进行中的任务并移除侧栏。

上一版邀请三天、升级公屏通知、日志保留七天、指令间隔一秒等功能与配置保留。不要用默认参考覆盖数据库或整个自定义配置目录。

六组验证程序及 Folia 1.21.11-14 / 529aabc 的二十五项协议实服检查通过；协议验证文本/配色/行更新，不等于图形客户端截图。实服范围和边界详见 REVIEW_0.12.13.md，安装包不包含测试探针。
'@
$hashLines=foreach($jar in @('CloudTeam-0.12.13.jar','packetevents-spigot-2.14.0.jar')){(Get-FileHash -LiteralPath (Join-Path $releaseRoot $jar) -Algorithm SHA256).Hash.ToLowerInvariant()+'  '+$jar}
$hashLines | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot 'SHA256.txt')
foreach($source in @('src','lib','pom.xml','build.ps1','README.md','配置说明.md','任务说明.md','REVIEW_0.12.13.md','FOLIA_COMPATIBILITY_REVIEW.md')){Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse}
$verifyRoot=Join-Path $sourceRoot 'verification'
$protocolRoot=Join-Path $verifyRoot 'runtime-client'
New-Item -ItemType Directory -Path $verifyRoot,$protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verifyRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verifyRoot
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'VerifyCloudTeam01213.ps1') -Destination $verifyRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.13.txt') -Destination $verifyRoot
foreach($file in @('release-01213-test.js','release-01213-runtime.json','package.json','package-lock.json')){Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/'+$file)) -Destination $protocolRoot}
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $verifyRoot '验证说明.md') -Value 'RuntimeFixture 只用于隔离开发，不放正式服。验证脚本依赖开发工作区、JDK 和 target/runtime-classpath.txt；六项验证器需先编译到 verification-classes。协议脚本只连接本机 25599 固定测试账号。业务源码通过 Maven package 构建。'
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName+'.zip'))
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName+'-sources.zip'))
Get-Item (Join-Path $outputRoot ($releaseName+'.zip')),(Join-Path $outputRoot ($releaseName+'-sources.zip')) | Select-Object Name,Length
