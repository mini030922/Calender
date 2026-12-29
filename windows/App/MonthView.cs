using Calender.Core;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;

namespace Calender.App;

/// <summary>월간 달력. 큰 창과 위젯이 함께 쓰고, 칸 높이에 맞춰 보이는 줄 수를 정한다.</summary>
public sealed partial class MonthView : Grid
{
    private readonly double number, chip, lane;
    private int shownFor = -1;
    private Action? render;

    public event Action<DateOnly>? Picked;
    public event Action<DateOnly>? Opened;

    public MonthView(bool compact)
    {
        (number, chip, lane) = compact ? (13, 11, 18) : (14, 12.5, 22);
        Background = Ui.Clear;
        SizeChanged += (_, _) => { if (MaxLanes() != shownFor) render?.Invoke(); };
    }

    private int weeks = 5;
    private double NumberArea => number + 18;
    private int MaxLanes() => Math.Max(0, (int)(((ActualHeight > 0 ? ActualHeight : 480) - 24) / weeks - NumberArea - 2) / (int)lane);

    public void Show(int year, int month, List<CalEvent> events, List<Todo> todos, DateOnly today, DateOnly? selected, Palette p)
    {
        render = () => Render(year, month, events, todos, today, selected, p);
        render();
    }

    private void Render(int year, int month, List<CalEvent> events, List<Todo> todos, DateOnly today, DateOnly? selected, Palette p)
    {
        Children.Clear(); RowDefinitions.Clear();
        var starts = Rules.Weeks(year, month);
        weeks = starts.Count;
        shownFor = MaxLanes();
        var open = todos.Where(t => !t.Done).Select(t => t.Date ?? t.DueDate).OfType<DateOnly>().ToHashSet();
        var ends = todos.Where(t => !t.Done && t.Shared).Select(t => t.DueDate).OfType<DateOnly>().ToHashSet();
        RowDefinitions.Add(new() { Height = new(24) });
        var head = Week().At(0, 0).In(this);
        for (var i = 0; i < 7; i++)
        {
            var t = Ui.Text(Core.Text.Weekdays[i], number - 1, p.Day(i, p.Sub)).At(i).In(head);
            t.HorizontalAlignment = HorizontalAlignment.Center;
        }
        for (var w = 0; w < starts.Count; w++)
        {
            RowDefinitions.Add(new() { Height = Ui.Star });
            var start = starts[w];
            var row = Week().At(0, w + 1).In(this);
            row.RowDefinitions.Add(new() { Height = new(NumberArea) });
            var segments = Rules.LayoutWeek(start, events);
            var shown = Rules.ShownLanes(segments, shownFor);
            for (var i = 0; i < shownFor; i++) row.RowDefinitions.Add(new() { Height = new(lane) });
            row.RowDefinitions.Add(new() { Height = Ui.Star });
            for (var c = 0; c < 7; c++) Cell(row, start.AddDays(c), c, month, events, open, ends, today, selected, p, shownFor + 2);
            foreach (var s in segments.Where(s => s.Lane < shown)) Bar(row, s, start, month, p);
            for (var c = 0; shown < shownFor && c < 7; c++)
            {
                var n = Rules.HiddenOn(segments, c, shown);
                if (n == 0) continue;
                var more = Ui.Text($"+{n}", chip - 1, p.Sub).At(c, shown + 1).In(row);
                more.HorizontalAlignment = HorizontalAlignment.Center; more.IsHitTestVisible = false;
            }
        }
    }

    private static Grid Week() => Ui.Columns(Ui.Star, Ui.Star, Ui.Star, Ui.Star, Ui.Star, Ui.Star, Ui.Star);

    private void Cell(Grid row, DateOnly day, int col, int month, List<CalEvent> events, HashSet<DateOnly> open, HashSet<DateOnly> ends, DateOnly today, DateOnly? selected, Palette p, int rows)
    {
        var cell = new Grid { Background = day == selected ? Ui.Brush(p.Surface) : Ui.Clear, CornerRadius = new(8), Margin = new(1) }.At(col).In(row);
        SetRowSpan(cell, rows);
        var badge = new Border
        {
            Width = number + 12, Height = number + 12, CornerRadius = new((number + 12) / 2), Margin = new(0, 1, 0, 0),
            HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Background = day == today ? Ui.Brush(p.Accent) : Ui.Clear,
        }.In(cell);
        var n = Ui.Text(day.Day.ToString(), number, day == today ? p.OnAccent : p.Day(col, p.Ink), FontWeights.Medium, day.Month == month || day == today ? 1 : .4);
        n.HorizontalAlignment = HorizontalAlignment.Center;
        badge.Child = n;
        // 끝내지 않은 할 일이 있는 날. 공용이 끝나는 날은 빨간색
        if (open.Contains(day)) new Border
        {
            Width = 7, Height = 7, CornerRadius = new(3.5), BorderThickness = new(1.5), BorderBrush = Ui.Brush(Label.Of(ends.Contains(day) ? "red" : "orange").Dot(p)), Margin = new(0, 7, 7, 0),
            HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top,
        }.In(cell);
        var count = events.Count(e => e.On(day));
        AutomationProperties.SetName(cell, $"{Core.Text.Short(day)} {Core.Text.Weekday(day)}{(day == today ? ", 오늘" : "")}{(count > 0 ? $", 일정 {count}개" : "")}{(ends.Contains(day) ? ", 끝나는 리마인더 있음" : "")}");
        cell.Tapped += (_, _) => Picked?.Invoke(day);
        cell.DoubleTapped += (_, _) => Opened?.Invoke(day);
    }

    private void Bar(Grid row, Segment s, DateOnly start, int month, Palette p)
    {
        var label = Label.Of(s.Event.Color);
        var filled = s.Event.AllDay || s.Event.MultiDay;
        var dim = Enumerable.Range(s.From, s.To - s.From + 1).All(c => start.AddDays(c).Month != month);
        var line = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
        if (!filled) new Border { Width = 3, Height = lane * .62, CornerRadius = new(1.5), Background = Ui.Brush(label.Dot(p)), VerticalAlignment = VerticalAlignment.Center }.In(line);
        Ui.Text(s.Event.Name, chip, filled || label.Key is not null ? label.Text(p) : p.Ink).In(line);
        new Border
        {
            Child = line, Background = filled ? Ui.Brush(label.Soft(p)) : Ui.Clear, CornerRadius = new(4), Margin = new(3, 1, 3, 1), Padding = new(filled ? 6 : 2, 0, 2, 0),
            Opacity = dim ? .45 : 1, IsHitTestVisible = false,
        }.At(s.From, s.Lane + 1, s.To - s.From + 1).In(row);
    }
}
