using System.Globalization;
using System.Text.Json;

namespace Calender.Core;

/// <summary>화면이 쓰는 일정. 저장 형식은 shared/schema.md를 따른다.</summary>
public sealed record CalEvent(string Id, string Title, DateOnly Date, DateOnly EndDate, TimeOnly? Start, TimeOnly? End, bool AllDay,
    string Note = "", string? Color = null, bool Deleted = false)
{
    public IReadOnlyList<int> Reminders { get; init; } = [];
    public DateTimeOffset UpdatedAt { get; init; }
    /// <summary>반복 규칙. 저장된 반복 일정과 거기서 계산한 회차에 있다.</summary>
    public Repeat? Repeat { get; init; }
    /// <summary>반복 일정의 한 회차면 원래 기록의 id.</summary>
    public string? SeriesId { get; init; }

    /// <summary>00:00에 끝나는 일정은 끝나는 날에 표시하지 않는다.</summary>
    public DateOnly LastDay => !AllDay && EndDate > Date && End == TimeOnly.MinValue ? EndDate.AddDays(-1) : EndDate;
    public bool MultiDay => LastDay > Date;
    public string Name => string.IsNullOrWhiteSpace(Title) ? "제목 없음" : Title;
    public bool On(DateOnly day) => !Deleted && day >= Date && day <= LastDay;

    public static CalEvent From(Rec r) => new(
        r.Id, r.Str("title") ?? "", Text.Day(r.Str("date")!), Text.Day(r.Str("endDate") ?? r.Str("date")!), Text.Time(r.Str("startTime")), Text.Time(r.Str("endTime")),
        r.Flag("allDay") || r.Str("startTime") is null, r.Str("note") ?? "", r.Str("color"), r.Deleted)
    {
        Reminders = r.Get("reminders") is { ValueKind: JsonValueKind.Array } a ? a.EnumerateArray().Where(v => v.ValueKind == JsonValueKind.Number && v.TryGetInt32(out _)).Select(v => v.GetInt32()).ToList() : [],
        UpdatedAt = Stamp.Parse(r.Updated),
        Repeat = r.Str("freq") is { } freq ? new(freq, r.Get("every")!.Value.GetInt32(), r.Get("weekdays")!.Value.EnumerateArray().Select(v => v.GetInt32()).ToList(),
            r.Str("until") is { } until ? Text.Day(until) : null, r.Get("skip")!.Value.EnumerateArray().Select(v => Text.Day(v.GetString()!)).ToList()) : null,
    };

    /// <summary>모르는 필드는 이전 기록에서 이어받는다.</summary>
    public Rec ToRec(Rec? old, string stamp)
    {
        var r = (old ?? new Rec([])).With("id", Id).With("title", Title.Trim()).With("date", Text.Iso(Date)).With("endDate", Text.Iso(EndDate))
            .With("startTime", AllDay ? null : Start?.ToString("HH:mm", CultureInfo.InvariantCulture)).With("endTime", AllDay ? null : End?.ToString("HH:mm", CultureInfo.InvariantCulture))
            .With("allDay", AllDay).With("note", Note.Trim()).With("createdAt", old?.Str("createdAt") ?? stamp).With("updatedAt", stamp).With("deleted", Deleted);
        if (Repeat is { } p) r = r.With("freq", p.Freq).With("every", JsonSerializer.SerializeToElement(p.Every)).With("weekdays", JsonSerializer.SerializeToElement(p.Weekdays))
            .With("until", p.Until is { } u ? Text.Iso(u) : null).With("skip", JsonSerializer.SerializeToElement(p.Skip.Select(Text.Iso)));
        r = Color is null ? r.Without("color") : r.With("color", Color);
        var times = Reminders.Distinct().Order().ToArray();
        return times.Length == 0 ? r.Without("reminders") : r.With("reminders", JsonSerializer.SerializeToElement(times));
    }
}

/// <summary>체크하는 할 일. Date가 있으면 그날의 할 일, 없으면 공용이다.</summary>
public sealed record Todo(string Id, string Title, DateOnly? Date = null, DateOnly? DueDate = null, bool Done = false, bool Deleted = false)
{
    public string CreatedAt { get; init; } = "";
    public bool Shared => Date is null;
    public string Name => string.IsNullOrWhiteSpace(Title) ? "제목 없음" : Title;
    public bool Overdue(DateOnly today) => !Done && (Date ?? DueDate) < today;
    /// <summary>끝내지 않은 공용이 그날 끝나는지. 화면에서 빨간색으로 알린다.</summary>
    public bool EndsOn(DateOnly day) => !Done && Shared && DueDate == day;
    /// <summary>day는 지금 보고 있는 날짜.</summary>
    public string Label(DateOnly today, DateOnly? day = null) => EndsOn(day ?? today) ? ((day ?? today) == today ? "오늘 종료" : "이날 종료") : Date is { } d ? Text.Relative(d, today) ?? Text.Short(d) : "공용" + (DueDate is { } due ? $" ~{Text.Short(due)}" : "");

    public static Todo From(Rec r) => new(r.Id, r.Str("title") ?? "", Day(r.Str("date")), Day(r.Str("dueDate")), r.Flag("done"), r.Deleted) { CreatedAt = r.Str("createdAt") ?? "" };
    private static DateOnly? Day(string? s) => s is null ? null : Text.Day(s);

    public Rec ToRec(Rec? old, string stamp) => (old ?? new Rec([])).With("id", Id).With("title", Title.Trim())
        .With("date", Date is { } d ? Text.Iso(d) : null).With("dueDate", Date is null && DueDate is { } due ? Text.Iso(due) : null)
        .With("done", Done).With("doneAt", !Done ? null : old?.Str("doneAt") ?? stamp)
        .With("createdAt", old?.Str("createdAt") ?? stamp).With("updatedAt", stamp).With("deleted", Deleted);
}

public static class Text
{
    public static readonly string[] Weekdays = ["일", "월", "화", "수", "목", "금", "토"];
    public static DateOnly Day(string s) => DateOnly.ParseExact(s, "yyyy-MM-dd", CultureInfo.InvariantCulture);
    public static TimeOnly? Time(string? s) => s is null ? null : TimeOnly.ParseExact(s, "HH:mm", CultureInfo.InvariantCulture);
    public static string Iso(DateOnly d) => d.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
    public static string Short(DateOnly d) => $"{d.Month}월 {d.Day}일";
    public static string Weekday(DateOnly d) => Weekdays[(int)d.DayOfWeek] + "요일";
    public static string Clock(TimeOnly t, bool is24) => is24 ? t.ToString("HH:mm", CultureInfo.InvariantCulture) : $"{(t.Hour < 12 ? "오전" : "오후")} {(t.Hour + 11) % 12 + 1}:{t.Minute:00}";
    public static string? Relative(DateOnly d, DateOnly today) => (d.DayNumber - today.DayNumber) switch { 0 => "오늘", 1 => "내일", -1 => "어제", _ => null };

    /// <summary>목록에서 그날 기준으로 보여 줄 시각. 첫 값은 크게, 둘째 값은 작게 쓴다.</summary>
    public static (string First, string? Second) TimeOn(CalEvent e, DateOnly day, bool is24)
    {
        string until = $"{Short(e.EndDate)}까지";
        string start = e.Start is { } s ? Clock(s, is24) : "";
        if (e.AllDay) return ("종일", e.MultiDay ? until : null);
        if (!e.MultiDay) return (start, e.End is { } x && x != e.Start ? Clock(x, is24) : null);
        if (day == e.Date) return (start, until);
        return ("계속", day == e.LastDay && e.EndDate == day && e.End is { } end ? $"{Clock(end, is24)}까지" : until);
    }
}

public sealed record Segment(CalEvent Event, int From, int To, int Lane);

public static class Rules
{
    /// <summary>그날 목록 순서: 종일, 시작 시각, id. 전날부터 이어진 일정은 00:00으로 본다.</summary>
    public static List<CalEvent> On(this IEnumerable<CalEvent> list, DateOnly day) => list.Where(e => e.On(day))
        .OrderBy(e => !e.AllDay).ThenBy(e => e.AllDay || e.Date != day ? TimeOnly.MinValue : e.Start ?? TimeOnly.MinValue).ThenBy(e => e.Id, StringComparer.Ordinal).ToList();

    private static List<Todo> Order(IEnumerable<Todo> list) => list.OrderBy(t => t.Done).ThenBy(t => t.Date ?? t.DueDate ?? DateOnly.MaxValue).ThenBy(t => t.Shared)
        .ThenBy(t => t.CreatedAt, StringComparer.Ordinal).ThenBy(t => t.Id, StringComparer.Ordinal).ToList();

    /// <summary>오늘 볼 할 일. 지난 날짜의 끝내지 않은 것은 남고, 끝낸 것은 그 날짜나 종료 날짜까지 보인다.</summary>
    public static List<Todo> ForToday(this IEnumerable<Todo> list, DateOnly today) => Order(list.Where(t => !t.Deleted
        && (t.Date is { } d ? d == today || d < today && !t.Done : !(t.Done && t.DueDate < today))));

    public static List<Todo> Upcoming(this IEnumerable<Todo> list, DateOnly today) => Order(list.Where(t => !t.Deleted && t.Date > today));
    public static List<Todo> On(this IEnumerable<Todo> list, DateOnly day) => Order(list.Where(t => !t.Deleted && (t.Date == day || t.DueDate == day)));

    public static List<DateOnly> Weeks(int year, int month)
    {
        var first = new DateOnly(year, month, 1);
        var last = first.AddMonths(1).AddDays(-1);
        var weeks = new List<DateOnly>();
        for (var w = first.AddDays(-(int)first.DayOfWeek); w <= last; w = w.AddDays(7)) weeks.Add(w);
        return weeks;
    }

    /// <summary>겹치지 않도록 줄을 배정한다. 여러 날 일정이 위로 오게 해서 막대가 이어져 보이게 한다.</summary>
    public static List<Segment> LayoutWeek(DateOnly start, IEnumerable<CalEvent> events)
    {
        var end = start.AddDays(6);
        DateOnly Begin(CalEvent e) => e.Date > start ? e.Date : start;
        var lanes = new List<int>();
        var result = new List<Segment>();
        foreach (var e in events.Where(e => !e.Deleted && e.Date <= end && e.LastDay >= start)
            .OrderBy(Begin).ThenByDescending(e => e.LastDay).ThenBy(e => !e.AllDay).ThenBy(e => e.Start).ThenBy(e => e.Id, StringComparer.Ordinal))
        {
            var from = Begin(e).DayNumber - start.DayNumber;
            var to = (e.LastDay < end ? e.LastDay : end).DayNumber - start.DayNumber;
            var lane = lanes.FindIndex(x => x < from);
            if (lane < 0) { lane = lanes.Count; lanes.Add(to); } else lanes[lane] = to;
            result.Add(new(e, from, to, lane));
        }
        return result;
    }

    public static int ShownLanes(List<Segment> segments, int max) => max > 1 && segments.Any(s => s.Lane >= max) ? max - 1 : max;
    public static int HiddenOn(List<Segment> segments, int col, int shown) => segments.Count(s => s.Lane >= shown && s.From <= col && col <= s.To);

    public const int DayMinutes = 24 * 60;
    public static int[] ReminderChoices(bool allDay) => allDay ? [0, DayMinutes, 7 * DayMinutes] : [0, 10, 30, 60, DayMinutes, 7 * DayMinutes];
    public static string ReminderLabel(int m, bool allDay)
    {
        var before = m switch
        {
            0 => allDay ? "당일" : "시작할 때", 7 * DayMinutes => "일주일 전", DayMinutes => "하루 전",
            _ => m % DayMinutes == 0 ? $"{m / DayMinutes}일 전" : m % 60 == 0 ? $"{m / 60}시간 전" : $"{m}분 전",
        };
        return allDay ? before + " 오전 9시" : before;
    }

    /// <summary>지난번 확인 뒤로 울릴 때가 된 일정. 이미 지난 시각으로 새로 맞춘 알림과 하루 넘게 놓친 알림은 뺀다.</summary>
    public static List<CalEvent> DueReminders(IEnumerable<CalEvent> events, DateTimeOffset since, DateTimeOffset now, TimeZoneInfo zone) => events
        .Where(e => !e.Deleted).SelectMany(e => e.Reminders.Distinct().Select(m =>
        {
            var local = e.Date.ToDateTime(e.AllDay ? new TimeOnly(9, 0) : e.Start ?? new TimeOnly(9, 0));
            return (e, at: new DateTimeOffset(local, zone.GetUtcOffset(local)).AddMinutes(-m));
        }))
        .Where(x => x.at > since && x.at <= now && x.at >= x.e.UpdatedAt && x.at >= now.AddDays(-1)).OrderBy(x => x.at).Select(x => x.e).ToList();

    private static readonly (string Key, string[] Words)[] Hints =
    [
        ("red", ["시험", "마감", "제출", "면접", "고사"]), ("yellow", ["생일", "생신", "기념일", "결혼", "제사"]),
        ("orange", ["알바", "근무", "출근", "회의", "미팅"]), ("blue", ["수업", "강의", "학교", "학원", "세미나"]),
        ("purple", ["공부", "스터디", "과제", "프로젝트", "포트폴리오"]), ("pink", ["약속", "저녁", "점심", "영화", "여행", "모임", "데이트"]),
    ];

    /// <summary>제목에 든 말로 라벨을 추천한다. 위에 있는 라벨이 먼저다.</summary>
    public static string? SuggestLabel(string title) => Hints.FirstOrDefault(h => h.Words.Any(title.Contains)).Key;
}
