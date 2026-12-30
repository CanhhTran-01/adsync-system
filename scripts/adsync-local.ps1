param([Parameter(Mandatory)][ValidateSet('Start', 'StartBackend', 'Stop')][string]$Action)

. "$PSScriptRoot\adsync-api.ps1"
. "$PSScriptRoot\adsync-viewers.ps1"
$root = Split-Path -Parent $PSScriptRoot
$localDir = Join-Path $root '.adsync-local'
$logs = Join-Path $localDir 'run'
$compose = @('compose', '-f', 'compose.yaml', '-f', 'compose.mqtt-dynamic.yaml')
$jar = Join-Path $root 'target\adsync-system-0.0.1-SNAPSHOT.jar'
$java = if ($env:JAVA_HOME) { "$env:JAVA_HOME\bin\java.exe" } else { 'java.exe' }

# Expo Web dùng cùng origin với /api để trình duyệt không cần cấu hình CORS riêng.
$preview = "import {preview} from 'vite'; import {mobileProxy} from '../scripts/mobile-proxy.mjs';" +
    "const app=await preview({configFile:false,root:process.argv[1]," +
    "preview:{host:'127.0.0.1',port:8081,strictPort:true,proxy:mobileProxy()}}); app.printUrls()"
$apps = [ordered]@{
    Backend = @{
        Exe = $java; Port = 8083; Dir = $root
        Arguments = "-jar `"$jar`" --server.address=127.0.0.1"
    }
    Expo = @{
        Exe = 'node.exe'; Port = 8081; Dir = "$root\frontend"
        Arguments = "--input-type=module -e `"$preview`" `"$root\React-Native-Nhung`""
    }
    Dashboard = @{
        Exe = 'node.exe'; Port = 5180; Dir = "$root\frontend"
        Arguments = "`"$root\frontend\node_modules\vite\bin\vite.js`" --host 127.0.0.1 --port 5180 --strictPort"
    }
}

# Chỉ dùng bản SD của Quầy khi cả firmware riêng và thẻ ảo đã sẵn sàng.
function Get-AdSyncCounterStorage([string]$Directory) {
    $flash = Join-Path $Directory 'flash-quay-ve-sd.bin'
    $card = Join-Path $Directory 'quay-ve-sd.img'
    if ((Test-Path -LiteralPath $flash -PathType Leaf) -and (Test-Path -LiteralPath $card -PathType Leaf)) {
        return @{ Flash = $flash; Card = $card }
    }
    return @{ Flash = Join-Path $Directory 'flash-quay-ve.bin'; Card = $null }
}

# Mỗi máy giữ danh tính, lịch và cache riêng. Thứ tự cũng là vị trí từ trái sang phải.
$counter = Get-AdSyncCounterStorage $localDir
$boards = @(
    @{ Qemu = 'Qemu'; Viewer = 'Viewer'; Port = 15555; Flash = "$localDir\flash.bin"
       Title = 'ESP32-S3 QEMU • esp32-qemu' }
    @{ Qemu = 'DemoQemu'; Viewer = 'DemoViewer'; Port = 15565; Flash = $counter.Flash; Card = $counter.Card
       Title = 'Quầy ESP32 • live-2245-03' }
)
foreach ($board in $boards) {
    $endpoint = "127.0.0.1:$($board.Port)"
    $apps[$board.Qemu] = @{
        Exe = "$localDir\qemu\bin\qemu-system-xtensa.exe"; Port = $board.Port; Dir = $root
        Arguments = "-display none -monitor none -serial tcp:$endpoint,server=on,wait=on,nodelay=on " +
            "-machine esp32s3 -m 8M -nic user,model=open_eth -drive `"file=$($board.Flash),if=mtd,format=raw`""
    }
    if ($board.Card) {
        $apps[$board.Qemu].Arguments += " -drive `"file=$($board.Card),if=sd,format=raw`""
    }
    $apps[$board.Viewer] = @{
        Exe = "$localDir\python\python.exe"; Dir = $root; Title = $board.Title
        Arguments = "-B -u `"$root\AdSync-Esp32\tools\qemu_viewer.py`" --tcp $endpoint"
    }
}

function Get-AdSyncProcess($Name) {
    # Đối chiếu cả câu lệnh có đường dẫn tuyệt đối. Không tắt ứng dụng khác theo tên hoặc cổng.
    $app = $apps[$Name]
    $exe = [IO.Path]::GetFileName($app.Exe)
    foreach ($item in Get-CimInstance Win32_Process -Filter "Name='$exe'") {
        $arguments = ([string]$item.CommandLine).Trim() -replace '^(?:"[^"]+"|\S+)\s+', ''
        if ($arguments -ne $app.Arguments) { continue }
        $process = Get-Process -Id $item.ProcessId -ErrorAction SilentlyContinue
        # CIM làm tròn thời gian tạo đến micro giây, tương ứng 10 tick của .NET.
        if ($process -and [Math]::Abs($process.StartTime.Ticks - $item.CreationDate.Ticks) -lt 10) {
            return $process
        }
    }
}

function Stop-AdSyncProcess($Name) {
    $process = Get-AdSyncProcess $Name
    if (!$process) { return }
    Write-Host "Dừng $Name (PID $($process.Id))"
    if ($process.CloseMainWindow() -and $process.WaitForExit(5000)) { return }
    if (!$process.HasExited) { Stop-Process -InputObject $process -Force }
    if (!$process.WaitForExit(5000)) { throw "Không dừng được $Name." }
}

function Clear-AdSyncStaleDashboardLocks([string]$Directory) {
    $lockDir = Join-Path $Directory 'node_modules\.vite\lock'
    if (!(Test-Path -LiteralPath $lockDir -PathType Container)) { return }
    $project = $Directory.Replace('\', '/')
    foreach ($file in Get-ChildItem -LiteralPath $lockDir -File -Filter '*.json') {
        try {
            $record = Get-Content -LiteralPath $file.FullName -Raw -Encoding UTF8 -ErrorAction Stop |
                ConvertFrom-Json -ErrorAction Stop
        } catch { continue }

        # Chỉ xét khóa dev của Dashboard. Để Vite tự xử lý PID đã thoát hoặc bản ghi khác.
        if ($record.command -ne 'dev' -or $record.mode -ne 'development' -or
            $record.root -ne $project -or $record.configFile -ne "$project/vite.config.ts" -or
            $record.pid -notmatch '^[1-9][0-9]{0,9}$' -or
            $record.startTime -notmatch '^win32:([0-9]{18})$') { continue }

        # CIM vẫn đọc được thời điểm tạo khi Vite không có quyền đọc Process.StartTime.
        # Chỉ bỏ khóa nếu Windows đã cấp lại PID, chừa 9 tick do CIM làm tròn đến micro giây.
        $started = [long]$Matches[1]
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$($record.pid)" -ErrorAction SilentlyContinue
        if (!$owner.CreationDate -or $owner.CreationDate.ToUniversalTime().Ticks -le ($started + 9)) { continue }

        Remove-Item -LiteralPath $file.FullName -ErrorAction Stop
        Write-Host "Đã dọn khóa Vite cũ của Dashboard (PID $($record.pid) đã được dùng lại)."
    }
}

function Start-AdSyncProcess($Name, $Bounds) {
    $app = $apps[$Name]
    $process = Get-AdSyncProcess $Name
    if (!$process) {
        if ($app.Port -and (Get-NetTCPConnection -State Listen -LocalPort $app.Port -ErrorAction SilentlyContinue)) {
            throw "Cổng $($app.Port) đang được ứng dụng khác dùng. Hãy kiểm tra trước khi bật $Name."
        }
        if ($Name -eq 'Dashboard') { Clear-AdSyncStaleDashboardLocks $app.Dir }
        Write-Host "Đang bật $Name..."
        $process = Start-Process -FilePath $app.Exe -WorkingDirectory $app.Dir -ArgumentList $app.Arguments `
            -RedirectStandardOutput "$logs\$Name.log" -RedirectStandardError "$logs\$Name.err" `
            -WindowStyle Hidden -PassThru
    }

    $deadline = (Get-Date).AddSeconds(75)
    while (!$process.HasExited -and (Get-Date) -lt $deadline) {
        # Không thử kết nối vào cổng serial vì QEMU chỉ chờ một Viewer.
        if ($app.Title) {
            $process.Refresh()
            if ($Bounds -and $process.MainWindowHandle -ne [IntPtr]::Zero) {
                Set-AdSyncViewerWindow $process.MainWindowHandle $app.Title $Bounds
                $Bounds = $null
            }
            $lastStatus = Select-String -LiteralPath "$logs\$Name.log" -SimpleMatch '[status]' | Select-Object -Last 1
            $ready = !$Bounds -and $lastStatus.Line -match '\[status\] Online'
        } else {
            $ready = Get-NetTCPConnection -State Listen -LocalPort $app.Port -OwningProcess $process.Id -ErrorAction SilentlyContinue
        }
        if ($ready) {
            Write-Host "[OK] $Name (PID $($process.Id))" -ForegroundColor Green
            return
        }
        Start-Sleep -Milliseconds 600
    }
    throw "$Name chưa sẵn sàng. Xem $logs\$Name.log và $logs\$Name.err."
}

function Test-AdSyncDocker {
    # Docker ghi ra stderr khi Desktop chưa chạy. Đọc mã thoát để quyết định có cần mở Desktop.
    $ErrorActionPreference = 'Continue'
    docker.exe info --format '{{.OSType}}' *> $null
    return $LASTEXITCODE -eq 0
}

function Start-AdSyncDocker {
    if (!(Test-AdSyncDocker)) {
        Write-Host 'Đang khởi động Docker Desktop...'
        docker.exe desktop start --detach
        if ($LASTEXITCODE -ne 0) { throw 'Không mở được Docker Desktop.' }
        $deadline = (Get-Date).AddMinutes(3)
        while (!(Test-AdSyncDocker)) {
            if ((Get-Date) -ge $deadline) { throw 'Docker Desktop chưa sẵn sàng sau 3 phút.' }
            Start-Sleep -Seconds 3
        }
    }
    docker.exe @compose up -d --wait --wait-timeout 120
    if ($LASTEXITCODE -ne 0) { throw 'Không khởi động được dịch vụ Docker của AdSync.' }
}

function Initialize-AdSyncDashboard {
    # Electron chỉ dùng lại backend khi /index.html có giao diện AdSync.
    $index = Join-Path $root 'frontend\dist\index.html'
    if (!(Test-Path -LiteralPath $index -PathType Leaf)) {
        Write-Host 'Đang đóng gói giao diện cho desktop...'
        & npm.cmd --prefix "$root\frontend" run build
        if ($LASTEXITCODE -ne 0) { throw 'Không đóng gói được giao diện AdSync.' }
    }
    if (!(Select-String -LiteralPath $index -SimpleMatch 'name="application-name" content="Adsync"' -Quiet)) {
        throw 'Giao diện chưa hợp lệ. Hãy chạy npm.cmd run build trong frontend.'
    }
}

function Test-AdSyncBackendPort {
    return 8083 -in [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port
}

function Start-AdSyncBackend {
    if (Test-AdSyncBackendPort) {
        if (!(Test-AdSyncApi 'http://127.0.0.1:8083')) {
            throw 'Cổng 8083 đang được dịch vụ khác dùng. Hãy kiểm tra trước khi bật AdSync.'
        }
        if (Get-AdSyncProcess Backend) { Start-AdSyncDocker }
        Write-Host '[OK] Dùng lại API AdSync trên cổng 8083.' -ForegroundColor Green
        return
    }
    if (!(Test-Path -LiteralPath '.env' -PathType Leaf)) { throw 'Thiếu .env. Xem README.md.' }
    Initialize-AdSyncDashboard
    if (!(Test-Path -LiteralPath $jar)) {
        Write-Host 'Đang đóng gói backend...'
        & .\mvnw.cmd -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Maven không tạo được JAR.' }
    }
    if (Test-Path -LiteralPath "$localDir\ffmpeg\ffmpeg.exe") { $env:ADSYNC_FFMPEG_PATH = "$localDir\ffmpeg\ffmpeg.exe" }
    if (Test-Path -LiteralPath "$localDir\ffmpeg\ffprobe.exe") { $env:ADSYNC_FFPROBE_PATH = "$localDir\ffmpeg\ffprobe.exe" }
    Start-AdSyncDocker
    $previous = $env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS
    try {
        # Giữ cả Simulator trong JAR và bản web vừa build. Đường dẫn tương đối tính từ $root.
        $env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS = 'classpath:/static/,file:./frontend/dist/'
        Start-AdSyncProcess Backend
    } finally {
        $env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS = $previous
    }
}

function Start-AdSyncEmulators {
    $enabled = @($boards[0])
    if (Test-Path -LiteralPath $boards[1].Flash -PathType Leaf) { $enabled += $boards[1] }
    else { Write-Warning "Thiếu $($boards[1].Flash). Chỉ bật ESP32 chính." }
    $windows = @(Get-AdSyncViewerLayout $enabled.Count)
    $failures = @()
    for ($i = 0; $i -lt $enabled.Count; $i++) {
        $board = $enabled[$i]
        try {
            # Chỉ nối lại cặp bị thiếu. Lỗi một máy vẫn cho phép bật máy còn lại.
            if (!(Get-AdSyncProcess $board.Qemu) -or !(Get-AdSyncProcess $board.Viewer)) {
                Stop-AdSyncProcess $board.Viewer
                Stop-AdSyncProcess $board.Qemu
            }
            Start-AdSyncProcess $board.Qemu
            Start-AdSyncProcess $board.Viewer $windows[$i]
        } catch {
            $failures += "$($board.Title) - $($_.Exception.Message)"
        }
    }
    if ($failures) { throw ($failures -join [Environment]::NewLine) }
}

function Stop-AdSyncEmulators {
    foreach ($board in $boards) {
        Stop-AdSyncProcess $board.Viewer
        Stop-AdSyncProcess $board.Qemu
    }
}

function Start-AdSync {
    foreach ($file in @('frontend\node_modules\vite\bin\vite.js', 'React-Native-Nhung\dist\index.html',
        'AdSync-Esp32\tools\qemu_viewer.py', $apps.Qemu.Exe, $apps.Viewer.Exe, $boards[0].Flash,
        "$localDir\ffmpeg\ffmpeg.exe", "$localDir\ffmpeg\ffprobe.exe")) {
        if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Thiếu $file. Xem .adsync-local\CHAY-LAI.md." }
    }
    $env:PYTHONUTF8 = '1'
    Start-AdSyncBackend
    Start-AdSyncProcess Expo
    Start-AdSyncProcess Dashboard

    Start-AdSyncEmulators
    Write-Host 'React Native    http://127.0.0.1:8081/'
    Write-Host 'Thiết bị        http://127.0.0.1:5180/#thiet-bi'
}

function Stop-AdSync {
    Stop-AdSyncEmulators
    foreach ($name in 'Dashboard', 'Expo', 'Backend') {
        Stop-AdSyncProcess $name
    }
    # Desktop có thể đang quản lý JVM riêng và vẫn cần các volume Docker.
    if ((Test-AdSyncBackendPort) -and (Test-AdSyncApi 'http://127.0.0.1:8083')) {
        Write-Host 'Giữ Docker cho backend AdSync đang chạy ngoài launcher.'
        return
    }
    if (Test-AdSyncDocker) {
        docker.exe @compose stop
        if ($LASTEXITCODE -ne 0) { throw 'Không dừng được các container AdSync.' }
    }
    Write-Host 'Đã dừng AdSync. Dữ liệu Docker được giữ nguyên.'
}

if ($MyInvocation.InvocationName -eq '.') { return }
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $root
try {
    [void][IO.Directory]::CreateDirectory($logs)
    # Không để hai lần nhấp chạy đan xen khi Docker hoặc Spring Boot đang khởi động.
    $lock = [IO.File]::Open("$logs\launcher.lock", 'OpenOrCreate', 'Write', 'None')
    switch ($Action) {
        Start { Start-AdSync }
        StartBackend { Start-AdSyncBackend }
        Stop { Stop-AdSync }
    }
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
} finally {
    if ($lock) { $lock.Dispose() }
}
