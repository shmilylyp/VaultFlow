[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$ErrorActionPreference = 'Stop'
$startTime = Get-Date
$port = 19543
$diagnostics = Join-Path (Get-Location) 'candidate'
$transcript = Join-Path $diagnostics 'windows-smoke.log'
Start-Transcript -Path $transcript | Out-Null
$app = $null
function Get-WebViewTree([int]$rootPid) {
    $processes = @(Get-CimInstance Win32_Process)
    $related = [System.Collections.Generic.HashSet[UInt32]]::new()
    [void]$related.Add([UInt32]$rootPid)
    do {
        $before = $related.Count
        foreach ($process in $processes) {
            if ($related.Contains([UInt32]$process.ParentProcessId)) { [void]$related.Add([UInt32]$process.ProcessId) }
        }
    } while ($related.Count -gt $before)
    return @($processes | Where-Object { $related.Contains([UInt32]$_.ProcessId) -and $_.Name -eq 'msedgewebview2.exe' })
}
function Write-WebViewTree([int]$rootPid) {
    $tree = @(Get-WebViewTree $rootPid)
    foreach ($p in $tree) {
        $kind = if ($p.CommandLine -match '--type=([^ ]+)') { $Matches[1] } else { 'browser' }
        $flags = @{
            pid = $p.ProcessId
            parent = $p.ParentProcessId
            type = $kind
            debugPort = ($p.CommandLine -match "--remote-debugging-port=$port")
            disabledSandbox = ($p.CommandLine -match '--no-sandbox')
            disabledSmartScreen = ($p.CommandLine -match '--disable-features=[^ ]*msSmartScreenProtection')
            runtime = $p.ExecutablePath
        }
        Write-Host ('WebView2 process: ' + ($flags | ConvertTo-Json -Compress))
    }
    if ($tree.Count -eq 0) { Write-Host '当前未找到属于应用的 WebView2 进程' }
    return $tree
}
function Get-RendererToken([int]$pidToInspect) {
    if (-not ('VaultFlowSmoke.NativeToken' -as [type])) {
        Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
namespace VaultFlowSmoke {
    public static class NativeToken {
        [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr OpenProcess(uint access, bool inherit, uint processId);
        [DllImport("kernel32.dll", SetLastError = true)] static extern bool CloseHandle(IntPtr handle);
        [DllImport("advapi32.dll", SetLastError = true)] static extern bool OpenProcessToken(IntPtr process, uint access, out IntPtr token);
        [DllImport("advapi32.dll", SetLastError = true)] static extern bool GetTokenInformation(IntPtr token, int infoClass, IntPtr output, int size, out int needed);
        [DllImport("advapi32.dll")] static extern bool IsTokenRestricted(IntPtr token);
        [DllImport("advapi32.dll")] static extern IntPtr GetSidSubAuthorityCount(IntPtr sid);
        [DllImport("advapi32.dll")] static extern IntPtr GetSidSubAuthority(IntPtr sid, uint index);
        public static int[] Read(uint processId) {
            IntPtr process = OpenProcess(0x1000, false, processId);
            if (process == IntPtr.Zero) throw new Win32Exception(Marshal.GetLastWin32Error());
            IntPtr token = IntPtr.Zero, value = IntPtr.Zero, label = IntPtr.Zero;
            try {
                if (!OpenProcessToken(process, 0x8, out token)) throw new Win32Exception(Marshal.GetLastWin32Error());
                value = Marshal.AllocHGlobal(4);
                int needed;
                if (!GetTokenInformation(token, 29, value, 4, out needed)) throw new Win32Exception(Marshal.GetLastWin32Error());
                int appContainer = Marshal.ReadInt32(value);
                GetTokenInformation(token, 25, IntPtr.Zero, 0, out needed);
                if (needed <= 0) throw new Win32Exception(Marshal.GetLastWin32Error());
                label = Marshal.AllocHGlobal(needed);
                if (!GetTokenInformation(token, 25, label, needed, out needed)) throw new Win32Exception(Marshal.GetLastWin32Error());
                IntPtr sid = Marshal.ReadIntPtr(label);
                uint index = (uint)(Marshal.ReadByte(GetSidSubAuthorityCount(sid)) - 1);
                int integrity = Marshal.ReadInt32(GetSidSubAuthority(sid, index));
                return new int[] { IsTokenRestricted(token) ? 1 : 0, appContainer, integrity };
            } finally {
                if (label != IntPtr.Zero) Marshal.FreeHGlobal(label);
                if (value != IntPtr.Zero) Marshal.FreeHGlobal(value);
                if (token != IntPtr.Zero) CloseHandle(token);
                CloseHandle(process);
            }
        }
    }
}
'@
    }
    $values = [VaultFlowSmoke.NativeToken]::Read([UInt32]$pidToInspect)
    return @{ restricted = ($values[0] -ne 0); appContainer = ($values[1] -ne 0); integrity = $values[2] }
}
function Assert-WebViewProtection([int]$rootPid) {
    $tree = @(Write-WebViewTree $rootPid)
    $renderers = @($tree | Where-Object { $_.CommandLine -match '--type=renderer' })
    if ($renderers.Count -lt 1) { throw '未检测到属于应用的 WebView2 renderer' }
    $checked = @($tree | Where-Object { $_.CommandLine -notmatch '--type=' -or $_.CommandLine -match '--type=renderer' })
    if (@($checked | Where-Object { $_.CommandLine -match '--no-sandbox|--disable-features=[^ ]*msSmartScreenProtection' }).Count -gt 0) {
        throw 'WebView2 browser 或 renderer 检测到禁用保护的参数'
    }
    foreach ($renderer in $renderers) {
        $token = Get-RendererToken $renderer.ProcessId
        Write-Host ("renderer token PID {0}: {1}" -f $renderer.ProcessId, ($token | ConvertTo-Json -Compress))
        if (!$token.restricted -and !$token.appContainer -and $token.integrity -gt 4096) {
            throw "renderer $($renderer.ProcessId) 未检测到受限令牌、AppContainer 或低完整性级别"
        }
    }
    Write-Host "检测到 $($renderers.Count) 个 renderer，令牌隔离存在且未发现禁用保护参数"
}
function Test-WorkspaceAccessibility([IntPtr]$handle, [int]$seconds) {
    try {
        Add-Type -AssemblyName UIAutomationClient
        Add-Type -AssemblyName UIAutomationTypes
    } catch { Write-Host "UI Automation 加载失败：$($_.Exception.Message)"; return $false }
    $deadline = (Get-Date).AddSeconds($seconds)
    $last = ''
    do {
        try {
            $root = [System.Windows.Automation.AutomationElement]::FromHandle($handle)
            $items = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)
            $names = @()
            foreach ($element in $items) {
                try {
                    $name = $element.Current.Name
                    if ($name) { $names += $name }
                } catch {}
            }
            $names = @($names | Select-Object -Unique -First 160)
            $snapshot = ($names -join ' | ')
            if ($snapshot -ne $last) {
                Write-Host "UI Automation 可见元素：$snapshot"
                $last = $snapshot
            }
            if ($snapshot.Contains('VaultFlow') -and ($snapshot.Contains('新建笔记') -or $snapshot.Contains('全部笔记'))) {
                Write-Host '已从已安装程序窗口的无障碍树读取冷启动工作台文案'
                return $true
            }
        } catch {
            Write-Host "UI Automation 读取失败：$($_.Exception.Message)"
        }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)
    if (!$last) { Write-Host 'UI Automation 未返回可读元素' }
    return $false
}
function Write-AppEvents {
    try {
        $events = @(Get-WinEvent -FilterHashtable @{LogName='Application'; StartTime=$startTime} -MaxEvents 100 -ErrorAction Stop |
            Where-Object { $_.Message -match 'notes-workbench|msedgewebview2|VaultFlow' })
        foreach ($event in $events) {
            Write-Host ("应用事件 {0} [{1}] {2}" -f $event.TimeCreated, $event.Id, $event.Message)
        }
        if ($events.Count -eq 0) { Write-Host '未发现本次启动相关的 Windows 应用事件' }
    } catch { Write-Host "Windows 应用事件读取失败：$($_.Exception.Message)" }
}
try {
    $installer = @(Get-ChildItem candidate -Filter '*-setup.exe')
    if ($installer.Count -ne 1) { throw 'Windows 候选安装包数量错误' }
    $installDir = Join-Path $env:RUNNER_TEMP 'VaultFlowCandidate'
    $installation = Start-Process -FilePath $installer[0].FullName -ArgumentList '/S', "/D=$installDir" -Wait -PassThru
    if ($installation.ExitCode -ne 0) { throw "Windows 安装退出码 $($installation.ExitCode)" }
    $executable = @(Get-ChildItem $installDir -Recurse -Filter 'notes-workbench.exe')
    if ($executable.Count -ne 1) { throw '未找到已安装的可执行程序' }
    $elevated = ([Security.Principal.WindowsPrincipal] [Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
    Write-Host "Windows 候选安装成功，当前进程管理员权限：$elevated"
    # WebView2 150+ 可能忽略高权限宿主的环境变量；CDP 不可达时用实际 UI Automation 验证，不放宽浏览器安全设置。
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=$port --remote-debugging-address=127.0.0.1"
    $app = Start-Process -FilePath $executable[0].FullName -PassThru
    $deadline = (Get-Date).AddSeconds(45)
    do {
        Start-Sleep -Seconds 1
        $app.Refresh()
        if ($app.HasExited) { throw "应用启动后异常退出：$($app.ExitCode)" }
        $window = $app.MainWindowHandle -ne 0
    } until ($window -or (Get-Date) -ge $deadline)
    if (!$window) { throw 'WebView2 宿主未创建可见窗口' }
    Write-Host "已安装应用 PID $($app.Id)，窗口句柄 $($app.MainWindowHandle)，标题：$($app.MainWindowTitle)"
    [void](Write-WebViewTree $app.Id)

    $confirmed = $false
    $cdpLog = Join-Path $diagnostics 'webview-cdp.log'
    $cdpErrorLog = Join-Path $diagnostics 'webview-cdp-error.log'
    # 探针的退出码交给后续实际页面断言处理，避免污染 CI 包装器的 LASTEXITCODE。
    $probe = Start-Process -FilePath 'node' -ArgumentList 'scripts/assert-webview-ready.mjs', "$port" `
        -RedirectStandardOutput $cdpLog -RedirectStandardError $cdpErrorLog -Wait -PassThru -NoNewWindow
    $cdpResult = $probe.ExitCode
    Get-Content $cdpLog | Write-Host
    Get-Content $cdpErrorLog | Write-Host
    Write-Host "CDP 验证退出码：$cdpResult"
    $debugOwner = @(Get-WebViewTree $app.Id | Where-Object { $_.CommandLine -match "--remote-debugging-port=$port" })
    if ($cdpResult -eq 0 -and $debugOwner.Count -gt 0) {
        $confirmed = $true
        [void](Test-WorkspaceAccessibility $app.MainWindowHandle 3)
    } else {
        $confirmed = Test-WorkspaceAccessibility $app.MainWindowHandle 30
    }
    Assert-WebViewProtection $app.Id
    if (!$confirmed) { throw '未从真实 DOM 或 UI Automation 证实冷启动工作台已渲染' }
    $app.Refresh()
    if (!$app.CloseMainWindow()) { throw '主窗口未响应关闭请求' }
    if (!$app.WaitForExit(20000)) { throw '应用未正常退出' }
    if ($app.ExitCode -ne 0) { throw "应用退出码 $($app.ExitCode)" }
    Write-Host 'Windows 安装、冷启动工作台、WebView2 renderer 安全参数及正常关闭验证通过'
} finally {
    if ($app -and !$app.HasExited) {
        try { [void](Write-WebViewTree $app.Id) } catch { Write-Host $_.Exception.Message }
        Stop-Process -Id $app.Id -Force -ErrorAction SilentlyContinue
    }
    Write-AppEvents
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS -ErrorAction SilentlyContinue
    Stop-Transcript | Out-Null
}
