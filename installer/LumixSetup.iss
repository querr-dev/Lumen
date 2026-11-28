; Branded Lumix Windows x64 Installer (Inno Setup 6)
; Installs strictly to C:\Program Files\Querr\Lumix

#define MyAppName "Lumix"
#define MyAppVersion "1.0.0"
#define MyAppPublisher "Querr"
#define MyAppURL "https://github.com/querr-dev/Lumix"
#define MyAppExeName "Lumix.exe"

[Setup]
AppId={{9C8E42D1-6A3B-4E59-9D2A-8F15B7E304A8}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}
DefaultDirName={autopf}\Querr\Lumix
DefaultGroupName=Querr\Lumix
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
DisableWelcomePage=no
DisableDirPage=no
DisableProgramGroupPage=yes
DisableReadyPage=yes
OutputDir=..
OutputBaseFilename=Lumix-Windows-Setup
SetupIconFile=assets\lumix.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
UninstallDisplayName={#MyAppName}
WizardStyle=modern
WizardResizable=no
WizardImageFile=assets\wizard_sidebar.bmp
WizardSmallImageFile=assets\wizard_small.bmp
WizardImageStretch=yes
Compression=lzma2/fast
SolidCompression=yes
CloseApplications=yes

[Languages]
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Messages]
russian.WelcomeLabel1=Добро пожаловать в Lumix
russian.WelcomeLabel2=Этот мастер установит {#MyAppName} {#MyAppVersion} для Windows (x64) в папку C:\Program Files\Querr\Lumix.%n%nБыстрый VPN-клиент на базе ядра sing-box (с опциональным движком Xray Бета) в стиле Material 3 Expressive.
russian.FinishedHeadingLabel=Установка Lumix завершена
russian.FinishedLabelNoIcons=Приложение {#MyAppName} успешно установлено на ваш компьютер.
russian.FinishedLabel=Приложение {#MyAppName} успешно установлено в выбранную папку. Нажмите «Завершить», чтобы закрыть мастер установки.

[Tasks]
Name: "desktopicon"; Description: "Создать ярлык на рабочем столе"; GroupDescription: "Дополнительные ярлыки:"

[InstallDelete]
Type: files; Name: "{app}\app\desktop-*.jar"

[Files]
Source: "..\desktop\build\compose\binaries\main\app\Lumix\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\Querr\Lumix\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; IconFilename: "{app}\{#MyAppExeName}"
Name: "{autoprograms}\Querr\Lumix\Удалить {#MyAppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; IconFilename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "Запустить {#MyAppName}"; Flags: nowait postinstall shellexec

[Registry]
; Always launch Lumix.exe with Administrator privileges so it can spawn and stop sing-box.exe / xray.exe cleanly
Root: HKLM; Subkey: "SOFTWARE\Microsoft\Windows NT\CurrentVersion\AppCompatFlags\Layers"; ValueType: string; ValueName: "{app}\{#MyAppExeName}"; ValueData: "RUNASADMIN"; Flags: uninsdeletevalue

[Code]
function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  ResultCode: Integer;
begin
  { Ensure any running elevated Lumix.exe and its bundled sing-box.exe / xray.exe are closed before overwriting files }
  Exec('taskkill.exe', '/F /IM Lumix.exe', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Exec('powershell.exe', '-NoProfile -WindowStyle Hidden -Command "Get-Process sing-box,xray -ErrorAction SilentlyContinue | Where-Object { $_.Path -like ''*Querr\Lumix*'' } | Stop-Process -Force"', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Sleep(400);
  Result := '';
end;

procedure InitializeWizard();
begin
  { Clean Material 3 typography & dark accent styling }
  WizardForm.Font.Name := 'Segoe UI';
  WizardForm.Font.Size := 9;
  WizardForm.WelcomeLabel1.Font.Name := 'Segoe UI Semibold';
  WizardForm.WelcomeLabel1.Font.Size := 16;
  WizardForm.FinishedHeadingLabel.Font.Name := 'Segoe UI Semibold';
  WizardForm.FinishedHeadingLabel.Font.Size := 16;
  WizardForm.PageNameLabel.Font.Name := 'Segoe UI Semibold';
  WizardForm.PageNameLabel.Font.Size := 11;
end;
