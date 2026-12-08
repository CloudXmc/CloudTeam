$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$outputRoot = (Resolve-Path (Join-Path $teamRoot '../../outputs')).Path
$releaseName = 'CloudTeam-0.12.11'
$releaseRoot = Join-Path $outputRoot $releaseName
$sourceRoot = Join-Path $outputRoot ($releaseName + '-sources')
if ((Test-Path -LiteralPath $releaseRoot) -or (Test-Path -LiteralPath $sourceRoot)) { throw '发行目录已存在，请先检查，避免混入旧文件。' }
New-Item -ItemType Directory -Path $releaseRoot,$sourceRoot | Out-Null
foreach ($file in @('target/CloudTeam-0.12.11.jar','lib/packetevents-spigot-2.14.0.jar','README.md','REVIEW_0.12.11.md','REVIEW_0.12.10.md','任务说明.md','配置说明.md','target/verification-results-0.12.11.txt')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $file) -Destination $releaseRoot
}
foreach ($directory in @('menus','config')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot ('src/main/resources/' + $directory)) -Destination $releaseRoot -Recurse
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/config.yml') -Destination $releaseRoot
Copy-Item -LiteralPath (Join-Path $teamRoot 'src/main/resources/messages.yml') -Destination (Join-Path $releaseRoot 'messages-default-reference.yml')
Copy-Item -LiteralPath (Join-Path $teamRoot '../ce-runtime/logs/latest.log') -Destination (Join-Path $releaseRoot 'folia-smoke-test.log')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'runtime-client/release-01211-runtime.json') -Destination $releaseRoot
$installText = @'
# 团队系统 0.12.11 安装与更新

1. 推荐停服备份 plugins/CloudTeam，移走旧 CloudTeam Jar，放入 CloudTeam-0.12.11.jar，保留数据库和原配置启动。
2. 若使用第三方热卸载：先 /cloudteam admin prepareupdate，等待本服菜单与任务清理完成提示，再卸载并启用新版。不要直接强制卸载后声称旧监听仍能保护背包。任务侧栏使用独立 PacketEvents 2.14.0，包中附带；已有兼容版本不要重复安装。
3. 主菜单完全按本次提供的配置使用：54 格、十个团队槽、49 返回游戏菜单直接执行 playermenu open menu、50 我的团队，团队名外层不加粗体。仅 resource-version 改为 8 用于自动升级，旧文件先备份到 upgrade-backups/0.12.11/menus/时间/主菜单.yml。
4. 队标设置页同步更新空手说明，resource-version 为 10，其余 23 页不升级。新增消息键自动补齐，消息旧值保留。

本次修复：
- 裸 #RRGGBB 渐变队名创建/改名不再把颜色当可见字符。用户例子“云朵管理组”为 5 字，正确显示五种颜色。保持敏感词、禁粗体、颜色总开关与去色重名约束。
- 解散、管理员删除后，其他玩家已打开的大厅自动刷新；相关旧团队页回大厅。旧异步列表不能覆盖已刷新页面。
- 队标空手选择为恢复默认创建者头颅，需要确认才保存；返回不保存。即使转让队长，默认仍为创建者头颅。大厅真实展示已保存的自定义队标。

原 0.12.10 的职业难度、冷却、管理员命令、菜单防取出、重载停止本服任务等功能保留。职业满级总 130000，默认每日上限 2000，至少 65 个满额成长日；自定义曲线和已有玩家进度保留。
创建/加入冷却在 config/team-creation.yml，默认 3600 秒；人数升级 3→4 为 50000，4→5 为 100000，3→5 为 150000。配置位置与指令详见配置说明.md。

权限仍为 cloudteam.use 和 cloudteam.admin，不新增权限。包内 config.yml、config/、menus/、消息文件是默认参考；无需覆盖数据库，已有配置自动补缺。连接信息变更需重启。

验证：17 个独立验证程序通过，本版专项 40 断言；Folia 1.21.11-14 / 529aabc 两账号协议实服 30 项通过，实服 Jar 与交付 Jar 哈希一致。覆盖 RGB 实际聊天输入、队标预览/确认/转让后重置以及三种删队入口大厅刷新。
未做真实 Vault/XConomy 扣款、MySQL 双服、外网头颅皮肤下载及图形客户端验收；详细范围见 REVIEW_0.12.11.md。隔离测试探针不在安装包内。
'@
Set-Content -LiteralPath (Join-Path $releaseRoot '安装说明.md') -Value $installText -Encoding utf8
$hashLines = foreach ($jarName in @('CloudTeam-0.12.11.jar','packetevents-spigot-2.14.0.jar')) {
    (Get-FileHash -LiteralPath (Join-Path $releaseRoot $jarName) -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $jarName
}
Set-Content -LiteralPath (Join-Path $releaseRoot 'SHA256.txt') -Value $hashLines -Encoding utf8
foreach ($source in @('src','lib','pom.xml','build.ps1','README.md','任务说明.md','配置说明.md','REVIEW_0.12.11.md','REVIEW_0.12.10.md','FOLIA_COMPATIBILITY_REVIEW.md')) {
    Copy-Item -LiteralPath (Join-Path $teamRoot $source) -Destination $sourceRoot -Recurse
}
$verificationRoot = Join-Path $sourceRoot 'verification'
$protocolRoot = Join-Path $verificationRoot 'runtime-client'
New-Item -ItemType Directory -Path $verificationRoot,$protocolRoot | Out-Null
Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | Copy-Item -Destination $verificationRoot
Copy-Item -LiteralPath $PSCommandPath -Destination $verificationRoot
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'VerifyCloudTeam01211.ps1') -Destination $verificationRoot
foreach ($script in @('release-01211-test.js','release-01211-runtime.json','package.json','package-lock.json')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot ('runtime-client/' + $script)) -Destination $protocolRoot
}
Copy-Item -LiteralPath (Join-Path $teamRoot 'target/verification-results-0.12.11.txt') -Destination $verificationRoot
Set-Content -Encoding utf8 -LiteralPath (Join-Path $verificationRoot '验证说明.md') -Value @'
# 开发验证资料

Java 验证器及 Release*RuntimeFixture 探针源码只用于开发和隔离实服，不是运行前置，绝不放进正式服务器。
VerifyCloudTeam01211.ps1/PackageCloudTeam01211.ps1 依赖开发工作区 ../CloudTeam、隔离 Folia 类路径与本地 Java 路径；换环境应先修改路径并生成 target/runtime-classpath.txt。业务源码可在项目根目录通过 Maven package 构建。
release-01211-test.js 只连接本机 25599 测试服，并修改固定测试账号团队；不能对正式服运行。
'@
Compress-Archive -Path (Join-Path $releaseRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '.zip'))
Compress-Archive -Path (Join-Path $sourceRoot '*') -DestinationPath (Join-Path $outputRoot ($releaseName + '-sources.zip'))
Get-Item (Join-Path $outputRoot ($releaseName + '.zip')), (Join-Path $outputRoot ($releaseName + '-sources.zip')) | Select-Object Name,Length
