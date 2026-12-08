$ErrorActionPreference='Stop'
$teamRoot=(Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$java='C:/Program Files/Java/jdk-25.0.4/bin'
Push-Location $teamRoot
try {
    $cp='target/verification-classes;'+(Get-Content -Raw target/runtime-classpath.txt).Trim()
    & ($java+'/javac.exe') -encoding UTF-8 -cp $cp -d target/verification-classes (Join-Path $PSScriptRoot 'CloudTeamSidebarVerification.java')
    if($LASTEXITCODE -ne 0){throw '验证器编译失败'}
    $report=[Collections.Generic.List[string]]::new()
    foreach($test in @('CloudTeamSidebarVerification','CloudTeamMenuVerification','MenuStyleAudit','MenuBackNavigationAudit','MenuActionClosureAudit','CloudTeamMenuBehaviorVerification')) {
        $arguments=@($test)
        if($test -in @('CloudTeamMenuVerification','MenuStyleAudit','MenuBackNavigationAudit','MenuActionClosureAudit')){$arguments+='src/main/resources/menus'}
        if($test -eq 'MenuActionClosureAudit'){$arguments+='src/main/java/com/cloudxmc/cloudteam/gui/MenuService.java'}
        $lines=& ($java+'/java.exe') --enable-native-access=ALL-UNNAMED '-Dfile.encoding=UTF-8' '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp $cp @arguments 2>&1
        foreach($line in $lines){$report.Add([string]$line)}
        if($LASTEXITCODE -ne 0){throw ('失败：'+$test)}
        Write-Output ($test+' PASS')
    }
    $report | Set-Content -Encoding UTF8 target/verification-results-0.12.13.txt
} finally {Pop-Location}
