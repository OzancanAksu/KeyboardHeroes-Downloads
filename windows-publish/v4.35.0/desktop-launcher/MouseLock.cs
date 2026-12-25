using System;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace KeyboardHeroesDesktop
{
 // Keeps the mouse on the game while it fills the screen, so a click at the edge
 // never lands on a second monitor. Windows drops the limit on its own when the
 // focus changes, so a timer sets it again, and only while the game is in front.
 internal sealed class MouseLock : IDisposable
 {
  [StructLayout(LayoutKind.Sequential)] struct Rect {public int Left,Top,Right,Bottom;}
  [DllImport("user32.dll")] static extern bool ClipCursor(ref Rect area);
  [DllImport("user32.dll",EntryPoint="ClipCursor")] static extern bool FreeCursor(IntPtr none);
  [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr window,out Rect area);
  [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] static extern IntPtr SetThreadDpiAwarenessContext(IntPtr context);
  static readonly IntPtr PerMonitor=new IntPtr(-3);
  readonly Form form;
  readonly Timer timer=new Timer{Interval=100};
  bool wanted,held;
  public MouseLock(Form form)
  {
   this.form=form;
   timer.Tick+=(s,e)=>Apply();
   form.Activated+=(s,e)=>Apply();
   form.Deactivate+=(s,e)=>Release();
   form.FormClosed+=(s,e)=>Dispose();
  }
  public bool Wanted
  {
   get{return wanted;}
   set{wanted=value;timer.Enabled=value;Apply();}
  }
  void Apply()
  {
   if(!wanted||!form.IsHandleCreated||form.WindowState==FormWindowState.Minimized||GetForegroundWindow()!=form.Handle){Release();return;}
   // Measure and limit in real pixels, whatever scaling the monitor uses.
   IntPtr before=IntPtr.Zero;
   try{before=SetThreadDpiAwarenessContext(PerMonitor);}catch(EntryPointNotFoundException){}
   try
   {
    Rect area;
    if(GetWindowRect(form.Handle,out area))held=ClipCursor(ref area)||held;
   }
   finally{if(before!=IntPtr.Zero)SetThreadDpiAwarenessContext(before);}
  }
  void Release()
  {
   if(!held)return;
   held=false;FreeCursor(IntPtr.Zero);
  }
  public void Dispose(){wanted=false;timer.Dispose();Release();}
 }
}
