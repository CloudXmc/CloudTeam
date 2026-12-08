$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.12'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
if ((Test-Path -LiteralPath $releaseRoot) -or (Test-Path -LiteralPath $sourceRoot)) { throw '发行目录已存在，请检查，避免混入旧文件。' }
$runtime = Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'runtime-client/release-01212-runtime.json') | ConvertFrom-Json
if ($runtime.errors.Count -ne 0 -or $runtime.checks.Count -ne 26) { throw '本版实服验证未通过' }
$releaseHash = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $teamRoot 'target/CloudTeam-0.12.12.jar')).Hash
$runtimeHash = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $teamRoot '../ce-runtime/plugins/CloudTeam-0.12.12.jar')).Hash
if ($releaseHash -ne $runtimeHash) { throw '发行与实服 Jar 不一致' }
if ($releaseHash.ToLowerInvariant() -ne $runtime.jarSha256) { throw '实服记录不是当前 Jar 的验证结果' }
New-Item -ItemType Directory -Path $releaseRoot,$sourceRoot | Out-Null
foreach ($file in @('target/CloudTeam-0.12.12.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.12.md','任务说明.md','配置说明.md','target/verification-results-0.12.12.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach ($directory in @('menus','config')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/' + $directory)) -Destination $releaseRoot -Recurse
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'runtime-client/release-01212-runtime.json') -Destination $releaseRoot
Set-Content -Encoding utf8 -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value @'
# 团队系统 0.12.12 安装与更新

推荐停服备份 plugins/CloudTeam，移走旧 CloudTeam Jar，放入 CloudTeam-0.12.12.jar，保留原数据库与配置启动。任务侧栏仍使用独立 PacketEvents 2.14.0，包中附带，已有兼容版本不要重复安装。

若需第三方热卸载，先执行 /cloudteam admin prepareupdate，等待菜单与任务清理完成提示，再卸载并启用新版；不能保证强制卸载后没有监听的空档安全。

本次默认菜单来自服主提供的桌面 menus，创建团队移除重复名称图标、团队等级移除额外说明图标、团队签到保留服主说明。六页升级资源：创建团队 5、团队等级 8、团队签到 6、团队管理 9、邀请成员 6、团队邀请 6；对应旧菜单先备份到 upgrade-backups/0.12.12/menus/时间/。其余十九页保持原样，主菜单仍为服主配置。

已修复我的团队签到状态和玩法说明三档费用变量原样显示的问题；签到从数据库读取，费用从实际创建配置读取。

新邀请有效期默认三天：config/team-creation.yml 的 invitation-validity-seconds 为 259200。旧内置 60 秒先备份再升级，其他自定义值保留；已有邀请保持原到期时间。菜单说明随配置变化，剩余时间单位不再重复。

团队等级自然提升后在本子服全服公屏通知，保留团队系统渐变前缀；开关为 team-creation.broadcast-on-level-up，文本为 messages.yml 的 team.level-up-broadcast。签到菜单、指令签到与职业成长共用事务成功后的回调，跨级只公告最终等级；管理员 setlevel 不冒充自然升级。

新增 config/team-logs.yml：默认日志保留 7 天、每小时分批清理，首次启动/重载后约一秒执行。默认只在 maintenance-server: true 的子服维护，共享 MySQL 建议指定一台；大批历史记录分多轮删除，仅影响团队操作日志。

新增 config/command-limits.yml：玩家团队指令及别名共用 1000 毫秒间隔，管理员默认同样限制，可配置绕过；控制台和 Tab 补全不受影响，提示自身每秒最多一次。

配置新增项自动生成/补齐，原消息自定义内容保留；无需手动覆盖整个配置目录，更不要覆盖数据库。权限仍为 cloudteam.use、cloudteam.admin。

本版有 18 组验证程序（本版专项 51 断言）及 Folia 1.21.11-14 / 529aabc 上 26 项协议实服检查。运行范围和未测试部分见 REVIEW_0.12.12.md。源码中的 RuntimeFixture 仅用于隔离开发验证，安装包不包含测试探针。
'@
$hashLines = foreach ($jarName in @('CloudTeam-0.12.12.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','任务说明.md','配置说明.md','REVIEW_0.12.12.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'VerifyCloudTeam01212.ps1') -Destination $verificationRoot
foreach ($file in @('release-01212-test.js','release-01212-runtime.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $file)) -Destination $protocolRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.12.txt') -Destination $verificationRoot
Set-Content -Encoding utf8 -LiteralPath (Join-Path $verificationRoot '验证说明.md') -Value @'
# 开发验证资料

Java 验证器与 RuntimeFixture 探针源码只用于开发和隔离实服，不是插件前置，绝不放入正式服。
VerifyCloudTeam01212.ps1/PackageCloudTeam01212.ps1 使用工作区 ../CloudTeam、本地 JDK 与隔离服类路径；换环境先调整路径并生成 target/runtime-classpath.txt。业务源码可在根目录 Maven package 构建。
release-01212-test.js 只连接本机 25599，修改固定测试账号及团队，不可对正式服运行。
'@
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip'))
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip'))
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length
