$ErrorActionPreference = 'Stop'
$installer = @(Get-ChildItem candidate -Filter '*-setup.exe')
if ($installer.Count -ne 1) { throw 'Windows 候选安装包数量错误' }
$installDir = Join-Path $env:RUNNER_TEMP 'VaultFlowCandidate'
$installation = Start-Process -FilePath $installer[0].FullName -ArgumentList '/S', "/D=$installDir" -Wait -PassThru
if ($installation.ExitCode -ne 0) { throw "Windows 安装退出码 $($installation.ExitCode)" }
$executable = @(Get-ChildItem $installDir -Recurse -Filter 'notes-workbench.exe')
if ($executable.Count -ne 1) { throw '未找到已安装的可执行程序' }
$port = 19543
# 调试协议只绑定回环地址；不改变默认沙箱和系统保护。
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=$port --remote-debugging-address=127.0.0.1"
$app = Start-Process -FilePath $executable[0].FullName -PassThru
try {
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Seconds 1
        $app.Refresh()
        if ($app.HasExited) { throw "应用启动后异常退出：$($app.ExitCode)" }
        $window = $app.MainWindowHandle -ne 0
        try { $pages = @(Invoke-RestMethod -Uri "http://127.0.0.1:$port/json/list" -TimeoutSec 2) } catch { $pages = @() }
    } until (($window -and $pages.Count -gt 0) -or (Get-Date) -ge $deadline)
    if (!$window) { throw 'WebView2 宿主未创建可见窗口' }
    node scripts/assert-webview-ready.mjs $port
    if ($LASTEXITCODE -ne 0) { throw 'WebView2 实际页面未渲染' }
    $processes = @(Get-CimInstance Win32_Process)
    $related = [System.Collections.Generic.HashSet[UInt32]]::new()
    [void]$related.Add([UInt32]$app.Id)
    do {
        $before = $related.Count
        foreach ($process in $processes) {
            if ($related.Contains([UInt32]$process.ParentProcessId)) { [void]$related.Add([UInt32]$process.ProcessId) }
        }
    } while ($related.Count -gt $before)
    $webviews = @($processes | Where-Object { $related.Contains([UInt32]$_.ProcessId) -and $_.Name -eq 'msedgewebview2.exe' })
    $renderers = @($webviews | Where-Object { $_.CommandLine -match '--type=renderer' })
    if ($renderers.Count -lt 1) { throw '未检测到属于应用的 WebView2 renderer' }
    $sandbox = @($webviews | Where-Object { $_.CommandLine -notmatch '--type=' -or $_.CommandLine -match '--type=renderer' })
    if (@($sandbox | Where-Object { $_.CommandLine -match '--no-sandbox|msSmartScreenProtection' }).Count -gt 0) {
        throw 'WebView2 browser 或 renderer 检测到禁用保护的参数'
    }
    $app.Refresh()
    if (!$app.CloseMainWindow()) { throw '主窗口未响应关闭请求' }
    if (!$app.WaitForExit(20000)) { throw '应用未正常退出' }
    if ($app.ExitCode -ne 0) { throw "应用退出码 $($app.ExitCode)" }
    Write-Host 'Windows 安装、真实页面渲染、WebView2 renderer、正常关闭通过'
} finally {
    if (!$app.HasExited) { Stop-Process -Id $app.Id -Force -ErrorAction SilentlyContinue }
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS -ErrorAction SilentlyContinue
}
