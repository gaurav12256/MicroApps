using Microsoft.Win32;
using SoundRecorder.Services;
using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using WF = System.Windows.Forms;

namespace SoundRecorder;

public partial class MainWindow : Window
{
    private readonly MultiInputRecorder _recorder = new();
    private GlobalHotkey? _hotkey;
    private AppSettings _settings;
    private readonly DispatcherTimer _timer = new();
    private DateTime _recordStartTime;
    private bool _isRecording;
    private bool _isCapturingShortcut;
    private string _pendingHotkey = "";
    private WF.NotifyIcon? _trayIcon;
    private bool _isExitRequested = false;
    private bool _isTrayBalloonShown = false;

    private List<AudioDeviceInfo> _availableDevices = new();
    private readonly Dictionary<string, System.Windows.Controls.CheckBox> _deviceCheckBoxes = new();
    private readonly Dictionary<string, Border> _levelFills = new();
    private readonly DispatcherTimer _levelTimer = new();
    private bool _levelTimerStarted = false;
    private bool _suppressAutoStart = false;
    private readonly MicLevelMonitor _micMonitor = new();

    // History playback
    private NAudio.Wave.WaveOutEvent? _player;
    private NAudio.Wave.AudioFileReader? _audioReader;
    private string? _nowPlayingPath;
    private readonly Dictionary<string, System.Windows.Controls.Button> _historyPlayButtons = new();

    public MainWindow()
    {
        InitializeComponent();
        _settings = AppSettings.Load();
        _settings.EnsureOutputFolderExists();

        Loaded += MainWindow_Loaded;
        Closing += MainWindow_Closing;
        StateChanged += MainWindow_StateChanged;

        _timer.Interval = TimeSpan.FromMilliseconds(200);
        _timer.Tick += Timer_Tick;

        _levelTimer.Interval = TimeSpan.FromMilliseconds(90);
        _levelTimer.Tick += LevelTimer_Tick;

        UpdateFolderUI();
        UpdateShortcutUI();

        PreviewKeyDown += MainWindow_PreviewKeyDown;
    }

    private void MainWindow_Loaded(object sender, RoutedEventArgs e)
    {
        InitializeTray();
        LoadDevices();

        _hotkey = new GlobalHotkey(this);
        _hotkey.Initialize();
        _hotkey.HotkeyPressed += (s, ev) => Dispatcher.Invoke(ToggleRecording);

        Dispatcher.BeginInvoke(new Action(() =>
        {
            RegisterHotkey(_settings.HotkeyString);
            UpdateTrayText();
            InitMoreSettings();
            RefreshHistory();
        }), DispatcherPriority.Loaded);
    }

    private void InitMoreSettings()
    {
        try
        {
            _suppressAutoStart = true;
            AutoStartToggle.IsChecked = AutoStartService.IsEnabled();
        }
        catch { }
        finally { _suppressAutoStart = false; }
    }

    // ===== Devices =====
    private void LoadDevices()
    {
        // Dispose old
        try { _micMonitor.StopAll(); } catch { }
        try { AudioDeviceService.DisposeDevices(_availableDevices); } catch { }
        _availableDevices = AudioDeviceService.GetAvailableDevices();
        _deviceCheckBoxes.Clear();
        _levelFills.Clear();
        InputsPanel.Children.Clear();

        if (_availableDevices.Count == 0)
        {
            NoInputsText.Visibility = Visibility.Visible;
            InputsWarning.Visibility = Visibility.Visible;
            return;
        }
        NoInputsText.Visibility = Visibility.Collapsed;

        // Restore selection from settings; if empty, default to first loopback
        var selectedIds = _settings.SelectedInputIds ?? new List<string>();
        bool hasValidSelection = selectedIds.Any(id => _availableDevices.Any(d => d.Id == id));
        if (!hasValidSelection)
        {
            var defaultLoopback = _availableDevices.FirstOrDefault(d => d.IsLoopback);
            if (defaultLoopback != null)
            {
                selectedIds = new List<string> { defaultLoopback.Id };
                _settings.SelectedInputIds = selectedIds;
                _settings.Save();
            }
            else if (_availableDevices.Count > 0)
            {
                selectedIds = new List<string> { _availableDevices[0].Id };
                _settings.SelectedInputIds = selectedIds;
                _settings.Save();
            }
        }

        foreach (var dev in _availableDevices)
        {
            bool isSelected = selectedIds.Contains(dev.Id);
            var row = CreateDeviceRow(dev, isSelected);
            InputsPanel.Children.Add(row);
        }

        UpdateInputsWarning();
        UpdateFormatText();
        // Start live mic monitoring (captures peak from actual mic stream, not MasterPeakValue which is often 0)
        try { _micMonitor.StartMonitoring(_availableDevices); } catch { }
        StartLevelMeter();
    }

    private void StartLevelMeter()
    {
        if (_levelTimerStarted) return;
        // _levelFills already populated by CreateDeviceRow
        try { _levelTimer.Start(); _levelTimerStarted = true; } catch { }
    }

    private void StopLevelMeter()
    {
        try { _levelTimer.Stop(); _levelTimerStarted = false; } catch { }
    }

    private void LevelTimer_Tick(object? sender, EventArgs e)
    {
        if (_isRecording) return; // during recording, actual captures are busy
        foreach (var dev in _availableDevices.Where(d => !d.IsLoopback))
        {
            try
            {
                if (!_levelFills.TryGetValue(dev.Id, out var fill)) continue;
                float peak = 0;
                try { peak = _micMonitor.GetPeak(dev.Id); } catch { peak = 0; }
                // Fallback to MasterPeakValue if monitor gives 0 (rare)
                if (peak < 0.005f)
                {
                    try { float m = dev.Device?.AudioMeterInformation?.MasterPeakValue ?? 0; if (m > peak) peak = m; } catch { }
                }
                double width = Math.Min(72, Math.Max(0, peak * 72 * 1.3)); // a bit more sensitive for quiet mics
                fill.Width = width;
                fill.Background = peak > 0.6
                    ? new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444"))
                    : peak > 0.25
                        ? new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#F59E0B"))
                        : new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#10B981"));
            }
            catch { }
        }
    }

    private void OnInnerScrollPreviewMouseWheel(object sender, MouseWheelEventArgs e)
    {
        if (sender is ScrollViewer scroller)
        {
            bool atTop = scroller.VerticalOffset <= 0.5;
            bool atBottom = scroller.VerticalOffset >= scroller.ScrollableHeight - 0.5;
            bool noScroll = scroller.ScrollableHeight <= 0.5;
            bool scrollingUp = e.Delta > 0;
            bool scrollingDown = e.Delta < 0;
            if (noScroll || (scrollingUp && atTop) || (scrollingDown && atBottom))
            {
                e.Handled = true;
                var args = new MouseWheelEventArgs(e.MouseDevice, e.Timestamp, e.Delta);
                args.RoutedEvent = UIElement.MouseWheelEvent;
                args.Source = sender;
                MainScroller.RaiseEvent(args);
            }
        }
    }

    // ===== More / Auto-start (hidden to avoid clutter) =====
    private void MoreButton_Click(object sender, RoutedEventArgs e)
    {
        bool show = MorePanel.Visibility != Visibility.Visible;
        MorePanel.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
        MoreButton.Content = show ? "⚙ More settings ▴" : "⚙ More settings ▾";
    }

    private void AutoStartToggle_Changed(object sender, RoutedEventArgs e)
    {
        if (_suppressAutoStart) return;
        bool enable = AutoStartToggle.IsChecked == true;
        try
        {
            AutoStartService.SetEnabled(enable);
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, $"Could not change auto-start:\n{ex.Message}", "Auto-start", MessageBoxButton.OK, MessageBoxImage.Warning);
            try { _suppressAutoStart = true; AutoStartToggle.IsChecked = AutoStartService.IsEnabled(); } catch { }
            finally { _suppressAutoStart = false; }
        }
    }

    // ===== History + Playback =====
    private void RefreshHistoryButton_Click(object sender, RoutedEventArgs e) => RefreshHistory();

    private void RefreshHistory()
    {
        try
        {
            HistoryPanel.Children.Clear();
            _historyPlayButtons.Clear();
            StopPlayback();
            string dir = _settings.OutputFolder;
            if (!Directory.Exists(dir))
            {
                HistoryEmptyText.Visibility = Visibility.Visible;
                HistoryEmptyText.Text = "No recordings yet — your saves will appear here.";
                return;
            }
            var files = Directory.GetFiles(dir, "*.wav")
                                 .Select(p => new FileInfo(p))
                                 .OrderByDescending(f => f.CreationTime)
                                 .Take(50)
                                 .ToList();
            if (files.Count == 0)
            {
                HistoryEmptyText.Visibility = Visibility.Visible;
                HistoryEmptyText.Text = "No recordings yet — your saves will appear here.";
                return;
            }
            HistoryEmptyText.Visibility = Visibility.Collapsed;
            foreach (var f in files)
            {
                var row = CreateHistoryRow(f);
                HistoryPanel.Children.Add(row);
            }
        }
        catch (Exception ex)
        {
            HistoryEmptyText.Visibility = Visibility.Visible;
            HistoryEmptyText.Text = $"Could not load history: {ex.Message}";
        }
    }

    private Border CreateHistoryRow(FileInfo file)
    {
        string path = file.FullName;
        string name = file.Name;
        string date = file.CreationTime.ToString("yyyy-MM-dd HH:mm");
        string size = file.Length < 1024*1024 ? $"{file.Length/1024} KB" : $"{file.Length/(1024.0*1024):F1} MB";
        string duration = "";
        try
        {
            using var r = new NAudio.Wave.WaveFileReader(path);
            duration = $"{r.TotalTime:mm\\:ss}";
            if (r.TotalTime.TotalHours >= 1) duration = $"{(int)r.TotalTime.TotalHours}:{r.TotalTime:mm\\:ss}";
        }
        catch { duration = ""; }

        var border = new Border
        {
            Background = new SolidColorBrush(Colors.White),
            CornerRadius = new CornerRadius(8),
            BorderBrush = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#E5E7EB")),
            BorderThickness = new Thickness(1),
            Padding = new Thickness(8),
            Margin = new Thickness(0, 0, 0, 6)
        };
        var grid = new Grid();
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Auto) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Auto) });

        var playBtn = new System.Windows.Controls.Button
        {
            Content = "▶",
            Width = 32,
            Height = 32,
            FontSize = 11,
            FontWeight = FontWeights.Bold,
            Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827")),
            Foreground = new SolidColorBrush(Colors.White),
            BorderThickness = new Thickness(0),
            Cursor = System.Windows.Input.Cursors.Hand,
            Tag = path,
            ToolTip = "Play"
        };
        playBtn.Click += HistoryPlay_Click;
        Grid.SetColumn(playBtn, 0);
        grid.Children.Add(playBtn);
        _historyPlayButtons[path] = playBtn;

        var stack = new StackPanel { VerticalAlignment = System.Windows.VerticalAlignment.Center, Margin = new Thickness(10, 0, 8, 0) };
        var nameText = new TextBlock { Text = name, FontSize = 11, FontWeight = FontWeights.Medium, Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827")), TextTrimming = TextTrimming.CharacterEllipsis };
        ToolTipService.SetToolTip(nameText, path);
        var meta = new TextBlock { Text = $"{date} • {size}" + (string.IsNullOrEmpty(duration) ? "" : $" • {duration}"), FontSize = 10, Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#6B7280")), Margin = new Thickness(0, 2, 0, 0) };
        stack.Children.Add(nameText);
        stack.Children.Add(meta);
        Grid.SetColumn(stack, 1);
        grid.Children.Add(stack);

        var actions = new StackPanel { Orientation = System.Windows.Controls.Orientation.Horizontal, VerticalAlignment = System.Windows.VerticalAlignment.Center };
        var openBtn = new System.Windows.Controls.Button { Content = "Open", Padding = new Thickness(8, 4, 8, 4), FontSize = 10, Background = new SolidColorBrush(Colors.White), Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#374151")), BorderBrush = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#E5E7EB")), BorderThickness = new Thickness(1), Cursor = System.Windows.Input.Cursors.Hand, Margin = new Thickness(0, 0, 4, 0), Tag = path };
        openBtn.Click += (s, e) => { try { Process.Start("explorer.exe", $"/select,\"{path}\""); } catch { } };
        var delBtn = new System.Windows.Controls.Button { Content = "✕", Width = 26, Height = 26, FontSize = 10, Background = new SolidColorBrush(Colors.White), Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#9CA3AF")), BorderThickness = new Thickness(0), Cursor = System.Windows.Input.Cursors.Hand, ToolTip = "Delete", Tag = path };
        delBtn.Click += HistoryDelete_Click;
        actions.Children.Add(openBtn);
        actions.Children.Add(delBtn);
        Grid.SetColumn(actions, 2);
        grid.Children.Add(actions);

        border.Child = grid;
        return border;
    }

    private void HistoryPlay_Click(object sender, RoutedEventArgs e)
    {
        if (sender is System.Windows.Controls.Button btn && btn.Tag is string path)
        {
            if (_nowPlayingPath == path && _player != null)
            {
                StopPlayback();
                return;
            }
            PlayHistoryFile(path);
        }
    }

    private void HistoryDelete_Click(object sender, RoutedEventArgs e)
    {
        if (sender is System.Windows.Controls.Button btn && btn.Tag is string path)
        {
            try
            {
                if (_nowPlayingPath == path) StopPlayback();
                if (File.Exists(path))
                {
                    var res = System.Windows.MessageBox.Show(this, $"Delete {System.IO.Path.GetFileName(path)}?", "Delete", MessageBoxButton.YesNo, MessageBoxImage.Question);
                    if (res == MessageBoxResult.Yes)
                    {
                        File.Delete(path);
                        RefreshHistory();
                    }
                }
            }
            catch (Exception ex) { System.Windows.MessageBox.Show(this, ex.Message, "Delete failed", MessageBoxButton.OK, MessageBoxImage.Warning); }
        }
    }

    private void PlayHistoryFile(string path)
    {
        try
        {
            StopPlayback();
            if (!File.Exists(path))
            {
                System.Windows.MessageBox.Show(this, "File not found.", "Play", MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
            var info = new FileInfo(path);
            if (info.Length < 1000)
            {
                System.Windows.MessageBox.Show(this, "This recording is empty (no audio was captured).\n\nTip: Make sure system audio was playing or select a microphone and try again.", "Play", MessageBoxButton.OK, MessageBoxImage.Information);
                return;
            }
            // Check duration
            try
            {
                using var test = new NAudio.Wave.WaveFileReader(path);
                if (test.TotalTime.TotalSeconds < 0.2)
                {
                    System.Windows.MessageBox.Show(this, "This recording is silent (0 sec).\n\nTry recording while audio is playing, or select Headset / Built-in mic.", "Play", MessageBoxButton.OK, MessageBoxImage.Information);
                    return;
                }
            }
            catch { }

            _audioReader = new NAudio.Wave.AudioFileReader(path);
            _player = new NAudio.Wave.WaveOutEvent();
            _player.PlaybackStopped += (s, e) => Dispatcher.Invoke(() =>
            {
                StopPlayback();
                NowPlayingText.Visibility = Visibility.Collapsed;
            });
            _player.Init(_audioReader);
            _player.Play();
            _nowPlayingPath = path;
            NowPlayingText.Text = $"▶ Playing: {System.IO.Path.GetFileName(path)} — click ■ to stop";
            NowPlayingText.Visibility = Visibility.Visible;
            // Update play buttons
            foreach (var kv in _historyPlayButtons)
            {
                kv.Value.Content = kv.Key == path ? "■" : "▶";
                kv.Value.Background = kv.Key == path ? new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444")) : new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827"));
                kv.Value.ToolTip = kv.Key == path ? "Stop" : "Play";
            }
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, $"Could not play:\n{ex.Message}", "Play", MessageBoxButton.OK, MessageBoxImage.Warning);
            StopPlayback();
        }
    }

    private void StopPlayback()
    {
        try { _player?.Stop(); } catch { }
        try { _player?.Dispose(); } catch { }
        _player = null;
        try { _audioReader?.Dispose(); } catch { }
        _audioReader = null;
        _nowPlayingPath = null;
        foreach (var kv in _historyPlayButtons)
        {
            kv.Value.Content = "▶";
            kv.Value.Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827"));
        }
        if (NowPlayingText != null) NowPlayingText.Visibility = Visibility.Collapsed;
    }

    // ===== Abort =====
    private void AbortButton_Click(object sender, RoutedEventArgs e)
    {
        var res = System.Windows.MessageBox.Show(this, "Abort this recording? The file will be discarded.", "Abort", MessageBoxButton.YesNo, MessageBoxImage.Question);
        if (res != MessageBoxResult.Yes) return;
        try
        {
            _timer.Stop();
            _recorder.AbortRecording();
        }
        catch { }
        _isRecording = false;
        StopPlayback();
        ResetUI();
        foreach (var cb in _deviceCheckBoxes.Values) cb.IsEnabled = true;
        RefreshInputsButton.IsEnabled = true;
        AbortButton.Visibility = Visibility.Collapsed;
        LastSavedText.Text = "Aborted — recording discarded";
        ToolTipService.SetToolTip(LastSavedText, "Aborted");
        UpdateTrayText();
        try { _micMonitor.StartMonitoring(_availableDevices); _levelTimer.Start(); _levelTimerStarted = true; } catch { }
    }

    private Border CreateDeviceRow(AudioDeviceInfo dev, bool isSelected)
    {
        var border = new Border
        {
            Background = isSelected ? new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EFF6FF")) : new SolidColorBrush(Colors.White),
            CornerRadius = new CornerRadius(10),
            BorderBrush = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(isSelected ? "#BFDBFE" : "#E5E7EB")),
            BorderThickness = new Thickness(1),
            Padding = new Thickness(10, 9, 10, 9),
            Margin = new Thickness(0, 0, 0, 8),
            Cursor = System.Windows.Input.Cursors.Hand
        };

        var grid = new Grid();
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Auto) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Auto) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        var cb = new System.Windows.Controls.CheckBox
        {
            IsChecked = isSelected,
            VerticalAlignment = System.Windows.VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 10, 0),
            Tag = dev.Id
        };
        cb.Checked += DeviceCheckChanged;
        cb.Unchecked += DeviceCheckChanged;
        Grid.SetColumn(cb, 0);
        grid.Children.Add(cb);
        _deviceCheckBoxes[dev.Id] = cb;

        var iconBorder = new Border
        {
            Width = 32,
            Height = 32,
            CornerRadius = new CornerRadius(8),
            Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(dev.IsLoopback ? "#FEF2F2" : "#F0FDF4")),
            BorderBrush = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(dev.IsLoopback ? "#FECACA" : "#BBF7D0")),
            BorderThickness = new Thickness(1),
            Margin = new Thickness(0, 0, 10, 0),
            VerticalAlignment = System.Windows.VerticalAlignment.Center
        };
        var iconText = new TextBlock
        {
            Text = dev.Icon,
            FontSize = 14,
            HorizontalAlignment = System.Windows.HorizontalAlignment.Center,
            VerticalAlignment = System.Windows.VerticalAlignment.Center
        };
        iconBorder.Child = iconText;
        Grid.SetColumn(iconBorder, 1);
        grid.Children.Add(iconBorder);

        var stack = new StackPanel { VerticalAlignment = System.Windows.VerticalAlignment.Center };
        var nameText = new TextBlock
        {
            Text = dev.Name,
            FontSize = 12,
            FontWeight = FontWeights.Medium,
            Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827")),
            TextTrimming = TextTrimming.CharacterEllipsis
        };
        ToolTipService.SetToolTip(nameText, dev.FullName);
        string hint = string.IsNullOrWhiteSpace(dev.Hint) ? dev.TypeLabel : dev.Hint;
        var sub = dev.IsLoopback
            ? $"{hint} • {(dev.FormatInfo != null ? $"{dev.FormatInfo.SampleRate/1000}kHz {dev.FormatInfo.Channels}ch" : "Ready")}"
            : $"{hint} • {(dev.FormatInfo != null ? $"{dev.FormatInfo.SampleRate/1000}kHz {dev.FormatInfo.Channels}ch" : "Ready")}";
        var subText = new TextBlock
        {
            Text = sub,
            FontSize = 10,
            Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#6B7280")),
            Margin = new Thickness(0, 2, 0, 0),
            TextWrapping = TextWrapping.Wrap
        };
        ToolTipService.SetToolTip(subText, sub + "\n" + dev.FullName);
        stack.Children.Add(nameText);
        stack.Children.Add(subText);
        Grid.SetColumn(stack, 2);
        grid.Children.Add(stack);

        // Live level meter for microphones — helps identify earphone vs built-in
        if (!dev.IsLoopback)
        {
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(72, GridUnitType.Pixel) });
            var meterPanel = new StackPanel { VerticalAlignment = System.Windows.VerticalAlignment.Center, Margin = new Thickness(10, 0, 0, 0) };
            var meterBg = new Border
            {
                Height = 6,
                Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#E5E7EB")),
                CornerRadius = new CornerRadius(3),
                ClipToBounds = true
            };
            var meterFill = new Border
            {
                Height = 6,
                Width = 0,
                HorizontalAlignment = System.Windows.HorizontalAlignment.Left,
                Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#10B981")),
                CornerRadius = new CornerRadius(3)
            };
            meterBg.Child = meterFill;
            var meterLabel = new TextBlock
            {
                Text = "talk to test ▸",
                FontSize = 8,
                Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#9CA3AF")),
                Margin = new Thickness(0, 3, 0, 0),
                HorizontalAlignment = System.Windows.HorizontalAlignment.Center
            };
            meterPanel.Children.Add(meterBg);
            meterPanel.Children.Add(meterLabel);
            Grid.SetColumn(meterPanel, 3);
            grid.Children.Add(meterPanel);
            _levelFills[dev.Id] = meterFill;
            ToolTipService.SetToolTip(meterPanel, "Speak or tap your mic — the green bar shows live volume. The earphone mic moves when you tap the earphone, the array moves when you talk near the laptop.");
        }
        else
        {
            // For system audio, show small note that it works for both outputs
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Auto) });
            var sysHint = new Border
            {
                Background = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#F3F4F6")),
                CornerRadius = new CornerRadius(6),
                Padding = new Thickness(7, 4, 7, 4),
                VerticalAlignment = System.Windows.VerticalAlignment.Center,
                Margin = new Thickness(10, 0, 0, 0)
            };
            var sysText = new TextBlock
            {
                Text = "Speakers or Headphones ✓",
                FontSize = 9,
                FontWeight = FontWeights.Medium,
                Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#6B7280"))
            };
            sysHint.Child = sysText;
            ToolTipService.SetToolTip(sysHint, "Works with both — captures whatever you hear, whether it plays on speakers or headphones. Auto-switches to the active output.");
            Grid.SetColumn(sysHint, 3);
            grid.Children.Add(sysHint);
        }

        border.Child = grid;
        ToolTipService.SetToolTip(border, dev.FullName + "\n" + (dev.Hint ?? ""));
        // Click on row toggles checkbox (if not directly on checkbox)
        border.MouseLeftButtonUp += (s, e) =>
        {
            if (e.OriginalSource is System.Windows.Controls.CheckBox) return;
            // ignore clicks on meter
            if (e.OriginalSource is Border || e.OriginalSource is TextBlock) { /* allow */ }
            cb.IsChecked = !cb.IsChecked;
        };

        return border;
    }

    private void DeviceCheckChanged(object sender, RoutedEventArgs e)
    {
        if (sender is System.Windows.Controls.CheckBox cb && cb.Tag is string id)
        {
            // Update visual border
            var border = FindParentBorder(cb);
            if (border != null)
            {
                bool sel = cb.IsChecked == true;
                border.Background = sel ? new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EFF6FF")) : new SolidColorBrush(Colors.White);
                border.BorderBrush = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(sel ? "#BFDBFE" : "#E5E7EB"));
            }

            SaveSelectedInputs();
            UpdateInputsWarning();
            UpdateFormatText();
            UpdateTrayText();
        }
    }

    private Border? FindParentBorder(DependencyObject child)
    {
        var parent = VisualTreeHelper.GetParent(child);
        while (parent != null)
        {
            if (parent is Border b && InputsPanel.Children.Contains(b)) return b;
            // walk up
            if (parent is Grid g)
            {
                var p2 = VisualTreeHelper.GetParent(g);
                if (p2 is Border bb && InputsPanel.Children.Contains(bb)) return bb;
                parent = p2;
            }
            else parent = VisualTreeHelper.GetParent(parent);
        }
        return null;
    }

    private void SaveSelectedInputs()
    {
        var ids = _deviceCheckBoxes.Where(kv => kv.Value.IsChecked == true).Select(kv => kv.Key).ToList();
        _settings.SelectedInputIds = ids;
        _settings.Save();
    }

    private void UpdateInputsWarning()
    {
        bool any = _deviceCheckBoxes.Any(kv => kv.Value.IsChecked == true);
        InputsWarning.Visibility = any ? Visibility.Collapsed : Visibility.Visible;
        RecordButton.IsEnabled = any;
        RecordButton.Opacity = any ? 1.0 : 0.5;
    }

    private void UpdateFormatText()
    {
        var selected = _deviceCheckBoxes.Where(kv => kv.Value.IsChecked == true).Select(kv => _availableDevices.FirstOrDefault(d => d.Id == kv.Key)).Where(d => d != null).ToList();
        if (selected.Count == 0) FormatText.Text = "Select an input to record";
        else if (selected.Count == 1) FormatText.Text = $"{selected[0]!.TypeLabel} • High quality • WAV";
        else FormatText.Text = $"{selected.Count} inputs • Mixed to one file • WAV";
    }

    private List<AudioDeviceInfo> GetSelectedDevices()
    {
        var ids = _deviceCheckBoxes.Where(kv => kv.Value.IsChecked == true).Select(kv => kv.Key).ToHashSet();
        return _availableDevices.Where(d => ids.Contains(d.Id)).ToList();
    }

    private void RefreshInputsButton_Click(object sender, RoutedEventArgs e)
    {
        LoadDevices();
    }

    // ===== Tray =====
    private void InitializeTray()
    {
        try
        {
            System.Drawing.Icon? appIcon = null;
            try
            {
                var uri = new Uri("pack://application:,,,/Assets/AppIcon.ico", UriKind.Absolute);
                var res = System.Windows.Application.GetResourceStream(uri);
                if (res != null)
                    appIcon = new System.Drawing.Icon(res.Stream);
            }
            catch { }
            if (appIcon == null)
            {
                try
                {
                    string icoPath = Path.Combine(AppContext.BaseDirectory, "Assets", "AppIcon.ico");
                    if (File.Exists(icoPath)) appIcon = new System.Drawing.Icon(icoPath);
                }
                catch { }
            }
            appIcon ??= System.Drawing.SystemIcons.Application;

            _trayIcon = new WF.NotifyIcon
            {
                Icon = appIcon,
                Text = $"Lodacity ({_settings?.HotkeyString ?? "Ctrl+Shift+R"}) - Click to open",
                Visible = true
            };

            var menu = new WF.ContextMenuStrip();
            menu.Items.Add("Show Lodacity", null, (s, ev) => ShowWindow());
            menu.Items.Add(new WF.ToolStripSeparator());
            var statusItem = new WF.ToolStripMenuItem("Status: Ready") { Enabled = false, Name = "status" };
            menu.Items.Add(statusItem);
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add("Exit", null, (s, ev) => ExitApp());

            _trayIcon.ContextMenuStrip = menu;
            _trayIcon.DoubleClick += (s, ev) => ShowWindow();
            _trayIcon.BalloonTipClicked += (s, ev) => ShowWindow();
        }
        catch { }
    }

    private void UpdateTrayText()
    {
        if (_trayIcon == null) return;
        try
        {
            string status = _isRecording ? $"Recording {TimerText.Text}" : "Ready";
            var sel = GetSelectedDevices();
            string inp = sel.Count == 0 ? "No input" : sel.Count == 1 ? sel[0].TypeLabel : $"{sel.Count} inputs";
            _trayIcon.Text = $"Lodacity - {status} ({inp})";
            if (_trayIcon.ContextMenuStrip != null)
            {
                foreach (WF.ToolStripItem item in _trayIcon.ContextMenuStrip.Items)
                {
                    if (item.Name == "status")
                    {
                        item.Text = _isRecording ? $"● Recording {TimerText.Text} • {inp}" : $"○ Ready • {inp}";
                        break;
                    }
                }
            }
        }
        catch { }
    }

    private void ShowWindow()
    {
        Show();
        WindowState = WindowState.Normal;
        Activate();
        Focus();
    }

    private void HideToTray()
    {
        Hide();
        if (!_isTrayBalloonShown)
        {
            try
            {
                _trayIcon?.ShowBalloonTip(2500, "Lodacity", "Still running in background.\nPress your shortcut to start/stop.\nRight-click tray icon to exit.", WF.ToolTipIcon.Info);
                _isTrayBalloonShown = true;
            }
            catch { }
        }
    }

    private void ExitApp()
    {
        _isExitRequested = true;
        try { _trayIcon?.Dispose(); } catch { }
        _trayIcon = null;
        System.Windows.Application.Current.Shutdown();
    }

    private void MainWindow_StateChanged(object? sender, EventArgs e) { }

    private void MainWindow_Closing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        if (!_isExitRequested)
        {
            e.Cancel = true;
            HideToTray();
            return;
        }
        if (_isRecording)
        {
            _timer.Stop();
            try { _recorder.StopRecording(); } catch { }
        }
        _hotkey?.Dispose();
        _recorder.Dispose();
        try { _micMonitor.Dispose(); } catch { }
        try { _levelTimer.Stop(); } catch { }
        try { StopPlayback(); } catch { }
        try { _trayIcon?.Dispose(); } catch { }
        try { AudioDeviceService.DisposeDevices(_availableDevices); } catch { }
    }

    private void Timer_Tick(object? sender, EventArgs e)
    {
        if (_isRecording)
        {
            var elapsed = DateTime.Now - _recordStartTime;
            TimerText.Text = $"{elapsed:mm\\:ss}";
            UpdateTrayText();
        }
    }

    private void RecordButton_Click(object sender, RoutedEventArgs e) => ToggleRecording();

    private void ToggleRecording()
    {
        if (_isRecording) StopRecording();
        else StartRecording();
    }

    private void StartRecording()
    {
        var selected = GetSelectedDevices();
        if (selected.Count == 0)
        {
            InputsWarning.Visibility = Visibility.Visible;
            System.Windows.MessageBox.Show(this, "Please select at least one input (System audio or Microphone).", "No input selected", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }

        try
        {
            StopPlayback();
            try { _micMonitor.StopAll(); _levelTimer.Stop(); } catch { }
            _recorder.StartRecording(selected);
            _isRecording = true;
            _recordStartTime = DateTime.Now;
            _timer.Start();

            StatusText.Text = "Recording...";
            StatusDot.Fill = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444"));
            TimerText.Text = "00:00";
            RecordLabel.Text = "STOP";
            RecordIcon.Width = 22;
            RecordIcon.Height = 22;
            RecordIcon.Fill = new SolidColorBrush(Colors.White);
            ((SolidColorBrush)RecordButton.Background).Color = (System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#111827");
            HotkeyHint.Text = $"Press {ShortcutText.Text} to stop • {selected.Count} input(s)";
            AbortButton.Visibility = Visibility.Visible;
            UpdateTrayText();
            // Disable input selection while recording
            foreach (var cb in _deviceCheckBoxes.Values) cb.IsEnabled = false;
            RefreshInputsButton.IsEnabled = false;
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, $"Could not start recording:\n{ex.Message}\n\nCheck that the selected devices are not in use by another app.", "Error", MessageBoxButton.OK, MessageBoxImage.Error);
            ResetUI();
        }
    }

    private void StopRecording()
    {
        _timer.Stop();
        string? finalTemp = null;
        try
        {
            finalTemp = _recorder.StopRecording();
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, $"Error stopping: {ex.Message}", "Error", MessageBoxButton.OK, MessageBoxImage.Warning);
        }

        _isRecording = false;
        ResetUI();
        AbortButton.Visibility = Visibility.Collapsed;
        foreach (var cb in _deviceCheckBoxes.Values) cb.IsEnabled = true;
        RefreshInputsButton.IsEnabled = true;
        // restart mic level monitoring
        try { _micMonitor.StartMonitoring(_availableDevices); _levelTimer.Start(); _levelTimerStarted = true; } catch { }

        if (!string.IsNullOrEmpty(finalTemp) && File.Exists(finalTemp))
        {
            string timestamp = DateTime.Now.ToString("yyyy-MM-dd_HH-mm-ss");
            string defaultFileName = $"Recording_{timestamp}.wav";
            string defaultDir = _settings.OutputFolder;
            try { Directory.CreateDirectory(defaultDir); } catch { }

            string finalPath = Path.Combine(defaultDir, defaultFileName);
            finalPath = GetUniquePath(finalPath);

            try
            {
                string? finalDir = Path.GetDirectoryName(finalPath);
                if (!string.IsNullOrEmpty(finalDir)) Directory.CreateDirectory(finalDir);
                File.Move(finalTemp, finalPath, overwrite: false);
                LastSavedText.Text = $"Saved: {System.IO.Path.GetFileName(finalPath)} • {finalPath}";
                ToolTipService.SetToolTip(LastSavedText, finalPath);
                UpdateTrayText();
                RefreshHistory();
            }
            catch (Exception ex)
            {
                System.Windows.MessageBox.Show(this, $"Could not save file:\n{ex.Message}\n\nTemp file kept at:\n{finalTemp}", "Error", MessageBoxButton.OK, MessageBoxImage.Error);
                LastSavedText.Text = $"Temp kept: {finalTemp}";
            }
        }
        else
        {
            LastSavedText.Text = "No file was recorded (no sound captured?)";
        }
    }

    private string GetUniquePath(string path)
    {
        string dir = Path.GetDirectoryName(path) ?? "";
        string name = Path.GetFileNameWithoutExtension(path);
        string ext = Path.GetExtension(path);
        int i = 1;
        string candidate = path;
        while (File.Exists(candidate))
        {
            candidate = Path.Combine(dir, $"{name} ({i}){ext}");
            i++;
        }
        return candidate;
    }

    private void ResetUI()
    {
        StatusText.Text = "Ready";
        StatusDot.Fill = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#9CA3AF"));
        if (!_isRecording) TimerText.Text = "00:00";
        RecordLabel.Text = "REC";
        RecordIcon.Width = 30;
        RecordIcon.Height = 30;
        ((SolidColorBrush)RecordButton.Background).Color = (System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444");
        HotkeyHint.Text = $"Press {ShortcutText.Text} to start / stop";
        UpdateTrayText();
        UpdateFormatText();
    }

    private void BrowseButton_Click(object sender, RoutedEventArgs e)
    {
        string? chosen = null;
        try
        {
            var dlg = new OpenFolderDialog { Title = "Choose save folder", InitialDirectory = _settings.OutputFolder };
            if (dlg.ShowDialog() == true) chosen = dlg.FolderName;
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, $"Could not open folder picker: {ex.Message}", "Error", MessageBoxButton.OK, MessageBoxImage.Error);
        }
        if (!string.IsNullOrEmpty(chosen))
        {
            _settings.OutputFolder = chosen;
            _settings.Save();
            UpdateFolderUI();
            RefreshHistory();
        }
    }

    private void OpenFolderButton_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            string dir = _settings.OutputFolder;
            Directory.CreateDirectory(dir);
            Process.Start("explorer.exe", $"\"{dir}\"");
        }
        catch (Exception ex)
        {
            System.Windows.MessageBox.Show(this, ex.Message, "Error", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private void UpdateFolderUI()
    {
        FolderText.Text = _settings.OutputFolder;
        ToolTipService.SetToolTip(FolderText, _settings.OutputFolder);
    }

    private void UpdateShortcutUI()
    {
        ShortcutText.Text = _settings.HotkeyString;
        HotkeyHint.Text = $"Press { _settings.HotkeyString } to start / stop";
        ShortcutStatus.Text = "Works even when window is hidden in tray";
        UpdateTrayText();
    }

    private bool RegisterHotkey(string hotkeyString)
    {
        if (_hotkey == null) return false;
        if (!GlobalHotkey.TryParseHotkey(hotkeyString, out uint mods, out uint vk, out string normalized))
        {
            ShortcutStatus.Text = "Invalid shortcut";
            ShortcutStatus.Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444"));
            return false;
        }
        bool ok = _hotkey.Register(mods, vk, normalized);
        if (!ok) { _hotkey.Unregister(); ok = _hotkey.Register(mods, vk, normalized); }
        if (ok)
        {
            ShortcutStatus.Text = "Works even when window is hidden in tray";
            ShortcutStatus.Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#9CA3AF"));
            ShortcutText.Text = normalized;
            HotkeyHint.Text = _isRecording ? $"Press {normalized} to stop" : $"Press {normalized} to start / stop";
            UpdateTrayText();
            return true;
        }
        else
        {
            ShortcutStatus.Text = "Failed to register - try another combo (maybe in use)";
            ShortcutStatus.Foreground = new SolidColorBrush((System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString("#EF4444"));
            return false;
        }
    }

    private void ChangeShortcutButton_Click(object sender, RoutedEventArgs e)
    {
        _isCapturingShortcut = true;
        _pendingHotkey = _settings.HotkeyString;
        CaptureText.Text = _settings.HotkeyString;
        CaptureOverlay.Visibility = Visibility.Visible;
        CaptureOverlay.Focus();
        this.Focus();
    }

    private void CancelCapture_Click(object sender, RoutedEventArgs e)
    {
        _isCapturingShortcut = false;
        CaptureOverlay.Visibility = Visibility.Collapsed;
    }

    private void SaveCapture_Click(object sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_pendingHotkey))
        {
            ShortcutStatus.Text = "Press a key combo first";
            return;
        }
        if (!GlobalHotkey.TryParseHotkey(_pendingHotkey, out _, out _, out _))
        {
            System.Windows.MessageBox.Show(this, "Invalid shortcut. Use like Ctrl+Shift+R or F8 with at least one modifier except F-keys can be alone.", "Invalid", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        bool ok = RegisterHotkey(_pendingHotkey);
        if (ok)
        {
            _settings.HotkeyString = _hotkey!.CurrentHotkeyString;
            _settings.HotkeyModifiers = (int)_hotkey.CurrentModifiers;
            _settings.HotkeyKey = (int)_hotkey.CurrentKey;
            _settings.Save();
            UpdateShortcutUI();
            CaptureOverlay.Visibility = Visibility.Collapsed;
            _isCapturingShortcut = false;
        }
    }

    private void MainWindow_PreviewKeyDown(object sender, System.Windows.Input.KeyEventArgs e)
    {
        if (!_isCapturingShortcut) return;
        if (e.Key == Key.LeftCtrl || e.Key == Key.RightCtrl || e.Key == Key.LeftAlt || e.Key == Key.RightAlt || e.Key == Key.LeftShift || e.Key == Key.RightShift || e.Key == Key.LWin || e.Key == Key.RWin)
            return;
        if (e.Key == Key.Escape)
        {
            _isCapturingShortcut = false;
            CaptureOverlay.Visibility = Visibility.Collapsed;
            e.Handled = true;
            return;
        }
        bool ctrl = Keyboard.IsKeyDown(Key.LeftCtrl) || Keyboard.IsKeyDown(Key.RightCtrl);
        bool alt = Keyboard.IsKeyDown(Key.LeftAlt) || Keyboard.IsKeyDown(Key.RightAlt);
        bool shift = Keyboard.IsKeyDown(Key.LeftShift) || Keyboard.IsKeyDown(Key.RightShift);
        bool win = Keyboard.IsKeyDown(Key.LWin) || Keyboard.IsKeyDown(Key.RWin);
        Key key = e.Key;
        if (key == Key.System) key = e.SystemKey;
        bool isFKey = key >= Key.F1 && key <= Key.F12;
        if (!ctrl && !alt && !shift && !win && !isFKey)
        {
            CaptureText.Text = "Use Ctrl/Alt/Shift + key";
            e.Handled = true;
            return;
        }
        string combo = GlobalHotkey.BuildHotkeyString(ctrl, alt, shift, win, key);
        _pendingHotkey = combo;
        CaptureText.Text = combo;
        e.Handled = true;
    }
}
