namespace Calender.Core;

/// <summary>반복 규칙. Weekdays는 0(일요일)부터 6까지이고 매주 반복에서만 쓴다. Until은 그날 포함.</summary>
public sealed record Repeat(string Freq, int Every, IReadOnlyList<int> Weekdays, DateOnly? Until, IReadOnlyList<DateOnly> Skip)
{
    public static Repeat Of(string freq, int every = 1, params int[] weekdays) => new(freq, every, weekdays, null, []);
    public bool SameRule(Repeat? o) => o is not null && Freq == o.Freq && Every == o.Every && Until == o.Until && Weekdays.Order().SequenceEqual(o.Weekdays.Order());

    public string Label(DateOnly date)
    {
        var days = Weekdays.Count == 0 ? [(int)date.DayOfWeek] : Weekdays.Order().ToList();
        var each = Freq switch
        {
            "daily" => Every == 1 ? "매일" : $"{Every}일마다",
            "weekly" => (Every switch { 1 => "매주", 2 => "격주", _ => $"{Every}주마다" }) + " " + string.Join(", ", days.Select(d => Text.Weekdays[d])),
            "monthly" => Every == 1 ? "매월" : $"{Every}개월마다",
            "yearly" => Every == 1 ? "매년" : $"{Every}년마다",
            _ => "반복",
        };
        return Until is { } u ? $"{each}, {Text.Short(u)}까지" : each;
    }
}

public enum Scope { One, After, All }

/// <summary>shared/schema.md 4.1절. shared/reference/calendar_ref.py와 같은 순서이고 repeat.json, repeat-edit.json을 통과해야 한다.</summary>
public static class Recurrence
{
    private static DateOnly Sunday(DateOnly d) => d.AddDays(-(int)d.DayOfWeek);
    private static int Months(DateOnly d) => d.Year * 12 + d.Month - 1;

    /// <summary>day에 새로 시작하는 회차가 있는지.</summary>
    public static bool StartsOn(this CalEvent s, DateOnly day)
    {
        if (s.Repeat is not { } r || day < s.Date || day > r.Until || r.Skip.Contains(day)) return false;
        var every = Math.Max(1, r.Every);
        var n = Months(day) - Months(s.Date);
        bool Monthly(int step) => n % step == 0 && day == s.Date.AddMonths(n);
        return r.Freq switch
        {
            "daily" => (day.DayNumber - s.Date.DayNumber) % every == 0,
            "weekly" => (r.Weekdays.Count == 0 ? day.DayOfWeek == s.Date.DayOfWeek : r.Weekdays.Contains((int)day.DayOfWeek)) && (Sunday(day).DayNumber - Sunday(s.Date).DayNumber) / 7 % every == 0,
            "monthly" => Monthly(every),
            "yearly" => Monthly(every * 12),
            _ => false,
        };
    }

    /// <summary>from부터 to까지 하루라도 보이는 회차.</summary>
    public static IEnumerable<CalEvent> Occurrences(this CalEvent s, DateOnly from, DateOnly to)
    {
        if (s.Deleted || s.Repeat is null) yield break;
        var length = s.EndDate.DayNumber - s.Date.DayNumber;
        var day = from.AddDays(-length) > s.Date ? from.AddDays(-length) : s.Date;
        for (; day <= to; day = day.AddDays(1))
        {
            if (!s.StartsOn(day)) continue;
            var e = s with { Id = $"{s.Id}@{Text.Iso(day)}", SeriesId = s.Id, Date = day, EndDate = day.AddDays(length) };
            if (e.LastDay >= from) yield return e;
        }
    }

    /// <summary>매주 반복의 시작 날짜를 고른 요일로 맞춘다.</summary>
    public static CalEvent Snap(CalEvent s)
    {
        var r = s.Repeat!;
        r = r with { Weekdays = r.Freq == "weekly" ? [.. r.Weekdays.Distinct().Order()] : [] };
        var n = r.Weekdays.Count == 0 ? 0 : Enumerable.Range(0, 7).First(n => r.Weekdays.Contains((int)s.Date.AddDays(n).DayOfWeek));
        return s with { Date = s.Date.AddDays(n), EndDate = s.EndDate.AddDays(n), Repeat = r, SeriesId = null };
    }

    /// <summary>day 회차를 고치거나(edited) 지울 때(null) 저장할 기록. edited의 Repeat가 null이면 반복을 없앤다는 뜻이다.</summary>
    public static List<CalEvent> Edit(CalEvent series, DateOnly day, CalEvent? edited, Scope scope, string newId)
    {
        var rule = series.Repeat!;
        CalEvent Single() => edited! with { Id = newId, SeriesId = null, Repeat = null };
        if (scope == Scope.After && !(series.Date < day && series.Occurrences(series.Date, day.AddDays(-1)).Any(o => o.Date < day))) scope = Scope.All;
        if (scope == Scope.One)
        {
            var kept = series with { Repeat = rule with { Skip = [.. rule.Skip.Append(day).Distinct().Order()] } };
            return edited is null ? [kept] : [kept, Single()];
        }
        var delta = edited is null ? 0 : edited.Date.DayNumber - day.DayNumber;
        List<DateOnly> Shift(IEnumerable<DateOnly> days) => days.Select(d => d.AddDays(delta)).Order().ToList();
        if (scope == Scope.After)
        {
            var old = series with { Repeat = rule with { Until = day.AddDays(-1) } };
            if (edited is null) return [old];
            if (edited.Repeat is not { } next) return [old, Single()];
            return [old, Snap(edited with { Id = newId, Repeat = next with { Skip = Shift(rule.Skip.Where(d => d > day)) } })];
        }
        if (edited is null) return [series with { Deleted = true }];
        if (edited.Repeat is not { } to) return [series with { Deleted = true }, Single()];
        var start = series.Date.AddDays(delta);
        var unit = to.Freq switch { "monthly" => 1, "yearly" => 12, _ => 0 };
        if (unit > 0 && to.Freq == rule.Freq) start = delta == 0 ? series.Date : edited.Date.AddMonths(Months(series.Date) - Months(day));
        else if (unit > 0)
        {
            var n = Math.Max(0, (Months(edited.Date) - Months(series.Date)) / unit * unit);
            start = edited.Date.AddMonths(-n);
            if (start < series.Date && n > 0) start = edited.Date.AddMonths(unit - n);
        }
        var length = edited.EndDate.DayNumber - edited.Date.DayNumber;
        CalEvent Made(DateOnly s) => Snap(edited with { Id = series.Id, Date = s, EndDate = s.AddDays(length), Repeat = to with { Skip = Shift(rule.Skip) } });
        // 간격을 바꿔도 지금 고친 회차가 남도록 시작 주나 시작 날짜를 맞춘다.
        var step = to.Freq == "weekly" ? 7 : 1;
        for (var n = 0; unit == 0 && n < to.Every; n++) if (Made(start.AddDays(step * n)).StartsOn(edited.Date)) { start = start.AddDays(step * n); break; }
        return [Made(start)];
    }
}
