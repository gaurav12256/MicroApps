using NAudio.Wave;
using NAudio.CoreAudioApi;
using NAudio.Wave.SampleProviders;
using System.IO;

namespace SoundRecorder.Services;

public class MultiInputRecorder : IDisposable
{
    private class CaptureEntry
    {
        public IWaveIn? Capture { get; set; }
        public WaveFileWriter? Writer { get; set; }
        public string TempFile { get; set; } = "";
        public AudioDeviceInfo Device { get; set; } = null!;
        public WaveFormat Format { get; set; } = null!;
    }

    private readonly List<CaptureEntry> _entries = new();
    public bool IsRecording { get; private set; }
    private DateTime _startTime;
    public IReadOnlyList<AudioDeviceInfo> ActiveDevices => _entries.Select(e => e.Device).ToList();

    public void StartRecording(List<AudioDeviceInfo> devices)
    {
        if (IsRecording) throw new InvalidOperationException("Already recording");
        if (devices == null || devices.Count == 0) throw new ArgumentException("Select at least one input");

        string tempDir = Path.Combine(Path.GetTempPath(), "Lodacity");
        Directory.CreateDirectory(tempDir);

        _entries.Clear();

        var started = new List<CaptureEntry>();
        try
        {
            _startTime = DateTime.Now;
            foreach (var dev in devices)
            {
                string tempFile = Path.Combine(tempDir, $"lodacity_{Guid.NewGuid():N}_{DateTime.Now:yyyyMMdd_HHmmss}.wav");
                IWaveIn capture;
                WaveFormat fmt;

                if (dev.IsLoopback)
                {
                    var mm = dev.Device;
                    WasapiLoopbackCapture loop = mm != null ? new WasapiLoopbackCapture(mm) : new WasapiLoopbackCapture();
                    fmt = loop.WaveFormat;
                    loop.DataAvailable += (s, e) =>
                    {
                        var entry = started.FirstOrDefault(x => x.Capture == loop) ?? _entries.FirstOrDefault(x => x.Capture == loop);
                        try { entry?.Writer?.Write(e.Buffer, 0, e.BytesRecorded); entry?.Writer?.Flush(); } catch { }
                    };
                    loop.RecordingStopped += (s, e) => { try { /* flush */ } catch { } };
                    capture = loop;
                }
                else
                {
                    var mm = dev.Device;
                    WasapiCapture cap = mm != null ? new WasapiCapture(mm) : new WasapiCapture();
                    fmt = cap.WaveFormat;
                    cap.DataAvailable += (s, e) =>
                    {
                        var entry = started.FirstOrDefault(x => x.Capture == cap) ?? _entries.FirstOrDefault(x => x.Capture == cap);
                        try { entry?.Writer?.Write(e.Buffer, 0, e.BytesRecorded); entry?.Writer?.Flush(); } catch { }
                    };
                    cap.RecordingStopped += (s, e) => { };
                    capture = cap;
                }

                var writer = new WaveFileWriter(tempFile, fmt);
                var entry = new CaptureEntry { Capture = capture, Writer = writer, TempFile = tempFile, Device = dev, Format = fmt };
                started.Add(entry);
                // add to _entries before start so DataAvailable can find
                _entries.Add(entry);
                capture.StartRecording();
            }

            IsRecording = true;
        }
        catch (Exception)
        {
            // cleanup partial
            foreach (var e in started)
            {
                try { e.Capture?.StopRecording(); } catch { }
                try { e.Writer?.Dispose(); } catch { }
                try { e.Capture?.Dispose(); } catch { }
                try { if (File.Exists(e.TempFile)) File.Delete(e.TempFile); } catch { }
            }
            _entries.Clear();
            IsRecording = false;
            throw;
        }
    }

    /// <summary>
    /// Stops all captures and returns final file path.
    /// If one source, returns its temp file directly.
    /// If multiple, mixes them into one file and returns mixed path.
    /// Caller is responsible for moving/deleting final file.
    /// </summary>
    public string? StopRecording()
    {
        if (!IsRecording && _entries.Count == 0) return null;

        // Stop captures first
        foreach (var e in _entries)
        {
            try { e.Capture?.StopRecording(); } catch { }
        }
        Thread.Sleep(200); // allow flush

        foreach (var e in _entries)
        {
            try { e.Writer?.Dispose(); } catch { }
            e.Writer = null;
            try { (e.Capture as IDisposable)?.Dispose(); } catch { }
        }

        // Pad silent loopback files that captured nothing (header only) with silence for the recorded duration
        TimeSpan duration = DateTime.Now - _startTime;
        if (duration.TotalSeconds < 0.5) duration = TimeSpan.FromSeconds(0.5);
        if (duration.TotalSeconds > 3600) duration = TimeSpan.FromSeconds(3600);
        foreach (var e in _entries)
        {
            try
            {
                if (!File.Exists(e.TempFile)) continue;
                var info = new FileInfo(e.TempFile);
                // WAV header is 44 bytes; if file < 1KB, it has almost no data
                if (info.Length < 1000)
                {
                    // Rewrite file with silence for the duration
                    PadWithSilence(e.TempFile, e.Format, duration);
                }
            }
            catch { }
        }

        IsRecording = false;

        // Collect temp files that exist and have content (at least header + some data)
        var validFiles = _entries.Where(e => File.Exists(e.TempFile)).Select(e => e.TempFile).ToList();

        if (validFiles.Count == 0)
        {
            _entries.Clear();
            return null;
        }

        if (validFiles.Count == 1)
        {
            string single = validFiles[0];
            _entries.Clear();
            return single;
        }

        // Multiple -> mix
        string mixedPath = Path.Combine(Path.GetTempPath(), "Lodacity", $"mixed_{DateTime.Now:yyyyMMdd_HHmmss}_{Guid.NewGuid():N}.wav");
        try
        {
            MixFiles(validFiles, mixedPath);
            // delete source temps after successful mix
            foreach (var f in validFiles) try { File.Delete(f); } catch { }
            _entries.Clear();
            return mixedPath;
        }
        catch (Exception ex)
        {
            // fallback: return first file if mix fails
            // cleanup mixed partial
            try { if (File.Exists(mixedPath)) File.Delete(mixedPath); } catch { }
            _entries.Clear();
            // throw to caller? return first valid
            throw new InvalidOperationException($"Mixing failed: {ex.Message}", ex);
        }
    }

    private static void PadWithSilence(string path, WaveFormat fmt, TimeSpan duration)
    {
        try
        {
            // Backup old small file
            try { File.Delete(path); } catch { }
            using var writer = new WaveFileWriter(path, fmt);
            long totalBytes = (long)(fmt.AverageBytesPerSecond * duration.TotalSeconds);
            // Align to block align
            totalBytes = totalBytes - (totalBytes % fmt.BlockAlign);
            if (totalBytes <= 0) totalBytes = fmt.AverageBytesPerSecond; // at least 1 sec
            byte[] silence = new byte[Math.Min(4096, totalBytes)];
            // silence is already zeros
            long written = 0;
            while (written < totalBytes)
            {
                int toWrite = (int)Math.Min(silence.Length, totalBytes - written);
                writer.Write(silence, 0, toWrite);
                written += toWrite;
            }
        }
        catch { }
    }

    private static void MixFiles(List<string> sources, string destination)
    {
        // Target: high quality 48kHz stereo float
        var targetFormat = WaveFormat.CreateIeeeFloatWaveFormat(48000, 2);

        var readers = new List<AudioFileReader>();
        var converted = new List<ISampleProvider>();

        try
        {
            foreach (var f in sources)
            {
                var reader = new AudioFileReader(f); // handles wav float/pcm
                readers.Add(reader);
                ISampleProvider prov = reader;

                // Convert channels if needed
                if (prov.WaveFormat.Channels == 1 && targetFormat.Channels == 2)
                    prov = new MonoToStereoSampleProvider(prov);
                else if (prov.WaveFormat.Channels != targetFormat.Channels)
                {
                    // Use resampler which can also handle channel conversion via MediaFoundation? Simpler: force via Wdl or keep as is and let mixer handle? Mixer requires same channels, so we need convert.
                    // For stereo -> mono -> then mono->stereo fallback: average to mono then expand
                    if (prov.WaveFormat.Channels == 2 && targetFormat.Channels == 2)
                    {
                        // already okay
                    }
                    else
                    {
                        // generic: use SampleProvider conversion via MediaFoundationResampler via WaveFormatConversionStream?
                        // Simplest: create a WaveFormatConversion via MediaFoundationResampler
                        // We'll skip complex and just use Wdl for rate plus manual channel handling via panning? For now throw if unsupported
                        // Try to handle via Wdl + manual?
                    }
                }

                // Resample if needed
                if (prov.WaveFormat.SampleRate != targetFormat.SampleRate)
                    prov = new WdlResamplingSampleProvider(prov, targetFormat.SampleRate);

                converted.Add(prov);
            }

            var mixer = new MixingSampleProvider(targetFormat);
            mixer.ReadFully = false;
            foreach (var c in converted) mixer.AddMixerInput(c);

            // Write mixed
            Directory.CreateDirectory(Path.GetDirectoryName(destination)!);
            using (var writer = new WaveFileWriter(destination, targetFormat))
            {
                var buffer = new float[targetFormat.SampleRate * targetFormat.Channels]; // 1 sec buffer
                int read;
                while ((read = mixer.Read(buffer, 0, buffer.Length)) > 0)
                {
                    writer.WriteSamples(buffer, 0, read);
                }
            }
        }
        finally
        {
            foreach (var r in readers) try { r.Dispose(); } catch { }
        }

        // If mixed file is very small (header only) treat as silent but still return
    }

    /// <summary>
    /// Abort recording — stops and deletes all temp files without saving/mixing.
    /// </summary>
    public void AbortRecording()
    {
        if (!IsRecording && _entries.Count == 0) return;

        foreach (var e in _entries)
        {
            try { e.Capture?.StopRecording(); } catch { }
        }
        Thread.Sleep(100);
        foreach (var e in _entries)
        {
            try { e.Writer?.Dispose(); } catch { }
            e.Writer = null;
            try { (e.Capture as IDisposable)?.Dispose(); } catch { }
            try { if (File.Exists(e.TempFile)) File.Delete(e.TempFile); } catch { }
        }
        _entries.Clear();
        IsRecording = false;
    }

    public void Dispose()
    {
        if (IsRecording)
        {
            try { StopRecording(); } catch { }
        }
        foreach (var e in _entries)
        {
            try { e.Writer?.Dispose(); } catch { }
            try { (e.Capture as IDisposable)?.Dispose(); } catch { }
            try { if (File.Exists(e.TempFile)) File.Delete(e.TempFile); } catch { }
        }
        _entries.Clear();
    }
}
