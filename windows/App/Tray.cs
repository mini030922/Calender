using System.Runtime.InteropServices;

namespace Calender.App;

/// <summary>작업 표시줄 알림 영역의 아이콘. 창을 닫아도 앱은 여기에 남는다.</summary>
internal sealed class Tray : IDisposable
{
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct IconData
    {
        public int Size; public nint Window; public uint Id, Flags, Message; public nint Icon;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string Tip;
        public uint State, StateMask;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)] public string Info;
        public uint Version;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 64)] public string InfoTitle;
        public uint InfoFlags; public Guid Item; public nint BalloonIcon;
    }
    [StructLayout(LayoutKind.Sequential)] private struct Point { public int X, Y; }
    [DllImport("shell32.dll", CharSet = CharSet.Unicode)] private static extern bool Shell_NotifyIconW(uint message, ref IconData data);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern nint LoadImageW(nint instance, string name, uint type, int w, int h, uint flags);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern uint RegisterWindowMessageW(string name);
    [DllImport("user32.dll")] private static extern nint CreatePopupMenu();
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern bool AppendMenuW(nint menu, uint flags, nuint id, string? text);
    [DllImport("user32.dll")] private static extern int TrackPopupMenuEx(nint menu, uint flags, int x, int y, nint window, nint area);
    [DllImport("user32.dll")] private static extern bool DestroyMenu(nint menu);
    [DllImport("user32.dll")] private static extern bool GetCursorPos(out Point p);

    private const uint Callback = 0x8001;
    private readonly Native.Subclass hook;
    private readonly uint restarted = RegisterWindowMessageW("TaskbarCreated");
    private IconData data;

    public Tray(nint window, Action open, Action toggleWidget, Action sync, Action quit)
    {
        data = new()
        {
            Size = Marshal.SizeOf<IconData>(), Window = window, Id = 1, Flags = 7, Message = Callback, Tip = "캘린더", Info = "", InfoTitle = "",
            Icon = LoadImageW(0, Path.Combine(AppContext.BaseDirectory, "Assets", "app.ico"), 1, 32, 32, 0x10),
        };
        Shell_NotifyIconW(0, ref data);
        hook = new(window, (h, m, w, l, _, _) =>
        {
            if (m == restarted) Shell_NotifyIconW(0, ref data);
            if (m != Callback) return Native.DefSubclassProc(h, m, w, l);
            switch ((uint)l)
            {
                case 0x202 or 0x405: open(); break; // 아이콘 또는 알림을 눌렀을 때
                case 0x205:
                    var menu = CreatePopupMenu();
                    string?[] items = ["캘린더 열기", "위젯 켜기/끄기", "지금 동기화", null, "종료"];
                    for (var i = 0; i < items.Length; i++) AppendMenuW(menu, items[i] is null ? 0x800u : 0, (nuint)(i + 1), items[i]);
                    GetCursorPos(out var p);
                    Native.SetForegroundWindow(h);
                    var picked = TrackPopupMenuEx(menu, 0x100, p.X, p.Y, h, 0);
                    DestroyMenu(menu);
                    switch (picked) { case 1: open(); break; case 2: toggleWidget(); break; case 3: sync(); break; case 5: quit(); break; }
                    break;
            }
            return 0;
        });
    }

    /// <summary>Windows 알림. 별도 등록 없이 아이콘을 통해 띄운다.</summary>
    public bool Notify(string title, string text)
    {
        var note = data;
        note.Flags = 0x10; note.InfoFlags = 4; // 앱 아이콘을 함께 표시
        note.BalloonIcon = data.Icon;
        note.InfoTitle = Cut(title, 63); note.Info = Cut(text, 255);
        return Shell_NotifyIconW(1, ref note);
    }
    private static string Cut(string s, int max) => s.Length <= max ? s : s[..(max - 1)] + "…";

    public void Dispose() { Shell_NotifyIconW(2, ref data); hook.Dispose(); }
}
