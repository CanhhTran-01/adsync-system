. "$PSScriptRoot\..\adsync-mobile.ps1"

function New-TestAdapter($Type, $Status, $Address, $Gateway) {
    $adapter = [pscustomobject]@{
        NetworkInterfaceType = $Type
        OperationalStatus = $Status
        UnicastAddresses = @([pscustomobject]@{ Address = [ipaddress]$Address })
        GatewayAddresses = if ($Gateway) { @([pscustomobject]@{ Address = [ipaddress]$Gateway }) } else { @() }
    }
    $adapter | Add-Member ScriptMethod GetIPProperties { return $this }
    return $adapter
}

Describe 'Chọn địa chỉ cho Expo Go' {
    It 'bỏ qua VMware, Wi-Fi đã tắt và card ảo không có gateway' {
        $interfaces = @(
            New-TestAdapter Ethernet Up '192.168.18.1' '192.168.18.2'
            New-TestAdapter Wireless80211 Down '10.0.0.1' '10.0.0.2'
            New-TestAdapter Wireless80211 Up '192.168.56.1'
            New-TestAdapter Wireless80211 Up '192.168.1.45' '192.168.1.1'
        )
        Get-AdSyncWifiAddress $interfaces | Should Be '192.168.1.45'
    }

    It 'báo lỗi nếu Wi-Fi chưa nhận được IPv4 hợp lệ' {
        $adapter = New-TestAdapter Wireless80211 Up '169.254.10.1' '192.168.0.1'
        { Get-AdSyncWifiAddress @($adapter) } | Should Throw 'IPv4 Wi-Fi'
    }
}

Describe 'Chuẩn bị phiên Mobile' {
    Mock Test-Path { $true } -ParameterFilter { $LiteralPath -like '*\node_modules\*' }
    Mock Test-AdSyncApi { $true }

    It 'từ chối cổng Vite đang bận trước khi gọi backend' {
        { Initialize-AdSyncMobile $TestDrive @(5181, 8083) } | Should Throw '5181'
        Assert-MockCalled Test-AdSyncApi -Times 0 -Exactly -Scope It
    }

    It 'từ chối cổng Expo đang bận trước khi gọi backend' {
        { Initialize-AdSyncMobile $TestDrive @(8082, 8083) } | Should Throw '8082'
        Assert-MockCalled Test-AdSyncApi -Times 0 -Exactly -Scope It
    }

    It 'dùng lại API có sẵn khi Web đang chạy' {
        Initialize-AdSyncMobile $TestDrive @(5180, 8081, 8083)
        Assert-MockCalled Test-AdSyncApi -Times 1 -Exactly -Scope It -ParameterFilter { $BaseUrl -eq 'http://127.0.0.1:8083' }
    }

    It 'không chuyển tiếp tới dịch vụ khác trên cổng 8083' {
        Mock Test-AdSyncApi { $false }
        { Initialize-AdSyncMobile $TestDrive @(8083) } | Should Throw '8083'
    }
}
