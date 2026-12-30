. "$PSScriptRoot\..\adsync-local.ps1" StartBackend

Describe 'Khóa Vite của Dashboard' {
    BeforeEach {
        $projectDir = Join-Path $TestDrive 'frontend'
        $lockDir = Join-Path $projectDir 'node_modules\.vite\lock'
        New-Item -ItemType Directory -Path $lockDir -Force | Out-Null
        $lockFile = Join-Path $lockDir 'dashboard.json'
        $project = $projectDir.Replace('\', '/')
        $record = @{
            command = 'dev'; mode = 'development'; pid = 5796
            root = $project; configFile = "$project/vite.config.ts"
            startTime = 'win32:639342115957421211'
        }
        $record | ConvertTo-Json | Set-Content -LiteralPath $lockFile -Encoding UTF8
    }

    Mock Get-CimInstance {
        [pscustomobject]@{ CreationDate = [datetime]::new(639342161528107600, [DateTimeKind]::Utc) }
    }

    It 'dọn đúng khóa dev khi Windows đã cấp PID cũ cho tiến trình khác' {
        Clear-AdSyncStaleDashboardLocks $projectDir
        Test-Path -LiteralPath $lockFile | Should Be $false
        Assert-MockCalled Get-CimInstance -Times 1 -Exactly -Scope It -ParameterFilter {
            $ClassName -eq 'Win32_Process' -and $Filter -eq 'ProcessId=5796'
        }
    }

    It 'giữ khóa của tiến trình hiện tại khi CIM làm tròn thời gian' {
        Mock Get-CimInstance {
            [pscustomobject]@{ CreationDate = [datetime]::new(639342115957421220, [DateTimeKind]::Utc) }
        }
        Clear-AdSyncStaleDashboardLocks $projectDir
        Test-Path -LiteralPath $lockFile | Should Be $true
    }

    It 'không tự dọn khi không xác định được thời gian tạo tiến trình' {
        Mock Get-CimInstance { $null }
        Clear-AdSyncStaleDashboardLocks $projectDir
        Test-Path -LiteralPath $lockFile | Should Be $true
    }

    It 'bỏ qua khóa khác dự án, lệnh khác và dữ liệu không hợp lệ' {
        foreach ($key in 'root', 'configFile', 'command', 'mode', 'pid', 'startTime') {
            $other = $record.Clone()
            $other[$key] = 'other'
            $other | ConvertTo-Json | Set-Content -LiteralPath $lockFile -Encoding UTF8
            Clear-AdSyncStaleDashboardLocks $projectDir
            Test-Path -LiteralPath $lockFile | Should Be $true
        }
        '{' | Set-Content -LiteralPath $lockFile -Encoding UTF8
        Clear-AdSyncStaleDashboardLocks $projectDir
        Test-Path -LiteralPath $lockFile | Should Be $true
        Assert-MockCalled Get-CimInstance -Times 0 -Exactly -Scope It
    }
}

Describe 'Mạng QEMU của ESP32' {
    It 'dùng OpenEth với PSRAM và giữ cổng hiển thị trên máy này' {
        $apps.Qemu.Arguments | Should Match '-m 8M -nic user,model=open_eth'
        $apps.Qemu.Arguments | Should Match '-serial tcp:127\.0\.0\.1:15555,server=on,wait=on,nodelay=on'
        $apps.Viewer.Arguments | Should Match '--tcp 127\.0\.0\.1:15555'
    }

    It 'ghép từng Viewer với đúng cổng, tiêu đề và ảnh flash riêng' {
        $apps.Viewer.Title | Should Be 'ESP32-S3 QEMU • esp32-qemu'
        $apps.DemoViewer.Title | Should Be 'Quầy ESP32 • live-2245-03'
        $apps.DemoQemu.Arguments | Should Match 'tcp:127\.0\.0\.1:15565,server=on'
        $apps.DemoViewer.Arguments | Should Match '--tcp 127\.0\.0\.1:15565'
        $apps.Qemu.Arguments | Should Match 'flash\.bin,if=mtd'
        $apps.Qemu.Arguments | Should Not Match 'if=sd'
        $apps.DemoQemu.Arguments | Should Match 'flash-quay-ve(-sd)?\.bin,if=mtd'
        if ($boards[1].Card) {
            $apps.DemoQemu.Arguments | Should Match 'flash-quay-ve-sd\.bin,if=mtd'
            $apps.DemoQemu.Arguments | Should Match 'quay-ve-sd\.img,if=sd,format=raw'
        } else {
            $apps.DemoQemu.Arguments | Should Not Match 'if=sd'
        }
    }

    It 'chỉ chọn firmware SD khi có đủ thẻ và ảnh flash của Quầy' {
        $folder = New-Item -ItemType Directory -Path "$TestDrive\counter"
        $old = Get-AdSyncCounterStorage $folder.FullName
        $old.Flash | Should Match 'flash-quay-ve\.bin$'
        New-Item -ItemType File -Path "$folder\flash-quay-ve-sd.bin" | Out-Null
        (Get-AdSyncCounterStorage $folder.FullName).Flash | Should Be $old.Flash
        New-Item -ItemType File -Path "$folder\quay-ve-sd.img" | Out-Null
        $sd = Get-AdSyncCounterStorage $folder.FullName
        $sd.Flash | Should Match 'flash-quay-ve-sd\.bin$'
        $sd.Card | Should Match 'quay-ve-sd\.img$'
    }

    It 'xếp hai cửa sổ trong vùng làm việc, kể cả khi thanh tác vụ nằm bên trái' {
        $area = @{ Left = 48; Top = 12; Width = 1231; Height = 496 }
        $pair = @(Get-AdSyncViewerLayout 2 $area)
        $pair.Count | Should Be 2
        $pair[0].Top | Should Be $pair[1].Top
        $pair[0].Left | Should BeGreaterThan $area.Left
        ($pair[0].Left + $pair[0].Width) | Should BeLessThan $pair[1].Left
        ($pair[1].Left + $pair[1].Width) | Should BeLessThan ($area.Left + $area.Width)
        ($pair[1].Top + $pair[1].Height) | Should BeLessThan ($area.Top + $area.Height)
    }
}

Describe 'Điều khiển hai máy ESP32 từ launcher' {
    Mock Test-Path { $true } -ParameterFilter { $LiteralPath -eq $boards[1].Flash }
    Mock Get-AdSyncViewerLayout { @{ Left = 10 }; @{ Left = 620 } }
    Mock Get-AdSyncProcess { $null }
    Mock Start-AdSyncProcess {}
    Mock Stop-AdSyncProcess {}

    It 'bật hai máy và đặt đúng Viewer theo thứ tự trái phải' {
        Start-AdSyncEmulators
        Assert-MockCalled Start-AdSyncProcess -Times 4 -Exactly -Scope It
        Assert-MockCalled Start-AdSyncProcess -Scope It -ParameterFilter { $Name -eq 'Viewer' -and $Bounds.Left -eq 10 }
        Assert-MockCalled Start-AdSyncProcess -Scope It -ParameterFilter { $Name -eq 'DemoViewer' -and $Bounds.Left -eq 620 }
    }

    Context 'Máy chính đang chạy' {
        Mock Get-AdSyncProcess { $true } -ParameterFilter { $Name -ne 'DemoViewer' }
        It 'chỉ khởi động lại máy thiếu Viewer' {
            Start-AdSyncEmulators
            Assert-MockCalled Stop-AdSyncProcess -Times 0 -Exactly -Scope It -ParameterFilter { $Name -in 'Qemu','Viewer' }
            Assert-MockCalled Stop-AdSyncProcess -Times 1 -Exactly -Scope It -ParameterFilter { $Name -eq 'DemoQemu' }
        }
    }

    Context 'Chưa có flash thứ hai' {
        Mock Test-Path { $false } -ParameterFilter { $LiteralPath -eq $boards[1].Flash }
        It 'vẫn chạy máy chính' {
            Start-AdSyncEmulators
            Assert-MockCalled Get-AdSyncViewerLayout -Scope It -ParameterFilter { $Count -eq 1 }
            Assert-MockCalled Start-AdSyncProcess -Times 0 -Exactly -Scope It -ParameterFilter { $Name -like 'Demo*' }
        }
    }

    Context 'Máy đầu gặp lỗi' {
        Mock Start-AdSyncProcess { throw 'Cổng bận' } -ParameterFilter { $Name -eq 'Qemu' }
        It 'vẫn bật Quầy ESP32 và báo đúng tên máy lỗi' {
            { Start-AdSyncEmulators } | Should Throw 'esp32-qemu'
            Assert-MockCalled Start-AdSyncProcess -Scope It -ParameterFilter { $Name -eq 'DemoViewer' }
        }
    }

    It 'tắt cả hai cặp Viewer và QEMU' {
        Stop-AdSyncEmulators
        Assert-MockCalled Stop-AdSyncProcess -Times 4 -Exactly -Scope It
        Assert-MockCalled Stop-AdSyncProcess -Scope It -ParameterFilter { $Name -eq 'DemoViewer' }
        Assert-MockCalled Stop-AdSyncProcess -Scope It -ParameterFilter { $Name -eq 'DemoQemu' }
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
