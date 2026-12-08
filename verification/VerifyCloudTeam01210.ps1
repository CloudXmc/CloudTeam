$ErrorActionPreference = 'Stop'
$teamRoot = (Resolve-Path (Join-Path $PSScriptRoot '../CloudTeam')).Path
$javaBin = 'C:/Program Files/Java/jdk-25.0.4/bin'
Push-Location $teamRoot
try {
    $dependencyClasspath = (Get-Content -Raw 'target/runtime-classpath.txt').Trim()
    $tests = @(
        @('CloudTeamRelease01210Verification'),
        @('CloudTeamMenuVerification','src/main/resources/menus'),
        @('MenuStyleAudit','src/main/resources/menus'),
        @('MenuBackNavigationAudit','src/main/resources/menus'),
        @('MenuActionClosureAudit','src/main/resources/menus','src/main/java/com/cloudxmc/cloudteam/gui/MenuService.java'),
        @('CloudTeamPermissionVerification'),
        @('CloudTeamEmptySlotVerification'),
        @('CloudTeamMenuBehaviorVerification'),
        @('CloudTeamPaginationVerification'),
        @('CloudTeamCooldownVerification'),
        @('CloudTeamLogVerification'),
        @('CloudTeamChatVerification'),
        @('CloudTeamTaskVerification'),
        @('CloudTeamProfessionTaskVerification'),
        @('CloudTeamInteractionVerification'),
        @('CloudTeamLogicVerification','src/main/resources/config/team-name-rules.yml')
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
        if ($resultCode -ne 0) {
            $report | Set-Content -Encoding utf8 'target/verification-results-0.12.10.txt'
            throw ('验证失败：' + $test[0])
        }
        Write-Output ($test[0] + ' PASS')
    }
    $runtime = Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'runtime-client/release-01210-runtime.json') | ConvertFrom-Json
    if ($runtime.errors.Count -ne 0 -or $runtime.checks.Count -ne 48) { throw '实服验证记录未通过' }
    $report.Add('[Folia 1.21.11-14 / 529aabc runtime]')
    $report.Add('48 protocol checks PASS; evidence: release-01210-runtime.json and folia-smoke-test.log.')
    $report.Add('The runtime-tested Jar SHA256: F6BD84B09FC83194DBF9DF46E25241FEFB2637EE97F9DDAAB5EDA5B443D920FD')
    $report | Set-Content -Encoding utf8 'target/verification-results-0.12.10.txt'
    Write-Output ('PASS: ' + $tests.Count + ' verification programs; 48 runtime checks.')
} finally { Pop-Location }
