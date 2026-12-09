# Odak Kilidi - sekme başlığı izleyicisi
# Kullanıcı oturumunda çalışır (Görev Zamanlayıcı başlatır). Tarayıcıdaki aktif sekmenin
# başlığında yasaklı bir kelime geçerse o sekmeyi kapatır (Ctrl+W).
$ErrorActionPreference = 'SilentlyContinue'
. (Join-Path $PSScriptRoot 'common.ps1')

# Her oturumda tek kopya
$mutex = New-Object System.Threading.Mutex($false, 'Local\OdakKilidiIzleyici')
if (-not $mutex.WaitOne(0)) { exit }

Add-Type -AssemblyName System.Windows.Forms
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Text;
public static class OKWin {
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    public static string Title(IntPtr h) { var sb = new StringBuilder(1024); GetWindowText(h, sb, 1024); return sb.ToString(); }
    public static uint Pid(IntPtr h) { uint p; GetWindowThreadProcessId(h, out p); return p; }
}
'@

$Browsers = @('chrome', 'msedge', 'brave', 'firefox', 'opera', 'opera_gx', 'vivaldi', 'browser')
$words = [string[]]@()
$lastLoad = [datetime]::MinValue
$lastClose = [datetime]::MinValue

while ($true) {
    try {
        # Kuralları 10 sn'de bir yeniden oku
        if (((Get-Date) - $lastLoad).TotalSeconds -ge 10) {
            $st = Read-OKState
            if ($null -ne $st) { $words = Get-ActiveWords $st.active }
            $lastLoad = Get-Date
        }
        if ($words.Count -gt 0) {
            $h = [OKWin]::GetForegroundWindow()
            if ($h -ne [IntPtr]::Zero) {
                $proc = Get-Process -Id ([int][OKWin]::Pid($h))
                if ($proc -and ($Browsers -contains $proc.ProcessName.ToLower())) {
                    $prepared = ConvertTo-WordText ([OKWin]::Title($h))
                    $hit = $null
                    foreach ($w in $words) { if (Test-HasWord $prepared $w) { $hit = $w; break } }
                    if ($hit -and ((Get-Date) - $lastClose).TotalMilliseconds -gt 1500) {
                        # Aynı pencere hâlâ öndeyse sekmeyi kapat
                        if ([OKWin]::GetForegroundWindow() -eq $h) {
                            [System.Windows.Forms.SendKeys]::SendWait('^w')
                            $lastClose = Get-Date
                        }
                    }
                }
            }
        }
    } catch {}
    Start-Sleep -Milliseconds 700
}
