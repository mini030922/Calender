using System.Globalization;
using System.Text;
using System.Text.Json;

namespace Calender.Core;

/*
 * shared/schema.md 5절의 병합 규칙. shared/reference/calendar_ref.py와 같은 순서로 옮겼고
 * shared/test-vectors를 모두 통과해야 한다. 규칙을 바꾸려면 그쪽을 먼저 고친다.
 */

public static class Stamp
{
    public static DateTimeOffset Parse(string s) => DateTimeOffset.Parse(s, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal);
    public static string Format(DateTimeOffset t) => t.UtcDateTime.ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture);

    /// <summary>max(현재 시각, 이전 updatedAt + 1ms). 기기 시계가 뒤로 가도 값이 줄지 않는다.</summary>
    public static string Next(string? previous, DateTimeOffset now)
    {
        var current = Format(now);
        if (previous is null) return current;
        var floor = Format(Parse(previous).AddMilliseconds(1));
        return string.CompareOrdinal(current, floor) > 0 ? current : floor;
    }
}

/// <summary>일정, 리마인더, 반복 일정은 묶음과 파일 나누는 방법만 다르다.</summary>
public sealed class Kind
{
    public static readonly Kind Events = new("events", [("time", ["date", "endDate", "startTime", "endTime", "allDay"])],
        ["id", "title", "date", "endDate", "startTime", "endTime", "allDay", "note", "createdAt", "updatedAt", "deleted", "movedTo"]);
    public static readonly Kind Todos = new("todos", [("when", ["date", "dueDate"]), ("done", ["done", "doneAt"])],
        ["id", "title", "date", "dueDate", "done", "doneAt", "createdAt", "updatedAt", "deleted"]);

    public static readonly Kind Repeats = new("repeats", [("time", ["date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays"])],
        ["id", "title", "date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays", "until", "skip", "note", "createdAt", "updatedAt", "deleted"]) { Sets = ["skip"] };
    public static readonly Kind[] All = [Events, Todos, Repeats];

    /// <summary>양쪽에서 넣고 뺀 것을 모두 반영하는 목록 필드.</summary>
    public string[] Sets { get; private init; } = [];
    public string Array { get; }
    public (string Name, string[] Keys)[] Groups { get; }
    public string[] KeyOrder { get; }
    public HashSet<string> Special { get; }

    private Kind(string array, (string, string[])[] groups, string[] keyOrder)
    {
        (Array, Groups, KeyOrder) = (array, groups, keyOrder);
        Special = [.. groups.SelectMany(g => g.Item2), "id", "createdAt", "updatedAt", "deleted", "movedTo"];
    }

    public string FileOf(Rec r) => this == Events ? r.Str("date")![..7] : Array;

    public IEnumerable<Rec> Sort(IEnumerable<Rec> list) => this == Events
        ? list.OrderBy(r => r.Str("date"), StringComparer.Ordinal).ThenBy(r => r.Str("startTime") ?? "", StringComparer.Ordinal).ThenBy(r => r.Id, StringComparer.Ordinal)
        : list.OrderBy(r => r.Str("createdAt"), StringComparer.Ordinal).ThenBy(r => r.Id, StringComparer.Ordinal);

    public Rec Normalize(Rec r)
    {
        if (this != Todos && !r.Has("endDate")) r = r.With("endDate", r.Str("date"));
        foreach (var k in new[] { "createdAt", "updatedAt" }) r = r.With(k, Stamp.Format(Stamp.Parse(r.Str(k)!)));
        return r;
    }

    public string Serialize(DataFile file)
    {
        var o = new StringBuilder();
        var fields = new List<KeyValuePair<string, Action<int>>>();
        void Add(string k, JsonElement v) => fields.Add(new(k, d => Json.Write(v, d, o)));
        foreach (var k in new[] { "schemaVersion", "month" }) if (file.Head.TryGetValue(k, out var v)) Add(k, v);
        foreach (var (k, v) in file.Head.OrderBy(h => h.Key, StringComparer.Ordinal)) if (k is not ("schemaVersion" or "month")) Add(k, v);
        fields.Add(new(Array, d => Json.WriteArray(Sort(file.Records).Select(r => (Action<int>)(x => Json.Write(Ordered(r, o), x, o))).ToList(), d, o)));
        Json.Write(fields, 0, o);
        return o.Append('\n').ToString();
    }

    private List<KeyValuePair<string, Action<int>>> Ordered(Rec r, StringBuilder o) =>
        KeyOrder.Where(r.Has).Concat(r.Keys.Where(k => !KeyOrder.Contains(k)).Order(StringComparer.Ordinal))
            .Select(k => new KeyValuePair<string, Action<int>>(k, d => Json.Write(r.Get(k)!.Value, d, o))).ToList();
}

/// <summary>파일 하나. Head는 기록 목록을 뺀 최상위 필드다.</summary>
public sealed record DataFile(Dictionary<string, JsonElement> Head, List<Rec> Records)
{
    public int Version => Head.TryGetValue("schemaVersion", out var v) && v.TryGetInt32(out var n) ? n : int.MaxValue;

    public static DataFile Empty(Kind kind, string name)
    {
        var head = new Dictionary<string, JsonElement> { ["schemaVersion"] = JsonSerializer.SerializeToElement(Merger.SchemaVersion) };
        if (kind == Kind.Events) head["month"] = JsonSerializer.SerializeToElement(name);
        return new(head, []);
    }

    /// <summary>읽을 수 없는 파일. 더 높은 버전과 똑같이 건드리지 않는다.</summary>
    public static readonly DataFile Unreadable = new([], []);

    public static DataFile Parse(Kind kind, JsonElement e) => new(
        e.EnumerateObject().Where(p => p.Name != kind.Array).ToDictionary(p => p.Name, p => p.Value.Clone()),
        e.TryGetProperty(kind.Array, out var list) ? list.EnumerateArray().Select(Rec.From).ToList() : throw new FormatException(kind.Array));

    /// <summary>필수 값이 빠진 기록이 하나라도 있으면 파일 전체를 읽지 않는다.</summary>
    public static DataFile Read(Kind kind, string text)
    {
        try
        {
            using var doc = JsonDocument.Parse(text);
            if (!doc.RootElement.TryGetProperty("schemaVersion", out var v) || v.GetInt32() > Merger.SchemaVersion) return Unreadable;
            var file = Parse(kind, doc.RootElement);
            foreach (var r in file.Records.Select(kind.Normalize))
            {
                if (r.Str("id") is null) return Unreadable;
                if (kind == Kind.Todos) continue;
                if (kind == Kind.Repeats) { _ = CalEvent.From(r).Repeat ?? throw new FormatException("freq"); }
                DateOnly.ParseExact(r.Str("date")!, "yyyy-MM-dd"); DateOnly.ParseExact(r.Str("endDate")!, "yyyy-MM-dd");
            }
            return file;
        }
        catch (Exception e) when (e is JsonException or FormatException or ArgumentException or InvalidOperationException or NullReferenceException) { return Unreadable; }
    }
}

public sealed record Conflict(string Id, string Field, string Kept, string Lost);

public sealed record MergeResult(SortedDictionary<string, Rec> Local, SortedDictionary<string, DataFile> Push, List<Conflict> Conflicts,
    SortedSet<string> Held, SortedSet<string> Need, SortedSet<string> Blocked);

public static class Merger
{
    public const int SchemaVersion = 1;
    private static readonly TimeSpan Purge = TimeSpan.FromDays(90);
    private static int Cmp(string? a, string? b) => string.CompareOrdinal(a, b);

    /// <summary>같은 id의 원격 기록 중 하나를 고른다.</summary>
    private static Rec Collapse(IEnumerable<Rec> copies) => copies.Aggregate((a, b) => Fresher(a, b) >= 0 ? a : b);

    private static int Fresher(Rec a, Rec b)
    {
        var c = Cmp(a.Updated, b.Updated);
        if (c == 0) c = (!a.Deleted).CompareTo(!b.Deleted);
        if (c == 0) c = Cmp(a.Str("date") ?? "", b.Str("date") ?? "");
        return c != 0 ? c : Cmp(a.Canon(), b.Canon());
    }

    private static Rec Restamp(Rec o, Rec l, Rec r)
    {
        if (o.Same(r)) return r;
        if (o.Same(l) && Cmp(l.Updated, r.Updated) > 0) return l;
        var later = Cmp(l.Updated, r.Updated) > 0 ? l.Updated : r.Updated;
        return o.With("updatedAt", Stamp.Format(Stamp.Parse(later).AddMilliseconds(1)));
    }

    private static Rec Fields(Kind kind, Rec b, Rec l, Rec r, List<Conflict> log)
    {
        var localLater = Cmp(l.Updated, r.Updated) > 0;
        var o = new Dictionary<string, JsonElement> { ["id"] = r.Get("id")!.Value };
        var singles = b.Keys.Concat(l.Keys).Concat(r.Keys).Distinct().Where(k => !kind.Special.Contains(k)).Order(StringComparer.Ordinal).Select(k => (Name: k, Keys: new[] { k }));
        foreach (var (name, keys) in kind.Groups.Concat(singles))
        {
            Rec Pick(Rec e) => new(e.Fields.Where(f => keys.Contains(f.Key)));
            Rec vb = Pick(b), vl = Pick(l), vr = Pick(r), chosen;
            if (kind.Sets.Contains(name))
            {
                HashSet<string> Items(Rec e) => e.Get(name) is { ValueKind: JsonValueKind.Array } a ? [.. a.EnumerateArray().Select(v => v.GetString()!)] : [];
                HashSet<string> sb = Items(b), sl = Items(l), sr = Items(r);
                o[name] = JsonSerializer.SerializeToElement(sb.Union(sl).Union(sr).Where(x => !sb.Contains(x) || sl.Contains(x) && sr.Contains(x)).Order(StringComparer.Ordinal));
                continue;
            }
            if (vl.Equals(vr) || vl.Equals(vb)) chosen = vr;
            else if (vr.Equals(vb)) chosen = vl;
            else
            {
                chosen = localLater ? vl : vr;
                log.Add(new(r.Id, name, localLater ? "local" : "remote", (localLater ? vr : vl).ToJson()));
            }
            foreach (var (k, v) in chosen.Fields) o[k] = v;
        }
        var created = Cmp(l.Str("createdAt"), r.Str("createdAt")) < 0 ? l : r;
        return Restamp(new Rec(o).With("createdAt", created.Str("createdAt")).With("deleted", false), l, r);
    }

    /// <summary>b는 마지막 동기화 때의 사본, l은 로컬, r은 원격.</summary>
    private static Rec? Record(Kind kind, Rec? b, Rec? l, Rec? r, List<Conflict> log)
    {
        l ??= b;
        if (l is null) return r;
        if (r is null)
        {
            if (b is null) return l.Deleted ? null : l;
            if (l.Same(b) || l.Deleted) return null;
            log.Add(new(l.Id, "deleted", "local", "null"));
            return l;
        }
        if (l.Same(r)) return r;
        var c = Cmp(l.Updated, r.Updated);
        var localWins = c > 0 || c == 0 && l.Deleted && !r.Deleted;
        void Log(string field) => log.Add(new(r.Id, field, localWins ? "local" : "remote", (localWins ? r : l).ToJson()));
        if (b is null) { Log("record"); return localWins ? l : r; }
        if (l.Same(b)) return r;
        if (r.Same(b)) return Restamp(l, l, r);
        if (l.Deleted || r.Deleted)
        {
            if (l.Deleted != r.Deleted) Log("deleted");
            return localWins ? l : r;
        }
        return Fields(kind, b, l, r, log);
    }

    /// <summary>remote에서 빠진 파일은 아직 받지 않은 것, null은 저장소에 없는 것이다.</summary>
    public static MergeResult Merge(Kind kind, DateTimeOffset now, IEnumerable<Rec> baseList, IEnumerable<Rec> localList, IReadOnlyDictionary<string, DataFile?> remote)
    {
        var bases = baseList.Select(kind.Normalize).ToDictionary(r => r.Id);
        var local = localList.Select(kind.Normalize).ToDictionary(r => r.Id);
        var baseFiles = bases.Values.Select(kind.FileOf).ToHashSet();
        SortedSet<string> Set() => new(StringComparer.Ordinal);
        var (blocked, need, held) = (Set(), Set(), Set());
        var fetched = new SortedDictionary<string, DataFile>(StringComparer.Ordinal);
        var files = new SortedDictionary<string, Dictionary<string, Rec>>(StringComparer.Ordinal);
        foreach (var (name, file) in remote)
        {
            if (file is null && baseFiles.Contains(name) || file is not null && file.Version > SchemaVersion) { blocked.Add(name); continue; }
            fetched[name] = file ?? DataFile.Empty(kind, name);
            files[name] = fetched[name].Records.Select(kind.Normalize).GroupBy(r => r.Id).ToDictionary(g => g.Key, g => Collapse(g));
        }
        var before = files.ToDictionary(f => f.Key, f => new Dictionary<string, Rec>(f.Value));

        var log = new List<Conflict>();
        var result = new SortedDictionary<string, Rec>(StringComparer.Ordinal);
        var ids = bases.Keys.Concat(local.Keys).Concat(files.Values.SelectMany(f => f.Keys)).Distinct().Order(StringComparer.Ordinal).ToList();
        foreach (var id in ids)
        {
            var b = bases.GetValueOrDefault(id);
            var l = local.GetValueOrDefault(id) ?? b;
            var copies = files.Values.Where(f => f.ContainsKey(id)).Select(f => f[id]).ToList();
            var r = copies.Count > 0 ? Collapse(copies) : null;
            var changed = l is not null && (b is null || !l.Same(b));
            var newer = r is not null && b is not null && Cmp(r.Updated, b.Updated) > 0;
            var wanted = new HashSet<string>();
            if (l is not null) wanted.Add(kind.FileOf(l));
            if (b is not null) wanted.Add(kind.FileOf(b));
            if (r?.Str("movedTo") is { } moved) wanted.Add(moved);
            wanted.ExceptWith(fetched.Keys);
            if (wanted.Count > 0)
            {
                if (l is null) continue;
                result[id] = l;
                if (changed || newer) { held.Add(id); need.UnionWith(wanted.Except(blocked)); }
                continue;
            }
            var w = Record(kind, b, l, r, log);
            if (w is null) continue;
            if (!w.Deleted) w = w.Without("movedTo");
            result[id] = w;
            var target = kind.FileOf(w);
            if (!files[target].TryGetValue(id, out var there) || !there.Equals(w)) files[target][id] = w;
            foreach (var (name, file) in files)
            {
                if (name == target || !file.TryGetValue(id, out var old) || old.Deleted) continue;
                var gone = old.With("deleted", true).With("updatedAt", w.Updated);
                file[id] = w.Deleted ? gone : gone.With("movedTo", target);
            }
        }

        var limit = Stamp.Format(now - Purge);
        var push = new SortedDictionary<string, DataFile>(StringComparer.Ordinal);
        foreach (var (name, file) in files)
        {
            var was = before[name];
            if (file.Count == was.Count && file.All(f => was.TryGetValue(f.Key, out var v) && v.Equals(f.Value))) continue;
            foreach (var (id, e) in file.ToList())
            {
                if (!e.Deleted || Cmp(e.Updated, limit) > 0 || !was.TryGetValue(id, out var old) || !old.Equals(e)) continue;
                file.Remove(id);
                if (result.TryGetValue(id, out var kept) && kept.Deleted && kind.FileOf(kept) == name) result.Remove(id);
            }
            push[name] = fetched[name] with { Records = kind.Sort(file.Values).ToList() };
        }
        return new(result, push, log, held, need, blocked);
    }

    /// <summary>기준 달마다 앞뒤 6개월을 합친 범위.</summary>
    public static SortedSet<string> SyncMonths(IEnumerable<string> centers) =>
        new(centers.SelectMany(c => Enumerable.Range(-6, 13).Select(n => DateOnly.ParseExact(c + "-01", "yyyy-MM-dd").AddMonths(n).ToString("yyyy-MM", CultureInfo.InvariantCulture))), StringComparer.Ordinal);
}
