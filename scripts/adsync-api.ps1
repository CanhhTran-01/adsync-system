Add-Type -AssemblyName System.Net.Http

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
