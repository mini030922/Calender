using System.Text.Json;
using Calender.Core;
using Xunit;

namespace Calender.Tests;

/// <summary>두 앱이 함께 통과해야 하는 shared/test-vectors</summary>
public class Vectors
{
    private static string Folder()
    {
        for (var d = new DirectoryInfo(AppContext.BaseDirectory); d is not null; d = d.Parent)
            if (Directory.Exists(Path.Combine(d.FullName, "shared", "test-vectors"))) return Path.Combine(d.FullName, "shared", "test-vectors");
        throw new DirectoryNotFoundException();
    }
    private static JsonElement Load(string name) => JsonDocument.Parse(File.ReadAllText(Path.Combine(Folder(), name))).RootElement;
    private static string[] Strings(JsonElement e) => e.EnumerateArray().Select(x => x.GetString()!).ToArray();
    private static void Same(string what, IEnumerable<Rec> expected, IEnumerable<Rec> actual) =>
        Assert.True(expected.SequenceEqual(actual), $"{what}\n기대: {string.Join("\n", expected.Select(r => r.Canon()))}\n실제: {string.Join("\n", actual.Select(r => r.Canon()))}");

    private static void Run(Kind kind, string file)
    {
        foreach (var c in Load(file).EnumerateArray())
        {
            var (name, input, expected) = (c.GetProperty("name").GetString()!, c.GetProperty("input"), c.GetProperty("expected"));
            List<Rec> Recs(JsonElement e) => e.EnumerateArray().Select(Rec.From).ToList();
            var remote = input.GetProperty("remote").EnumerateObject().ToDictionary(p => p.Name, p => p.Value.ValueKind == JsonValueKind.Null ? null : DataFile.Parse(kind, p.Value));
            var r = Merger.Merge(kind, Stamp.Parse(input.GetProperty("now").GetString()!), Recs(input.GetProperty("base")), Recs(input.GetProperty("local")), remote);
            Same($"{name} local", Recs(expected.GetProperty("local")), kind.Sort(r.Local.Values));
            var push = expected.GetProperty("push").EnumerateObject().ToDictionary(p => p.Name, p => DataFile.Parse(kind, p.Value));
            Assert.Equal(push.Keys.Order(), r.Push.Keys);
            foreach (var (m, f) in push) { Same($"{name} push {m}", f.Records, r.Push[m].Records); Assert.Equal(kind.Serialize(f), kind.Serialize(r.Push[m])); }
            Assert.Equal(Strings(expected.GetProperty("heldIds")), r.Held);
            Assert.Equal(Strings(expected.GetProperty("needMonths")), r.Need);
            Assert.Equal(Strings(expected.GetProperty("blockedMonths")), r.Blocked);
            Assert.Equal(expected.GetProperty("conflicts").EnumerateArray().Select(x => (x.GetProperty("id").GetString()!, x.GetProperty("field").GetString()!, x.GetProperty("kept").GetString()!)),
                r.Conflicts.OrderBy(x => x.Id, StringComparer.Ordinal).ThenBy(x => x.Field, StringComparer.Ordinal).Select(x => (x.Id, x.Field, x.Kept)));
        }
    }

    [Fact] public void Events() => Run(Kind.Events, "merge.json");
    [Fact] public void Todos() => Run(Kind.Todos, "merge-todos.json");
    [Fact] public void Repeats() => Run(Kind.Repeats, "merge-repeats.json");
    [Fact] public void Occurrences()
    {
        foreach (var c in Load("repeat.json").EnumerateArray())
        {
            var range = Strings(c.GetProperty("range"));
            var got = CalEvent.From(Rec.From(c.GetProperty("repeat"))).Occurrences(Text.Day(range[0]), Text.Day(range[1])).Select(e => $"{e.Id} {Text.Iso(e.Date)} {Text.Iso(e.EndDate)}");
            Assert.Equal(c.GetProperty("expected").EnumerateArray().Select(x => string.Join(" ", Strings(x))), got);
        }
    }
    [Fact] public void RepeatEdits()
    {
        string Show(CalEvent e) => $"{e.Id} {e.Title} {Text.Iso(e.Date)} {Text.Iso(e.EndDate)} {e.Start} {e.End} {e.AllDay} {e.Deleted} " +
            (e.Repeat is { } r ? $"{r.Freq} {r.Every} [{string.Join(",", r.Weekdays)}] {r.Until} [{string.Join(",", r.Skip)}]" : "");
        foreach (var c in Load("repeat-edit.json").EnumerateArray())
        {
            CalEvent One(JsonElement e) => CalEvent.From(Rec.From(e));
            var edited = c.GetProperty("edited") is { ValueKind: JsonValueKind.Object } e ? One(e) : null;
            var expected = c.GetProperty("expected");
            var got = Recurrence.Edit(One(c.GetProperty("repeat")), Text.Day(c.GetProperty("day").GetString()!), edited, Enum.Parse<Scope>(c.GetProperty("scope").GetString()!, true), "new");
            Assert.Equal([c.GetProperty("name").GetString(), .. expected.GetProperty("repeats").EnumerateArray().Concat(expected.GetProperty("events").EnumerateArray()).Select(x => Show(One(x)))],
                [c.GetProperty("name").GetString(), .. got.Select(Show)]);
        }
    }
    [Fact] public void Months() { foreach (var c in Load("sync-months.json").EnumerateArray()) Assert.Equal(Strings(c.GetProperty("expected")), Merger.SyncMonths(Strings(c.GetProperty("centers")))); }
    [Fact] public void Serialize()
    {
        var c = Load("serialize.json");
        Assert.Equal(File.ReadAllText(Path.Combine(Folder(), c.GetProperty("expectedFile").GetString()!)), Kind.Events.Serialize(DataFile.Parse(Kind.Events, c.GetProperty("input"))));
    }
    [Fact] public void Display()
    {
        foreach (var c in Load("display.json").EnumerateArray())
        {
            var events = c.GetProperty("events").EnumerateArray().Select(e => CalEvent.From(Rec.From(e))).ToList();
            foreach (var day in c.GetProperty("expected").EnumerateObject()) Assert.Equal(Strings(day.Value), events.On(Text.Day(day.Name)).Select(e => e.Id));
        }
    }
}

public sealed class FakeRemote : IRemoteStore
{
    public readonly Dictionary<string, string> Files = [];
    public int Commits = 1, Reads;
    public Func<Task> BeforeCommit = () => Task.CompletedTask;
    private static string Sha(string s) => Convert.ToHexString(System.Security.Cryptography.SHA1.HashData(System.Text.Encoding.UTF8.GetBytes(s)));
    public Task<string> Head() => Task.FromResult("c" + Commits);
    public Task<Snapshot> Read(string commit) => Task.FromResult(new Snapshot(commit, "t", Files.ToDictionary(f => f.Key, f => Sha(f.Value))));
    public Task<string> Blob(string sha) { Reads++; return Task.FromResult(Files.Values.First(v => Sha(v) == sha)); }
    public async Task<Snapshot> Commit(Snapshot from, IReadOnlyDictionary<string, string> files, string message)
    {
        await BeforeCommit();
        if (from.Commit != await Head()) throw new RemoteException(RemoteFault.Moved, "");
        foreach (var (k, v) in files) Files[k] = v;
        Commits++;
        return await Read(await Head());
    }
}

public class SyncTests
{
    private readonly FakeRemote remote = new();
    private DateTimeOffset clock = new(2026, 12, 30, 0, 0, 0, TimeSpan.Zero);
    private static readonly DateOnly Day = new(2026, 12, 30);

    private sealed class Device(Store store, Syncer syncer, FakeRemote remote)
    {
        public Store Store => store;
        public Task<SyncOutcome> Sync(string month = "2026-12") => syncer.Run(remote, [month]);
        public CalEvent Event(string id) => store.Events().Single(e => e.Id == id);
    }
    private Device New() { var s = new Store(":memory:", () => clock = clock.AddSeconds(1)); return new(s, new Syncer(s, () => clock), remote); }
    private static CalEvent Ev(string id, string title = "일정") => new(id, title, Day, Day, new(14, 0), new(15, 0), false, Color: "blue") { Reminders = [10, 60] };

    [Fact] public async Task SharesAndStaysQuiet()
    {
        var (a, b) = (New(), New());
        a.Store.Save(Ev("a", "치과")); a.Store.Save(new Todo("t", "장보기")); a.Store.Toggle("t");
        Assert.Equal(2, a.Store.Pending);
        await a.Sync(); Assert.Equal(0, a.Store.Pending);
        Assert.True((await b.Sync()).Changed);
        Assert.Equal([10, 60], b.Event("a").Reminders); Assert.True(b.Store.Todos().Single().Done);
        var (commits, reads) = (remote.Commits, remote.Reads);
        Assert.False((await b.Sync()).Changed); Assert.False((await a.Sync()).Changed);
        Assert.Equal((commits, reads), (remote.Commits, remote.Reads));
    }

    [Fact] public async Task FieldsMergeMoveAndDelete()
    {
        var (a, b) = (New(), New());
        a.Store.Save(Ev("a")); a.Store.Save(Ev("b")); await a.Sync(); await b.Sync();
        a.Store.Save(a.Event("a") with { Title = "검진" }); b.Store.Save(b.Event("a") with { Note = "2층" });
        a.Store.Save(a.Event("b") with { Date = new(2028, 5, 1), EndDate = new(2028, 5, 1) });
        await a.Sync(); await b.Sync(); await a.Sync();
        foreach (var d in new[] { a, b }) { Assert.Equal(("검진", "2층"), (d.Event("a").Title, d.Event("a").Note)); Assert.Equal(new DateOnly(2028, 5, 1), d.Event("b").Date); }
        b.Store.Save(b.Event("b") with { Deleted = true }); await b.Sync(); await a.Sync();
        Assert.Equal(2, a.Store.Events().Count); // 범위 밖의 변경은 그 달을 열 때 받는다
        await a.Sync("2028-05");
        Assert.Single(a.Store.Events());
    }

    /// <summary>오래전에 시작한 반복도 새 기기에 오고, 두 기기에서 뺀 날짜가 모두 남는다.</summary>
    [Fact] public async Task RepeatsShare()
    {
        var (a, b) = (New(), New());
        DateOnly From = new(2026, 12, 27), To = new(2027, 1, 30);
        List<DateOnly> Days(Device d) => d.Store.Events(From, To).Select(e => e.Date).Order().ToList();
        var single = Ev("old", "수업") with { Date = new(2025, 3, 5), EndDate = new(2025, 3, 5) };
        a.Store.Edit(single, single);
        a.Store.Edit(single, single with { Repeat = Repeat.Of("weekly", 1, 3) }); // 수요일
        Assert.Empty(a.Store.Events());
        await a.Sync(); await b.Sync();
        Assert.Equal([new(2026, 12, 30), new(2027, 1, 6), new(2027, 1, 13), new(2027, 1, 20), new(2027, 1, 27)], Days(b));
        CalEvent At(Device d, int m, int day) => d.Store.Events(From, To).Single(e => e.Date == new DateOnly(2027, m, day));
        a.Store.Edit(At(a, 1, 6), null); b.Store.Edit(At(b, 1, 13), At(b, 1, 13) with { Date = new(2027, 1, 14), EndDate = new(2027, 1, 14) });
        await a.Sync(); await b.Sync(); await a.Sync();
        Assert.Equal([new(2026, 12, 30), new(2027, 1, 14), new(2027, 1, 20), new(2027, 1, 27)], Days(a)); Assert.Equal(Days(a), Days(b));
        a.Store.Edit(At(a, 1, 20), null, Scope.After); await a.Sync(); await b.Sync();
        Assert.Equal([new(2026, 12, 30), new(2027, 1, 14)], Days(b));
        Assert.Equal(0, a.Store.Pending + b.Store.Pending);
        var commits = remote.Commits; await a.Sync(); await b.Sync(); Assert.Equal(commits, remote.Commits);
    }

    [Fact] public async Task RaceAndEditDuringSync()
    {
        var (a, b) = (New(), New());
        a.Store.Save(Ev("a", "처음")); b.Store.Save(Ev("b"));
        var once = true;
        remote.BeforeCommit = async () => { if (!once) return; once = false; await b.Sync(); a.Store.Save(Ev("a", "나중")); };
        await a.Sync(); await a.Sync(); await b.Sync();
        Assert.Equal("나중", b.Event("a").Title); Assert.Equal(2, a.Store.Events().Count); Assert.Equal(0, a.Store.Pending);
    }

    /// <summary>안드로이드 앱이나 사람이 쓴 파일을 받아들이고, 모르는 필드와 깨진 파일을 건드리지 않는다.</summary>
    [Fact] public async Task ForeignFiles()
    {
        remote.Files["data/2026-12.json"] = """{"schemaVersion":1,"month":"2026-12","events":[{"id":"x","title":"손으로","date":"2026-12-31","allDay":true,"createdAt":"2026-12-30T00:00:00Z","updatedAt":"2026-12-30T00:00:00Z","deleted":false,"place":{"name":"서면"}}]}""";
        var a = New(); await a.Sync();
        Assert.Equal(1, remote.Commits);
        a.Store.Save(a.Event("x") with { Note = "메모" }); await a.Sync();
        Assert.Contains("서면", remote.Files["data/2026-12.json"]);
        remote.Files["data/2026-12.json"] = "{ 깨짐"; remote.Commits++;
        a.Store.Save(a.Event("x") with { Note = "고침" });
        Assert.Equal(["2026-12"], (await a.Sync()).Blocked);
        Assert.Equal("{ 깨짐", remote.Files["data/2026-12.json"]); Assert.Equal("고침", a.Event("x").Note);
    }
}

public class RuleTests
{
    private static readonly DateOnly Today = new(2026, 12, 30);
    [Fact] public void TodoOrder()
    {
        Todo[] all = [new("done", "a", Done: true), new("shared", "b"), new("due", "c", DueDate: Today.AddDays(3)), new("today", "d", Today), new("late", "e", Today.AddDays(-1)),
            new("lateDone", "f", Today.AddDays(-1), Done: true), new("future", "g", Today.AddDays(1)), new("expired", "h", DueDate: Today.AddDays(-1), Done: true)];
        Assert.Equal(["late", "today", "due", "shared", "done"], all.ForToday(Today).Select(t => t.Id));
        Assert.Equal("공용 ~1월 2일", all[2].Label(Today));
        Assert.Equal("이날 종료", all[2].Label(Today, Today.AddDays(3)));
        Assert.Equal("오늘 종료", all[2].Label(Today.AddDays(3)));
        Assert.False((all[2] with { Done = true }).EndsOn(Today.AddDays(3)));
    }
    [Fact] public void Reminders()
    {
        var zone = TimeZoneInfo.CreateCustomTimeZone("k", TimeSpan.FromHours(9), "k", "k");
        DateTimeOffset At(int h, int m = 0) => new(2026, 12, 30, h, m, 0, TimeSpan.FromHours(9));
        var e = new CalEvent("a", "회의", Today, Today, new(14, 0), new(15, 0), false) { Reminders = [0, 10], UpdatedAt = At(8) };
        Assert.Single(Rules.DueReminders([e], At(13), At(13, 50), zone));
        Assert.Empty(Rules.DueReminders([e], At(13, 50), At(13, 55), zone));
        Assert.Empty(Rules.DueReminders([e with { UpdatedAt = At(13, 55) }], At(13), At(13, 56), zone));
    }
    [Fact] public void StoreSurvivesReopen()
    {
        var path = Path.Combine(Path.GetTempPath(), Guid.NewGuid() + ".db");
        using (var s = new Store(path)) s.Save(new Todo("t", " 장보기 "));
        using (var s = new Store(path)) { Assert.Equal("장보기", s.Todos().Single().Title); Assert.Equal(1, s.Pending); }
        File.Delete(path);
    }
}
