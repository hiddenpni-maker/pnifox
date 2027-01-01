#ifndef MyAppVersion
  #define MyAppVersion "3.3.5"
#endif
#ifndef MySourceDir
  #define MySourceDir "..\..\desktop\build\compose\binaries\main-release\app\pnifox"
#endif
#ifndef MyOutputDir
  #define MyOutputDir "..\..\desktop\build\compose\binaries\main-release\exe"
#endif
#ifndef Arch64
  #define Arch64 "x64"
#endif

[Setup]
AppId={{9a1c4f0d-61b2-4e7a-9b25-8304c92a7b11}
AppName=pnifox
AppVersion={#MyAppVersion}
AppVerName=pnifox {#MyAppVersion}
AppPublisher=pnifox
AppPublisherURL=https://github.com/hiddenpni-maker/pnifox
AppSupportURL=https://t.me/otaqe_pni
DefaultDirName={autopf}\pnifox
DefaultGroupName=pnifox
DisableProgramGroupPage=yes
DisableWelcomePage=no
PrivilegesRequired=admin
ArchitecturesAllowed={#Arch64}
ArchitecturesInstallIn64BitMode={#Arch64}
WizardStyle=modern
WizardImageFile=wizard-fox-large.bmp
WizardSmallImageFile=wizard-fox-small.bmp
WizardImageStretch=yes
SetupIconFile=..\..\desktop\src\main\resources\pnifox_icon.ico
UninstallDisplayIcon={app}\pnifox.exe
CloseApplications=force
RestartApplications=no
Compression=lzma2/ultra64
LZMAUseSeparateProcess=yes
SolidCompression=yes
OutputDir={#MyOutputDir}
OutputBaseFilename=pnifox-v{#MyAppVersion}-windows-10-11-x64-setup

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[InstallDelete]
Type: filesandordirs; Name: "{app}\app"

[Files]
Source: "{#MySourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\pnifox"; Filename: "{app}\pnifox.exe"
Name: "{group}\{cm:UninstallProgram,pnifox}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\pnifox"; Filename: "{app}\pnifox.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\pnifox.exe"; Description: "Launch pnifox / ورود مستقیم به برنامه"; Flags: nowait postinstall shellexec skipifsilent unchecked

[Code]
const
  BM_CLICK = $00F5;

var
  LaunchNowButton: TNewButton;

procedure LaunchNowButtonClick(Sender: TObject);
begin
  if WizardForm.RunList.Items.Count > 0 then
    WizardForm.RunList.Checked[0] := True;
  if WizardForm.NextButton.Visible and WizardForm.NextButton.Enabled then
    PostMessage(WizardForm.NextButton.Handle, BM_CLICK, 0, 0);
end;

procedure InitializeWizard;
begin
  WizardForm.WizardBitmapImage.Stretch := True;
  WizardForm.WizardBitmapImage2.Stretch := True;
  WizardForm.WizardSmallBitmapImage.Stretch := True;

  LaunchNowButton := TNewButton.Create(WizardForm);
  LaunchNowButton.Parent := WizardForm;
  LaunchNowButton.Caption := 'ورود / Launch';
  LaunchNowButton.Visible := False;
  LaunchNowButton.Enabled := False;
  LaunchNowButton.OnClick := @LaunchNowButtonClick;
end;

procedure CurPageChanged(CurPageID: Integer);
var
  RightEdge, FinishW, LaunchW, Gap: Integer;
begin
  if CurPageID = wpFinished then
  begin
    RightEdge := WizardForm.CancelButton.Left + WizardForm.CancelButton.Width;
    LaunchW := ScaleX(118);
    FinishW := WizardForm.NextButton.Width;
    Gap := ScaleX(8);

    LaunchNowButton.SetBounds(
      RightEdge - LaunchW,
      WizardForm.NextButton.Top,
      LaunchW,
      WizardForm.NextButton.Height
    );
    WizardForm.NextButton.SetBounds(
      LaunchNowButton.Left - Gap - FinishW,
      WizardForm.NextButton.Top,
      FinishW,
      WizardForm.NextButton.Height
    );
    WizardForm.BackButton.Visible := False;
    WizardForm.CancelButton.Visible := False;
    LaunchNowButton.Visible := True;
    LaunchNowButton.Enabled := True;
    WizardForm.ActiveControl := LaunchNowButton;
  end
  else
  begin
    LaunchNowButton.Visible := False;
    LaunchNowButton.Enabled := False;
  end;
end;
