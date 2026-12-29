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

/// <summary>DESIGN.md의 색. 안드로이드 앱과 같은 값이다.</summary>
public sealed record Palette(bool Dark, Color Bg, Color Surface, Color Ink, Color Sub, Color Line, Color Accent, Color OnAccent, Color Sunday, Color Saturday)
{
    public static readonly Palette Light = new(false, C(0xFFFFFF), C(0xF3F5F4), C(0x1A1C1E), C(0x5F656D), C(0xE6E9EB), C(0x1E6B52), C(0xFFFFFF), C(0xC8372D), C(0x2C62B4));
    public static readonly Palette Night = new(true, C(0x121416), C(0x1D2023), C(0xECEEF0), C(0x9BA2AA), C(0x2A2E32), C(0x7FCBAE), C(0x0B3225), C(0xF08A80), C(0x8DB4F0));
    public static Palette For(ElementTheme t) => t == ElementTheme.Dark ? Night : Light;
    public static Color C(uint rgb) => Color.FromArgb(255, (byte)(rgb >> 16), (byte)(rgb >> 8), (byte)rgb);
    public Color Day(int col, Color weekday) => col switch { 0 => Sunday, 6 => Saturday, _ => weekday };
}

/// <summary>일정 라벨. Dot은 표시점, Soft는 막대 바탕, Text는 막대 안의 글자.</summary>
public sealed record Label(string? Key, string Name, Color[] Light, Color[] Night)
{
    private static Label L(string? key, string name, uint a, uint b, uint c, uint d, uint e, uint f) => new(key, name, [Palette.C(a), Palette.C(b), Palette.C(c)], [Palette.C(d), Palette.C(e), Palette.C(f)]);
    public static readonly Label[] All =
    [
        L(null, "일반", 0x1E6B52, 0xDCEEE6, 0x154D3B, 0x7FCBAE, 0x1F3F33, 0xBFE6D6), L("blue", "수업", 0x1F5FBF, 0xDDE8FA, 0x1B4A91, 0x8DB4F0, 0x1E3152, 0xC3D8FA),
        L("purple", "공부", 0x7A4CC2, 0xEAE1F8, 0x5A3597, 0xB99AF0, 0x35264F, 0xDCCBFA), L("pink", "약속", 0xC2407F, 0xFADFEB, 0x94295D, 0xF09AC0, 0x4A2236, 0xFAC9DF),
        L("red", "시험, 마감", 0xC8372D, 0xFBE1DE, 0x9A261E, 0xF08A80, 0x4C2320, 0xFAC8C2), L("orange", "알바, 일", 0xC4640F, 0xFCE6D2, 0x8A4304, 0xF0A868, 0x47301A, 0xFAD7B5),
        L("yellow", "기념일", 0xB08A10, 0xF8EBBF, 0x6B5000, 0xE0C050, 0x3F3614, 0xF3E2A0), L("gray", "기타", 0x6E757D, 0xE6E9EB, 0x454A51, 0x9BA2AA, 0x2F3438, 0xD5DADF),
    ];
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
