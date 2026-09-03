using NAudio.Wave;
using NAudio.CoreAudioApi;

namespace SoundRecorder.Services;

public enum AudioDeviceType
{
    Loopback,   // System / internal audio
    Microphone  // Capture device
}

public class AudioDeviceInfo
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string FullName { get; set; } = "";
    public string Hint { get; set; } = "";
    public AudioDeviceType Type { get; set; }
    public bool IsLoopback => Type == AudioDeviceType.Loopback;
    public MMDevice? Device { get; set; }
    public WaveFormatInfo? FormatInfo { get; set; }
    public string Icon => IsLoopback ? "🔊" : "🎙️";
    public string TypeLabel => IsLoopback ? "System audio (Internal)" : "Microphone";
}

public class WaveFormatInfo
{
    public int SampleRate { get; set; }
    public int Channels { get; set; }
    public int Bits { get; set; }
}

public static class AudioDeviceService
{
    public static List<AudioDeviceInfo> GetAvailableDevices()
    {
        var list = new List<AudioDeviceInfo>();
        var enumerator = new MMDeviceEnumerator();

        // Single System Audio (Internal) — captures whatever you hear on default output
        // Don't list every Render device (Headphones/Speakers) separately — that confuses users
        // "Internal" and "System" are the same thing: the sound your computer is playing
        try
        {
            var def = enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            if (def != null)
            {
                list.Add(new AudioDeviceInfo
                {
                    Id = "loopback:default",
                    Name = "System Audio (Internal)",
                    FullName = "System Audio (Internal) — whatever you hear",
                    Hint = "Captures whatever you hear — works with speakers or headphones (auto)",
                    Type = AudioDeviceType.Loopback,
                    Device = def,
                    FormatInfo = TryGetFormat(def)
                });
            }
        }
        catch
        {
            // Fallback: if default not available, use first active render as internal
            try
            {
                var renderDevices = enumerator.EnumerateAudioEndPoints(DataFlow.Render, DeviceState.Active);
                var first = renderDevices.FirstOrDefault();
                if (first != null)
                {
                    list.Add(new AudioDeviceInfo
                    {
                        Id = "loopback:default",
                        Name = "System Audio (Internal)",
                        FullName = "System Audio (Internal) — whatever you hear",
                        Hint = "Captures whatever you hear — works with speakers or headphones (auto)",
                        Type = AudioDeviceType.Loopback,
                        Device = first,
                        FormatInfo = TryGetFormat(first)
                    });
                    // dispose others we don't use
                    foreach (var d in renderDevices.Skip(1)) try { d.Dispose(); } catch { }
                }
            }
            catch { }
        }

        // Capture devices -> microphones
        try
        {
            var captureDevices = enumerator.EnumerateAudioEndPoints(DataFlow.Capture, DeviceState.Active);
            foreach (var dev in captureDevices)
            {
                try
                {
                    var rawName = dev.FriendlyName ?? dev.DeviceFriendlyName ?? "Microphone";
                    // Make mic names unmistakable for earphone users
                    string displayName = rawName;
                    string hint;
                    if (rawName.IndexOf("Array", StringComparison.OrdinalIgnoreCase) >= 0)
                    {
                        displayName = "Built-in Microphone Array";
                        hint = "Laptop internal mics (top / near camera) — use without earphone";
                    }
                    else if (rawName.IndexOf("Realtek", StringComparison.OrdinalIgnoreCase) >= 0 && rawName.Trim().Equals("Microphone (Realtek(R) Audio)", StringComparison.OrdinalIgnoreCase))
                    {
                        displayName = "Headset / Earphone Microphone";
                        hint = "Jack mic — use when earphone/headset is plugged in";
                    }
                    else
                    {
                        hint = "External / USB mic";
                    }
                    // Keep original driver name as tooltip via FullName
                    list.Add(new AudioDeviceInfo
                    {
                        Id = "capture:" + dev.ID,
                        Name = displayName,
                        FullName = $"{displayName} — {rawName}",
                        Hint = hint,
                        Type = AudioDeviceType.Microphone,
                        Device = dev,
                        FormatInfo = TryGetFormat(dev)
                    });
                }
                catch { try { dev.Dispose(); } catch { } }
            }
        }
        catch { }

        // Fallback: guarantee at least one internal option (even if we couldn't get default)
        if (!list.Any(d => d.IsLoopback))
        {
            list.Insert(0, new AudioDeviceInfo
            {
                Id = "loopback:default",
                Name = "System Audio (Internal)",
                FullName = "System Audio (Internal) — whatever you hear",
                Hint = "Captures whatever you hear — works with speakers or headphones (auto)",
                Type = AudioDeviceType.Loopback,
                Device = null,
                FormatInfo = null
            });
        }

        // If still no mic, that's fine

        // Sort: loopback first, then mics alphabetical
        return list.OrderBy(d => d.Type).ThenBy(d => d.Name).ToList();
    }

    private static WaveFormatInfo? TryGetFormat(MMDevice dev)
    {
        try
        {
            var fmt = dev.AudioClient?.MixFormat;
            if (fmt != null)
                return new WaveFormatInfo { SampleRate = fmt.SampleRate, Channels = fmt.Channels, Bits = fmt.BitsPerSample };
        }
        catch { }
        return null;
    }

    public static void DisposeDevices(IEnumerable<AudioDeviceInfo> devices)
    {
        foreach (var d in devices)
        {
            try { d.Device?.Dispose(); } catch { }
        }
    }
}
