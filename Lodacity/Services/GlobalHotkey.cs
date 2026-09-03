using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Input;
using System.Windows.Interop;

namespace SoundRecorder.Services;

public class GlobalHotkey : IDisposable
{
    [DllImport("user32.dll")]
    private static extern bool RegisterHotKey(IntPtr hWnd, int id, uint fsModifiers, uint vk);

    [DllImport("user32.dll")]
    private static extern bool UnregisterHotKey(IntPtr hWnd, int id);

    private const int WM_HOTKEY = 0x0312;
    private const int HOTKEY_ID = 9000;

    private Window _window;
    private HwndSource? _source;
    private IntPtr _handle;
    private bool _isRegistered;

    public event EventHandler? HotkeyPressed;

    public string CurrentHotkeyString { get; private set; } = "Ctrl+Shift+R";
    public uint CurrentModifiers { get; private set; } = 2 | 4; // Ctrl+Shift
    public uint CurrentKey { get; private set; } = (uint)KeyInterop.VirtualKeyFromKey(Key.R);

    // Modifier flags for RegisterHotKey
    private const uint MOD_ALT = 0x0001;
    private const uint MOD_CONTROL = 0x0002;
    private const uint MOD_SHIFT = 0x0004;
    private const uint MOD_WIN = 0x0008;

    public GlobalHotkey(Window window)
    {
        _window = window;
    }

    public void Initialize()
    {
        var helper = new WindowInteropHelper(_window);
        _handle = helper.Handle;
        if (_handle == IntPtr.Zero)
        {
            // Window not yet shown, wait for SourceInitialized
            _window.SourceInitialized += (s, e) =>
            {
                _handle = new WindowInteropHelper(_window).Handle;
                _source = HwndSource.FromHwnd(_handle);
                _source?.AddHook(HwndHook);
            };
        }
        else
        {
            _source = HwndSource.FromHwnd(_handle);
            _source?.AddHook(HwndHook);
        }
    }

    private IntPtr HwndHook(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
    {
        if (msg == WM_HOTKEY && wParam.ToInt32() == HOTKEY_ID)
        {
            HotkeyPressed?.Invoke(this, EventArgs.Empty);
            handled = true;
        }
        return IntPtr.Zero;
    }

    public bool Register(string hotkeyString)
    {
        if (!TryParseHotkey(hotkeyString, out uint mods, out uint vk, out string normalized))
            return false;

        return Register(mods, vk, normalized);
    }

    public bool Register(uint modifiers, uint vk, string displayString)
    {
        Unregister();

        if (_handle == IntPtr.Zero)
        {
            try { _handle = new WindowInteropHelper(_window).Handle; } catch { }
        }

        if (_handle == IntPtr.Zero)
            return false;

        bool ok = RegisterHotKey(_handle, HOTKEY_ID, modifiers, vk);
        if (ok)
        {
            _isRegistered = true;
            CurrentModifiers = modifiers;
            CurrentKey = vk;
            CurrentHotkeyString = displayString;
        }
        return ok;
    }

    public void Unregister()
    {
        if (_isRegistered && _handle != IntPtr.Zero)
        {
            try { UnregisterHotKey(_handle, HOTKEY_ID); } catch { }
            _isRegistered = false;
        }
    }

    public static bool TryParseHotkey(string input, out uint modifiers, out uint vk, out string normalized)
    {
        modifiers = 0;
        vk = 0;
        normalized = "";

        if (string.IsNullOrWhiteSpace(input))
            return false;

        var parts = input.Split('+', StringSplitOptions.RemoveEmptyEntries)
                         .Select(p => p.Trim())
                         .ToList();

        if (parts.Count == 0) return false;

        string keyPart = parts.Last();
        var modParts = parts.Take(parts.Count - 1).ToList();

        foreach (var m in modParts)
        {
            string lm = m.ToLower();
            if (lm == "ctrl" || lm == "control") modifiers |= MOD_CONTROL;
            else if (lm == "shift") modifiers |= MOD_SHIFT;
            else if (lm == "alt") modifiers |= MOD_ALT;
            else if (lm == "win" || lm == "windows" || lm == "super") modifiers |= MOD_WIN;
            else return false;
        }

        // Key must be single char or F1-F12 or Space etc
        Key key;
        if (keyPart.Length == 1)
        {
            // Letter/digit
            char c = char.ToUpper(keyPart[0]);
            if (c >= 'A' && c <= 'Z')
            {
                if (!Enum.TryParse<Key>(c.ToString(), out key)) return false;
            }
            else if (c >= '0' && c <= '9')
            {
                if (!Enum.TryParse<Key>("D" + c, out key)) return false;
            }
            else return false;
        }
        else
        {
            // Try parse as Key
            if (!Enum.TryParse<Key>(keyPart, true, out key))
            {
                // Handle F keys case-insensitive
                string upper = keyPart.ToUpper();
                if (!Enum.TryParse<Key>(upper, true, out key))
                    return false;
            }
        }

        vk = (uint)KeyInterop.VirtualKeyFromKey(key);
        if (vk == 0) return false;

        // Build normalized string
        var modsList = new List<string>();
        if ((modifiers & MOD_CONTROL) != 0) modsList.Add("Ctrl");
        if ((modifiers & MOD_ALT) != 0) modsList.Add("Alt");
        if ((modifiers & MOD_SHIFT) != 0) modsList.Add("Shift");
        if ((modifiers & MOD_WIN) != 0) modsList.Add("Win");

        string keyDisplay = key.ToString();
        // Fix D0-D9 display
        if (keyDisplay.StartsWith("D") && keyDisplay.Length == 2 && char.IsDigit(keyDisplay[1]))
            keyDisplay = keyDisplay.Substring(1);

        modsList.Add(keyDisplay);
        normalized = string.Join("+", modsList);
        return true;
    }

    public static string BuildHotkeyString(bool ctrl, bool alt, bool shift, bool win, Key key)
    {
        var parts = new List<string>();
        if (ctrl) parts.Add("Ctrl");
        if (alt) parts.Add("Alt");
        if (shift) parts.Add("Shift");
        if (win) parts.Add("Win");
        string k = key.ToString();
        if (k.StartsWith("D") && k.Length == 2 && char.IsDigit(k[1])) k = k.Substring(1);
        parts.Add(k);
        return string.Join("+", parts);
    }

    public void Dispose()
    {
        Unregister();
        if (_source != null)
        {
            try { _source.RemoveHook(HwndHook); } catch { }
        }
    }
}
