function Get-AdSyncViewerLayout([ValidateRange(1, 2)][int]$Count, $Area) {
    if (!$Area) {
        Add-Type -AssemblyName System.Windows.Forms
        $Area = [System.Windows.Forms.Screen]::PrimaryScreen.WorkingArea
    }
    # Chừa chỗ cho thanh tiêu đề, thanh trạng thái và khoảng cách giữa hai cửa sổ.
    $gap = 12
    $available = [Math]::Floor(($Area.Width - ($Count + 1) * $gap) / $Count)
    $width = [Math]::Min(820, [int]$available)
    $height = [Math]::Min($Area.Height - 2 * $gap, [int]($width * 0.8 + 56))
    $left = $Area.Left + [int](($Area.Width - $Count * $width - ($Count - 1) * $gap) / 2)
    $top = $Area.Top + [int](($Area.Height - $height) / 2)
    for ($i = 0; $i -lt $Count; $i++) {
        @{ Left = $left + $i * ($width + $gap); Top = $top; Width = $width; Height = $height }
    }
}

function Set-AdSyncViewerWindow([IntPtr]$Handle, [string]$Title, $Bounds) {
    # Chỉ đổi khung cửa sổ của đúng tiến trình Viewer. Giữ nguyên vùng phát và phím F11.
    if (!('AdSync.ViewerWindow' -as [type])) {
        Add-Type -Namespace AdSync -Name ViewerWindow -MemberDefinition @'
[DllImport("user32.dll", CharSet = CharSet.Unicode)]
public static extern bool SetWindowText(IntPtr window, string title);
[DllImport("user32.dll")]
public static extern bool ShowWindow(IntPtr window, int command);
[DllImport("user32.dll")]
public static extern bool SetWindowPos(IntPtr window, IntPtr after, int x, int y, int width, int height, uint flags);
'@
    }
    if (![AdSync.ViewerWindow]::SetWindowText($Handle, $Title)) {
        throw "Không đặt được tên cửa sổ $Title."
    }
    # SW_SHOWNOACTIVATE khôi phục cửa sổ đã thu nhỏ trước khi xếp, không giành bàn phím.
    [void][AdSync.ViewerWindow]::ShowWindow($Handle, 4)
    if (![AdSync.ViewerWindow]::SetWindowPos($Handle, [IntPtr]::Zero,
            $Bounds.Left, $Bounds.Top, $Bounds.Width, $Bounds.Height, 0x10)) {
        throw "Không xếp được cửa sổ $Title."
    }
}
