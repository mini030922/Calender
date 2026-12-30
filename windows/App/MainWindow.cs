using Calender.Core;
using Microsoft.UI.Text;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;

namespace Calender.App;

/// <summary>큰 창. 왼쪽은 달력, 오른쪽은 고른 날의 일정과 리마인더.</summary>
public sealed partial class MainWindow : Window
{
    private readonly Store store;
    private readonly App? app;
    private readonly Grid root = new();
    private readonly MonthView month = new(compact: false);
    // 달력은 한 번만 붙이고 자리를 옮기지 않는다. 창이 뜨기 전에 떼었다 붙이면 실패한다.
    private readonly Grid header = new();
    private readonly Grid side = new();
    private DateOnly today = DateOnly.FromDateTime(DateTime.Now);
    private DateOnly selected;
    private DateOnly shown;
    private bool quitting, dialog;

    public nint Handle => WinRT.Interop.WindowNative.GetWindowHandle(this);
    public UIElement Root => root;

    public MainWindow(Store store, App? app, DateOnly? fakeToday = null)
    {
        (this.store, this.app) = (store, app);
        today = fakeToday ?? today;
        selected = today;
        shown = new(today.Year, today.Month, 1);
        Title = "캘린더";
        Content = root;
        var scale = Native.Scale(Handle);
        AppWindow.Resize(new((int)(1180 * scale), (int)(780 * scale)));
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "Assets", "app.ico"));
        // 닫아도 트레이에 남아 위젯과 동기화를 유지한다.
        AppWindow.Closing += (_, e) => { if (quitting) return; e.Cancel = true; AppWindow.Hide(); };
        root.ColumnDefinitions.Add(new() { Width = Ui.Star });
        root.ColumnDefinitions.Add(new() { Width = new(360) });
        root.RowDefinitions.Add(new() { Height = Ui.Auto }); root.RowDefinitions.Add(new() { Height = Ui.Star });
        month.Margin = new(16, 8, 12, 12);
        header.At(0, 0, 2).In(root); month.At(0, 1).In(root); side.At(1, 1).In(root);
        AppWindow.TitleBar.PreferredTheme = TitleBarTheme.UseDefaultAppMode;
        root.ActualThemeChanged += (_, _) => Refresh();
        root.PointerWheelChanged += (_, e) => { if (e.GetCurrentPoint(month) is { } at && at.Position.X < month.ActualWidth) Move(at.Properties.MouseWheelDelta < 0 ? 1 : -1); };
        month.Picked += d => { selected = d; Go(d); };
        month.Opened += d => Edit(Editors.NewEvent(d), true);
        if (app is not null) { app.Sync.StateChanged += Refresh; app.Updater.Changed += Refresh; }
        Key(Windows.System.VirtualKey.PageUp, () => Move(-1));
        Key(Windows.System.VirtualKey.PageDown, () => Move(1));
        Key(Windows.System.VirtualKey.N, () => Edit(Editors.NewEvent(selected), true), Windows.System.VirtualKeyModifiers.Control);
        Refresh();
    }

    private void Key(Windows.System.VirtualKey key, Action act, Windows.System.VirtualKeyModifiers with = Windows.System.VirtualKeyModifiers.None)
    {
        var k = new KeyboardAccelerator { Key = key, Modifiers = with };
        k.Invoked += (_, e) => { e.Handled = true; act(); };
        root.KeyboardAccelerators.Add(k);
        root.KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;
    }

    public void Open()
    {
        AppWindow.Show();
        if (AppWindow.Presenter is OverlappedPresenter { State: OverlappedPresenterState.Minimized } p) p.Restore();
        Activate();
        Native.SetForegroundWindow(Handle);
        if (app is not null) _ = app.Sync.Run(false);
    }

    public void Quit() { quitting = true; Close(); }

    public void DayChanged(DateOnly before, DateOnly now) { today = now; if (selected == before) { selected = now; Go(now); } }

    private void Move(int months) { shown = shown.AddMonths(months); app?.Sync.View(shown); Refresh(); }
    private void Go(DateOnly day) { shown = new(day.Year, day.Month, 1); app?.Sync.View(shown); Refresh(); }

    public async void Edit(CalEvent e, bool isNew) => await Ask(() => Editors.Event(root.XamlRoot, root.ActualTheme, store, e, isNew));
    public async void Edit(Todo t, bool isNew) => await Ask(() => Editors.Todo(root.XamlRoot, root.ActualTheme, store, t, today, isNew));
    public async void OpenSettings() { if (app is not null) await Ask(() => SettingsDialog.Show(root.XamlRoot, root.ActualTheme, store, app)); }
    private async Task Ask(Func<Task> show)
    {
        if (dialog) return;
        dialog = true;
        try { await show(); } catch (Exception e) { App.Log(e); } finally { dialog = false; }
    }

    public void Refresh()
    {
        var p = Palette.For(root.ActualTheme);
        var (events, todos) = (store.Events(shown.AddDays(-7), shown.AddDays(45)), store.Todos());
        root.Background = Ui.Brush(p.Bg);
        header.Children.Clear();
        Header(p).In(header);
        TitleBar(p);
        month.Show(shown.Year, shown.Month, events, todos, today, selected, p);
        side.Children.Clear();
        Side(store.Events(selected, selected), todos, p).In(side);
    }

    /// <summary>제목 표시줄을 달의 색과 이어지게 칠한다.</summary>
    private void TitleBar(Palette p)
    {
        var (head, white, bar) = (MonthColor.Head(shown.Month, p.Dark), Microsoft.UI.Colors.White, AppWindow.TitleBar);
        bar.BackgroundColor = bar.InactiveBackgroundColor = bar.ButtonBackgroundColor = bar.ButtonInactiveBackgroundColor = head;
        bar.ForegroundColor = bar.ButtonForegroundColor = bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = white;
        bar.InactiveForegroundColor = bar.ButtonInactiveForegroundColor = MonthColor.HeadSub(shown.Month, p.Dark);
        bar.ButtonHoverBackgroundColor = MonthColor.Mix(head, white, .18); bar.ButtonPressedBackgroundColor = MonthColor.Mix(head, white, .28);
    }

    private Grid Header(Palette p)
    {
        var (white, sub) = (Microsoft.UI.Colors.White, MonthColor.HeadSub(shown.Month, p.Dark));
        var g = Ui.Columns(Ui.Auto, Ui.Auto, Ui.Auto, Ui.Star, Ui.Auto, Ui.Auto, Ui.Auto);
        g.Background = Ui.Brush(MonthColor.Head(shown.Month, p.Dark)); g.Height = 96; g.Padding = new(16, 0, 20, 0);
        var title = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 12 };
        Ui.Number($"{shown.Month}", 72, white).In(title);
        Ui.Number($"월, {shown.Year}", 24, sub).In(title);
        var pick = Ui.Plain(title, $"{shown.Year}년 {shown.Month}월, 다른 달로 이동", () => { }).At(0).In(g);
        pick.Flyout = MonthPicker(p);
        Ui.Plain(Ui.Icon("\uE76B", 14, white), "이전 달", () => Move(-1)).At(1).In(g);
        Ui.Plain(Ui.Icon("\uE76C", 14, white), "다음 달", () => Move(1)).At(2).In(g);
        if (selected != today || shown.Month != today.Month || shown.Year != today.Year)
            Ui.Plain(Ui.Text("오늘", 15, white, FontWeights.SemiBold), "오늘로 이동", () => { selected = today; Go(today); }).At(4).In(g);
        if (app is not null)
        {
            var icon = new Grid();
            Ui.Icon("\uE895", 17, white).In(icon);
            if (app.Sync.Error is not null) new Border { Width = 11, Height = 11, CornerRadius = new(6), Background = Ui.Brush(Label.Due.Soft(p)), BorderBrush = Ui.Brush(white), BorderThickness = new(1.5), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new(0, -4, -6, 0) }.In(icon);
            Ui.Plain(icon, app.Sync.Error is null ? "설정과 동기화" : "동기화를 확인해 주세요", OpenSettings).At(6).In(g);
            if (app.Updater.Available is { } v) Ui.Plain(Ui.Text("업데이트", 15, white, FontWeights.SemiBold), $"새 버전 {v} 보기", OpenSettings).At(5).In(g);
        }
        return g;
    }

    private Flyout MonthPicker(Palette p)
    {
        var fly = new Flyout();
        var year = shown.Year;
        var body = new StackPanel { Spacing = 8, Width = 260 };
        void Fill()
        {
            body.Children.Clear();
            var top = Ui.Columns(Ui.Auto, Ui.Star, Ui.Auto).In(body);
            Ui.Plain(Ui.Icon("\uE76B", 13, p.Ink), "이전 해", () => { year--; Fill(); }).At(0).In(top);
            Ui.Text($"{year}년", 16, p.Ink, FontWeights.SemiBold).At(1).In(top).HorizontalAlignment = HorizontalAlignment.Center;
            Ui.Plain(Ui.Icon("\uE76C", 13, p.Ink), "다음 해", () => { year++; Fill(); }).At(2).In(top);
            for (var r = 0; r < 4; r++)
            {
                var row = Ui.Columns(Ui.Star, Ui.Star, Ui.Star).In(body);
                for (var c = 0; c < 3; c++)
                {
                    var m = r * 3 + c + 1;
                    var here = m == shown.Month && year == shown.Year;
                    var b = Ui.Plain(Ui.Text($"{m}월", 15, here ? p.OnAccent : p.Ink, FontWeights.Medium), $"{year}년 {m}월", () =>
                    {
                        fly.Hide();
                        var first = new DateOnly(year, m, 1);
                        selected = first.Year == today.Year && first.Month == today.Month ? today : first;
                        Go(first);
                    }).At(c).In(row);
                    b.HorizontalAlignment = HorizontalAlignment.Stretch; b.MinHeight = 44;
                    if (here) b.Background = Ui.Brush(p.Accent);
                }
            }
        }
        Fill();
        fly.Content = body;
        return fly;
    }

    private Border Side(List<CalEvent> events, List<Todo> todos, Palette p)
    {
        var list = new StackPanel { Spacing = 2, Padding = new(14, 18, 14, 16) };
        var head = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Margin = new(8, 0, 0, 12) }.In(list);
        Ui.Number($"{selected.Day}일 {Core.Text.Weekday(selected)}", 24, p.Ink).In(head);
        if (Core.Text.Relative(selected, today) is { } near) Ui.Text(near, 14, p.Accent, FontWeights.Medium).In(head);

        Lists.Section("일정", p, "일정 추가 (Ctrl+N)", () => Edit(Editors.NewEvent(selected), true)).In(list);
        var day = events.On(selected);
        if (day.Count == 0) Lists.Empty("일정이 없어요", p).In(list);
        foreach (var e in day) Lists.Event(e, selected, p, () => Edit(e, false)).In(list);

        new Border { Height = 20 }.In(list);
        var isToday = selected == today;
        Lists.Section("리마인더", p, "리마인더 추가", () => Edit(new Todo(Guid.NewGuid().ToString(), "", isToday ? null : selected), true)).In(list);
        void Tasks(List<Todo> items) { foreach (var t in items) Lists.Task(t, today, selected, p, () => store.Toggle(t.Id), () => Edit(t, false)).In(list); }
        var now = isToday ? todos.ForToday(today) : todos.On(selected);
        if (now.Count == 0) Lists.Empty("할 일이 없어요", p).In(list);
        Tasks(now);
        var later = isToday ? todos.Upcoming(today) : [];
        if (later.Count > 0) { var t = Ui.Text("예정", 13.5, p.Sub, FontWeights.SemiBold).In(list); t.Margin = new(8, 18, 0, 6); Tasks(later); }
        return new() { BorderBrush = Ui.Brush(p.Line), BorderThickness = new(1, 0, 0, 0), Child = new ScrollViewer { Content = list } };
    }
}
