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

        // 반복 일정의 회차면 어디까지 바꿀지 먼저 고른다. 저장과 삭제에 모두 쓴다.
        var scope = Scope.One;
        var one = new RadioButton { Content = "이 일정만", GroupName = "scope", IsChecked = true };
        var after = new RadioButton { Content = "이후 모두", GroupName = "scope" };
        var all = new RadioButton { Content = "모두", GroupName = "scope" };
        one.Checked += (_, _) => scope = Scope.One; after.Checked += (_, _) => scope = Scope.After; all.Checked += (_, _) => scope = Scope.All;
        if (e.SeriesId is not null)
        {
            body.Children.Insert(0, Line(one, after, all));
            body.Children.Insert(0, Ui.Text("반복 일정에서 바꿀 범위", 13, p.Sub));
        }

        // 목록에 없는 간격(다른 버전에서 만든 것)은 지금 규칙 그대로 한 칸 더 보여 준다.
        List<(string Name, string Freq, int Every)> choices = [("안 함", "", 1), ("매일", "daily", 1), ("매주", "weekly", 1), ("격주", "weekly", 2), ("매월", "monthly", 1), ("매년", "yearly", 1)];
        if (e.Repeat is { } old && !choices.Any(c => c.Freq == old.Freq && c.Every == old.Every)) choices.Add((old.Label(e.Date), old.Freq, old.Every));
        var repeat = new ComboBox { Header = "반복", MinWidth = 200, ItemsSource = choices.Select(c => c.Name).ToList() }.In(body);
        repeat.SelectedIndex = e.Repeat is { } rule ? choices.FindIndex(c => c.Freq == rule.Freq && c.Every == rule.Every) : 0;
        var picks = Enumerable.Range(0, 7).Select(d => new Microsoft.UI.Xaml.Controls.Primitives.ToggleButton { Content = Core.Text.Weekdays[d], MinWidth = 44, IsChecked = false }).ToArray();
        void Pick(IEnumerable<int> days) { for (var d = 0; d < 7; d++) picks[d].IsChecked = days.Contains(d); }
        List<int> Picked() => Enumerable.Range(0, 7).Where(d => picks[d].IsChecked == true).ToList();
        Pick(e.Repeat is { Weekdays.Count: > 0 } w ? w.Weekdays : [(int)e.Date.DayOfWeek]);
        var week = Line(picks).In(body);
        var hasUntil = new CheckBox { Content = "반복이 끝나는 날 정하기", IsChecked = e.Repeat?.Until is not null }.In(body);
        var until = DatePick(e.Repeat?.Until ?? e.Date.AddMonths(3), "반복이 끝나는 날").In(body);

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
                Repeat = choices[Math.Max(0, repeat.SelectedIndex)] is { Freq.Length: > 0 } c
                    ? new(c.Freq, c.Every, c.Freq == "weekly" ? Picked() : [], hasUntil.IsChecked == true ? Day(until) : null, e.Repeat?.Skip ?? []) : null,
                Reminders = [.. chosen.Where(m => Rules.ReminderChoices(allDay.IsOn).Contains(m) || e.AllDay == allDay.IsOn)],
            };
        }
        void Check()
        {
            var r = Read();
            start.Visibility = end.Visibility = r.AllDay ? Visibility.Collapsed : Visibility.Visible;
            var ok = r.AllDay ? r.EndDate >= r.Date : r.EndDate.ToDateTime(r.End!.Value) >= r.Date.ToDateTime(r.Start!.Value);
            var weekly = r.Repeat?.Freq == "weekly";
            week.Visibility = weekly ? Visibility.Visible : Visibility.Collapsed;
            hasUntil.Visibility = r.Repeat is null ? Visibility.Collapsed : Visibility.Visible;
            until.Visibility = r.Repeat is not null && hasUntil.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
            // 반복 방법을 바꾸면 한 회차만 바꿀 수는 없다.
            one.IsEnabled = e.Repeat is null ? r.Repeat is null : e.Repeat.SameRule(r.Repeat) || r.Repeat is { Freq: not "weekly" } && e.Repeat with { Weekdays = [] } is var plain && plain.SameRule(r.Repeat);
            if (!one.IsEnabled && scope == Scope.One) after.IsChecked = true;
            warning.Text = r.Repeat?.Until < r.Date ? "반복이 끝나는 날이 시작보다 빨라요." : weekly && r.Repeat!.Weekdays.Count == 0 ? "반복할 요일을 골라 주세요." : "종료가 시작보다 빨라요. 종료를 바꿔 주세요.";
            ok = ok && !(r.Repeat?.Until < r.Date) && !(weekly && r.Repeat!.Weekdays.Count == 0);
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
            // 요일이 하나면 시작 날짜를 따라간다.
            if (Picked() is [var single] && single == (int)before.Date.DayOfWeek) Pick([(int)now.Date.DayOfWeek]);
            before = now; moving = false;
            Check();
        }
        allDay.Toggled += (_, _) => { FillReminders(); Check(); };
        from.DateChanged += (_, _) => StartMoved(); start.TimeChanged += (_, _) => StartMoved();
        to.DateChanged += (_, _) => { if (!moving) Check(); }; end.TimeChanged += (_, _) => { if (!moving) Check(); };
        repeat.SelectionChanged += (_, _) => Check(); hasUntil.Click += (_, _) => Check(); until.DateChanged += (_, _) => Check();
        foreach (var d in picks) d.Click += (_, _) => Check();
        FillReminders(); Check();

        switch (await dialog.ShowAsync())
        {
            case ContentDialogResult.Primary: store.Edit(e, Read(), scope); break;
            case ContentDialogResult.Secondary: store.Edit(e, null, scope); break;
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
