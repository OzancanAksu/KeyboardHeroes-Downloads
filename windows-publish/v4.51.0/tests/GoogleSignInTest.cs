using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using KeyboardHeroesDesktop;

// Plays the browser: the sign-in must open the right page and accept only a real answer.
internal static class GoogleSignInTest
{
 static readonly string Challenge=new string('a',43);
 static void Check(bool ok,string what){if(!ok)throw new Exception("FAIL: "+what);Console.WriteLine("ok: "+what);}
 static int Port(string url){return int.Parse(System.Text.RegularExpressions.Regex.Match(url,@"[?&]port=(\d+)&").Groups[1].Value);}
 static string Get(int port,string path)
 {
  using(var client=new TcpClient("127.0.0.1",port))
  {
   var stream=client.GetStream();var ask=Encoding.ASCII.GetBytes("GET "+path+" HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
   stream.Write(ask,0,ask.Length);
   using(var reader=new StreamReader(stream,Encoding.UTF8))return reader.ReadToEnd();
  }
 }
 static Dictionary<string,string> Wait(Task<Dictionary<string,string>> task){if(!task.Wait(20000))throw new Exception("FAIL: no answer");return task.Result;}
 static int Main()
 {
  try
  {
   string opened=null;
   var google=new GoogleSignIn(url=>opened=url,TimeSpan.FromMinutes(1));
   var run=google.RunAsync("https://example.test/",Challenge,"en");
   Check(opened.StartsWith("https://example.test/auth/google?to=windows&port=")&&opened.EndsWith("&c="+Challenge+"&lang=en"),"the browser opens the sign-in page");
   Check(Get(Port(opened),"/favicon.ico").StartsWith("HTTP/1.1 404")&&!run.IsCompleted,"other requests are ignored");
   Check(Get(Port(opened),"/?code=%22%3E%3Cscript").StartsWith("HTTP/1.1 404")&&!run.IsCompleted,"broken answers are ignored");
   using(var silent=new TcpClient("127.0.0.1",Port(opened)))
   {
    string page=Get(Port(opened),"/?code=abc-1_2.def");
    Check(page.StartsWith("HTTP/1.1 200")&&page.Contains("return to Keyboard Heroes"),"a silent connection does not block the answer");
   }
   Check(Wait(run)["code"]=="abc-1_2.def","the code reaches the launcher");
   run=google.RunAsync("https://example.test/",Challenge,"tr");
   var second=google.RunAsync("https://example.test/",Challenge,"tr");
   Check(Wait(run)==null&&!second.IsCompleted,"a new attempt replaces the old one");
   Get(Port(opened),"/?error=cancelled");
   Check(Wait(second)["error"]=="cancelled","a cancelled sign-in is reported");
   run=google.RunAsync("https://example.test/",Challenge,"tr");
   using(var early=new TcpClient("127.0.0.1",Port(opened)))
   {
    Thread.Sleep(300);
    second=google.RunAsync("https://example.test/",Challenge,"tr");
    var late=Encoding.ASCII.GetBytes("GET /?code=old HTTP/1.1\r\n\r\n");
    early.GetStream().Write(late,0,late.Length);
    Check(Wait(run)==null&&!second.IsCompleted,"a late answer to a replaced attempt is dropped");
   }
   Check(Wait(google.RunAsync("https://example.test/","x&to=web","tr"))==null,"a strange request opens nothing");
   var impatient=new GoogleSignIn(url=>{},TimeSpan.FromMilliseconds(300));
   Check(Wait(impatient.RunAsync("https://example.test/",Challenge,"tr"))["error"]=="google_expired","waiting ends");
   var broken=new GoogleSignIn(url=>{throw new Exception("no browser");},TimeSpan.FromMinutes(1));
   Check(Wait(broken.RunAsync("https://example.test/",Challenge,"tr"))["error"]=="browser","a missing browser is reported");
   return 0;
  }
  catch(Exception ex){Console.WriteLine(ex.Message);return 1;}
 }
}
