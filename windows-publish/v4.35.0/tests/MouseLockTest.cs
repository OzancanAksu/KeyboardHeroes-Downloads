using System;
using System.Drawing;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;
using KeyboardHeroesDesktop;

// Moves the real mouse of the test machine: held inside the game window only
// while the lock is wanted and that window is in front.
internal static class MouseLockTest
{
 [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr window);
 [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
 [DllImport("user32.dll")] static extern void keybd_event(byte key,byte scan,uint flags,UIntPtr extra);
 static void Pump(int ms){var end=DateTime.UtcNow.AddMilliseconds(ms);while(DateTime.UtcNow<end){Application.DoEvents();Thread.Sleep(10);}}
 static void Front(Form form)
 {
  for(int i=0;i<20&&GetForegroundWindow()!=form.Handle;i++)
  {
   keybd_event(0x12,0,0,UIntPtr.Zero);SetForegroundWindow(form.Handle);keybd_event(0x12,0,2,UIntPtr.Zero);Pump(100);
  }
  if(GetForegroundWindow()!=form.Handle)throw new Exception("test window did not come to the front");
 }
 static readonly Point Outside=new Point(700,500);
 static bool Escapes(){Cursor.Position=new Point(200,200);Cursor.Position=Outside;return Cursor.Position==Outside;}
 static void Check(bool ok,string what){if(!ok)throw new Exception("FAIL: "+what);Console.WriteLine("ok: "+what);}
 static Form Window(int x,int y)
 {
  var form=new Form{FormBorderStyle=FormBorderStyle.None,StartPosition=FormStartPosition.Manual,Bounds=new Rectangle(x,y,300,250),TopMost=true};
  form.Show();return form;
 }
 [STAThread] static int Main()
 {
  try
  {
   var game=Window(100,100);var other=Window(500,100);
   using(var mouse=new MouseLock(game))
   {
    Front(game);
    Check(Escapes(),"the mouse is free in a window");
    mouse.Wanted=true;Pump(250);
    Check(!Escapes()&&game.Bounds.Contains(Cursor.Position),"full screen keeps the mouse on the game");
    Front(other);Pump(250);
    Check(Escapes(),"switching to another window frees the mouse");
    Front(game);Pump(250);
    Check(!Escapes(),"coming back holds it again");
    mouse.Wanted=false;Pump(250);
    Check(Escapes(),"leaving full screen frees the mouse");
    mouse.Wanted=true;Pump(250);
    game.Close();Pump(250);
    Check(Escapes(),"closing the game frees the mouse");
   }
   return 0;
  }
  catch(Exception ex){Console.WriteLine(ex.Message);return 1;}
 }
}
