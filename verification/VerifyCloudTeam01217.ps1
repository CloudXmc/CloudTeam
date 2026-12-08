$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$javaBin = 'C:/Program Files/Java/jdk-25.0.4/bin'
Push-Location $teamRoot
try {
    $dependencyClasspath = (Get-Content -Raw 'target/runtime-classpath.txt').Trim()
    $tests = @('CloudTeamSidebarBarVerification', 'CloudTeamSidebarVerification', 'CloudTeamMenuProgressVerification', 'CloudTeamTaskSessionVerification')
    $sources = foreach ($test in $tests) { Join-Path $PSScriptRoot ($test + '.java') }
    & (Join-Path $javaBin 'javac.exe') '-encoding' 'UTF-8' '-cp' $dependencyClasspath '-d' 'target/verification-classes' @sources
    if ($LASTEXITCODE -ne 0) { throw '验证源码编译失败' }
    $report = [System.Collections.Generic.List[string]]::new()
    foreach ($test in $tests) {
        $report.Add('[' + $test + ']')
        $lines = & (Join-Path $javaBin 'java.exe') '--enable-native-access=ALL-UNNAMED' '-Dfile.encoding=UTF-8' '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' '-cp' ('target/verification-classes;' + $dependencyClasspath) $test 2>&1
        $resultCode = $LASTEXITCODE
        foreach ($line in $lines) { $report.Add([string]$line) }
        $report | Set-Content -Encoding utf8 'target/verification-results-0.12.17.txt'
        if ($resultCode -ne 0) { throw ('验证失败：' + $test) }
        Write-Output ($test + ' PASS')
    }
    Write-Output ('PASS: ' + $tests.Count + ' verification programs.')
} finally { Pop-Location }
