<#
.SYNOPSIS
  Runs every evidence scenario once and writes the log files into the evidence folder.

.DESCRIPTION
  Run it from the repository root (the folder that contains src, tests and evidence):

      powershell -ExecutionPolicy Bypass -File tests\run-evidence.ps1

  Needs a JDK (java and javac on the PATH). Close any running server first: port 1099 must be free.
  The JUnit console jar is downloaded into the repo root the first time. Use -SkipTests to leave the
  JUnit steps out (for example when there is no internet).

  It does NOT take screenshots and does NOT draw the graph. See the notes printed at the end.
#>
param(
    [switch]$SkipTests,
    [string]$JunitJar = "junit-platform-console-standalone.jar",
    [string]$JunitUrl = "https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.10.2/junit-platform-console-standalone-1.10.2.jar"
)

$ErrorActionPreference = "Continue"
$root = (Get-Location).Path
if (-not (Test-Path (Join-Path $root "src"))) {
    throw "Run this script from the repository root (the folder that contains src)."
}
$java  = (Get-Command java  -ErrorAction Stop).Source
$javac = (Get-Command javac -ErrorAction Stop).Source
$sep   = [System.IO.Path]::PathSeparator
$onWindows = ($PSVersionTable.PSEdition -eq "Desktop") -or ($IsWindows -eq $true)
$out      = Join-Path $root "out"
$outTests = Join-Path $root "out-tests"
$ev       = Join-Path $root "evidence"
$junitPath = Join-Path $root $JunitJar
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) "kyu-evidence"
$stamp   = Get-Date -Format "yyyy-MM-dd HH:mm"
$machine = [System.Environment]::MachineName
$script:started = @()
$script:runCounter = 0

# ---------------------------------------------------------------- helpers
function Step([string]$text) { Write-Host ""; Write-Host "== $text" -ForegroundColor Cyan }

function Test-PortOpen([int]$port) {
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $r = $c.BeginConnect("127.0.0.1", $port, $null, $null)
        $done = $r.AsyncWaitHandle.WaitOne(500)
        return ($done -and $c.Connected)
    } catch { return $false } finally { $c.Close() }
}

function Read-Lines([string]$path) {
    if (Test-Path $path) { return @(Get-Content $path -ErrorAction SilentlyContinue) }
    return @()
}

function Banner([string]$note) {
    return @("# Produced by tests/run-evidence.ps1 on $stamp (machine: $machine).", "# $note", "")
}

function Save([string]$relPath, $lines) {
    $p = Join-Path $ev $relPath
    Set-Content -Path $p -Value (@($lines) | ForEach-Object { "$_" }) -Encoding UTF8
    Write-Host "  wrote evidence/$relPath"
}

function Shorten($lines, [int]$max = 230) {
    return @($lines) | ForEach-Object { if ($_.Length -gt $max) { $_.Substring(0, $max) } else { $_ } }
}

function With-LogFile([string[]]$javaArgs) {
    # keep failures.log out of the repository root unless the caller chose a log file
    if (-not (@($javaArgs) -match '^-Dkyu\.logfile=')) {
        $javaArgs = @("-Dkyu.logfile=$(Join-Path $tmp 'default.log')") + $javaArgs
    }
    # Windows joins the argument list with spaces, so an argument that contains a space needs quotes
    if ($onWindows) {
        $javaArgs = @($javaArgs | ForEach-Object { if ($_ -match '\s') { '"' + $_ + '"' } else { $_ } })
    }
    return $javaArgs
}

# Starts a java process in the background (server, student client).
function Start-Java([string]$name, [string[]]$javaArgs) {
    $o = Join-Path $tmp "$name.out"
    $e = Join-Path $tmp "$name.err"
    $params = @{
        FilePath = $java; ArgumentList = (With-LogFile $javaArgs)
        RedirectStandardOutput = $o; RedirectStandardError = $e
        PassThru = $true; WorkingDirectory = $root
    }
    if ($onWindows) { $params.WindowStyle = "Hidden" }
    $p = Start-Process @params
    $s = [pscustomobject]@{ Proc = $p; Out = $o; Err = $e }
    $script:started += $s
    return $s
}

# Runs a java command to the end and returns its output lines and exit code.
function Run-Java([string[]]$javaArgs) {
    $script:runCounter++
    $o = Join-Path $tmp "run$($script:runCounter).out"
    $e = Join-Path $tmp "run$($script:runCounter).err"
    $params = @{
        FilePath = $java; ArgumentList = (With-LogFile $javaArgs)
        RedirectStandardOutput = $o; RedirectStandardError = $e
        Wait = $true; PassThru = $true; WorkingDirectory = $root
    }
    if ($onWindows) { $params.WindowStyle = "Hidden" }
    $p = Start-Process @params
    $outLines = @(Read-Lines $o)
    $errLines = @(Read-Lines $e)
    return [pscustomobject]@{ Lines = @($outLines + $errLines); OutLines = $outLines; ExitCode = $p.ExitCode }
}

function Text($s) { return @(@(Read-Lines $s.Out) + @(Read-Lines $s.Err)) }

function Wait-Text($s, [string]$text, [int]$seconds = 20) {
    $end = (Get-Date).AddSeconds($seconds)
    while ((Get-Date) -lt $end) {
        if (@(Text $s) -match [regex]::Escape($text)) { return $true }
        Start-Sleep -Milliseconds 300
    }
    return $false
}

function Start-Server([string]$name) {
    $s = Start-Java $name @("-cp", $out, "kyu.campusgrade.server.ServerMain")
    if (-not (Wait-Text $s "READY" 30)) { throw "The server did not start. See $($s.Err)" }
    return $s
}

function Start-Student([string]$name, [string]$id) {
    $s = Start-Java $name @("-cp", $out, "kyu.campusgrade.client.StudentClient", "subscribe", $id)
    if (-not (Wait-Text $s "SUBSCRIBED" 30)) { throw "Student $id did not subscribe. See $($s.Err)" }
    return $s
}

function Lecturer([string[]]$a, [string[]]$jvm = @()) {
    return Run-Java ($jvm + @("-cp", $out, "kyu.campusgrade.client.LecturerClient") + $a)
}

function Student([string[]]$a) {
    return Run-Java (@("-cp", $out, "kyu.campusgrade.client.StudentClient") + $a)
}

function Stop-Proc($s) {
    if ($s -and -not $s.Proc.HasExited) {
        Stop-Process -Id $s.Proc.Id -Force -ErrorAction SilentlyContinue
        Start-Sleep -Milliseconds 800
    }
}

function Stop-AllStarted {
    foreach ($s in $script:started) { Stop-Proc $s }
    $script:started = @()
    Start-Sleep -Seconds 1
}

function Junit([string[]]$junitArgs, [string]$logName) {
    return Run-Java (@("-Dkyu.logfile=$(Join-Path $tmp $logName)", "-jar", $junitPath,
                       "--class-path", "$out$sep$outTests", "--disable-ansi-colors") + $junitArgs)
}

# ---------------------------------------------------------------- start
try {
    if (Test-PortOpen 1099) {
        throw "Something is already listening on port 1099. Close any running server and run the script again."
    }
    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
    New-Item $tmp -ItemType Directory | Out-Null
    foreach ($d in "rmi-core", "notification", "fault-handling", "performance-and-integration", "failure-tests") {
        New-Item (Join-Path $ev $d) -ItemType Directory -Force | Out-Null
    }

    # ------------------------------------------------------------ build
    Step "Building"
    if (Test-Path $out) { Remove-Item $out -Recurse -Force }
    if (Test-Path $outTests) { Remove-Item $outTests -Recurse -Force }
    New-Item $out -ItemType Directory | Out-Null
    New-Item $outTests -ItemType Directory | Out-Null
    $srcFiles = @(Get-ChildItem -Recurse -Filter *.java (Join-Path $root "src") | ForEach-Object { $_.FullName })
    & $javac -d $out $srcFiles
    if ($LASTEXITCODE -ne 0) { throw "Build failed. Fix the compile errors first." }

    $haveJunit = $false
    if (-not $SkipTests) {
        if (-not (Test-Path $junitPath)) {
            Write-Host "Downloading the JUnit console launcher..."
            try {
                if ($onWindows) { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12 }
                Invoke-WebRequest -Uri $JunitUrl -OutFile $junitPath -UseBasicParsing
            } catch {
                Write-Host "Could not download JUnit: $($_.Exception.Message)" -ForegroundColor Yellow
            }
        }
        $haveJunit = Test-Path $junitPath
        if (-not $haveJunit) {
            Write-Host "The JUnit steps will be skipped. Put $JunitJar in the repo root and run again." -ForegroundColor Yellow
        }
    }
    if ($haveJunit) {
        $testFiles = @(Get-ChildItem -Recurse -Filter *.java (Join-Path $root "tests") | ForEach-Object { $_.FullName })
        & $javac -cp "$out$sep$junitPath" -d $outTests $testFiles
    } else {
        & $javac -cp $out -d $outTests (Join-Path $root "tests/kyu/campusgrade/PerformanceBenchmark.java")
    }
    if ($LASTEXITCODE -ne 0) { throw "Compiling the tests failed." }

    # ------------------------------------------------------------ 1. full session
    Step "1/9  Full session (rmi-core)"
    $srv = Start-Server "A-server"
    $s1  = Start-Student "A-s1" "KYU001"
    $s2  = Start-Student "A-s2" "KYU002"
    $t = @()
    $t += Banner "Full session: server, two students and a lecturer. Take a screenshot of each terminal when you run these by hand."
    $t += "=== Terminal 1: server ==="
    $t += "> java -cp out kyu.campusgrade.server.ServerMain"
    $t += Text $srv
    $t += ""
    $t += "=== Terminal 2: student 1 ==="
    $t += "> java -cp out kyu.campusgrade.client.StudentClient subscribe KYU001"
    $t += Text $s1
    $t += ""
    $t += "=== Terminal 3: student 2 ==="
    $t += "> java -cp out kyu.campusgrade.client.StudentClient subscribe KYU002"
    $t += Text $s2
    $t += ""
    $t += "=== Terminal 4: lecturer and checks ==="
    function Show([string]$display, $result) { $script:t += "> $display"; $script:t += $result.Lines }
    Show "java -cp out kyu.campusgrade.client.LecturerClient submit KYU001 SPC2401 78" (Lecturer @("submit", "KYU001", "SPC2401", "78"))
    Show "java -cp out kyu.campusgrade.client.LecturerClient submit KYU002 SPC2401 64" (Lecturer @("submit", "KYU002", "SPC2401", "64"))
    Show "java -cp out kyu.campusgrade.client.LecturerClient publish SPC2401" (Lecturer @("publish", "SPC2401"))
    Show "java -cp out kyu.campusgrade.client.StudentClient get KYU001 SPC2401" (Student @("get", "KYU001", "SPC2401"))
    Show "java -cp out kyu.campusgrade.client.LecturerClient submit KYU001 SPC2401 150   (invalid mark)" (Lecturer @("submit", "KYU001", "SPC2401", "150"))
    Show "java -cp out kyu.campusgrade.client.StudentClient get GHOST SPC2401   (unknown student)" (Student @("get", "GHOST", "SPC2401"))
    Show "java -cp out kyu.campusgrade.client.StudentClient unsubscribe KYU001" (Student @("unsubscribe", "KYU001"))
    Show "java -cp out kyu.campusgrade.client.LecturerClient publish SPC2401   (only KYU002 should be told now)" (Lecturer @("publish", "SPC2401"))
    Start-Sleep -Seconds 2
    $t += ""
    $t += "=== Terminal 2: student 1 after the steps above ==="
    $t += Text $s1
    $t += ""
    $t += "=== Terminal 3: student 2 after the steps above ==="
    $t += Text $s2
    Save "rmi-core/session-transcript.txt" $t
    Stop-AllStarted

    # ------------------------------------------------------------ 2. notification student logs
    Step "2/9  Notification (student logs)"
    $srv = Start-Server "B-server"
    $a = Start-Student "B-s1" "KYU001"
    $b = Start-Student "B-s2" "KYU002"
    [void](Lecturer @("submit", "KYU001", "SPC2401", "78"))
    [void](Lecturer @("submit", "KYU002", "SPC2401", "64"))
    [void](Lecturer @("publish", "SPC2401"))
    [void](Wait-Text $a "marks published" 15)
    [void](Wait-Text $b "marks published" 15)
    Save "notification/student1.log" (@(Banner "Student KYU001 terminal during a publish.") + "> java -cp out kyu.campusgrade.client.StudentClient subscribe KYU001" + (Text $a))
    Save "notification/student2.log" (@(Banner "Student KYU002 terminal during a publish.") + "> java -cp out kyu.campusgrade.client.StudentClient subscribe KYU002" + (Text $b))
    Stop-AllStarted

    # ------------------------------------------------------------ 3. unreachable listener
    Step "3/9  Unreachable listener (notification)"
    $srv = Start-Server "C-server"
    $a = Start-Student "C-s1" "KYU001"
    $b = Start-Student "C-s2" "KYU002"
    Stop-Proc $b
    [void](Lecturer @("publish", "SPC2401"))
    [void](Wait-Text $srv "unreachable" 15)
    [void](Wait-Text $a "marks published" 15)
    $t = @(Banner "Two students subscribed; student KYU002 was closed; the lecturer then published SPC2401.")
    $t += "=== Server terminal ==="
    $t += Shorten (Text $srv)
    $t += ""
    $t += "=== Student KYU001 terminal (still notified) ==="
    $t += Text $a
    Save "notification/unreachable-listener.log" $t
    Stop-AllStarted

    # ------------------------------------------------------------ 4. client offline
    Step "4/9  Client offline (failure-tests)"
    $srv = Start-Server "D-server"
    $a = Start-Student "D-s1" "KYU001"
    $b = Start-Student "D-s2" "KYU002"
    $c = Start-Student "D-s3" "KYU003"
    Stop-Proc $b
    [void](Lecturer @("publish", "SPC2401"))
    [void](Wait-Text $srv "unreachable" 15)
    Start-Sleep -Seconds 2
    [void](Lecturer @("publish", "SPC2401"))
    Start-Sleep -Seconds 2
    $t = @(Banner "Three students subscribed; KYU002 went offline; the lecturer published SPC2401 twice.")
    $t += "=== Server terminal ==="
    $t += Shorten (Text $srv)
    $t += ""
    $t += "=== Student KYU001 terminal ==="
    $t += Text $a
    $t += ""
    $t += "=== Student KYU003 terminal ==="
    $t += Text $c
    $t += ""
    $t += "Check: the first publish removes KYU002 (one 'unreachable' line); the second publish adds no new failure line; KYU001 and KYU003 are notified both times."
    Save "failure-tests/client-offline.log" $t
    Stop-AllStarted

    # ------------------------------------------------------------ 5. server stopped mid-run
    Step "5/9  Server stopped mid-run (failure-tests)"
    $srv = Start-Server "E-server"
    $elog = Join-Path $tmp "E-client.log"
    $console = @()
    for ($i = 1; $i -le 12; $i++) {
        if ($i -eq 5) {
            Stop-Proc $srv
            $console += "--- the server was stopped here, before call $i ---"
        }
        $id = "KYU{0:D3}" -f $i
        $r = Lecturer @("submit", $id, "SPC2401", "70") @("-Dkyu.logfile=$elog")
        if ($r.ExitCode -eq 0) { $console += "call ${i}: SUBMITTED $id" } else { $console += "call ${i}: FAILED after retries (exit code $($r.ExitCode))" }
    }
    $t = @(Banner "The lecturer client ran 12 submits; the server was stopped before call 5.")
    $t += "=== Lecturer console ==="
    $t += $console
    $t += ""
    $t += "=== failures.log (first 14 lines) ==="
    $t += Shorten (@(Read-Lines $elog) | Select-Object -First 14)
    Save "failure-tests/server-stopped.log" $t
    Stop-AllStarted

    # ------------------------------------------------------------ 6. server down: retries
    Step "6/9  Server down, retries (fault-handling)"
    $flog = Join-Path $tmp "F-client.log"
    [void](Lecturer @("submit", "KYU001", "SPC2401", "78") @("-Dkyu.logfile=$flog"))
    $t = @(Banner "The server was NOT running; the lecturer client tried to submit a mark (3 attempts).")
    $t += Shorten (Read-Lines $flog)
    Save "fault-handling/failures.log" $t

    # ------------------------------------------------------------ 7. network delay
    Step "7/9  Network delay by timeout (failure-tests)"
    $srv = Start-Server "G-server"
    $glog = Join-Path $tmp "G-client.log"
    [void](Lecturer @("submit", "KYU001", "SPC2401", "78") @("-Dkyu.timeout.ms=1", "-Dkyu.logfile=$glog"))
    $t = @(Banner "Server running; the client timeout was set to 1 ms (-Dkyu.timeout.ms=1), so every call times out.")
    $t += "# This stands in for a delay longer than the timeout. It is not a real network delay."
    $t += ""
    $t += Shorten (Read-Lines $glog)
    Save "failure-tests/network-delay.log" $t
    Stop-AllStarted

    # ------------------------------------------------------------ 8. tests
    if ($haveJunit) {
        Step "8/9  JUnit tests"
        $reports = Join-Path $ev "performance-and-integration/junit-reports"
        if (Test-Path $reports) { Remove-Item $reports -Recurse -Force }
        $r = Junit @("--scan-class-path", $outTests, "--reports-dir", $reports) "H-all.log"
        Save "performance-and-integration/test-output.txt" (@(Banner "All JUnit tests.") + $r.Lines)
        $r = Junit @("--select-class", "kyu.campusgrade.IntegrationTest") "H-int.log"
        Save "performance-and-integration/integration-test.log" (@(Banner "IntegrationTest: server and two student clients as separate processes.") + $r.Lines)
        $r = Junit @("--select-class", "kyu.campusgrade.ConcurrencyTest") "H-conc.log"
        Save "failure-tests/concurrency-test.txt" (@(Banner "ConcurrencyTest: 25 clients at once, no lost update, no deadlock.") + $r.Lines)
        $dup = Join-Path $tmp "H-fail.log"
        [void](Junit @("--select-class", "kyu.campusgrade.FailureTest") "H-fail.log")
        $t = @(Banner "FailureTest run with a log file. Look for the line 'duplicate request ... ignored (already applied)'.")
        $t += Shorten (Read-Lines $dup)
        Save "fault-handling/duplicate-request.log" $t
    } else {
        Step "8/9  JUnit tests: skipped"
    }

    # ------------------------------------------------------------ 9. benchmark
    Step "9/9  Benchmark"
    $r = Run-Java @("-cp", "$out$sep$outTests", "kyu.campusgrade.PerformanceBenchmark", "2000", "4", "6")
    Set-Content -Path (Join-Path $ev "performance-and-integration/benchmark.csv") -Value $r.OutLines -Encoding ASCII
    Write-Host "  wrote evidence/performance-and-integration/benchmark.csv"

    # ------------------------------------------------------------ done
    Write-Host ""
    Write-Host "Done. The files are in the evidence folder." -ForegroundColor Green
    Write-Host ""
    Write-Host "Still to do by hand:"
    Write-Host "  1. Screenshots for evidence\rmi-core (server start, subscribe, submit and publish, get mark, unsubscribe)."
    Write-Host "  2. Draw the graphs: py -m pip install matplotlib   then   py tests\make-graphs.py"
    if (-not $haveJunit) { Write-Host "  3. The JUnit steps were skipped: run again with the JUnit jar in the repo root." }
}
finally {
    Stop-AllStarted
}
