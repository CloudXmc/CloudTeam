$ErrorActionPreference='Stop'
$teamRoot=(Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot=(Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName='CloudTeam-0.12.15'
$releaseRoot=Join-Path $outputRoot $releaseName
$sourceRoot=Join-Path $outputRoot ($releaseName+'-sources')
if((Test-Path -LiteralPath $releaseRoot) -or (Test-Path -LiteralPath $sourceRoot)){throw '发行目录已存在，避免混入旧文件。'}
$runtimePath=Join-Path $PSScriptRoot 'runtime-client/release-01215-runtime.json'
$runtime=Get-Content -Raw -Encoding UTF8 $runtimePath | ConvertFrom-Json
$hash=(Get-FileHash -LiteralPath (Join-Path $teamRoot 'target/CloudTeam-0.12.15.jar') -Algorithm SHA256).Hash.ToLowerInvariant()
if($runtime.errors.Count -ne 0 -or $runtime.checks.Count -lt 100 -or $runtime.jarSha256 -ne $hash){throw '本版实服结果或 Jar 校验未通过'}
$verification=Get-Content -Raw -Encoding UTF8 (Join-Path $teamRoot 'target/verification-results-0.12.15.txt')
if(!$verification.Contains('Profession change: 31 checks PASS')){throw '缺少本版转职事务验证结果'}
New-Item -ItemType Directory -Path $releaseRoot,$sourceRoot | Out-Null
foreach($file in @('target/CloudTeam-0.12.15.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.15.md','配置说明.md','任务说明.md','target/verification-results-0.12.15.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach($directory in @('menus','config')) {Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/'+$directory)) -Destination $releaseRoot -Recurse}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath $runtimePath -Destination $releaseRoot
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value @'
# 团队系统 0.12.15

停服备份 plugins/CloudTeam，移走旧 Jar，放入 CloudTeam-0.12.15.jar，保留数据库和原配置启动。PacketEvents 2.14.0 仍为侧栏前置，已有兼容版本不重复安装。第三方热卸载仍先执行 /cloudteam admin prepareupdate，等待清理完成。不要覆盖已有数据库。

职业详情22槽为更换职业入口，队长/成员每次10000金币，选择后再确认；新职业0级0经验，切回旧职业同样归零。团队等级和成员等级保留，进行中职业任务结束；每日完成档位、每日经验和已领里程碑不清除。config/profession-change.yml 设置开关/费用；普通职业指令不能绕收费。

公告菜单21/23/40；职业详情和职业确认资源号递增，升级时先备份旧菜单。侧栏默认12行含5处空行，10段薄荷青蓝条配灰百分比。完整匹配旧内置样式才自动迁移，自定义侧栏保留。需要主动采用默认时，只合并消息参考中的 team-task.sidebar 段，再执行重载。

同时修复邀请/申请残留、成员退出确认返回、异步旧页回调、邀请Lore、实际槽位分页及公告作者时间。菜单全部使用独立中文YML；大厅与白玻璃保留服主设置。

25组验证和 Folia 1.21.11-14 / 529aabc 协议交互结果见附带报告。协议验证文本/颜色/交互，不等于图形截图；扣费使用隔离模拟经济验证Entity上下文、余额与次数，正式Vault/XConomy和MySQL跨服提供者未实测。支付异常需核对经济流水与 cloudteam_profession_changes，处理方式见配置说明；不得盲目清锁或退款。安装包没有开发探针。
'@
$hashLines=foreach($jar in @('CloudTeam-0.12.15.jar','packetevents-spigot-2.14.0.jar')){(Get-FileHash -LiteralPath (Join-Path $releaseRoot $jar) -Algorithm SHA256).Hash.ToLowerInvariant()+'  '+$jar}
$hashLines | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $releaseRoot 'SHA256.txt')
foreach($source in @('src','lib','pom.xml','build.ps1','README.md','配置说明.md','任务说明.md','REVIEW_0.12.15.md','FOLIA_COMPATIBILITY_REVIEW.md')){Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse}
$verifyRoot=Join-Path $sourceRoot 'verification'
$protocolRoot=Join-Path $verifyRoot 'runtime-client'
New-Item -ItemType Directory -Path $verifyRoot,$protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verifyRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verifyRoot
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'VerifyCloudTeam01215.ps1') -Destination $verifyRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.15.txt') -Destination $verifyRoot
foreach($file in @('release-01215-test.js','release-01215-runtime.json','package.json','package-lock.json')){Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/'+$file)) -Destination $protocolRoot}
Set-Content -Encoding UTF8 -LiteralPath (Join-Path $verifyRoot '验证说明.md') -Value 'RuntimeFixture只用于本机25599隔离开发，不放正式服。转职模拟经济不代表正式Vault已联调。验证脚本依赖JDK、开发目录和target/runtime-classpath.txt。业务源码使用Maven package构建。'
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName+'.zip'))
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName+'-sources.zip'))
Get-Item (Join-Path $outputRoot ($releaseName+'.zip')),(Join-Path $outputRoot ($releaseName+'-sources.zip')) | Select-Object Name,Length
