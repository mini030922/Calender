using Calender.Core;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;

namespace Calender.App;

public static class SettingsDialog
{
    private const string DefaultRepo = "mini030922/Calender_data";

    public static async Task Show(XamlRoot root, ElementTheme theme, Store store, App app)
    {
        var body = new StackPanel { Spacing = 10, Width = 420 };
        void Fill() => Build(body, Palette.For(theme), store, app, Fill);
        app.Sync.StateChanged += Fill;
        app.Updater.Changed += Fill;
        Fill();
        try
        {
            await new ContentDialog { XamlRoot = root, RequestedTheme = theme, Title = "설정", CloseButtonText = "닫기", Content = new ScrollViewer { Content = body, Padding = new(0, 0, 16, 0) } }.ShowAsync();
        }
        finally { app.Sync.StateChanged -= Fill; app.Updater.Changed -= Fill; }
    }

    private static void Build(StackPanel body, Palette p, Store store, App app, Action fill)
    {
        body.Children.Clear();
        var (sync, set) = (app.Sync, app.Settings);
        if (app.Updater.Available is not null) Update(body, p, app);
        Ui.Text("동기화", 16, p.Ink, FontWeights.SemiBold).In(body);
        if (sync.Repo is not null)
        {
            Ui.Text(sync.Running ? "맞추는 중" : sync.Error is not null ? "확인이 필요해요" : sync.Last is null ? "아직 맞추지 않았어요" : "모두 맞췄어요", 15, sync.Error is null ? p.Ink : p.Sunday, FontWeights.Medium).In(body);
            if (sync.Error is not null) Wrap(Ui.Text(sync.Error, 13, p.Sunday)).In(body);
            Info("저장소", sync.Repo, p).In(body);
            Info("마지막 동기화", sync.Last is { } t ? Core.Text.Clock(TimeOnly.FromDateTime(t), Ui.Is24) : "없음", p).In(body);
            Info("올릴 변경", store.Pending == 0 ? "없음" : $"{store.Pending}개", p).In(body);
            var buttons = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 }.In(body);
            var now = new Button { Content = "지금 동기화", IsEnabled = !sync.Running, Style = (Style)Application.Current.Resources["AccentButtonStyle"] }.In(buttons);
            now.Click += (_, _) => _ = sync.Run(true);
            var off = new Button { Content = "연결 끊기" }.In(buttons);
            off.Click += (_, _) => sync.Disconnect();
            if (sync.Error is not null) TokenBox("새 토큰", "토큰 바꾸기", null, sync, p).In(body);
            Wrap(Ui.Text("연결을 끊어도 이 PC의 일정은 지워지지 않아요.", 12.5, p.Sub)).In(body);
        }
        else
        {
            Wrap(Ui.Text("GitHub 저장소에 일정을 두면 폰과 함께 볼 수 있어요. 일정 저장소 하나만 고르고 Contents 권한을 Read and write로 준 토큰을 넣어 주세요.", 13, p.Sub)).In(body);
            var repo = new TextBox { Header = "저장소", Text = DefaultRepo }.In(body);
            TokenBox("토큰", "연결", repo, sync, p).In(body);
            new HyperlinkButton { Content = "GitHub에서 토큰 만들기", NavigateUri = new("https://github.com/settings/personal-access-tokens/new"), Padding = new(0) }.In(body);
        }
        var clashes = store.Conflicts();
        if (clashes.Count > 0)
        {
            var log = new StackPanel { Spacing = 4 };
            foreach (var c in clashes) Ui.Text($"{(c.Title.Length > 0 ? c.Title : "제목 없음")}: {(c.Kept == "local" ? "이 PC" : "다른 기기")}의 내용을 남겼어요", 13, p.Ink).In(log);
            new Expander { Header = $"겹친 수정 {clashes.Count}개", Content = log, HorizontalAlignment = HorizontalAlignment.Stretch }.In(body);
        }

        var head = Ui.Text("바탕화면 위젯", 16, p.Ink, FontWeights.SemiBold).In(body); head.Margin = new(0, 14, 0, 0);
        Switch("위젯 표시", set.WidgetVisible, _ => app.ToggleWidget()).In(body);
        var opacity = new Slider { Header = $"불투명도 {set.WidgetOpacity}%", Minimum = 0, Maximum = 100, StepFrequency = 5, Value = set.WidgetOpacity }.In(body);
        AutomationProperties.SetName(opacity, "위젯 불투명도");
        opacity.ValueChanged += (_, e) => { set.WidgetOpacity = (int)e.NewValue; opacity.Header = $"불투명도 {set.WidgetOpacity}%"; app.WidgetSettingsChanged(); };
        Switch("항상 위에 표시", set.WidgetOnTop, v => { set.WidgetOnTop = v; app.WidgetSettingsChanged(); }).In(body);
        Switch("위치와 크기 잠금", set.WidgetLocked, v => { set.WidgetLocked = v; app.WidgetSettingsChanged(); }).In(body);
        Switch("Windows 시작 시 자동 실행", Settings.StartWithWindows, v => Settings.StartWithWindows = v).In(body);
        if (app.Updater.Available is null) Update(body, p, app);
    }

    private static void Update(StackPanel body, Palette p, App app)
    {
        var up = app.Updater;
        var head = Ui.Text(up.Available is { } v ? $"새 버전 {v}" : "앱 정보", 16, p.Ink, FontWeights.SemiBold).In(body);
        head.Margin = up.Available is null ? new(0, 14, 0, 0) : new(0);
        Info("지금 버전", up.Version, p).In(body);
        if (up.Error is not null) Wrap(Ui.Text(up.Error, 13, p.Sunday)).In(body);
        if (!up.Supported) { Wrap(Ui.Text("설치 파일로 설치하면 앱 안에서 업데이트할 수 있어요.", 12.5, p.Sub)).In(body); return; }
        if (up.Available is not null)
        {
            if (up.Notes.Length > 0) Wrap(Ui.Text(up.Notes, 13, p.Ink)).In(body);
            var go = new Button { Content = up.Progress is { } n ? $"내려받는 중 {n}%" : "업데이트", IsEnabled = up.Progress is null, Style = (Style)Application.Current.Resources["AccentButtonStyle"], Margin = new(0, 0, 0, 14) }.In(body);
            go.Click += (_, _) => app.InstallUpdate();
            return;
        }
        if (up.Checked is not null && up.Error is null && !up.Checking) Ui.Text("최신 버전이에요", 13, p.Sub).In(body);
        var check = new Button { Content = up.Checking ? "확인하는 중" : "업데이트 확인", IsEnabled = !up.Checking }.In(body);
        check.Click += (_, _) => _ = up.Check();
    }

    private static StackPanel TokenBox(string name, string action, TextBox? repo, SyncCenter sync, Palette p)
    {
        var s = new StackPanel { Spacing = 8 };
        var token = new PasswordBox { Header = name }.In(s);
        var go = new Button { Content = action, IsEnabled = false }.In(s);
        token.PasswordChanged += (_, _) => go.IsEnabled = token.Password.Trim().Length > 0;
        go.Click += (_, _) => _ = sync.Connect(repo?.Text.Trim() ?? sync.Repo!, token.Password.Trim());
        return s;
    }

    private static ToggleSwitch Switch(string name, bool on, Action<bool> set)
    {
        var t = new ToggleSwitch { Header = name, IsOn = on, OnContent = "켬", OffContent = "끔" };
        t.Toggled += (_, _) => set(t.IsOn);
        return t;
    }

    private static Grid Info(string name, string value, Palette p)
    {
        var g = Ui.Columns(Ui.Star, Ui.Auto);
        Ui.Text(name, 14, p.Sub).At(0).In(g); Ui.Text(value, 14, p.Ink, FontWeights.Medium).At(1).In(g);
        return g;
    }

    private static TextBlock Wrap(TextBlock t) { t.TextWrapping = TextWrapping.Wrap; t.TextTrimming = TextTrimming.None; return t; }
}
