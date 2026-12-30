using Microsoft.Data.Sqlite;

namespace Calender.Core;

public sealed record ConflictRow(string Title, string Field, string Kept);

/// <summary>
/// 로컬 저장소. 기록을 JSON 그대로 두어 모르는 필드가 사라지지 않는다.
/// 화면은 항상 여기를 읽고, 동기화는 뒤에서 따로 돈다.
/// </summary>
public sealed class Store : IDisposable
{
    private readonly SqliteConnection db;
    private readonly Lock gate = new();
    private readonly Func<DateTimeOffset> now;
    private readonly Dictionary<Kind, Dictionary<string, (Rec Rec, bool Dirty)>> cache = [];

    /// <summary>사용자가 고쳤을 때.</summary>
    public event Action? Edited;
    /// <summary>고쳤거나 동기화로 받아서 화면을 다시 그려야 할 때.</summary>
    public event Action? Changed;

    public Store(string path, Func<DateTimeOffset>? now = null)
    {
        this.now = now ?? (() => DateTimeOffset.UtcNow);
        db = new SqliteConnection(new SqliteConnectionStringBuilder { DataSource = path, Pooling = false }.ToString());
        db.Open();
        Run("PRAGMA journal_mode=WAL");
        Migrate();
        foreach (var kind in Kind.All)
        {
            var rows = new Dictionary<string, (Rec, bool)>();
            using var c = Command("SELECT id, json, dirty FROM records WHERE kind = $a", kind.Array);
            using var r = c.ExecuteReader();
            while (r.Read()) rows[r.GetString(0)] = (Rec.Parse(r.GetString(1)), r.GetInt32(2) != 0);
            cache[kind] = rows;
        }
    }

    private void Migrate()
    {
        using var c = Command("PRAGMA user_version");
        var version = Convert.ToInt32(c.ExecuteScalar());
        if (version < 1)
        {
            using var t = db.BeginTransaction();
            Run("CREATE TABLE records (kind TEXT NOT NULL, id TEXT NOT NULL, json TEXT NOT NULL, dirty INTEGER NOT NULL, PRIMARY KEY (kind, id))");
            Run("CREATE TABLE record_base (kind TEXT NOT NULL, id TEXT NOT NULL, json TEXT NOT NULL, PRIMARY KEY (kind, id))");
            Run("CREATE TABLE sync_files (path TEXT PRIMARY KEY, sha TEXT NOT NULL, content TEXT NOT NULL)");
            Run("CREATE TABLE conflict_log (number INTEGER PRIMARY KEY AUTOINCREMENT, at TEXT NOT NULL, title TEXT NOT NULL, field TEXT NOT NULL, kept TEXT NOT NULL, lost TEXT NOT NULL)");
            Run("PRAGMA user_version = 1");
            t.Commit();
        }
    }

    private SqliteCommand Command(string sql, params object[] args)
    {
        var c = db.CreateCommand();
        c.CommandText = sql;
        for (var i = 0; i < args.Length; i++) c.Parameters.AddWithValue("$" + (char)('a' + i), args[i]);
        return c;
    }

    private void Run(string sql, params object[] args) { using var c = Command(sql, args); c.ExecuteNonQuery(); }

    public List<CalEvent> Events() { lock (gate) return cache[Kind.Events].Values.Where(r => !r.Rec.Deleted).Select(r => CalEvent.From(r.Rec)).ToList(); }
    /// <summary>from부터 to까지 보이는 일정. 반복 일정은 회차로 풀어서 준다.</summary>
    public List<CalEvent> Events(DateOnly from, DateOnly to)
    {
        List<CalEvent> series;
        lock (gate) series = cache[Kind.Repeats].Values.Where(r => !r.Rec.Deleted).Select(r => CalEvent.From(r.Rec)).ToList();
        return [.. Events().Where(e => e.Date <= to && e.LastDay >= from), .. series.SelectMany(s => s.Occurrences(from, to))];
    }
    public CalEvent? Series(string id) { lock (gate) return cache[Kind.Repeats].TryGetValue(id, out var r) && !r.Rec.Deleted ? CalEvent.From(r.Rec) : null; }

    /// <summary>화면에서 고치거나(edited) 지운(null) 일정을 저장한다. scope는 반복 일정의 회차일 때만 쓴다.</summary>
    public void Edit(CalEvent original, CalEvent? edited, Scope scope = Scope.One)
    {
        var fresh = Guid.NewGuid().ToString();
        List<CalEvent> list;
        if (original.SeriesId is { } id)
        {
            if (Series(id) is not { } series) { if (edited is null) return; list = [edited with { Id = fresh, SeriesId = null, Repeat = null }]; }
            else list = Recurrence.Edit(series, original.Date, edited, scope, fresh);
        }
        else if (edited is null) list = [original with { Deleted = true }];
        else if (edited.Repeat is null) list = [edited];
        else
        {
            bool saved;
            lock (gate) saved = cache[Kind.Events].ContainsKey(original.Id);
            // 일반 일정을 반복으로 바꾸면 파일이 달라지므로 지우고 새로 만든다.
            list = saved ? [original with { Deleted = true }, Recurrence.Snap(edited with { Id = fresh })] : [Recurrence.Snap(edited)];
        }
        lock (gate) foreach (var e in list) Write(KindOf(e), e.Id, e.ToRec);
        Edited?.Invoke();
        Changed?.Invoke();
    }
    private static Kind KindOf(CalEvent e) => e.Repeat is null ? Kind.Events : Kind.Repeats;
    public List<Todo> Todos() { lock (gate) return cache[Kind.Todos].Values.Where(r => !r.Rec.Deleted).Select(r => Todo.From(r.Rec)).ToList(); }
    public int Pending { get { lock (gate) return cache.Values.Sum(k => k.Values.Count(r => r.Dirty)); } }

    public void Save(CalEvent e) => Save(KindOf(e), e.Id, e.ToRec);
    public void Save(Todo t) => Save(Kind.Todos, t.Id, t.ToRec);
    public void Toggle(string id)
    {
        Todo? t;
        lock (gate) t = cache[Kind.Todos].TryGetValue(id, out var r) ? Todo.From(r.Rec) : null;
        if (t is not null) Save(t with { Done = !t.Done });
    }

    private void Save(Kind kind, string id, Func<Rec?, string, Rec> build)
    {
        lock (gate) Write(kind, id, build);
        Edited?.Invoke();
        Changed?.Invoke();
    }

    private void Write(Kind kind, string id, Func<Rec?, string, Rec> build)
    {
        var old = cache[kind].TryGetValue(id, out var r) ? r.Rec : null;
        Put(kind, build(old, Stamp.Next(old?.Updated, now())), true);
    }

    private void Put(Kind kind, Rec rec, bool dirty)
    {
        Run("INSERT OR REPLACE INTO records VALUES ($a, $b, $c, $d)", kind.Array, rec.Id, rec.ToJson(), dirty ? 1 : 0);
        cache[kind][rec.Id] = (rec, dirty);
    }

    // ---- 동기화가 쓰는 부분

    internal Dictionary<string, (Rec Rec, bool Dirty)> Snapshot(Kind kind) { lock (gate) return new(cache[kind]); }

    internal List<Rec> Base(Kind kind)
    {
        lock (gate)
        {
            var list = new List<Rec>();
            using var c = Command("SELECT json FROM record_base WHERE kind = $a", kind.Array);
            using var r = c.ExecuteReader();
            while (r.Read()) list.Add(Rec.Parse(r.GetString(0)));
            return list;
        }
    }

    internal string? File(string path, string sha)
    {
        lock (gate) { using var c = Command("SELECT content FROM sync_files WHERE path = $a AND sha = $b", path, sha); return c.ExecuteScalar() as string; }
    }

    internal void PutFile(string path, string sha, string content) { lock (gate) Run("INSERT OR REPLACE INTO sync_files VALUES ($a, $b, $c)", path, sha, content); }

    /// <summary>저장소를 바꾸면 기준 사본을 버리고 처음부터 맞춘다. 일정은 지우지 않는다.</summary>
    public void ForgetSync() { lock (gate) { Run("DELETE FROM record_base"); Run("DELETE FROM sync_files"); } }

    /// <summary>병합 결과를 한 번에 반영한다. 동기화하는 동안 사용자가 고친 것은 덮어쓰지 않는다.</summary>
    internal bool Apply(params (Kind Kind, Dictionary<string, (Rec Rec, bool Dirty)> Then, List<Rec> OldBase, MergeResult Merged)[] parts)
    {
        var changed = false;
        lock (gate)
        {
            using var t = db.BeginTransaction();
            foreach (var (kind, then, oldBase, merged) in parts)
            {
                var current = cache[kind];
                bool Untouched(string id) => then.TryGetValue(id, out var a) ? current.TryGetValue(id, out var b) && ReferenceEquals(a.Rec, b.Rec) : !current.ContainsKey(id);
                foreach (var (id, rec) in merged.Local)
                {
                    if (merged.Held.Contains(id) || !Untouched(id)) continue;
                    var same = current.TryGetValue(id, out var had) && had.Rec.Equals(rec);
                    if (same && !had.Dirty) continue;
                    changed |= !same;
                    Put(kind, rec, false);
                }
                foreach (var id in then.Keys.Where(id => !merged.Local.ContainsKey(id) && Untouched(id)).ToList())
                {
                    Run("DELETE FROM records WHERE kind = $a AND id = $b", kind.Array, id);
                    current.Remove(id);
                    changed = true;
                }
                var was = oldBase.ToDictionary(r => r.Id);
                foreach (var (id, rec) in merged.Local)
                {
                    if (!merged.Held.Contains(id) && !(was.TryGetValue(id, out var o) && o.Equals(rec))) Run("INSERT OR REPLACE INTO record_base VALUES ($a, $b, $c)", kind.Array, id, rec.ToJson());
                }
                foreach (var id in was.Keys.Where(id => !merged.Local.ContainsKey(id))) Run("DELETE FROM record_base WHERE kind = $a AND id = $b", kind.Array, id);
                foreach (var c in merged.Conflicts)
                {
                    var title = merged.Local.TryGetValue(c.Id, out var r) ? r.Str("title") ?? "" : "";
                    Run("INSERT INTO conflict_log (at, title, field, kept, lost) VALUES ($a, $b, $c, $d, $e)", Stamp.Format(now()), title, c.Field, c.Kept, c.Lost);
                }
            }
            Run("DELETE FROM conflict_log WHERE number NOT IN (SELECT number FROM conflict_log ORDER BY number DESC LIMIT 100)");
            t.Commit();
        }
        if (changed) Changed?.Invoke();
        return changed;
    }

    public List<ConflictRow> Conflicts()
    {
        lock (gate)
        {
            var list = new List<ConflictRow>();
            using var c = Command("SELECT title, field, kept FROM conflict_log ORDER BY number DESC LIMIT 30");
            using var r = c.ExecuteReader();
            while (r.Read()) list.Add(new(r.GetString(0), r.GetString(1), r.GetString(2)));
            return list;
        }
    }

    public void Dispose() => db.Dispose();
}
