using Calender.Core;
using Microsoft.UI.Composition;
using Microsoft.UI.Composition.SystemBackdrops;
using Microsoft.UI.Text;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Windows.Graphics;
using WinRT;

namespace Calender.App;

/// <summary>바탕화면에 붙어 있는 위젯. 1쪽은 오늘의 일정과 리마인더, 2쪽은 월간 달력.</summary>
public sealed partial class WidgetWindow : Window
{
    private readonly Store store;
    private readonly App? app;
    private readonly Settings settings;
    private readonly Grid root = new();
    private readonly MonthView month = new(compact: true);
    private readonly nint handle;
    private readonly DateOnly? fakeToday;
    private DesktopAcrylicController? acrylic;
    private SystemBackdropConfiguration? backdrop;
    private Native.Hook? hook;
    private Microsoft.UI.Dispatching.DispatcherQueueTimer? save;

    public UIElement Root => root;

    public WidgetWindow(Store store, App? app, DateOnly? fakeToday = null, int page = 0)
    {
        (this.store, this.app, this.fakeToday) = (store, app, fakeToday);
        settings = app?.Settings ?? new Settings { WidgetPage = page };
        Title = "캘린더 위젯";
        Content = root;
        handle = WinRT.Interop.WindowNative.GetWindowHandle(this);
        AppWindow.IsShownInSwitchers = false;
        var presenter = OverlappedPresenter.Create();
        presenter.SetBorderAndTitleBar(true, false);
        presenter.IsMaximizable = presenter.IsMinimizable = false;
        AppWindow.SetPresenter(presenter);
        Native.RoundCorners(handle);
        root.ActualThemeChanged += (_, _) => { ApplySettings(); Refresh(); };
        Closed += (_, _) => { hook?.Dispose(); acrylic?.Dispose(); acrylic = null; };
        Place();
        if (app is null) { Refresh(); return; }
        hook = new Native.Hook(handle, () => !settings.WidgetOnTop);
        Native.AttachToDesktop(handle);
        save = DispatcherQueue.CreateTimer(); save.Interval = TimeSpan.FromMilliseconds(600); save.IsRepeating = false;
        save.Tick += (_, _) => { var (at, size) = (AppWindow.Position, AppWindow.Size); settings.WidgetBounds = [at.X, at.Y, size.Width, size.Height]; settings.Save(); };
        AppWindow.Changed += (_, e) => { if (e.DidPositionChange || e.DidSizeChange) { save.Stop(); save.Start(); } };
        month.Opened += _ => app.OpenMain();
        ApplySettings();
        Refresh();
    }

    /// <summary>저장한 자리에 놓는다. 그 모니터가 없으면 주 모니터 오른쪽 위로 옮긴다.</summary>
    private void Place()
    {
        var scale = Native.Scale(handle);
        if (settings.WidgetBounds is [var x, var y, var w, var h] && w > 100 && h > 100)
        {
            var saved = new RectInt32(x, y, w, h);
            var area = DisplayArea.GetFromRect(saved, DisplayAreaFallback.None)?.WorkArea;
            if (area is { } a && x < a.X + a.Width - 40 && y < a.Y + a.Height - 40 && x + w > a.X + 40 && y >= a.Y - 10) { AppWindow.MoveAndResize(saved); return; }
        }
        var work = DisplayArea.Primary.WorkArea;
        var (width, height, gap) = ((int)(380 * scale), (int)(520 * scale), (int)(24 * scale));
        AppWindow.MoveAndResize(new(work.X + work.Width - width - gap, work.Y + gap, width, height));
    }

    public void Open() { AppWindow.Show(false); Native.Sink(handle, settings.WidgetOnTop); }

    public void ApplySettings()
    {
        var p = Palette.For(root.ActualTheme);
        if (AppWindow.Presenter is OverlappedPresenter o) { o.IsResizable = !settings.WidgetLocked; o.IsAlwaysOnTop = settings.WidgetOnTop; }
        Native.Sink(handle, settings.WidgetOnTop);
        if (settings.WidgetOpacity >= 100 || !DesktopAcrylicController.IsSupported())
        {
            acrylic?.Dispose(); acrylic = null;
            root.Background = Ui.Brush(p.Bg);
            return;
        }
        root.Background = Ui.Clear;
        if (acrylic is null)
        {
            // 다른 창을 쓰는 동안에도 비쳐 보이도록 항상 활성 상태로 둔다.
            backdrop = new() { IsInputActive = true };
            acrylic = new();
            acrylic.AddSystemBackdropTarget(this.As<ICompositionSupportsSystemBackdrop>());
            acrylic.SetSystemBackdropConfiguration(backdrop);
        }
        backdrop!.Theme = p.Dark ? SystemBackdropTheme.Dark : SystemBackdropTheme.Light;
        var strength = settings.WidgetOpacity / 100f;
        acrylic.TintColor = acrylic.FallbackColor = p.Bg;
        acrylic.TintOpacity = strength;
        acrylic.LuminosityOpacity = strength * .9f;
    }

    public void Refresh()
    {
        var p = Palette.For(root.ActualTheme);
        var today = fakeToday ?? DateOnly.FromDateTime(DateTime.Now);
        var (events, todos) = (store.Events(new DateOnly(today.Year, today.Month, 1).AddDays(-7), new DateOnly(today.Year, today.Month, 1).AddDays(45)), store.Todos());
        if (app is null) root.Background = Ui.Brush(p.Bg);
        root.Children.Clear(); root.RowDefinitions.Clear();
        foreach (var h in new[] { Ui.Auto, Ui.Star, Ui.Auto }) root.RowDefinitions.Add(new() { Height = h });

        var (headColor, sub) = (MonthColor.Head(today.Month, p.Dark), MonthColor.HeadSub(today.Month, p.Dark));
        var head = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Height = 60, Padding = new(20, 0, 12, 14), Background = Ui.Brush(headColor) }.At(0, 0).In(root);
        var calendar = settings.WidgetPage == 1;
        Ui.Number(calendar ? $"{today.Month}월" : $"{today.Day}일", 36, Microsoft.UI.Colors.White).In(head);
        Ui.Number(calendar ? $"{today.Year}" : Core.Text.Weekday(today), 17, sub).In(head);
        // 맨 위를 끌면 옮길 수 있다.
        head.PointerPressed += (_, e) => { if (!settings.WidgetLocked && e.GetCurrentPoint(head).Properties.IsLeftButtonPressed) Native.Drag(handle); };
        head.DoubleTapped += (_, _) => app?.OpenMain();

        if (calendar)
        {
            month.Margin = new(8, 4, 8, 0);
            month.At(0, 1).In(root);
            month.Show(today.Year, today.Month, events, todos, today, null, p);
        }
        else Today(events, todos, today, p).At(0, 1).In(root);

        var tabs = Ui.Columns(Ui.Star, Ui.Star).At(0, 2).In(root);
        Tab("오늘", 0, p).At(0).In(tabs); Tab("달력", 1, p).At(1).In(tabs);
    }

    private ScrollViewer Today(List<CalEvent> events, List<Todo> todos, DateOnly today, Palette p)
    {
        var list = new StackPanel { Spacing = 1, Padding = new(12, 6, 12, 8) };
        void Main(Action<MainWindow> act) => app?.OpenMainThen(act);
        Lists.Section("일정", p, "일정 추가", () => Main(m => m.Edit(Editors.NewEvent(today), true))).In(list);
        var now = events.On(today);
        if (now.Count == 0) Lists.Empty("오늘 일정이 없어요", p).In(list);
        foreach (var e in now) Lists.Event(e, today, p, () => Main(m => m.Edit(e, false))).In(list);
        new Border { Height = 10 }.In(list);
        Lists.Section("리마인더", p, "리마인더 추가", () => Main(m => m.Edit(new Todo(Guid.NewGuid().ToString(), ""), true))).In(list);
        var tasks = todos.ForToday(today);
        if (tasks.Count == 0) Lists.Empty("할 일이 없어요", p).In(list);
        foreach (var t in tasks) Lists.Task(t, today, today, p, () => store.Toggle(t.Id), () => Main(m => m.Edit(t, false))).In(list);
        return new() { Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
    }

    private Button Tab(string name, int page, Palette p)
    {
        var on = settings.WidgetPage == page;
        var s = new StackPanel { Spacing = 3 };
        Ui.Text(name, 14, on ? p.Accent : p.Sub, on ? FontWeights.SemiBold : FontWeights.Medium).In(s).HorizontalAlignment = HorizontalAlignment.Center;
        new Border { Width = 20, Height = 3, CornerRadius = new(1.5), Background = on ? Ui.Brush(p.Accent) : Ui.Clear }.In(s);
        var b = Ui.Plain(s, name, () => { settings.WidgetPage = page; if (app is not null) settings.Save(); Refresh(); });
        b.HorizontalAlignment = HorizontalAlignment.Stretch;
        return b;
    }
}
