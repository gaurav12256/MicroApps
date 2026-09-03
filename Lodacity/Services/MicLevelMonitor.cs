using NAudio.CoreAudioApi;
using NAudio.Wave;
using System.Collections.Concurrent;

namespace SoundRecorder.Services;

public class MicLevelMonitor : IDisposable
{
    private class MonitorEntry
    {
        public WasapiCapture? Capture;
        public float Peak;
        public DateTime LastUpdate;
        public object Lock = new();
    }

    private readonly ConcurrentDictionary<string, MonitorEntry> _monitors = new();
    private readonly object _sync = new();

    public void StartMonitoring(IEnumerable<AudioDeviceInfo> mics)
    {
        StopAll();
        foreach (var dev in mics.Where(d => !d.IsLoopback))
        {
            try
            {
                var mm = dev.Device;
                WasapiCapture cap = mm != null ? new WasapiCapture(mm) : new WasapiCapture();
                // Use 100ms buffer maybe
                var entry = new MonitorEntry { Capture = cap, Peak = 0, LastUpdate = DateTime.Now };
                cap.DataAvailable += (s, e) =>
                {
                    try
                    {
                        float max = 0;
                        // cap.WaveFormat is typically 32-bit float or 16-bit PCM
                        var fmt = cap.WaveFormat;
                        if (fmt.Encoding == WaveFormatEncoding.IeeeFloat && fmt.BitsPerSample == 32)
                        {
                            for (int i = 0; i + 3 < e.BytesRecorded; i += 4)
                            {
                                float sample = BitConverter.ToSingle(e.Buffer, i);
                                float abs = Math.Abs(sample);
                                if (abs > max) max = abs;
                            }
                        }
                        else if (fmt.BitsPerSample == 16)
                        {
                            for (int i = 0; i + 1 < e.BytesRecorded; i += 2)
                            {
                                short sample = BitConverter.ToInt16(e.Buffer, i);
                                float abs = Math.Abs(sample / 32768f);
                                if (abs > max) max = abs;
                            }
                        }
                        else if (fmt.BitsPerSample == 24)
                        {
                            for (int i = 0; i + 2 < e.BytesRecorded; i += 3)
                            {
                                int sample = e.Buffer[i] | (e.Buffer[i+1] << 8) | ((sbyte)e.Buffer[i+2] << 16);
                                float abs = Math.Abs(sample / 8388608f);
                                if (abs > max) max = abs;
                            }
                        }
                        else
                        {
                            // fallback: just check bytes non-zero
                            for (int i=0;i<e.BytesRecorded;i++) if(e.Buffer[i]!=0) { max = 0.5f; break; }
                        }
                        lock (entry.Lock)
                        {
                            // Keep peak for a short time, decay slowly
                            entry.Peak = Math.Max(entry.Peak * 0.7f, max);
                            entry.LastUpdate = DateTime.Now;
                        }
                    }
                    catch { }
                };
                cap.RecordingStopped += (s, e) => { };
                _monitors[dev.Id] = entry;
                cap.StartRecording();
            }
            catch { }
        }
    }

    public float GetPeak(string deviceId)
    {
        if (_monitors.TryGetValue(deviceId, out var entry))
        {
            lock (entry.Lock)
            {
                // Decay peak over time if no recent update (so bar falls when silent)
                double elapsed = (DateTime.Now - entry.LastUpdate).TotalMilliseconds;
                if (elapsed > 300)
                {
                    // Exponential decay
                    float decay = (float)Math.Pow(0.85, elapsed / 100);
                    entry.Peak *= decay;
                    entry.LastUpdate = DateTime.Now;
                    if (entry.Peak < 0.01f) entry.Peak = 0;
                }
                return entry.Peak;
            }
        }
        return 0;
    }

    public void StopAll()
    {
        foreach (var kv in _monitors)
        {
            try { kv.Value.Capture?.StopRecording(); } catch { }
            try { (kv.Value.Capture as IDisposable)?.Dispose(); } catch { }
        }
        _monitors.Clear();
    }

    public void Dispose() => StopAll();
}
