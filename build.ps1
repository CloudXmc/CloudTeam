$ErrorActionPreference = "Stop"
$maven = (Get-Command mvn.cmd -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (-not $maven) {
    $maven = "C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd"
}
if (-not (Test-Path -LiteralPath $maven)) {
    throw "未找到 Maven，请安装 Maven 或在脚本中修改 maven 路径。"
}
& $maven clean package
if ($LASTEXITCODE -ne 0) {
    throw "CloudTeam 构建失败，退出码：$LASTEXITCODE"
}
