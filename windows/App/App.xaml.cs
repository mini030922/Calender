using Calender.Core;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.Windows.AppNotifications;
using Microsoft.Windows.AppNotifications.Builder;

namespace Calender.App;

public static class Program
{
    private const string ShowEvent = @"Local\Calender.Show";

    [STAThread]
    public static void Main(string[] args)
    {
        WinRT.ComWrappersSupport.InitializeComWrappers();
        var shots = Array.IndexOf(args, "--shots") is >= 0 and var i && i + 1 < args.Length ? args[i + 1] : null;
        // 이미 떠 있으면 그 창을 보여 주고 끝낸다.
        using var show = new EventWaitHandle(false, EventResetMode.AutoReset, ShowEvent, out var first);
        if (!first && shots is null) { show.Set(); return; }
        Application.Start(start =>
        {
            SynchronizationContext.SetSynchronizationContext(new DispatcherQueueSynchronizationContext(DispatcherQueue.GetForCurrentThread()));
            _ = new App(args.Contains("--background"), shots, show);
        });
    }
}

public partial class App : Application
{
    private readonly bool background;
    private readonly string? shots;
    private readonly EventWaitHandle show;
    private DispatcherQueue queue = null!;
    private MainWindow? main;
    private WidgetWindow? widget;
    private Tray? tray;
    private Store store = null!;
    private DateTimeOffset checkedAt = DateTimeOffset.UtcNow;
    private DateOnly today = DateOnly.FromDateTime(DateTime.Now);

    public SyncCenter Sync { get; private set; } = null!;
    public Settings Settings { get; private set; } = null!;

    public App(bool background, string? shots, EventWaitHandle show)
    {
        (this.background, this.shots, this.show) = (background, shots, show);
        InitializeComponent();
        // 창을 모두 닫아도 트레이에 남는다. 끝내기는 트레이 메뉴에서만 한다.
        DispatcherShutdownMode = DispatcherShutdownMode.OnExplicitShutdown;
        UnhandledException += (_, e) => Log(e.Exception);
    }

    public static string DataFolder => Directory.CreateDirectory(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Calender")).FullName;

    public static void Log(Exception e)
    {
        try { File.AppendAllText(Path.Combine(DataFolder, "error.log"), $"{DateTime.Now:s} {e}\n"); } catch (IOException) { }
    }

    protected override async void OnLaunched(LaunchActivatedEventArgs args)
    {
        queue = DispatcherQueue.GetForCurrentThread();
        if (shots is not null) { Environment.ExitCode = await Shots.Take(shots) ? 0 : 1; Exit(); return; }

        Settings = Settings.Load();
        store = new Store(Path.Combine(DataFolder, "calendar.db"));
        Sync = new SyncCenter(store, queue);
        main = new MainWindow(store, this);
        tray = new Tray(main.Handle, OpenMain, ToggleWidget, () => _ = Sync.Run(true), Quit);
        if (Settings.WidgetVisible) ShowWidget();
        if (!background) OpenMain();

        try { AppNotificationManager.Default.NotificationInvoked += (_, _) => queue.TryEnqueue(OpenMain); AppNotificationManager.Default.Register(); }
        catch (Exception e) { Log(e); }
        store.Changed += () => queue.TryEnqueue(Refresh);
        ThreadPool.RegisterWaitForSingleObject(show, (_, _) => queue.TryEnqueue(OpenMain), null, -1, false);

        var tick = queue.CreateTimer();
        tick.Interval = TimeSpan.FromSeconds(20);
        tick.Tick += (_, _) => Tick();
        tick.Start();
        Sync.Start();
    }

    private void Refresh() { main?.Refresh(); widget?.Refresh(); }

    /// <summary>날짜가 바뀌면 다시 그리고, 때가 된 알림을 띄운다. 바뀐 것이 없으면 아무것도 그리지 않는다.</summary>
    private void Tick()
    {
        var day = DateOnly.FromDateTime(DateTime.Now);
        if (day != today) { main?.DayChanged(today, day); today = day; Refresh(); }
        var now = DateTimeOffset.UtcNow;
        foreach (var e in Rules.DueReminders(store.Events(), checkedAt, now, TimeZoneInfo.Local)) Notify(e, day);
        checkedAt = now;
    }

    private static void Notify(CalEvent e, DateOnly today)
    {
        try
        {
            var time = e.AllDay ? "종일" : Core.Text.Clock(e.Start!.Value, Ui.Is24);
            var text = $"{Core.Text.Relative(e.Date, today) ?? Core.Text.Short(e.Date)} {time}";
            var builder = new AppNotificationBuilder().AddText(e.Name).AddText(text);
            if (e.Note.Length > 0) builder.AddText(e.Note.Split('\n')[0]);
            AppNotificationManager.Default.Show(builder.BuildNotification());
        }
        catch (Exception x) { Log(x); }
    }

    public void OpenMain() => main?.Open();
    /// <summary>위젯에서 추가나 고치기를 누르면 큰 창을 열어 처리한다.</summary>
    public void OpenMainThen(Action<MainWindow> act) { if (main is null) return; main.Open(); queue.TryEnqueue(DispatcherQueuePriority.Low, () => act(main)); }

    public void ToggleWidget()
    {
        Settings.WidgetVisible = widget is null;
        Settings.Save();
        if (widget is null) ShowWidget(); else { widget.Close(); widget = null; }
    }

    private void ShowWidget() { widget = new WidgetWindow(store, this); widget.Open(); }
    public void WidgetSettingsChanged() { Settings.Save(); widget?.ApplySettings(); }

    private void Quit() { tray?.Dispose(); widget?.Close(); main?.Quit(); store.Dispose(); Exit(); }
}
