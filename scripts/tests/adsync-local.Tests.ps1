. "$PSScriptRoot\..\adsync-local.ps1" StartBackend

Describe 'Mạng QEMU của ESP32' {
    It 'dùng OpenEth với PSRAM và giữ cổng hiển thị trên máy này' {
        $apps.Qemu.Arguments | Should Match '-m 8M -nic user,model=open_eth'
        $apps.Qemu.Arguments | Should Match '-serial tcp:127\.0\.0\.1:15555,server=on,wait=on,nodelay=on'
        $apps.Viewer.Arguments | Should Match '--tcp 127\.0\.0\.1:15555'
    }
}

Describe 'Backend dùng chung của web, desktop và điện thoại' {
    Mock Test-AdSyncBackendPort { $true }
    Mock Test-AdSyncApi { $true }
    Mock Get-AdSyncProcess { $null }
    Mock Start-AdSyncDocker {}
    Mock Start-AdSyncProcess {}
    Mock Stop-AdSyncProcess {}
    Mock Test-AdSyncDocker { $false }

    It 'dùng lại API do desktop mở và giữ Docker khi tắt web' {
        Start-AdSyncBackend
        Stop-AdSync
        Assert-MockCalled Start-AdSyncProcess -Times 0 -Exactly -Scope It
        Assert-MockCalled Start-AdSyncDocker -Times 0 -Exactly -Scope It
        Assert-MockCalled Test-AdSyncDocker -Times 0 -Exactly -Scope It
    }

    It 'không khởi động chồng lên dịch vụ lạ' {
        Mock Test-AdSyncApi { $false }
        { Start-AdSyncBackend } | Should Throw '8083'
        Assert-MockCalled Start-AdSyncProcess -Times 0 -Exactly -Scope It
    }

    It 'phục vụ giao diện desktop và Simulator khi launcher mở trước' {
        Mock Test-AdSyncBackendPort { $false }
        Mock Test-Path { $true } -ParameterFilter { $LiteralPath -eq '.env' -or $LiteralPath -eq $jar }
        Mock Initialize-AdSyncDashboard {}
        $prior = $env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS
        Mock Start-AdSyncProcess { $env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS }
        Start-AdSyncBackend | Should Be 'classpath:/static/,file:./frontend/dist/'
        Assert-MockCalled Initialize-AdSyncDashboard -Times 1 -Exactly -Scope It
        "$env:SPRING_WEB_RESOURCES_STATIC_LOCATIONS" | Should Be "$prior"
    }
}
