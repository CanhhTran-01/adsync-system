param([ValidateSet('Start', 'Stop')][string]$Action = 'Start')

function Get-AdSyncWifiAddress($Interfaces = [Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()) {
    # Không chọn nhầm địa chỉ của VPN, VMware hoặc card Wi-Fi ảo không có gateway.
    foreach ($adapter in $Interfaces) {
        if ($adapter.OperationalStatus -ne 'Up' -or $adapter.NetworkInterfaceType -ne 'Wireless80211') { continue }
        $config = $adapter.GetIPProperties()
        if (!($config.GatewayAddresses | Where-Object { $_.Address.AddressFamily -eq 'InterNetwork' })) { continue }
        foreach ($entry in $config.UnicastAddresses) {
            if ($entry.Address.AddressFamily -eq 'InterNetwork' -and $entry.Address.IPAddressToString -notlike '169.254.*') {
                return $entry.Address.IPAddressToString
            }
        }
    }
    throw 'Chưa tìm thấy IPv4 Wi-Fi. Hãy kết nối máy tính và điện thoại với cùng một mạng Wi-Fi.'
}

function Test-AdSyncApi($BaseUrl) {
    # API trả 401 theo hợp đồng khi chưa đăng nhập. Không cần đọc mật khẩu hoặc tạo phiên.
    $handler = [Net.Http.HttpClientHandler]::new()
    $handler.UseProxy = $false
    $handler.AllowAutoRedirect = $false
    $client = [Net.Http.HttpClient]::new($handler)
    $client.Timeout = [TimeSpan]::FromSeconds(2)
    $response = $null
    try {
        $response = $client.GetAsync("$BaseUrl/api/v1/users/me").GetAwaiter().GetResult()
        if ([int]$response.StatusCode -ne 401) { return $false }
        $body = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult() | ConvertFrom-Json
        return $body.code -eq 'UNAUTHORIZED' -and $body.path -eq '/api/v1/users/me'
    } catch {
        return $false
    } finally {
        if ($response) { $response.Dispose() }
        $client.Dispose()
    }
}

function Initialize-AdSyncMobile(
    $Root,
    $Ports = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port
) {
    foreach ($file in @('frontend\node_modules\vite\package.json', 'React-Native-Nhung\node_modules\expo\bin\cli')) {
        if (!(Test-Path -LiteralPath (Join-Path $Root $file) -PathType Leaf)) {
            throw "Thiếu $file. Kiểm tra thư mục dự án và chạy npm.cmd ci trong $($file.Split('\')[0])."
        }
    }
    foreach ($port in 5181, 8082) {
        if ($port -in $Ports) { throw "Cổng $port đang bận. Kiểm tra ứng dụng đang dùng cổng này." }
    }
    if (8083 -notin $Ports) {
        & "$PSScriptRoot\adsync-local.ps1" StartBackend
        if (!$?) { throw 'Không khởi động được backend AdSync.' }
    }
    if (!(Test-AdSyncApi 'http://127.0.0.1:8083')) {
        throw 'Cổng 8083 chưa trả về API AdSync. Kiểm tra backend và thử lại.'
    }
}

function Start-AdSyncMobile($StopSignal) {
    $root = Split-Path -Parent $PSScriptRoot
    $ip = Get-AdSyncWifiAddress
    $node = (Get-Command node.exe -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
    Initialize-AdSyncMobile $root
    if ($StopSignal.WaitOne(0)) { return }

    # Dùng chung địa chỉ LAN cho API, WebSocket MQTT và tệp đã ký của Player.
    $proxy = "import {preview} from 'vite'; import {mobileProxy} from '../scripts/mobile-proxy.mjs';" +
        "await preview({configFile:false,envDir:false,appType:'custom',root:'../scripts'," +
        "preview:{host:'$ip',port:5181,strictPort:true,proxy:mobileProxy()}})"
    $env:REACT_NATIVE_PACKAGER_HOSTNAME = $ip
    $env:EXPO_PUBLIC_API_URL = "http://${ip}:5181"
    $vite = $expo = $null
    try {
        $vite = Start-Process -FilePath $node -WorkingDirectory "$root\frontend" -NoNewWindow -PassThru `
            -ArgumentList "--input-type=module -e `"$proxy`""
        $deadline = (Get-Date).AddSeconds(20)
        while (!(Test-AdSyncApi $env:EXPO_PUBLIC_API_URL)) {
            if ($StopSignal.WaitOne(250)) { return }
            if ($vite.HasExited -or (Get-Date) -ge $deadline) { throw 'Vite chưa sẵn sàng trên cổng 5181.' }
        }
        Write-Host "Địa chỉ máy chủ trên điện thoại: $env:EXPO_PUBLIC_API_URL" -ForegroundColor Green
        Write-Host "Quét mã QR bằng Expo Go (exp://${ip}:8082). Giữ cửa sổ này mở. Chạy stop-mobile.bat để dừng."
        $expo = Start-Process -FilePath $node -WorkingDirectory "$root\React-Native-Nhung" -NoNewWindow -PassThru `
            -ArgumentList 'node_modules\expo\bin\cli start --go --lan --port 8082'
        while (!$StopSignal.WaitOne(400)) {
            if ($vite.HasExited) { throw 'Vite đã dừng.' }
            if ($expo.HasExited) {
                if ($expo.ExitCode -ne 0) { throw "Expo đã dừng với mã $($expo.ExitCode)." }
                break
            }
        }
    } finally {
        # Chỉ dừng hai tiến trình con do chính lần chạy này tạo.
        foreach ($child in $expo, $vite) {
            if ($child -and !$child.HasExited) {
                Stop-Process -InputObject $child -Force -ErrorAction SilentlyContinue
                [void]$child.WaitForExit(5000)
            }
        }
    }
}

function Invoke-AdSyncMobile($Command) {
    # Tín hiệu riêng cho từng thư mục dự án. Windows tự giải phóng khi đóng cửa sổ.
    $name = 'Local\AdSync.Mobile.' + $PSScriptRoot.ToLowerInvariant().Replace('\', '/')
    $created = $false
    $signal = [Threading.EventWaitHandle]::new($false, 'ManualReset', $name, [ref]$created)
    try {
        if ($Command -eq 'Stop') {
            if ($created) { Write-Host 'Mobile chưa chạy.'; return }
            [void]$signal.Set()
            Write-Host 'Đã gửi yêu cầu dừng Mobile. Web, backend và Docker vẫn được giữ nguyên.'
        } elseif ($created) {
            Start-AdSyncMobile $signal
        } else {
            Write-Host 'Mobile đang chạy. Để đổi Wi-Fi, chạy stop-mobile.bat rồi mở lại start-mobile.bat.'
        }
    } finally {
        $signal.Dispose()
    }
}

if ($MyInvocation.InvocationName -ne '.') {
    $ErrorActionPreference = 'Stop'
    try {
        Add-Type -AssemblyName System.Net.Http
        Invoke-AdSyncMobile $Action
    } catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        exit 1
    }
}
