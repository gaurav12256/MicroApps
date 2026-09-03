using NAudio.Wave;
using System.IO;

namespace SoundRecorder.Services;

public class LoopbackRecorder : IDisposable
{
    private WasapiLoopbackCapture? _capture;
    private WaveFileWriter? _writer;
    private string? _tempFilePath;

    public bool IsRecording { get; private set; }
    public WaveFormat? CurrentFormat => _capture?.WaveFormat;

    public string? StartRecording()
    {
        if (IsRecording) return _tempFilePath;

        try
        {
            _capture = new WasapiLoopbackCapture();

            // Create temp file
            string tempDir = Path.Combine(Path.GetTempPath(), "SoundRecorder");
            Directory.CreateDirectory(tempDir);
            _tempFilePath = Path.Combine(tempDir, $"temp_{DateTime.Now:yyyyMMdd_HHmmss_fff}.wav");

            _writer = new WaveFileWriter(_tempFilePath, _capture.WaveFormat);

            _capture.DataAvailable += OnDataAvailable;
            _capture.RecordingStopped += OnRecordingStopped;

            _capture.StartRecording();
            IsRecording = true;
            return _tempFilePath;
        }
        catch (Exception ex)
        {
            Cleanup();
            throw new InvalidOperationException($"Failed to start recording: {ex.Message}", ex);
        }
    }

    public string? StopRecording()
    {
        if (!IsRecording) return _tempFilePath;

        try
        {
            _capture?.StopRecording();
            // Give it a moment to flush RecordingStopped
            // WaveFileWriter will be disposed in OnRecordingStopped, but ensure
            Thread.Sleep(100);
        }
        catch { }

        IsRecording = false;
        // Ensure writer is closed
        try { _writer?.Dispose(); } catch { }
        _writer = null;

        try { _capture?.Dispose(); } catch { }
        _capture = null;

        return _tempFilePath;
    }

    private void OnDataAvailable(object? sender, WaveInEventArgs e)
    {
        if (_writer != null && IsRecording)
        {
            try
            {
                _writer.Write(e.Buffer, 0, e.BytesRecorded);
                _writer.Flush();
            }
            catch { }
        }
    }

    private void OnRecordingStopped(object? sender, StoppedEventArgs e)
    {
        // Ensure writer flushed
        try { _writer?.Flush(); } catch { }
        if (e.Exception != null)
        {
            // Could log
        }
    }

    private void Cleanup()
    {
        try { _writer?.Dispose(); } catch { }
        _writer = null;
        try { _capture?.Dispose(); } catch { }
        _capture = null;
        IsRecording = false;
    }

    public void Dispose()
    {
        if (IsRecording)
            StopRecording();
        Cleanup();
        // Clean temp file if not moved
        // Caller handles moving/deleting temp file
    }
}
