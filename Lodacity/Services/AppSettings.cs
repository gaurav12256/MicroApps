using System.IO;
using System.Text.Json;

namespace SoundRecorder.Services;

public class AppSettings
{
    public string OutputFolder { get; set; } = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyMusic), "Lodacity");
    public string HotkeyString { get; set; } = "Ctrl+Shift+R";
    public int HotkeyModifiers { get; set; } = 6; // Ctrl (2) + Shift (4) = 6
    public int HotkeyKey { get; set; } = 82; // R
    public List<string> SelectedInputIds { get; set; } = new();

    private static string SettingsPath =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Lodacity", "settings.json");

    public static AppSettings Load()
    {
        try
        {
            if (File.Exists(SettingsPath))
            {
                string json = File.ReadAllText(SettingsPath);
                var s = JsonSerializer.Deserialize<AppSettings>(json);
                if (s != null)
                {
                    // Validate folder
                    if (string.IsNullOrWhiteSpace(s.OutputFolder))
                        s.OutputFolder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyMusic), "Lodacity");
                    if (string.IsNullOrWhiteSpace(s.HotkeyString))
                        s.HotkeyString = "Ctrl+Shift+R";
                    return s;
                }
            }
        }
        catch { }
        return new AppSettings();
    }

    public void Save()
    {
        try
        {
            string dir = Path.GetDirectoryName(SettingsPath)!;
            Directory.CreateDirectory(dir);
            string json = JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true });
            File.WriteAllText(SettingsPath, json);
        }
        catch { }
    }

    public void EnsureOutputFolderExists()
    {
        try
        {
            if (!string.IsNullOrWhiteSpace(OutputFolder))
                Directory.CreateDirectory(OutputFolder);
        }
        catch { }
    }
}
