using System.Text.Json;
using Microsoft.Win32;

namespace Calender.App;

public sealed class Settings
{
    public bool WidgetVisible { get; set; } = true;
    public int WidgetOpacity { get; set; } = 85;
    public bool WidgetOnTop { get; set; }
    public bool WidgetLocked { get; set; }
    public int WidgetPage { get; set; }
    /// <summary>화면 좌표(픽셀): 왼쪽, 위, 너비, 높이.</summary>
    public int[]? WidgetBounds { get; set; }

    private static string File => Path.Combine(App.DataFolder, "settings.json");
    public static Settings Load()
    {
        try { return JsonSerializer.Deserialize<Settings>(System.IO.File.ReadAllText(File)) ?? new(); }
        catch (Exception e) when (e is IOException or JsonException) { return new(); }
    }
    public void Save() => System.IO.File.WriteAllText(File, JsonSerializer.Serialize(this));

    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    public static bool StartWithWindows
    {
        get { using var k = Registry.CurrentUser.OpenSubKey(RunKey); return k?.GetValue("Calender") is not null; }
        set
        {
            using var k = Registry.CurrentUser.CreateSubKey(RunKey);
            if (value) k.SetValue("Calender", $"\"{Environment.ProcessPath}\" --background"); else k.DeleteValue("Calender", false);
        }
    }
}
