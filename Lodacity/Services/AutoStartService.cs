using Microsoft.Win32;
using System.Diagnostics;
using System.IO;

namespace SoundRecorder.Services;

public static class AutoStartService
{
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "Lodacity";

    public static bool IsEnabled()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath, false);
            var val = key?.GetValue(ValueName) as string;
            if (string.IsNullOrWhiteSpace(val)) return false;
            // Check if path still points to this exe (or contains Lodacity)
            string exe = GetExePath();
            return val.Contains("Lodacity", StringComparison.OrdinalIgnoreCase) || val.Contains(Path.GetFileName(exe), StringComparison.OrdinalIgnoreCase);
        }
        catch { return false; }
    }

    public static void SetEnabled(bool enable)
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath, true);
            if (key == null) return;
            if (enable)
            {
                string exe = GetExePath();
                // Quote path for spaces, add --minimized if you want start hidden (optional)
                string value = $"\"{exe}\"";
                key.SetValue(ValueName, value, RegistryValueKind.String);
            }
            else
            {
                try { key.DeleteValue(ValueName, false); } catch { }
            }
        }
        catch (Exception ex)
        {
            Debug.WriteLine($"AutoStart failed: {ex.Message}");
            throw;
        }
    }

    private static string GetExePath()
    {
        // For single-file publish, Assembly.Location is empty — use ProcessPath / AppContext
        string? path = Environment.ProcessPath;
        if (!string.IsNullOrWhiteSpace(path) && File.Exists(path)) return path;

        try
        {
            path = Process.GetCurrentProcess().MainModule?.FileName;
            if (!string.IsNullOrWhiteSpace(path) && File.Exists(path)) return path;
        }
        catch { }

        // Fallback to base dir + Lodacity.exe
        string baseDir = AppContext.BaseDirectory;
        string fallback = Path.Combine(baseDir, "Lodacity.exe");
        if (File.Exists(fallback)) return fallback;

        // Last resort: Lodacity.dll location
        string dll = Path.Combine(baseDir, "Lodacity.dll");
        if (File.Exists(dll)) return fallback;

        return fallback;
    }
}
