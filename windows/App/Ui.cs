using System.Globalization;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.UI;
using Windows.UI.Text;

namespace Calender.App;

/// <summary>달마다 다른 머리 색. 흰 글자를 얹으며, 강조색도 이번 달의 색에서 만든다. 안드로이드 앱과 같은 값이다.</summary>
public static class MonthColor
{
    private static readonly uint[] All = [0x2B67AE, 0x5A57B8, 0x4F7A1C, 0x8156AE, 0x2B7549, 0x0B7079, 0x0A689B, 0x2857B0, 0x76680F, 0xA35A10, 0x6A5B47, 0x17614A];
    public static Color Of(int month) => Palette.C(All[month - 1]);
    public static Color Mix(Color a, Color b, double t) { byte M(byte x, byte y) => (byte)Math.Round(x + (y - x) * t); return Color.FromArgb(255, M(a.R, b.R), M(a.G, b.G), M(a.B, b.B)); }
    public static Color Head(int month, bool dark) => dark ? Mix(Of(month), Colors.Black, .23) : Of(month);
    /// <summary>머리 위의 보조 글자.</summary>
    public static Color HeadSub(int month, bool dark) => Mix(Head(month, dark), Colors.White, dark ? .8 : .9);
    public static Color Accent(int month, bool dark) => dark ? Mix(Of(month), Colors.White, .55) : Of(month);
}

/// <summary>DESIGN.md의 색. 안드로이드 앱과 같은 값이다.</summary>
public sealed record Palette(bool Dark, Color Bg, Color Surface, Color Ink, Color Sub, Color Line, Color Accent, Color OnAccent, Color Sunday, Color Saturday)
{
    private static Palette? light, night;
    private static int made;
    public static Palette For(ElementTheme t)
    {
        var m = DateTime.Now.Month;
        if (m != made || light is null || night is null)
        {
            made = m;
            light = new(false, C(0xFFFFFF), C(0xF2F6F4), C(0x18221F), C(0x566661), C(0xE3EAE7), MonthColor.Accent(m, false), Colors.White, C(0xC5362B), C(0x2E66CC));
            night = new(true, C(0x131917), C(0x1E2624), C(0xEDF3F0), C(0x9FAFA9), C(0x2B3532), MonthColor.Accent(m, true), MonthColor.Mix(MonthColor.Of(m), Colors.Black, .65), C(0xFF9A8F), C(0x94B8FF));
        }
        return t == ElementTheme.Dark ? night : light;
    }
    public static Color C(uint rgb) => Color.FromArgb(255, (byte)(rgb >> 16), (byte)(rgb >> 8), (byte)rgb);
    public Color Day(int col, Color weekday) => col switch { 0 => Sunday, 6 => Saturday, _ => weekday };
}

/// <summary>일정 라벨. Dot은 표시점, Soft는 막대 바탕, Text는 막대 안의 글자. Key는 처음 정한 이름이라 지금 색과 다를 수 있다.</summary>
public sealed record Label(string? Key, string Name, Color[] Light, Color[] Night)
{
    private static Label L(string? key, string name, uint a, uint b, uint c, uint d, uint e, uint f) => new(key, name, [Palette.C(a), Palette.C(b), Palette.C(c)], [Palette.C(d), Palette.C(e), Palette.C(f)]);
    public static readonly Label[] All =
    [
        L(null, "일반", 0x35803F, 0x35803F, 0xFFFFFF, 0x7CC98A, 0x35803F, 0xFFFFFF), L("blue", "수업", 0x2E66CC, 0x2E66CC, 0xFFFFFF, 0x8DB4F0, 0x2E66CC, 0xFFFFFF),
        L("purple", "공부", 0x6A4FCB, 0x6A4FCB, 0xFFFFFF, 0xB7A4F5, 0x6A4FCB, 0xFFFFFF), L("pink", "약속", 0x0E7C86, 0x0E7C86, 0xFFFFFF, 0x5CC5CF, 0x0E7C86, 0xFFFFFF),
        L("red", "시험, 마감", 0x2A3158, 0x2A3158, 0xFFFFFF, 0xD5DBF7, 0xD5DBF7, 0x1C2247), L("orange", "알바, 일", 0xF5B23E, 0xF5B23E, 0x3A2600, 0xF5B23E, 0xF5B23E, 0x3A2600),
        L("yellow", "기념일", 0xB4BF1E, 0xD6E04E, 0x2C3300, 0xD6E04E, 0xD6E04E, 0x2C3300), L("gray", "기타", 0x5B6874, 0x5B6874, 0xFFFFFF, 0x9BA8B4, 0x5B6874, 0xFFFFFF),
    ];
    /// <summary>끝나는 날이거나 지난 할 일. 붉은색은 여기에만 쓴다.</summary>
    public static readonly Label Due = L("due", "종료", 0xC5362B, 0xC5362B, 0xFFFFFF, 0xFF9A8F, 0xC5362B, 0xFFFFFF);
    public static Label Of(string? key) => All.FirstOrDefault(l => l.Key == key) ?? All[0];
    private Color[] In(Palette p) => p.Dark ? Night : Light;
    public Color Dot(Palette p) => In(p)[0];
    public Color Soft(Palette p) => In(p)[1];
    public Color Text(Palette p) => In(p)[2];
}

/// <summary>화면을 코드로 만들 때 쓰는 짧은 도우미.</summary>
public static class Ui
{
    public static readonly FontFamily Font = new("ms-appx:///Assets/PretendardVariable.ttf#Pretendard Variable");
    /// <summary>달과 날짜의 큰 숫자, 날짜 제목에만 쓴다.</summary>
    public static readonly FontFamily Big = new("ms-appx:///Assets/DoHyeon.ttf#Do Hyeon");
    public static TextBlock Number(string text, double size, Color color) { var t = Text(text, size, color); t.FontFamily = Big; t.TextLineBounds = TextLineBounds.Tight; t.VerticalAlignment = VerticalAlignment.Bottom; return t; }
    public static readonly bool Is24 = CultureInfo.CurrentCulture.DateTimeFormat.ShortTimePattern.Contains('H');
    public static SolidColorBrush Brush(Color c, double alpha = 1) => new(Color.FromArgb((byte)(c.A * alpha), c.R, c.G, c.B));
    public static readonly SolidColorBrush Clear = new(Colors.Transparent);

    public static TextBlock Text(string text, double size, Color color, FontWeight? weight = null, double alpha = 1) => new()
    {
        Text = text, FontSize = size, FontFamily = Font, FontWeight = weight ?? FontWeights.Normal, Foreground = Brush(color, alpha),
        TextTrimming = TextTrimming.CharacterEllipsis, VerticalAlignment = VerticalAlignment.Center,
    };

    public static Border Dot(double size, Color color) => new() { Width = size, Height = size, CornerRadius = new(size / 2), Background = Brush(color), VerticalAlignment = VerticalAlignment.Center };

    /// <summary>배경 없는 버튼. 눌린 느낌은 기본 스타일을 따른다.</summary>
    public static Button Plain(object content, string name, Action click, double pad = 8)
    {
        var b = new Button { Content = content, Background = Clear, BorderThickness = new(0), Padding = new(pad), MinWidth = 36, MinHeight = 36, CornerRadius = new(8) };
        AutomationProperties.SetName(b, name);
        ToolTipService.SetToolTip(b, name);
        b.Click += (_, _) => click();
        return b;
    }

    public static FontIcon Icon(string glyph, double size, Color color) => new() { Glyph = glyph, FontSize = size, Foreground = Brush(color), FontFamily = new("Segoe Fluent Icons,Segoe MDL2 Assets") };

    public static Grid Columns(params GridLength[] widths) { var g = new Grid(); foreach (var w in widths) g.ColumnDefinitions.Add(new() { Width = w }); return g; }
    public static readonly GridLength Star = new(1, GridUnitType.Star);
    public static readonly GridLength Auto = GridLength.Auto;
    public static T At<T>(this T e, int col, int row = 0, int span = 1) where T : FrameworkElement { Grid.SetColumn(e, col); Grid.SetRow(e, row); Grid.SetColumnSpan(e, span); return e; }
    public static T In<T>(this T child, Panel parent) where T : UIElement { parent.Children.Add(child); return child; }
}
