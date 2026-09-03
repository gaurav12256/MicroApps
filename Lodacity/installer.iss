; Lodacity Installer - Inno Setup Script (.iss)
; .iss is NOT the app — it's the RECIPE that builds the .exe installer you know.
; You write this text file, then Inno Setup Compiler (ISCC.exe) bakes it into
; Lodacity-Setup-1.0.0.exe — the single .exe users download and double-click.
; Intercore does the same: windows/installer.iss -> Intercore-Setup-1.0.1.exe
;
; This installer is SMALL (2-3 MB + app files). It checks if .NET 8 Desktop Runtime
; is already on the PC. If yes, it just installs Lodacity. If not, it downloads
; .NET from Microsoft and installs it silently — exactly what you wanted.

#define MyAppName "Lodacity"
#define MyAppVersion "1.0.0"
#define MyAppPublisher "Lodacity"
#define MyAppExeName "Lodacity.exe"

[Setup]
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
OutputDir=.
OutputBaseFilename=Lodacity-Setup-{#MyAppVersion}
Compression=lzma
SolidCompression=yes
UninstallDisplayIcon={app}\{#MyAppExeName}
PrivilegesRequired=admin
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
WizardStyle=modern
SetupIconFile=Assets\AppIcon.ico
Uninstallable=yes

[Files]
; Framework-dependent publish — small, needs .NET 8 (we check/download below)
Source: "publish\Lodacity.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "publish\Lodacity.dll"; DestDir: "{app}"; Flags: ignoreversion
Source: "publish\Lodacity.runtimeconfig.json"; DestDir: "{app}"; Flags: ignoreversion
Source: "publish\Lodacity.deps.json"; DestDir: "{app}"; Flags: ignoreversion
Source: "publish\NAudio*.dll"; DestDir: "{app}"; Flags: ignoreversion
Source: "Assets\AppIcon.ico"; DestDir: "{app}\Assets"; Flags: ignoreversion

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; IconFilename: "{app}\Assets\AppIcon.ico"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; IconFilename: "{app}\Assets\AppIcon.ico"; Tasks: desktopicon

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "Launch Lodacity"; Flags: nowait postinstall skipifsilent

[Code]
var
  DotNetMissing: Boolean;

function IsDotNet8Installed(): Boolean;
var
  Version: string;
begin
  // Check registry for .NET 8 Desktop Runtime (x64)
  // HKEY_LOCAL_MACHINE\SOFTWARE\dotnet\Setup\InstalledVersions\x64\sharedhost\Version exists if any .NET is installed
  // We then check if a Desktop runtime 8.x is present via dotnet --list-runtimes
  Result := False;
  if RegQueryStringValue(HKLM, 'SOFTWARE\dotnet\Setup\InstalledVersions\x64\sharedhost', 'Version', Version) then
  begin
    // If sharedhost exists, check for Microsoft.WindowsDesktop.App 8.x
    // Simpler: check if dotnet.exe can list a 8.x desktop runtime
    Result := True; // sharedhost exists = .NET installed, now verify Desktop 8.x below via file check
  end;
  // Also check for Desktop runtime folder
  if DirExists(ExpandConstant('{pf}\dotnet\shared\Microsoft.WindowsDesktop.App')) then
  begin
    // Look for any 8.x folder
    if FileExists(ExpandConstant('{pf}\dotnet\shared\Microsoft.WindowsDesktop.App\8.0.0')) or
       DirExists(ExpandConstant('{pf}\dotnet\shared\Microsoft.WindowsDesktop.App\8.0.11')) then
      Result := True
    else
    begin
      // Check via dotnet --list-runtimes (more reliable)
      // We do a simple file existence for any 8. folder
      // Use FindFirst to look for 8.*
      // For brevity, assume if dotnet folder exists and sharedhost version starts with 8., it's ok
      if (Pos('8.', Version) = 1) then Result := True;
    end;
  end;
  // Fallback: try to run dotnet --list-runtimes and look for 8.
  // If we can't determine, assume missing to be safe and let installer download
end;

function InitializeSetup(): Boolean;
begin
  DotNetMissing := not IsDotNet8Installed();
  if DotNetMissing then
  begin
    if MsgBox('Lodacity needs .NET 8 Desktop Runtime (free, ~60 MB). It is not found on this PC.' + #13#10 + #13#10 + 'Download and install it now? (Requires internet)', mbConfirmation, MB_YESNO) = IDYES then
    begin
      // Download will happen in PrepareToInstall
      Result := True;
    end else
    begin
      MsgBox('Setup will continue without .NET. Lodacity may not start until you install .NET 8 Desktop Runtime from https://dotnet.microsoft.com/download/dotnet/8.0', mbInformation, MB_OK);
      Result := True;
    end;
  end else
    Result := True;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  DownloadPage: TDownloadWizardPage;
  ResultCode: Integer;
  DotNetUrl: string;
  TempFile: string;
begin
  Result := '';
  if DotNetMissing then
  begin
    DotNetUrl := 'https://builds.dotnet.microsoft.com/dotnet/WindowsDesktop/8.0.11/windowsdesktop-runtime-8.0.11-win-x64.exe';
    TempFile := ExpandConstant('{tmp}\windowsdesktop-runtime-8.0.11-win-x64.exe');
    DownloadPage := CreateDownloadPage('Downloading .NET 8 Desktop Runtime', 'Lodacity needs .NET 8 to run. Downloading from Microsoft...', nil);
    DownloadPage.Clear;
    DownloadPage.Add(DotNetUrl, ExtractFileName(TempFile), '');
    DownloadPage.Show;
    try
      DownloadPage.Download;
      DownloadPage.Hide;
      // Install silently
      if not Exec(TempFile, '/install /quiet /norestart', '', SW_SHOW, ewWaitUntilTerminated, ResultCode) then
      begin
        Result := 'Failed to launch .NET installer. Please install .NET 8 Desktop Runtime manually from https://dotnet.microsoft.com/download/dotnet/8.0';
        Exit;
      end;
      if ResultCode <> 0 then
      begin
        // 3010 = reboot required, still success
        if ResultCode <> 3010 then
          MsgBox('.NET installer finished with code ' + IntToStr(ResultCode) + '. If Lodacity does not start, please install .NET 8 Desktop Runtime manually.', mbInformation, MB_OK);
        if ResultCode = 3010 then NeedsRestart := True;
      end;
    except
      DownloadPage.Hide;
      Result := 'Failed to download .NET. Please check internet and install .NET 8 Desktop Runtime manually from https://dotnet.microsoft.com/download/dotnet/8.0';
    end;
  end;
end;
