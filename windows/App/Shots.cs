using System.Runtime.InteropServices.WindowsRuntime;
using Calender.Core;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.Graphics.Imaging;

namespace Calender.App;

/// <summary>예시 일정으로 화면을 그려 이미지로 남긴다. CI에서 앱이 실제로 뜨는지도 함께 확인한다.</summary>
internal static class Shots
{
    private static readonly DateOnly Today = new(2026, 12, 29);

    public static async Task<bool> Take(string folder)
    {
        try
        {
            Directory.CreateDirectory(folder);
            if (Path.GetFileName(folder).StartsWith("probe_")) { await Probe(folder); return true; }
            using var store = new Store(":memory:");
            Fill(store);
            foreach (var theme in new[] { ElementTheme.Light, ElementTheme.Dark })
            {
                var name = theme == ElementTheme.Dark ? "_dark" : "";
                var main = new MainWindow(store, null, Today);
                await Shot(main, main.Root, theme, main.Refresh, Path.Combine(folder, $"win_main{name}.png"));
                main.Quit();
                for (var page = 0; page < 2; page++)
                {
                    var widget = new WidgetWindow(store, null, Today, page);
                    await Shot(widget, widget.Root, theme, widget.Refresh, Path.Combine(folder, $"win_widget_{(page == 0 ? "today" : "month")}{name}.png"));
                    widget.Close();
                }
            }
            using (var empty = new Store(":memory:"))
            {
                var widget = new WidgetWindow(empty, null, Today);
                await Shot(widget, widget.Root, ElementTheme.Light, widget.Refresh, Path.Combine(folder, "win_widget_empty.png"));
                widget.Close();
            }
            await Live(store, folder);
            return true;
        }
        catch (Exception e) { File.WriteAllText(Path.Combine(folder, "error.txt"), e.ToString()); return false; }
    }

    private static async Task Shot(Window window, UIElement root, ElementTheme theme, Action refresh, string path)
    {
        ((FrameworkElement)root).RequestedTheme = theme;
        window.Activate();
        await Task.Delay(500);
        refresh();
        await Task.Delay(900);
        await Save(root, path);
    }

    private static async Task Save(UIElement root, string path)
    {
        var bitmap = new RenderTargetBitmap();
        await bitmap.RenderAsync(root);
        var pixels = await bitmap.GetPixelsAsync();
        using var stream = new Windows.Storage.Streams.InMemoryRandomAccessStream();
        var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.PngEncoderId, stream);
        encoder.SetPixelData(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Premultiplied, (uint)bitmap.PixelWidth, (uint)bitmap.PixelHeight, 96, 96, pixels.ToArray());
        await encoder.FlushAsync();
        using var file = File.Create(path);
        await stream.AsStreamForRead().CopyToAsync(file);
    }

    /// <summary>실제 사용 순서 그대로: 강제로 다시 그리지 않고, 창을 열자마자 편집 창까지 띄운다.</summary>
    private static async Task Live(Store store, string folder)
    {
        var steps = Path.Combine(folder, "steps.txt");
        void Step(string t) => File.AppendAllText(steps, t + "\n");
        using var empty = new Store(":memory:");
        foreach (var (name, data) in new[] { ("filled", store), ("empty", empty) })
        {
            Step($"{name}: 창 만들기");
            var main = new MainWindow(data, null, Today);
            var root = (Grid)main.Root;
            root.ActualThemeChanged += (_, _) => Step($"{name}: 테마 바뀜 {root.ActualTheme}");
            main.Open();
            await Task.Delay(1500);
            Step($"{name}: 테마 {root.ActualTheme}, 영역 {root.Children.Count}개, 달력 {(root.Children[0] as Grid)?.Children.Count}개");
            await Save(root, Path.Combine(folder, $"live_{name}.png"));
            if (root.Children.Count != 2) throw new InvalidOperationException("화면이 덜 그려졌어요");
            foreach (var (what, open) in new (string, Action)[]
            {
                ("todo", () => main.Edit(new Todo(Guid.NewGuid().ToString(), ""), true)),
                ("event", () => main.Edit(Editors.NewEvent(Today), true)),
            })
            {
                Step($"{name}: {what} 열기");
                open();
                await Task.Delay(1500);
                var dialog = Microsoft.UI.Xaml.Media.VisualTreeHelper.GetOpenPopupsForXamlRoot(root.XamlRoot).Select(x => x.Child).OfType<ContentDialog>().FirstOrDefault()
                    ?? throw new InvalidOperationException($"{what} 창이 열리지 않았어요");
                await Save(dialog, Path.Combine(folder, $"live_{name}_{what}.png"));
                dialog.Hide();
                await Task.Delay(700);
                Step($"{name}: {what} 닫힘");
            }
            main.Quit();
        }
    }

    private static async Task Probe(string folder)
    {
        var what = Path.GetFileName(folder)[6..];
        var log = Path.Combine(folder, "log.txt");
        AppDomain.CurrentDomain.FirstChanceException += (_, e) => { try { File.AppendAllText(log, "예외 " + e.Exception.GetType().Name + " " + e.Exception.Message.Replace("\r\n", " / ") + "\n" + e.Exception.StackTrace + "\n"); } catch { } };
        using var store = new Store(":memory:"); Fill(store);
        var main = new MainWindow(store, null, Today);
        if (what == "refresh") { main.Refresh(); main.Refresh(); }
        main.Open();
        await Task.Delay(1000);
        if (what == "refresh") return;
        UIElement body = what switch
        {
            "check" => new CheckBox { Content = "가" }, "radio" => new RadioButtons { MaxColumns = 2, ItemsSource = new[] { "가", "나" }, SelectedIndex = 0 },
            "radioitems" => new RadioButtons { MaxColumns = 2, Items = { "가", "나" }, SelectedIndex = 0 },
            "date" => new CalendarDatePicker { Date = DateTimeOffset.Now }, "dateformat" => new CalendarDatePicker { Date = DateTimeOffset.Now, DateFormat = "{year.full}년 {month.integer}월 {day.integer}일 ({dayofweek.abbreviated})" },
            "sunday" => new CalendarDatePicker { Date = DateTimeOffset.Now, FirstDayOfWeek = Windows.Globalization.DayOfWeek.Sunday },
            "time" => new TimePicker { MinuteIncrement = 5 }, "text" => new TextBox { PlaceholderText = "할 일", FontSize = 18 },
            "combo" => new ComboBox { Header = "라벨", Items = { "가" }, SelectedIndex = 0 }, "toggle" => new ToggleSwitch { Header = "종일" }, _ => new TextBlock { Text = "가" },
        };
        var d = new ContentDialog { XamlRoot = main.Root.XamlRoot, Title = "제목", Content = body, CloseButtonText = "취소" };
        if (what == "buttons") { d.PrimaryButtonText = "저장"; d.SecondaryButtonText = ""; d.DefaultButton = ContentDialogButton.Primary; }
        if (what == "theme") d.RequestedTheme = ElementTheme.Dark;
        if (what == "scroll") d.Content = new ScrollViewer { Content = body, Padding = new(0, 0, 16, 0) };
        _ = d.ShowAsync();
        await Task.Delay(1500);
        File.AppendAllText(log, "열림\n");
    }

    private static void Fill(Store s)
    {
        var n = 0;
        DateOnly D(int m, int d) => new(m == 1 ? 2027 : 2026, m, d);
        void T(string title, DateOnly day, int h, int m = 0, int len = 60, string? color = null, string note = "") { var a = new TimeOnly(h, m); s.Save(new CalEvent($"e{n++:00}", title, day, day, a, a.AddMinutes(len), false, note, color)); }
        void A(string title, DateOnly from, DateOnly? to = null, string? color = null) => s.Save(new CalEvent($"e{n++:00}", title, from, to ?? from, null, null, true, "", color));
        T("팀 회의", D(12, 1), 10, color: "orange"); T("치과", D(12, 3), 14, 30); T("스터디", D(12, 4), 19, color: "purple"); A("기말고사", D(12, 7), D(12, 11), "red"); T("과제 제출", D(12, 9), 23, 0, 30, "red");
        T("저녁 약속", D(12, 12), 18, 30, color: "pink"); T("헬스장", D(12, 15), 7); A("엄마 생신", D(12, 18), color: "yellow"); T("영화", D(12, 19), 15, color: "pink"); A("크리스마스", D(12, 25));
        T("병원 예약", Today, 11, 0, 30, null, "신분증 챙기기"); T("포트폴리오 정리", Today, 14, 0, 120, "purple"); T("저녁 약속", Today, 18, 30, 90, "pink", "서면역 2번 출구");
        A("부산 여행", D(12, 30), D(1, 2), "pink"); T("면접 준비", D(1, 2), 10, 0, 120, "red");
        s.Save(new Todo("1", "과제 제출", Today)); s.Save(new Todo("2", "약 먹기", Today, Done: true)); s.Save(new Todo("3", "장보기: 우유, 계란")); s.Save(new Todo("4", "포트폴리오 마감", DueDate: D(1, 5)));
        s.Save(new Todo("5", "도서관 책 반납", D(12, 28))); s.Save(new Todo("6", "여행 짐 싸기", D(12, 30)));
    }
}
