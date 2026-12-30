using Calender.Core;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Windows.UI.Text;

namespace Calender.App;

/// <summary>일정 한 줄과 할 일 한 줄. 큰 창의 오른쪽 목록과 위젯이 함께 쓴다.</summary>
public static class Lists
{
    public static FrameworkElement Event(CalEvent e, DateOnly day, Palette p, Action open)
    {
        var (first, second) = Core.Text.TimeOn(e, day, Ui.Is24);
        var g = Ui.Columns(new(84), new(14), Ui.Star);
        g.MinHeight = 48;
        var time = new StackPanel { VerticalAlignment = VerticalAlignment.Center }.At(0).In(g);
        Ui.Text(first, 14, p.Ink, FontWeights.Medium).In(time);
        if (second is not null) Ui.Text(second, 12, p.Sub).In(time);
        new Border { Width = 4, Height = 32, CornerRadius = new(2), Background = Ui.Brush(Label.Of(e.Color).Dot(p)), HorizontalAlignment = HorizontalAlignment.Left }.At(1).In(g);
        var body = new StackPanel { VerticalAlignment = VerticalAlignment.Center }.At(2).In(g);
        Ui.Text(e.Name, 15, p.Ink, FontWeights.Medium).In(body);
        var more = string.Join(", ", new[] { e.Repeat?.Label(e.Date), e.Note.Split('\n')[0] }.Where(x => !string.IsNullOrEmpty(x)));
        if (more.Length > 0) Ui.Text(more, 12.5, p.Sub).In(body);
        return Row(g, $"{e.Name}, {first}", open);
    }

    public static FrameworkElement Task(Todo t, DateOnly today, DateOnly day, Palette p, Action toggle, Action open)
    {
        var g = Ui.Columns(Ui.Auto, Ui.Star);
        var check = new CheckBox { IsChecked = t.Done, MinWidth = 0, Width = 32, Margin = new(8, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center }.At(0).In(g);
        AutomationProperties.SetName(check, t.Name);
        check.Click += (_, _) => toggle();
        var line = Ui.Columns(Ui.Star, Ui.Auto);
        line.MinHeight = 40;
        var title = Ui.Text(t.Name, 15, t.Done ? p.Sub : p.Ink, FontWeights.Medium, t.Done ? .6 : 1).At(0).In(line);
        if (t.Done) title.TextDecorations = TextDecorations.Strikethrough;
        var ends = t.EndsOn(day);
        var label = Label.Of(ends ? "red" : t.Shared ? "purple" : "orange");
        var late = !ends && t.Overdue(today);
        new Border
        {
            Background = Ui.Brush(label.Soft(p)), CornerRadius = new(6), Padding = new(8, 2, 8, 3), Margin = new(10, 0, 0, 0), Opacity = t.Done ? .5 : 1, VerticalAlignment = VerticalAlignment.Center,
            Child = Ui.Text(t.Label(today, day) + (late ? " 지남" : ""), 12, late ? p.Sunday : label.Text(p), FontWeights.Medium),
        }.At(1).In(line);
        Row(line, t.Name, open).At(1).In(g);
        return g;
    }

    private static Button Row(UIElement content, string name, Action open)
    {
        var b = new Button
        {
            Content = content, HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch,
            Background = Ui.Clear, BorderThickness = new(0), Padding = new(8, 2, 8, 2), CornerRadius = new(8),
        };
        AutomationProperties.SetName(b, name);
        b.Click += (_, _) => open();
        return b;
    }

    public static Grid Section(string name, Palette p, string addName, Action add)
    {
        var g = Ui.Columns(Ui.Star, Ui.Auto);
        g.Padding = new(8, 0, 0, 0);
        Ui.Text(name, 13.5, p.Sub, FontWeights.SemiBold).At(0).In(g);
        Ui.Plain(Ui.Icon("\uE710", 14, p.Accent), addName, add).At(1).In(g);
        return g;
    }

    public static TextBlock Empty(string text, Palette p) { var t = Ui.Text(text, 13.5, p.Sub); t.Margin = new(8, 2, 8, 8); return t; }
}
