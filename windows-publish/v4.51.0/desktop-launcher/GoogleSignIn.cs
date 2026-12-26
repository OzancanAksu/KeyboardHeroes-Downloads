using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;

namespace KeyboardHeroesDesktop
{
 // Opens the site's Google sign-in in the player's browser and waits for the browser to
 // come back to a port that only this computer can reach. The code it brings is useless
 // without the verifier that stays in the launcher page.
 internal sealed class GoogleSignIn : IDisposable
 {
  static readonly Regex Challenge=new Regex("^[A-Za-z0-9_-]{43}$");
  static readonly Regex Value=new Regex("^[A-Za-z0-9_.-]{1,2000}$");
  readonly Action<string> open;
  readonly TimeSpan patience;
  TcpListener current;
  public GoogleSignIn():this(url=>Process.Start(new ProcessStartInfo(url){UseShellExecute=true}),TimeSpan.FromMinutes(10)){}
  internal GoogleSignIn(Action<string> open,TimeSpan patience){this.open=open;this.patience=patience;}
  public void Dispose(){var old=current;current=null;if(old!=null)old.Stop();}
  // Returns the code or an error for the page, or null when nobody waits for it any more.
  public async Task<Dictionary<string,string>> RunAsync(string site,string challenge,string language)
  {
   Dispose();
   if(!Challenge.IsMatch(challenge)||(language!="tr"&&language!="en"&&language!="de"))return null;
   var listener=new TcpListener(IPAddress.Loopback,0);
   try
   {
    listener.Start();
    current=listener;
    int port=((IPEndPoint)listener.LocalEndpoint).Port;
    open(site+"auth/google?to=windows&port="+port+"&c="+challenge+"&lang="+language);
   }
   catch(Exception){listener.Stop();if(current==listener)current=null;return Answer("error","browser");}
   Task.Delay(patience).ContinueWith(t=>listener.Stop());
   try
   {
    while(true)
    {
     using(var client=await listener.AcceptTcpClientAsync())
     {
      Dictionary<string,string> answer=null;
      try{answer=await ServeAsync(client,language);}catch(IOException){}catch(ObjectDisposedException){}
      // An answer to an attempt the player already replaced is dropped.
      if(answer!=null)return current==listener?answer:null;
     }
    }
   }
   catch(Exception)
   {
    // Stopped: a newer attempt, the app closing, or no answer in time.
    return current==listener?Answer("error","google_expired"):null;
   }
   finally{listener.Stop();if(current==listener)current=null;}
  }
  static Dictionary<string,string> Answer(string key,string value)
  {
   return new Dictionary<string,string>{{"code",key=="code"?value:""},{"error",key=="error"?value:""}};
  }
  static async Task<Dictionary<string,string>> ServeAsync(TcpClient client,string language)
  {
   var stream=client.GetStream();
   var buffer=new byte[8192];
   var text=new StringBuilder();
   // A browser may open a connection early and send nothing on it.
   var deadline=Task.Delay(5000);
   while(text.ToString().IndexOf("\r\n",StringComparison.Ordinal)<0&&text.Length<8192)
   {
    var read=stream.ReadAsync(buffer,0,buffer.Length);
    if(await Task.WhenAny(read,deadline)==deadline){client.Close();try{await read;}catch(Exception){}return null;}
    int count=await read;
    if(count==0)return null;
    text.Append(Encoding.ASCII.GetString(buffer,0,count));
   }
   var match=Regex.Match(text.ToString(),@"^GET /\?(code|error)=([^ &]+) HTTP/1\.[01]\r\n");
   string value=match.Success?Uri.UnescapeDataString(match.Groups[2].Value):"";
   bool good=match.Success&&Value.IsMatch(value);
   string body=good?Page(language,match.Groups[1].Value=="code"):"";
   var bytes=Encoding.UTF8.GetBytes(body);
   var head=Encoding.ASCII.GetBytes("HTTP/1.1 "+(good?"200 OK":"404 Not Found")+"\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "+bytes.Length+
    "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\nConnection: close\r\n\r\n");
   await stream.WriteAsync(head,0,head.Length);
   await stream.WriteAsync(bytes,0,bytes.Length);
   await stream.FlushAsync();
   return good?Answer(match.Groups[1].Value,value):null;
  }
  static string Page(string language,bool ok)
  {
   string title,text;
   if(language=="en"){title=ok?"Google sign-in is done":"Google sign-in was not completed";text="You can close this tab and return to Keyboard Heroes.";}
   else if(language=="de"){title=ok?"Google-Anmeldung abgeschlossen":"Google-Anmeldung nicht abgeschlossen";text="Du kannst diesen Tab schließen und zu Keyboard Heroes zurückkehren.";}
   else{title=ok?"Google girişi tamam":"Google girişi tamamlanmadı";text="Bu sekmeyi kapatıp Keyboard Heroes'a dönebilirsin.";}
   return "<!doctype html><html lang=\""+language+"\"><meta charset=\"utf-8\"><title>Keyboard Heroes</title><style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#12242c;color:#efdeb9;font:18px Segoe UI,Arial,sans-serif;text-align:center}h1{font-size:30px}</style><main><h1>"+title+"</h1><p>"+text+"</p></main></html>";
  }
 }
}
