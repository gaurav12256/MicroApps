# Lodacity — UI Design Guide

> **Theme:** Clean, functional, minimal — “record anything” utility that feels like a modern system app, not a cluttered studio.
> **Goal:** A first-time user should understand in 3 seconds: what to record, how to start, where it saves. Secondary settings (folder, shortcut) are discoverable but not competing.
> **App:** Lodacity — Windows system-audio + microphone recorder, WPF (.NET 8), 880×560 horizontal window, runs in tray.

---

## 1. Design Philosophy

1. **Content-first cards** — Every logical group is a white card on a soft gray canvas. No competing gradients or heavy shadows.
2. **Left = do, Right = configure** — Primary workflow (record + inputs) on the left, secondary (save location, shortcut) on the right. Matches natural F-scan.
3. **One red action** — Only the REC button is saturated red. Everything else is grayscale/white. Your eye knows where to click.
4. **Progressive disclosure** — Input details, live meters, and tooltips appear inline but don’t overwhelm. Empty states are explained (“Select System + Mic to record calls…”).
5. **System-native feel** — Uses Segoe UI (Windows default), 8px grid, muted borders (`#E5E7EB`), no custom weird fonts. Feels like it belongs in Windows 11.

---

## 2. Color Palette

### Canvas & Neutrals
| Token | Hex | Usage |
|---|---|---|
| `bg-canvas` | `#F8F9FA` | Window background |
| `bg-card` | `#FFFFFF` | All cards |
| `bg-card-alt` | `#F9FAFB` | Folder display, info footer |
| `bg-input` | `#F3F4F6` | Input refresh button, capture overlay input |
| `border` | `#E5E7EB` | Card borders, dividers |
| `border-strong` | `#D1D5DB` | Change shortcut button |
| `text-primary` | `#111827` | Titles, timer, file path |
| `text-secondary` | `#374151` | Status “Ready” |
| `text-tertiary` | `#6B7280` | Subtitles, hints, “Works in background” |
| `text-muted` | `#9CA3AF` | Footer, “Auto-saves…” |

### Accent & Status
| Token | Hex | Usage |
|---|---|---|
| `red` | `#EF4444` | REC button idle, recording dot |
| `red-hover` | `#DC2626` | REC hover |
| `red-pressed` | `#991B1B` | REC pressed |
| `ink` | `#111827` | REC when recording (STOP state), Choose folder, shortcut badge |
| `blue-selected-bg` | `#EFF6FF` | Selected input row background |
| `blue-selected-border` | `#BFDBFE` | Selected input row border |
| `red-warn-bg` | `#FEF2F2` | Warning banner bg |
| `red-warn-border` | `#FECACA` | Warning banner border |
| `red-warn-text` | `#DC2626` | Warning text |
| `green-mic-bg` | `#F0FDF4` | Mic icon bg |
| `green-mic-border` | `#BBF7D0` | Mic icon border |
| `green-level` | `#10B981` | Mic level meter fill (low) |
| `amber-level` | `#F59E0B` | Mic level medium |
| `red-level` | `#EF4444` | Mic level high (clipping) |
| `blue-shortcut` | `#EFF6FF` / `#BFDBFE` | Shortcut icon bg/border |

**Overlay:** `#CC111827` (deep ink at 80% opacity) for shortcut capture modal.

---

## 3. Typography

**Family:** `Segoe UI` (WPF default). No custom font loading — ensures crisp rendering and windows-native feel. If porting to web, use `Inter` as closest substitute.

| Element | Size | Weight | Color | Notes |
|---|---|---|---|---|
| App title `Lodacity` | 20px | SemiBold (600) | `#111827` | Header, next to 36px icon box |
| App subtitle | 11px | Regular | `#6B7280` | “Record system, mic, or both — mixed into one file” |
| Timer `00:00` | 13px (header badge) / 36px (card) | Bold (700) | White on `#111827` (header), `#111827` on white (card) | Header badge is compact; card is hero |
| Status `Ready` | 11px | Medium (500) | `#374151` | With 8px dot |
| Card title (e.g., `Input sources`, `Save to`) | 12–13px | SemiBold | `#111827` | |
| Card hint | 11px | Regular | `#6B7280` | “Choose one or more — mixed into one file” |
| Device name | 12px | Medium (500) | `#111827` | `TextTrimming=CharacterEllipsis` |
| Device sub | 10px | Regular | `#6B7280` | Hint + format, `TextWrapping=Wrap` |
| Button `REC` | 12px | Bold | White | Centered under circle |
| Folder path | 11px | Regular | `#111827` | `CharacterEllipsis`, tooltip shows full |
| Shortcut badge | 13px | SemiBold | White on `#111827` | `LetterSpacing` not used (WPF limitation) — keep generous padding |
| Footer | 10px | Regular | `#6B7280` / `#9CA3AF` | Two lines, centered on right, left-aligned on left |

**Line height:** Default WPF (1.2–1.3). Never tight.

---

## 4. Layout & Grid

### Window
* **Size:** `880 × 560` (`Min 820 × 520`), `ResizeMode=CanResize`, `WindowStartupLocation=CenterScreen`, `Background=#F8F9FA`, `Icon=Assets/AppIcon.ico`
* **Outer margin:** `20` on root `Grid`
* **Columns:** `Grid` with `RowDefinitions: Auto (header) + * (content)` and inside content `ColumnDefinitions: 1.55* (left ≈540px) | 16px gutter | 1* (right ≈320px)`

### Header (Row 0)
* `Grid` with `* | Auto`
* Left: `36×36` rounded box (`CornerRadius=9`, `#111827`) with `◉` (`#EF4444`, 19px) + title/subtitle stack (`Margin 12,0,0,0`)
* Right: Status pill (`White`, `CornerRadius=20`, `Padding 12,7`, border `#E5E7EB`) with `8px` dot + `Ready`, plus timer badge (`#111827`, `CornerRadius=8`, `Padding 10,6`)

### Left Column
* **Record Card:** `White`, `CornerRadius=14`, `Padding=16`, `Border #E5E7EB 1px`, `Margin 0,0,0,14`
  * Inside: `Grid` with `* | Auto` — left stack (label `Ready to record` 11px SemiBold `#6B7280`, `FormatText` 11px Medium, `HotkeyHint` 11px `#6B7280`, tiny tip 10px `#9CA3AF`), right `110×110` REC button.
* **Inputs Card:** `White`, `CornerRadius=14`, `Padding=14`, `Border #E5E7EB`, `Grid` with `Auto (header) | * (scroll) | Auto (warning/tip)`
  * Header: `Grid *|Auto` — title 13px SemiBold + hint 11px left, `↻ Refresh` button right (`#F3F4F6`, `CornerRadius=8`, `Padding 10,5`, 11px)
  * ScrollViewer: `MaxHeight=260`, `VerticalScrollBarVisibility=Auto`
    * `NoInputsText` (11px `#9CA3AF`, `Collapsed` by default)
    * `InputsPanel: StackPanel` — rows added dynamically (see 5.)
  * Warning: `Background #FEF2F2`, `Border #FECACA`, `CornerRadius=8`, `Padding 10,8`, `Visibility=Collapsed`, text 11px `#DC2626`
  * Tip: 10px `#9CA3AF`, `TextWrapping=Wrap`

### Right Column (`StackPanel`)
* **Save Card:** `White`, `CornerRadius=14`, `Padding=14`, `Margin 0,0,0,12`
  * Title row: `28×28` icon box (`#F3F4F6`, `CornerRadius=7`) with `📁` 14px + `Save to` 12px SemiBold
  * Path display: `Background #F9FAFB`, `CornerRadius=8`, `Padding 10,8`, `Border #E5E7EB`
  * Buttons: `Grid *|*` — `Choose folder` (`#111827` white text) + `Open folder` (white, border `#E5E7EB`), each `Padding 0,7`, `CornerRadius=8`, 11px
  * Hint: 10px `#9CA3AF`
* **Shortcut Card:** same card style
  * Title row: `28×28` (`#EFF6FF`/`#BFDBFE`) with `⌨` + `Shortcut — Start / Stop Recording` 12px SemiBold + subtitle 10px `#6B7280`
  * Badge: `Background #111827`, `CornerRadius=8`, `Padding 0,10`, text 13px SemiBold white, centered
  * Button: `Change shortcut` (white, border `#D1D5DB`, `CornerRadius=8`)
  * Status: 10px `#9CA3AF`, centered
* **Info Card:** `Background #F9FAFB`, `CornerRadius=12`, `Padding=12`, `Border #E5E7EB`
  * `LastSavedText` 10px `#6B7280` `TextWrapping=Wrap`
  * Tips: 10px `#9CA3AF`, bullets `• …`

### Overlay (Shortcut Capture)
* Full-window `Border` `Background #CC111827`, `CornerRadius=12`, `Visibility=Collapsed`, `Panel.ZIndex=10`
* Inner: `White` `CornerRadius=14` `Padding=22` `Width=320` centered
  * Title 14px SemiBold centered `Press new shortcut for Start / Stop Recording` (`TextWrapping=Wrap`, `TextAlignment=Center`)
  * Hint 11px `#6B7280`
  * Input display: `Background #F3F4F6` `CornerRadius=10` `Padding=14` → `CaptureText` 17px Bold `#EF4444` centered
  * Two buttons: `Cancel` (`#F3F4F6`) + `Save` (`#111827` white), each `Padding 10,8`
  * Footer 10px `#9CA3AF` `Press Esc to cancel`

---

## 5. Components

### Cards
* `Background White`, `CornerRadius 14` (12 for info), `Border #E5E7EB 1px`, `Padding 14–16`. No drop shadow — border is enough for depth on light canvas. Keeps it clean and performant.

### REC Button
* `110×110` (was 128, now compact for horizontal), `Ellipse` with `Background #EF4444`.
* States via `ControlTemplate.Triggers`: `IsMouseOver → #DC2626`, `IsPressed → #991B1B`.
* While recording: `Background #111827`, icon shrinks to `22×22`, label `STOP` (same template, colors swapped via code-behind `RecordLabel` + `RecordIcon` + `Background.Color`).
* Cursor `Hand`, `BorderThickness 0`. Inner stack: `30×30` white circle + `REC` 13px Bold.
* Disabled when no input selected: `IsEnabled=false`, `Opacity=0.5`.

### Input Rows (Dynamic)
Generated in `MainWindow.xaml.cs:CreateDeviceRow`:
* **Container:** `Border` `CornerRadius=10` `Padding 10,9` `Margin 0,0,0,8` `Cursor Hand`
  * Unselected: `Background White` `Border #E5E7EB`
  * Selected: `Background #EFF6FF` `Border #BFDBFE`
* **Layout:** `Grid` with columns `Auto (checkbox) | Auto (32×32 icon) | * (texts) | Auto (meter/badge)`
  * Checkbox: `System.Windows.Controls.CheckBox` `Margin 0,0,10,0` `VerticalAlignment Center` `Tag=Id`
  * Icon box: `32×32` `CornerRadius=8` `Padding` — loopback: `BG #FEF2F2` border `#FECACA` with `🔊` 14px; mic: `BG #F0FDF4` border `#BBF7D0` with `🎙️`
  * Texts: `StackPanel` → `Name` 12px Medium `#111827` (tooltip = `FullName`) + `Sub` 10px `#6B7280` `TextWrapping Wrap` (for loopback: `Hint + format`, for mic: `Hint + format`; tooltip = sub + FullName)
  * **Mic level meter** (only for `!IsLoopback`): `Grid` adds 4th column `72px`, `StackPanel` with `Border` 6px tall `BG #E5E7EB` `CornerRadius 3` containing `Border` fill `Width 0..72` `Background #10B981` (changes to `#F59E0B` >0.25, `#EF4444` >0.6) + label `talk to test ▸` 8px `#9CA3AF`. ToolTip explains test.
  * **System badge** (only for loopback): `Border` `Background #F3F4F6` `CornerRadius 6` `Padding 7,4` with `Speakers or Headphones ✓` 9px Medium `#6B7280`, tooltip “Works with both…”
* Interaction: Entire `Border` click toggles checkbox (except direct checkbox click). `MouseLeftButtonUp` handler.

### Buttons (General)
* Primary dark: `Background #111827` `Foreground White` `Padding 12,7` `CornerRadius 8` `FontSize 11` `BorderThickness 0` `Cursor Hand`
* Secondary: `Background White` `Foreground #111827` `Border #E5E7EB 1px` same padding/radius
* Ghost: `Background #F3F4F6` `Foreground #374151` (Refresh)
* Shortcut badge: `Background #111827` `CornerRadius 8` `Padding 0,10` centered white text
* All buttons have `Style TargetType=Border Setter CornerRadius 8` in resources to round correctly.

### CheckBox
* Native WPF `CheckBox`, no custom template, but row background/border indicates selection. Keeps native accessibility.

### Level Meter Logic
* `DispatcherTimer _levelTimer Interval 90ms` started in `LoadDevices → StartLevelMeter`. On tick `LevelTimer_Tick`:
  * If `_isRecording` → return (avoid conflict with `WasapiCapture` using device)
  * For each `!IsLoopback` device: `peak = Device.AudioMeterInformation.MasterPeakValue ?? 0` (0–1), `width = min(72, peak*72*1.1)`, `fill.Width = width`, color thresholds as above.
* Stored in `Dictionary<string, Border> _levelFills` keyed by `Id`, populated in `CreateDeviceRow`.

### Tooltips
* Every truncated text (`FolderText`, `LastSavedText`, device names) has `ToolTipService.SetToolTip` with full value.
* Device rows: tooltip = `FullName + "\n" + Hint`
* Meter: “Speak or tap your mic — green bar shows live volume…”
* System badge: “Works with both — …”

### Scroll
* Only inputs list scrolls (`ScrollViewer MaxHeight 260` `VerticalScrollBarVisibility Auto`), not whole window. Window itself is fixed height 560, so header + record stay visible. Previous vertical-only layout had whole-page scroll (too tall) — horizontal split fixed that.

---

## 6. Iconography

* **App icon:** `Assets/AppIcon.ico` (multi-size 16–256) generated via Pillow. Design: `36×36` dark rounded square `#111827` (`CornerRadius 9`) with red record dot `#EF4444` (18px) + tiny white highlight. Used for `Window.Icon`, `ApplicationIcon` (`SoundRecorder.csproj:10`), and `NotifyIcon` (loaded via `pack://application:,,,/Assets/AppIcon.ico` then fallback to `AppContext.BaseDirectory/Assets/AppIcon.ico`, else `SystemIcons.Application`).
* **Inline icons:** Unicode emoji/text for zero-dependency cuteness:
  * `◉` in header box (red on dark)
  * `🔊` for system, `🎙️` for mic (inside 32px boxes)
  * `📁` for Save card, `⌨` for Shortcut card
  * `↻` for Refresh
* **Status dot:** `8×8` `Ellipse` `#9CA3AF` idle / `#EF4444` recording (also `StatusDot.Fill` swapped in code).

No icon font needed; keeps bundle small and renders sharp at any DPI.

---

## 7. Interaction & States

* **Record toggle:** `RecordButton_Click → ToggleRecording` — same button + global hotkey (`Ctrl+Shift+R` default, customizable). During recording: status `Recording…`, dot red, timer counts `mm:ss`, button shows `STOP` dark, hotkey hint shows `Press … to stop • N input(s)`, inputs disabled (`IsEnabled=false` + `Opacity 0.5`), level meter paused, tray text updates to `Lodacity - Recording 00:12 (… )`.
* **Input selection:** At least one required. `InputsWarning` (`⚠ Select at least one`) shows when none, `RecordButton` disabled. Changes auto-save to `AppSettings.SelectedInputIds` (`%AppData%/Lodacity/settings.json`).
* **Refresh:** Re-enumerates via `MMDeviceEnumerator`, disposes old `MMDevice`s, rebuilds rows, preserves selection if still valid else defaults to system audio.
* **Hotkey:** `GlobalHotkey.cs` uses `RegisterHotKey`/`UnregisterHotKey` + `HwndSource` hook `WM_HOTKEY`. Capture overlay (`CaptureOverlay`) with `PreviewKeyDown` builds combo via `Keyboard.IsKeyDown` for modifiers + `Key` → `BuildHotkeyString`. Validates via `TryParseHotkey`, shows `Invalid shortcut` or `Failed to register` in `#EF4444`.
* **Save:** `BrowseButton` → `OpenFolderDialog`, `OpenFolderButton` → `explorer.exe`. Auto-save on stop as `Recording_yyyy-MM-dd_HH-mm-ss.wav` (generic name) to chosen folder, `GetUniquePath` avoids overwrite.
* **Tray:** `NotifyIcon` with custom icon, `Text` = `Lodacity (Ctrl+Shift+R) - Click to open` → updates to `Lodacity - Ready/Recording …`. Double-click or balloon click → `ShowWindow()`. `ContextMenuStrip` with `Show Lodacity`, status (disabled), `Exit`. `Closing` cancels and `HideToTray()` with one-time balloon `Still running…`; `Exit` sets `_isExitRequested=true` then `Shutdown()`.

---

## 8. Visual Hierarchy & Spacing

* **8px base** — all padding/margins are multiples of 8 (or 4 for tight). Card padding 14/16, inter-card gap 14, gutter 16, icon gaps 8–10.
* **Hierarchy:** Timer (36px Bold) is hero in record card, but in compact horizontal version timer moves to header badge (13px Bold on dark) to save height — still prominent. REC button is second hero (red, 110px). Input names are Medium 12px, not Bold, to not compete.
* **Z:** No elevation; cards rely on white vs canvas contrast + 1px border. Overlay is only elevated element (`#CC111827` scrim).
* **Alignment:** Left column texts left-aligned, right column centered badges. Everything vertically centered in its row (`VerticalAlignment Center`).

---

## 9. Copy

* Keep it human: “Whatever you hear”, “Jack mic — use when earphone/headset is plugged in”, “Built-in Microphone Array — Laptop internal mics”, “talk to test ▸”, “Speakers or Headphones ✓”, “Auto-saves as Recording_…wav after stop.”
* Hints are 10–11px `#6B7280`, not shouting.

---

## 10. File Map for Replicators

* `SoundRecorder.csproj:10` — `ApplicationIcon` + `AssemblyName Lodacity`
* `Assets/AppIcon.ico/.png` — generated, `Resource` include
* `MainWindow.xaml:4` — window size 880×560, icon, grid structure
* `Services/AudioDeviceService.cs:34` — `GetAvailableDevices()` single system + mics, `Hint` logic
* `Services/MultiInputRecorder.cs:21` — `WasapiLoopbackCapture`/`WasapiCapture` per device, `MixFiles` to `48000Hz 2ch` float
* `MainWindow.xaml.cs:114` — `CreateDeviceRow` (card, icon, meter), `LevelTimer_Tick:90ms`, `LoadDevices`, `StartLevelMeter`
* `Services/AppSettings.cs:13` — `SelectedInputIds`, `OutputFolder`, `HotkeyString` persisted to `%AppData%/Lodacity/settings.json`
* `Services/GlobalHotkey.cs` — parsing, `RegisterHotKey`, `BuildHotkeyString`

---

## 11. How to Build

* `dotnet build -c Release` → `bin/Release/net8.0-windows/Lodacity.dll` (~77KB) + `Lodacity.exe` (173KB)
* `dotnet publish -r win-x64 --self-contained true -p:PublishSingleFile=true -o publish-single` → ~162MB single exe (includes runtime + NAudio).
* `.gitignore:37` already ignores `bin/`, `obj/`, `publish/`, `publish-single/`.

---

## 12. Adaptation Notes for Other AIs/Designers

* **If porting to web/React:** Replicate cards with `background white, border 1px #E5E7EB, border-radius 14px, padding 16px` on `bg #F8F9FA`. Use `Inter` 14px/12px. Replace WPF `Ellipse` button with `div border-radius 50%`. Level meter = `div width 72px height 6px bg #E5E7EB` + inner `div width = peak*72`.
* **Keep the single red action** — don’t make multiple red buttons.
* **Don’t reintroduce per-device loopback list** — single System Audio is intentional to reduce confusion (see `AudioDeviceService.cs:40` comment).
* **Mic distinguishability is non-negotiable** — always show built-in vs jack hints + live meter; static identical names will confuse earphone users.
* **Horizontal beats vertical** for this utility — users want to see inputs + controls without scrolling 720px. Keep window wide, short, resizable.
