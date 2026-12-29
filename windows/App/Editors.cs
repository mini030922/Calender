using Calender.Core;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;

namespace Calender.App;

/// <summary>일정과 리마인더를 고치는 대화 상자.</summary>
public static class Editors
{
    private static ContentDialog Dialog(XamlRoot root, ElementTheme theme, string title, UIElement body, bool isNew) => new()
    {
        XamlRoot = root, RequestedTheme = theme, Title = title, Content = new ScrollViewer { Content = body, Padding = new(0, 0, 16, 0) },
        PrimaryButtonText = "저장", CloseButtonText = "취소", SecondaryButtonText = isNew ? "" : "삭제", DefaultButton = ContentDialogButton.Primary,
    };

    private static CalendarDatePicker DatePick(DateOnly d, string name)
    {
        var p = new CalendarDatePicker { Date = Offset(d), DateFormat = "{year.full}년 {month.integer}월 {day.integer}일 ({dayofweek.abbreviated})", FirstDayOfWeek = Windows.Globalization.DayOfWeek.Sunday, MinWidth = 190 };
        AutomationProperties.SetName(p, name);
        return p;
    }
    private static DateTimeOffset Offset(DateOnly d) => new(d.ToDateTime(new TimeOnly(12, 0)));
    private static DateOnly? Day(CalendarDatePicker p) => p.Date is { } d ? DateOnly.FromDateTime(d.LocalDateTime) : null;
    private static TimePicker TimePick(TimeOnly t, string name)
    {
        var p = new TimePicker { Time = t.ToTimeSpan(), MinuteIncrement = 5, ClockIdentifier = Ui.Is24 ? "24HourClock" : "12HourClock", MinWidth = 200 };
        AutomationProperties.SetName(p, name);
        return p;
    }
    private static StackPanel Line(params UIElement[] items) { var s = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 }; foreach (var i in items) s.Children.Add(i); return s; }

    public static async Task Event(XamlRoot root, ElementTheme theme, Store store, CalEvent e, bool isNew)
    {
        var p = Palette.For(theme);
        var body = new StackPanel { Spacing = 14, Width = 420 };
        var title = new TextBox { Text = e.Title, PlaceholderText = "제목", FontSize = 18 }.In(body);
        var allDay = new ToggleSwitch { IsOn = e.AllDay, Header = "종일", OnContent = "켬", OffContent = "끔" }.In(body);
        var (from, to) = (DatePick(e.Date, "시작 날짜"), DatePick(e.EndDate, "종료 날짜"));
        var (start, end) = (TimePick(e.Start ?? new(9, 0), "시작 시각"), TimePick(e.End ?? new(10, 0), "종료 시각"));
        Ui.Text("시작", 13, p.Sub).In(body); Line(from, start).In(body);
        Ui.Text("종료", 13, p.Sub).In(body); Line(to, end).In(body);
        var warning = Ui.Text("종료가 시작보다 빨라요. 종료를 바꿔 주세요.", 13, p.Sunday).In(body);

        // 라벨은 직접 고르기 전까지 제목을 보고 추천한다.
        var picked = !isNew;
        var labels = new ComboBox { Header = "라벨", MinWidth = 200 }.In(body);
        foreach (var l in Label.All) labels.Items.Add(Line(Ui.Dot(12, l.Dot(p)), Ui.Text(l.Name, 14, p.Ink)));
        labels.SelectedIndex = Array.IndexOf(Label.All, Label.Of(e.Color));
        labels.DropDownOpened += (_, _) => picked = true;
        title.TextChanged += (_, _) => { if (!picked) labels.SelectedIndex = Array.IndexOf(Label.All, Label.Of(Rules.SuggestLabel(title.Text))); };

        var chosen = e.Reminders.ToHashSet();
        Ui.Text("알림", 13, p.Sub).In(body);
        var reminders = new StackPanel().In(body);
        void FillReminders()
        {
            reminders.Children.Clear();
            foreach (var m in Rules.ReminderChoices(allDay.IsOn).Concat(e.AllDay == allDay.IsOn ? e.Reminders : []).Distinct().Order())
            {
                var c = new CheckBox { Content = Rules.ReminderLabel(m, allDay.IsOn), IsChecked = chosen.Contains(m) }.In(reminders);
                c.Checked += (_, _) => chosen.Add(m); c.Unchecked += (_, _) => chosen.Remove(m);
            }
        }
        var note = new TextBox { Text = e.Note.Replace("\n", "\r"), PlaceholderText = "메모", AcceptsReturn = true, TextWrapping = TextWrapping.Wrap, MinHeight = 72 }.In(body);
        var dialog = Dialog(root, theme, isNew ? "새 일정" : "일정", body, isNew);

        CalEvent Read()
        {
            var (a, b) = (Day(from) ?? e.Date, Day(to) ?? e.EndDate);
            return e with
            {
                Title = title.Text, Date = a, EndDate = b, AllDay = allDay.IsOn, Start = allDay.IsOn ? null : TimeOnly.FromTimeSpan(start.Time), End = allDay.IsOn ? null : TimeOnly.FromTimeSpan(end.Time),
                Note = note.Text.Replace("\r\n", "\n").Replace('\r', '\n'), Color = labels.SelectedIndex >= 0 && Label.All[labels.SelectedIndex] is var l && (l.Key is not null || Label.Of(e.Color).Key is not null || !isNew && e.Color is null) ? l.Key : e.Color,
                Reminders = [.. chosen.Where(m => Rules.ReminderChoices(allDay.IsOn).Contains(m) || e.AllDay == allDay.IsOn)],
            };
        }
        void Check()
        {
            var r = Read();
            start.Visibility = end.Visibility = r.AllDay ? Visibility.Collapsed : Visibility.Visible;
            var ok = r.AllDay ? r.EndDate >= r.Date : r.EndDate.ToDateTime(r.End!.Value) >= r.Date.ToDateTime(r.Start!.Value);
            warning.Visibility = ok ? Visibility.Collapsed : Visibility.Visible;
            dialog.IsPrimaryButtonEnabled = ok;
        }
        // 시작을 옮기면 길이를 유지한 채 종료도 옮긴다.
        var before = (e.Date, Time: e.Start ?? new TimeOnly(9, 0));
        var moving = false;
        void StartMoved()
        {
            if (moving || Day(from) is not { } d) return;
            moving = true;
            var now = (Date: d, Time: TimeOnly.FromTimeSpan(start.Time));
            var shift = now.Date.ToDateTime(now.Time) - before.Date.ToDateTime(before.Time);
            var moved = (Day(to) ?? before.Date).ToDateTime(TimeOnly.FromTimeSpan(end.Time)) + shift;
            to.Date = Offset(DateOnly.FromDateTime(moved)); end.Time = moved.TimeOfDay;
            before = now; moving = false;
            Check();
        }
        allDay.Toggled += (_, _) => { FillReminders(); Check(); };
        from.DateChanged += (_, _) => StartMoved(); start.TimeChanged += (_, _) => StartMoved();
        to.DateChanged += (_, _) => { if (!moving) Check(); }; end.TimeChanged += (_, _) => { if (!moving) Check(); };
        FillReminders(); Check();

        switch (await dialog.ShowAsync())
        {
            case ContentDialogResult.Primary: store.Save(Read()); break;
            case ContentDialogResult.Secondary: store.Save(e with { Deleted = true }); break;
        }
    }

    public static async Task Todo(XamlRoot root, ElementTheme theme, Store store, Todo t, DateOnly today, bool isNew)
    {
        var p = Palette.For(theme);
        var body = new StackPanel { Spacing = 14, Width = 380 };
        var title = new TextBox { Text = t.Title, PlaceholderText = "할 일", FontSize = 18 }.In(body);
        // RadioButtons 컨트롤은 이 배포 방식에서 앱을 종료시키므로 RadioButton을 직접 묶는다.
        var common = new RadioButton { Content = "공용", GroupName = "kind", IsChecked = t.Shared };
        var dated = new RadioButton { Content = "날짜 지정", GroupName = "kind", IsChecked = !t.Shared };
        Line(common, dated).In(body);
        var date = DatePick(t.Date ?? today, "날짜").In(body);
        var hasDue = new CheckBox { Content = "종료 날짜 정하기", IsChecked = t.DueDate is not null }.In(body);
        var due = DatePick(t.DueDate ?? today, "종료 날짜").In(body);
        var help = Ui.Text("", 13, p.Sub).In(body);
        help.TextWrapping = TextWrapping.Wrap; help.TextTrimming = TextTrimming.None;
        var dialog = Dialog(root, theme, isNew ? "새 리마인더" : "리마인더", body, isNew);
        void Check()
        {
            var shared = dated.IsChecked != true;
            date.Visibility = shared ? Visibility.Collapsed : Visibility.Visible;
            hasDue.Visibility = shared ? Visibility.Visible : Visibility.Collapsed;
            due.Visibility = shared && hasDue.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
            help.Text = shared ? "날짜와 상관없이 계속 보여요." : "그날 리마인더에 나오고, 못 끝내면 다음 날에도 남아요.";
            dialog.IsPrimaryButtonEnabled = !string.IsNullOrWhiteSpace(title.Text);
        }
        common.Checked += (_, _) => Check(); dated.Checked += (_, _) => Check(); hasDue.Click += (_, _) => Check(); title.TextChanged += (_, _) => Check();
        Check();
        switch (await dialog.ShowAsync())
        {
            case ContentDialogResult.Primary:
                var shared = dated.IsChecked != true;
                store.Save(t with { Title = title.Text, Date = shared ? null : Day(date) ?? today, DueDate = shared && hasDue.IsChecked == true ? Day(due) : null });
                break;
            case ContentDialogResult.Secondary: store.Save(t with { Deleted = true }); break;
        }
    }

    public static CalEvent NewEvent(DateOnly day)
    {
        var hour = day == DateOnly.FromDateTime(DateTime.Now) ? Math.Min(DateTime.Now.Hour + 1, 22) : 9;
        return new(Guid.NewGuid().ToString(), "", day, day, new(hour, 0), new(hour + 1, 0), false);
    }
}
