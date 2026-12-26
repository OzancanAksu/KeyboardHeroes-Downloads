using System;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using Microsoft.Win32;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

[assembly: System.Reflection.AssemblyTitle("Keyboard Heroes")]
[assembly: System.Reflection.AssemblyProduct("Keyboard Heroes")]
[assembly: System.Reflection.AssemblyCompany("Ozancan Aksu")]
[assembly: System.Reflection.AssemblyVersion("4.51.0.0")]
namespace KeyboardHeroesDesktop
{
 // The app from the Microsoft Store. It shows the same launcher and game as the website
 // app and speaks the same messages with them, but it has no updater: the Store alone
 // installs and updates it. Game content comes from the server as in every other app.
 internal static class Program
 {
  [STAThread] static void Main()
  {
   Application.EnableVisualStyles();
   Application.SetCompatibleTextRenderingDefault(false);
   try{Application.Run(new StoreWindow());}
   catch(Exception ex){MessageBox.Show(ex.Message,"Keyboard Heroes",MessageBoxButtons.OK,MessageBoxIcon.Error);}
  }
 }
 internal sealed class StoreWindow : Form
 {
  const string Version="4.51.0";
  const string Site="https://keyboardheroes.com.tr/";
  const string WebView2Page="https://go.microsoft.com/fwlink/p/?LinkId=2124703";
  readonly WebView2 view=new WebView2();
  readonly MouseLock mouse;
  readonly GoogleSignIn google=new GoogleSignIn();
  readonly JavaScriptSerializer json=new JavaScriptSerializer();
  bool checking,ready,playing,launchPending,closing;
  string language=ReadLanguage();
  string languageScript;
  ulong refused,launch;
  [DllImport("kernel32.dll",CharSet=CharSet.Unicode)] static extern int GetCurrentPackageFamilyName(ref int length,StringBuilder name);
  public StoreWindow()
  {
   Text="Keyboard Heroes";
   Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath);
   BackColor=Color.FromArgb(18,36,44);ForeColor=Color.FromArgb(239,222,185);
   var usable=Screen.PrimaryScreen.WorkingArea;
   MinimumSize=new Size(Math.Min(830,usable.Width),Math.Min(600,usable.Height));
   Size=new Size(Math.Min(1050,usable.Width),Math.Min(760,usable.Height));
   FormBorderStyle=FormBorderStyle.Sizable;MaximizeBox=false;StartPosition=FormStartPosition.CenterScreen;
   mouse=new MouseLock(this);
   view.Dock=DockStyle.Fill;view.DefaultBackgroundColor=BackColor;Controls.Add(view);
   Shown+=async (s,e)=>await StartAsync();
   FormClosing+=(s,e)=>{closing=true;google.Dispose();};
   KeyPreview=true;
   KeyDown+=(s,e)=>{if(playing&&e.Alt&&e.KeyCode==Keys.Enter){ToggleFullscreen();e.Handled=true;}};
  }
  string Say(string tr,string en,string de){return language=="tr"?tr:language=="de"?de:en;}
  // The first start follows Windows; afterwards the player's own choice counts.
  static string ReadLanguage()
  {
   try{using(var key=Registry.CurrentUser.OpenSubKey(@"Software\KeyboardHeroes"))
   {string value=key==null?null:key.GetValue("Language") as string;
    if(value=="tr"||value=="en"||value=="de")return value;}}catch{}
   string windows=CultureInfo.CurrentUICulture.TwoLetterISOLanguageName;
   return windows=="tr"||windows=="de"?windows:"en";
  }
  void SaveLanguage(string code)
  {
   language=code;
   try{using(var key=Registry.CurrentUser.CreateSubKey(@"Software\KeyboardHeroes"))key.SetValue("Language",code,RegistryValueKind.String);}catch{}
  }
  // The package's own folder: Windows removes it with the app, and an installed website
  // version keeps its separate profile.
  static string ProfileFolder()
  {
   string local=Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
   int length=0;GetCurrentPackageFamilyName(ref length,null);
   var name=new StringBuilder(Math.Max(length,1));
   if(length>0&&GetCurrentPackageFamilyName(ref length,name)==0)return Path.Combine(local,"Packages",name.ToString(),"LocalState","WebView2");
   return Path.Combine(local,"KeyboardHeroesStore","WebView2");
  }
  async Task InjectLanguageAsync()
  {
   if(view.CoreWebView2==null)return;
   if(!String.IsNullOrEmpty(languageScript))view.CoreWebView2.RemoveScriptToExecuteOnDocumentCreated(languageScript);
   languageScript=await view.CoreWebView2.AddScriptToExecuteOnDocumentCreatedAsync(
    "Object.defineProperty(window,'__KEYBOARDHEROES_LANGUAGE',{value:'"+language+"',configurable:false});"+
    "Object.defineProperty(window,'__KEYBOARDHEROES_DESKTOP_VERSION',{value:'"+Version+"',configurable:false});"+
    "Object.defineProperty(window,'__KEYBOARDHEROES_GOOGLE',{value:true,configurable:false});");
  }
  static Uri OwnPage(string address,params string[] paths)
  {
   Uri uri;
   if(!Uri.TryCreate(address,UriKind.Absolute,out uri)||uri.Scheme!="https"||uri.Host!="keyboardheroes.com.tr"||!uri.IsDefaultPort)return null;
   return Array.IndexOf(paths,uri.AbsolutePath)>=0?uri:null;
  }
  static void OpenBrowser(string address){try{Process.Start(new ProcessStartInfo(address){UseShellExecute=true});}catch(Exception){}}
  async Task StartAsync()
  {
   try
   {
    string profile=ProfileFolder();
    Directory.CreateDirectory(profile);
    var environment=await CoreWebView2Environment.CreateAsync(null,profile);
    await view.EnsureCoreWebView2Async(environment);
    var core=view.CoreWebView2;
    core.Settings.UserAgent=core.Settings.UserAgent+" KeyboardHeroesDesktop/"+Version+" KeyboardHeroesStore/"+Version;
    core.Settings.AreDevToolsEnabled=false;
    core.Settings.IsStatusBarEnabled=false;
    await InjectLanguageAsync();
    core.NewWindowRequested+=(s,e)=>{
     e.Handled=true;
     var page=OwnPage(e.Uri,"/terms","/privacy","/account-delete");
     if(page!=null)OpenBrowser(page.AbsoluteUri);
    };
    // Nothing is ever downloaded from inside the Store app.
    core.DownloadStarting+=(s,e)=>{e.Cancel=true;e.Handled=true;};
    core.NavigationStarting+=(s,e)=>{
     var page=OwnPage(e.Uri,"/launcher","/launcher.html","/play");
     if(page==null){e.Cancel=true;refused=e.NavigationId;}
     // Signing out in the game leads back here: be the framed launcher again.
     else if(page.AbsolutePath!="/play"){ready=false;if(playing){SetFullscreen(false);playing=false;}}
     else if(launchPending)launch=e.NavigationId;
    };
    core.WebMessageReceived+=async (s,e)=>{
     string command;
     try{command=e.TryGetWebMessageAsString();}catch{return;}
     if(command=="launcher-ready"||command=="launcher-retry"){if(!playing)await CheckServerAsync();}
     else if(command.StartsWith("launcher-language:",StringComparison.Ordinal))
     {
      string code=command.Substring("launcher-language:".Length);
      if(code=="tr"||code=="en"||code=="de"){SaveLanguage(code);await InjectLanguageAsync();}
     }
     else if(command=="launcher-play"&&ready&&!playing&&!launchPending)
     {
      // Full screen starts only after the signed-in game page has really loaded.
      launchPending=true;core.Navigate(Site+"play");
     }
     else if(!playing&&command.StartsWith("google-signin:",StringComparison.Ordinal))await SignInWithGoogleAsync(command.Substring("google-signin:".Length));
     else if(command=="toggle-fullscreen"&&playing)ToggleFullscreen();
     else if(command=="enter-fullscreen"&&playing)SetFullscreen(true);
     else if(command=="exit-fullscreen"&&playing)SetFullscreen(false);
     else if(command=="quit-app")BeginInvoke((Action)Close);
    };
    core.NavigationCompleted+=async (s,e)=>{
     // A page that was refused above also ends here; the current one simply stays.
     if(e.NavigationId!=refused&&(e.IsSuccess||e.WebErrorStatus!=CoreWebView2WebErrorStatus.OperationCanceled))await NavigatedAsync(e.IsSuccess,e.NavigationId);
    };
    view.Source=new Uri(Site+"launcher");
   }
   catch(WebView2RuntimeNotFoundException)
   {
    // Part of Windows 11; a few Windows 10 computers lack it.
    var answer=MessageBox.Show(this,Say(
     "Keyboard Heroes için Microsoft Edge WebView2 gerekiyor ve bu bilgisayarda kurulu değil. Microsoft'un kurulum dosyasını indirmek ister misin? Kurduktan sonra oyunu yeniden aç.",
     "Keyboard Heroes needs Microsoft Edge WebView2, which is not installed on this computer. Download Microsoft's installer now? Open the game again afterwards.",
     "Keyboard Heroes benötigt Microsoft Edge WebView2, das auf diesem Computer fehlt. Microsofts Installationsdatei jetzt herunterladen? Starte das Spiel danach erneut."),
     "Keyboard Heroes",MessageBoxButtons.YesNo,MessageBoxIcon.Information);
    if(answer==DialogResult.Yes)OpenBrowser(WebView2Page);
    Close();
   }
   catch(Exception ex){if(!closing)MessageBox.Show(this,ex.Message,"Keyboard Heroes",MessageBoxButtons.OK,MessageBoxIcon.Error);}
  }
  async Task NavigatedAsync(bool success,ulong navigation)
  {
   if(closing)return;
   if(launchPending)
   {
    if(navigation!=launch)return; // The launcher page finished only now; the game is on its way.
    bool loaded=false;
    if(success&&view.Source!=null&&view.Source.AbsolutePath=="/play")
    {
     try{loaded=await view.CoreWebView2.ExecuteScriptAsync("Boolean(document.querySelector('#arena') && document.querySelector('.game-shell') && typeof net !== 'undefined')")=="true";}
     catch(Exception){}
    }
    launchPending=false;
    if(loaded){playing=true;SetFullscreen(true);return;}
    view.CoreWebView2.Navigate(Site+"launcher");
    MessageBox.Show(this,Say("Oyun açılamadı. İnternet bağlantını kontrol edip yeniden dene.","The game could not be opened. Check your internet connection and try again.","Das Spiel konnte nicht geöffnet werden. Prüfe deine Internetverbindung und versuche es erneut."),"Keyboard Heroes",MessageBoxButtons.OK,MessageBoxIcon.Warning);
    return;
   }
   if(!success&&!playing)
   {
    // Without a connection there is no page that could offer to try again.
    var again=MessageBox.Show(this,Say("Keyboard Heroes sunucusuna ulaşılamıyor. İnternet bağlantını kontrol et. Yeniden denensin mi?","The Keyboard Heroes server cannot be reached. Check your internet connection. Try again?","Der Server von Keyboard Heroes ist nicht erreichbar. Prüfe deine Internetverbindung. Erneut versuchen?"),"Keyboard Heroes",MessageBoxButtons.RetryCancel,MessageBoxIcon.Warning);
    if(again==DialogResult.Retry)view.CoreWebView2.Navigate(Site+"launcher");else Close();
   }
  }
  // Google refuses its sign-in page inside apps, so the player's own browser shows it.
  async Task SignInWithGoogleAsync(string request)
  {
   var parts=request.Split(':');
   if(parts.Length!=2)return;
   var answer=await google.RunAsync(Site,parts[0],parts[1]);
   if(answer==null||closing)return; // A newer attempt took over.
   if(WindowState==FormWindowState.Minimized)WindowState=FormWindowState.Normal;
   Activate();
   await RunJsAsync("window.khGoogle&&window.khGoogle.receive("+json.Serialize(answer)+")");
  }
  async Task RunJsAsync(string script)
  {
   if(closing||view.CoreWebView2==null)return;
   try{await view.CoreWebView2.ExecuteScriptAsync(script);}catch(Exception){}
  }
  Task ReportAsync(string state,int percent,string message=null)
  {
   return RunJsAsync("window.khLauncher&&window.khLauncher.setUpdate("+json.Serialize(state)+","+percent+","+json.Serialize(message)+")");
  }
  // The page loads the game files itself after "ready". The app only makes sure that the
  // server answers; a newer website version never locks a Store player out.
  async Task CheckServerAsync()
  {
   if(checking||closing)return;
   checking=true;ready=false;
   try
   {
    await ReportAsync("checking",0);
    string release=null;
    try
    {
     string found=await view.CoreWebView2.ExecuteScriptAsync("window.khServer=undefined;fetch('/version',{cache:'no-store',credentials:'same-origin'}).then(r=>r.ok?r.json():null).then(v=>{window.khServer=v&&v.release||'';}).catch(()=>{window.khServer='';});1");
     for(int i=0;i<60&&!closing;i++)
     {
      found=await view.CoreWebView2.ExecuteScriptAsync("window.khServer");
      if(found!="null"&&found!="undefined"){release=json.Deserialize<string>(found);break;}
      await Task.Delay(250);
     }
    }
    catch(Exception){}
    ready=Regex.IsMatch(release??"",@"^\d+\.\d+\.\d+$");
    if(ready)await ReportAsync("ready",100);
    else await ReportAsync("error",0,Say("Sunucuya ulaşılamadı. İnternet bağlantını kontrol edip tekrar dene.","The server cannot be reached. Check your internet connection and try again.","Der Server ist nicht erreichbar. Prüfe deine Internetverbindung und versuche es erneut."));
   }
   finally{checking=false;}
  }
  void ToggleFullscreen(){SetFullscreen(FormBorderStyle!=FormBorderStyle.None);}
  void SetFullscreen(bool fullscreen)
  {
   if(!playing)return;
   mouse.Wanted=false;
   SuspendLayout();
   WindowState=FormWindowState.Normal;
   if(fullscreen)
   {
    FormBorderStyle=FormBorderStyle.None;
    // A borderless maximized window can use working-area bounds at laptop DPI
    // scaling, so the bounds of the monitor are set directly.
    Bounds=Screen.FromControl(this).Bounds;
   }
   else
   {
    FormBorderStyle=FormBorderStyle.Sizable;
    var work=Screen.FromControl(this).WorkingArea;
    Size=new Size(Math.Min(1050,work.Width),Math.Min(760,work.Height));
    CenterToScreen();
   }
   ResumeLayout();
   mouse.Wanted=fullscreen;
  }
 }
}
