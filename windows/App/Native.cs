using System.Runtime.InteropServices;

namespace Calender.App;

/// <summary>WinUI에 없는 창 다루기.</summary>
internal static partial class Native
{
    [LibraryImport("user32.dll")] public static partial uint GetDpiForWindow(nint h);
    [LibraryImport("user32.dll")][return: MarshalAs(UnmanagedType.Bool)] public static partial bool SetForegroundWindow(nint h);
    [LibraryImport("user32.dll")][return: MarshalAs(UnmanagedType.Bool)] private static partial bool SetWindowPos(nint h, nint after, int x, int y, int w, int hh, uint flags);
    [LibraryImport("user32.dll")][return: MarshalAs(UnmanagedType.Bool)] private static partial bool ReleaseCapture();
    [LibraryImport("user32.dll", EntryPoint = "SendMessageW")] private static partial nint SendMessage(nint h, uint m, nint w, nint l);
    [LibraryImport("user32.dll", EntryPoint = "SetWindowLongPtrW")] private static partial nint SetWindowLongPtr(nint h, int index, nint value);
    [LibraryImport("user32.dll", EntryPoint = "FindWindowW", StringMarshalling = StringMarshalling.Utf16)] private static partial nint FindWindow(string? cls, string? name);
    [LibraryImport("dwmapi.dll")] private static partial int DwmSetWindowAttribute(nint h, int attribute, in int value, int size);
    [DllImport("comctl32.dll")] private static extern bool SetWindowSubclass(nint h, SubclassProc proc, nuint id, nuint data);
    [DllImport("comctl32.dll")] private static extern bool RemoveWindowSubclass(nint h, SubclassProc proc, nuint id);
    [DllImport("comctl32.dll")] public static extern nint DefSubclassProc(nint h, uint m, nint w, nint l);
    public delegate nint SubclassProc(nint h, uint m, nint w, nint l, nuint id, nuint data);

    private const uint NoSize = 1, NoMove = 2, NoZOrder = 4, NoActivate = 0x10;
    private const nint Bottom = 1, TopMost = -1;

    public static double Scale(nint h) => GetDpiForWindow(h) / 96.0;
    public static void RoundCorners(nint h) => DwmSetWindowAttribute(h, 33, 2, 4); // Windows 11에서만 적용된다
    public static void Sink(nint h, bool onTop) => SetWindowPos(h, onTop ? TopMost : Bottom, 0, 0, 0, 0, NoSize | NoMove | NoActivate);
    public static void Drag(nint h) { ReleaseCapture(); SendMessage(h, 0xA1, 2, 0); }

    /// <summary>바탕화면 창을 주인으로 두어 "바탕화면 보기"를 눌러도 함께 남게 한다.</summary>
    public static void AttachToDesktop(nint h) { if (FindWindow("Progman", null) is var desktop and not 0) SetWindowLongPtr(h, -8, desktop); }

    [StructLayout(LayoutKind.Sequential)] private struct WindowPos { public nint Handle, After; public int X, Y, Width, Height; public uint Flags; }

    public sealed class Subclass : IDisposable
    {
        private readonly nint handle;
        private readonly SubclassProc proc; // 콜백이 수거되지 않도록 들고 있는다
        public Subclass(nint handle, SubclassProc proc) { (this.handle, this.proc) = (handle, proc); SetWindowSubclass(handle, proc, 1, 0); }
        public void Dispose() => RemoveWindowSubclass(handle, proc, 1);
    }

    /// <summary>눌러도 다른 창 위로 올라오지 않게 한다.</summary>
    public sealed class Hook(nint handle, Func<bool> atBottom) : IDisposable
    {
        private readonly Subclass inner = new(handle, (h, m, w, l, _, _) =>
        {
            if (m == 0x46 && atBottom())
            {
                var pos = Marshal.PtrToStructure<WindowPos>(l);
                if ((pos.Flags & NoZOrder) == 0) { pos.After = Bottom; Marshal.StructureToPtr(pos, l, false); }
            }
            return DefSubclassProc(h, m, w, l);
        });
        public void Dispose() => inner.Dispose();
    }
}
