$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$javaBin = 'C:/Program Files/Java/jdk-25.0.4/bin'
Push-Location $teamRoot
try {
    $dependencyClasspath = (Get-Content -Raw 'target/runtime-classpath.txt').Trim()
    $tests = @(
        @('CloudTeamMenuProgressVerification'),
        @('CloudTeamMenuVerification','src/main/resources/menus'),
        @('MenuStyleAudit','src/main/resources/menus'),
        @('MenuBackNavigationAudit','src/main/resources/menus'),
        @('MenuActionClosureAudit','src/main/resources/menus','src/main/java/com/cloudxmc/cloudteam/gui/MenuService.java'),
        @('CloudTeamMenuBehaviorVerification'),
        @('CloudTeamRelease01212Verification')
    )
    $sources = foreach ($test in $tests) { Join-Path $PSScriptRoot ($test[0] + '.java') }
    & (Join-Path $javaBin 'javac.exe') '-encoding' 'UTF-8' '-cp' $dependencyClasspath '-d' 'target/verification-classes' @sources
    if ($LASTEXITCODE -ne 0) { throw '验证源码编译失败' }
    $verificationClasspath = 'target/verification-classes;' + $dependencyClasspath
    $report = [System.Collections.Generic.List[string]]::new()
    foreach ($test in $tests) {
        $report.Add('[' + $test[0] + ']')
        $lines = & (Join-Path $javaBin 'java.exe') '--enable-native-access=ALL-UNNAMED' '-Dfile.encoding=UTF-8' '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' '-cp' $verificationClasspath @test 2>&1
        $resultCode = $LASTEXITCODE
        foreach ($line in $lines) { $report.Add([string]$line) }
        $report | Set-Content -Encoding utf8 'target/verification-results-0.12.16.txt'
        if ($resultCode -ne 0) { throw ('验证失败：' + $test[0]) }
        Write-Output ($test[0] + ' PASS')
    }
    Write-Output ('PASS: ' + $tests.Count + ' verification programs.')
} finally { Pop-Location }
