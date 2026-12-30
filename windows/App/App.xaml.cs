using Calender.Core;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;

namespace Calender.App;

public static class Program
{
    private const string ShowEvent = @"Local\Calender.Show";

    [STAThread]
    public static void Main(string[] args)
    {
        // 설치와 업데이트 도중에 불린 경우를 먼저 처리한다.
        Velopack.VelopackApp.Build().OnBeforeUninstallFastCallback(_ => Settings.StartWithWindows = false).Run();
        WinRT.ComWrappersSupport.InitializeComWrappers();
        var shots = Array.IndexOf(args, "--shots") is >= 0 and var i && i + 1 < args.Length ? args[i + 1] : null;
        // 이미 떠 있으면 그 창을 보여 주고 끝낸다.
        using var show = new EventWaitHandle(false, EventResetMode.AutoReset, ShowEvent, out var first);
        if (!first && shots is null) { show.Set(); return; }
        Application.Start(start =>
        {
            SynchronizationContext.SetSynchronizationContext(new DispatcherQueueSynchronizationContext(DispatcherQueue.GetForCurrentThread()));
            _ = new App(args.Contains("--background"), args.Contains("--update-now"), shots, show);
        });
    }
}

public partial class App : Application
{
    private readonly bool background, updateNow;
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
    public Updater Updater { get; private set; } = null!;
    private DateTime updateChecked = DateTime.MinValue;
    private string? announced;

    public App(bool background, bool updateNow, string? shots, EventWaitHandle show)
    {
        (this.background, this.updateNow, this.shots, this.show) = (background, updateNow, shots, show);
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
        Accent();
        if (shots is not null) { Environment.ExitCode = await Shots.Take(shots) ? 0 : 1; Exit(); return; }

        Settings = Settings.Load();
        store = new Store(Path.Combine(DataFolder, "calendar.db"));
        Sync = new SyncCenter(store, queue);
        Updater = new Updater(queue);
        main = new MainWindow(store, this);
        tray = new Tray(main.Handle, OpenMain, ToggleWidget, () => _ = Sync.Run(true), Quit);
        if (Settings.WidgetVisible) ShowWidget();
        if (!background) OpenMain();

        store.Changed += () => queue.TryEnqueue(Refresh);
        ThreadPool.RegisterWaitForSingleObject(show, (_, _) => queue.TryEnqueue(OpenMain), null, -1, false);

        var tick = queue.CreateTimer();
        tick.Interval = TimeSpan.FromSeconds(20);
        tick.Tick += (_, _) => Tick();
        tick.Start();
        Sync.Start();
        if (Settings.StartWithWindows) Settings.StartWithWindows = true; // 앱을 옮겼거나 새로 설치했으면 경로를 맞춘다
        if (updateNow) { await Updater.Check(); await Updater.Install(Quit); }
    }

    /// <summary>체크 상자와 기본 버튼도 이번 달의 색을 쓴다. 생성자에서는 자원을 건드리면 앱이 꺼진다.</summary>
    private void Accent()
    {
        var month = DateTime.Now.Month;
        var (light, dark) = (MonthColor.Accent(month, false), MonthColor.Accent(month, true));
        var colors = new ResourceDictionary();
        colors.ThemeDictionaries["Light"] = new ResourceDictionary
        {
            ["ContentDialogBackground"] = Ui.Brush(Palette.For(ElementTheme.Light).Surface), ["ContentDialogTopOverlay"] = Ui.Brush(Palette.For(ElementTheme.Light).Bg), ["ContentDialogBorderBrush"] = Ui.Brush(Palette.For(ElementTheme.Light).Line),
            ["SystemAccentColor"] = light, ["SystemAccentColorDark1"] = light, ["SystemAccentColorDark2"] = MonthColor.Mix(light, Microsoft.UI.Colors.Black, .25),
        };
        colors.ThemeDictionaries["Dark"] = new ResourceDictionary
        {
            ["ContentDialogBackground"] = Ui.Brush(Palette.For(ElementTheme.Dark).Bg), ["ContentDialogTopOverlay"] = Ui.Brush(Palette.For(ElementTheme.Dark).Surface), ["ContentDialogBorderBrush"] = Ui.Brush(Palette.For(ElementTheme.Dark).Line),
            ["SystemAccentColor"] = dark, ["SystemAccentColorLight2"] = dark, ["SystemAccentColorLight3"] = MonthColor.Mix(dark, Microsoft.UI.Colors.White, .5),
        };
        Resources.MergedDictionaries.Add(colors);
    }

    public void InstallUpdate() => _ = Updater.Install(Quit);

    /// <summary>하루 한 번 새 버전을 확인하고, 버전마다 한 번만 알린다.</summary>
    private async Task CheckUpdate()
    {
        updateChecked = DateTime.Now;
        await Updater.Check();
        if (Updater.Available is not { } v || v == announced) return;
        announced = v;
        tray?.Notify($"새 버전 {v}", "캘린더 설정에서 업데이트할 수 있어요.");
    }

    /// <summary>화면 검사용으로 설정과 동기화만 준비한다.</summary>
    internal void Prepare(Store s) { Settings = new(); Sync = new SyncCenter(s, queue); Updater = new Updater(queue); }

    private void Refresh() { main?.Refresh(); widget?.Refresh(); }

    /// <summary>날짜가 바뀌면 다시 그리고, 때가 된 알림을 띄운다. 바뀐 것이 없으면 아무것도 그리지 않는다.</summary>
    private void Tick()
    {
        var day = DateOnly.FromDateTime(DateTime.Now);
        if (day != today) { main?.DayChanged(today, day); today = day; Refresh(); }
        var now = DateTimeOffset.UtcNow;
        foreach (var e in Rules.DueReminders(store.Events(day.AddDays(-2), day.AddDays(10)), checkedAt, now, TimeZoneInfo.Local)) Notify(e, day);
        checkedAt = now;
        if (DateTime.Now - updateChecked > TimeSpan.FromDays(1)) _ = CheckUpdate();
    }

    private void Notify(CalEvent e, DateOnly today)
    {
        var time = e.AllDay ? "종일" : Core.Text.Clock(e.Start!.Value, Ui.Is24);
        var text = $"{Core.Text.Relative(e.Date, today) ?? Core.Text.Short(e.Date)} {time}";
        if (e.Note.Length > 0) text += "\n" + e.Note.Split('\n')[0];
        if (tray?.Notify(e.Name, text) != true) Log(new InvalidOperationException("알림을 띄우지 못했어요"));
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
