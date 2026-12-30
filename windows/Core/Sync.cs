using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace Calender.Core;

public enum RemoteFault { Moved, Offline, Unauthorized, NotFound, Other }

public sealed class RemoteException(RemoteFault fault, string message) : Exception(message)
{
    public RemoteFault Fault => fault;
    /// <summary>사용자가 새 토큰을 넣거나 이름을 고쳐야 풀리는 문제.</summary>
    public bool NeedsUser => fault is RemoteFault.Unauthorized or RemoteFault.NotFound;
}

/// <summary>한 시점의 저장소. Files는 경로와 내용 식별자(sha)다.</summary>
public sealed record Snapshot(string Commit, string Tree, IReadOnlyDictionary<string, string> Files);

/// <summary>GitHub를 다른 서비스로 바꿀 때 이 부분만 갈아 끼운다.</summary>
public interface IRemoteStore
{
    Task<string> Head();
    Task<Snapshot> Read(string commit);
    Task<string> Blob(string sha);
    /// <summary>여러 파일을 커밋 하나로 올린다. from 뒤에 다른 커밋이 있으면 Moved.</summary>
    Task<Snapshot> Commit(Snapshot from, IReadOnlyDictionary<string, string> files, string message);
}

public sealed class GitHubStore(string repo, string token) : IRemoteStore
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(40) };

    public async Task<string> Head() => (string)(await Get("git/ref/heads/main"))["object"]!["sha"]!;

    public async Task<Snapshot> Read(string commit)
    {
        var tree = (string)(await Get($"git/commits/{commit}"))["tree"]!["sha"]!;
        var files = (await Get($"git/trees/{tree}?recursive=1"))["tree"]!.AsArray().Where(e => (string)e!["type"]! == "blob").ToDictionary(e => (string)e!["path"]!, e => (string)e!["sha"]!);
        return new(commit, tree, files);
    }

    public Task<string> Blob(string sha) => Call(HttpMethod.Get, $"git/blobs/{sha}", null, "application/vnd.github.raw+json");

    public async Task<Snapshot> Commit(Snapshot from, IReadOnlyDictionary<string, string> files, string message)
    {
        var entries = new JsonArray(files.Select(f => (JsonNode)new JsonObject { ["path"] = f.Key, ["mode"] = "100644", ["type"] = "blob", ["content"] = f.Value }).ToArray());
        var tree = (string)(await Send(HttpMethod.Post, "git/trees", new() { ["base_tree"] = from.Tree, ["tree"] = entries }))["sha"]!;
        var commit = (string)(await Send(HttpMethod.Post, "git/commits", new() { ["message"] = message, ["tree"] = tree, ["parents"] = new JsonArray(from.Commit) }))["sha"]!;
        await Send(HttpMethod.Patch, "git/refs/heads/main", new() { ["sha"] = commit, ["force"] = false }, moving: true);
        return await Read(commit);
    }

    private async Task<JsonNode> Get(string path) => JsonNode.Parse(await Call(HttpMethod.Get, path, null))!;
    private async Task<JsonNode> Send(HttpMethod method, string path, JsonObject body, bool moving = false) => JsonNode.Parse(await Call(method, path, body.ToJsonString(), moving: moving))!;

    private async Task<string> Call(HttpMethod method, string path, string? body, string accept = "application/vnd.github+json", bool moving = false)
    {
        using var request = new HttpRequestMessage(method, $"https://api.github.com/repos/{repo}/{path}");
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        request.Headers.Accept.ParseAdd(accept);
        request.Headers.Add("X-GitHub-Api-Version", "2022-11-28");
        request.Headers.UserAgent.ParseAdd("Calender");
        if (body is not null) request.Content = new StringContent(body, Encoding.UTF8, "application/json");
        try
        {
            using var response = await Http.SendAsync(request).ConfigureAwait(false);
            if (response.IsSuccessStatusCode) return await response.Content.ReadAsStringAsync().ConfigureAwait(false);
            if (moving && response.StatusCode is HttpStatusCode.Conflict or HttpStatusCode.UnprocessableEntity) throw new RemoteException(RemoteFault.Moved, "다른 기기가 먼저 올렸어요");
            throw response.StatusCode switch
            {
                HttpStatusCode.Unauthorized => new RemoteException(RemoteFault.Unauthorized, "토큰이 만료됐거나 맞지 않아요. 새 토큰을 넣어 주세요."),
                HttpStatusCode.Forbidden => new RemoteException(RemoteFault.Other, "GitHub가 요청을 거절했어요. 토큰에 Contents 쓰기 권한이 있는지 확인해 주세요."),
                HttpStatusCode.NotFound => new RemoteException(RemoteFault.NotFound, "저장소를 찾을 수 없어요. 저장소 이름과 토큰 권한을 확인해 주세요."),
                HttpStatusCode.Conflict => new RemoteException(RemoteFault.Other, "저장소가 비어 있어요. README 파일을 하나 만들어 주세요."),
                var code => new RemoteException(RemoteFault.Other, $"GitHub 오류가 났어요 ({(int)code}). 잠시 뒤 다시 시도할게요."),
            };
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException) { throw new RemoteException(RemoteFault.Offline, "인터넷에 연결할 수 없어요"); }
    }
}

public sealed record SyncOutcome(bool Changed, IReadOnlyCollection<string> Blocked);

/// <summary>받기, 병합, 올리기를 한 번 수행한다. 순서는 SPEC.md 5절을 따른다.</summary>
public sealed class Syncer(Store store, Func<DateTimeOffset>? clock = null)
{
    private readonly SemaphoreSlim gate = new(1);
    private Snapshot? latest;
    private static string Path(string name) => $"data/{name}.json";

    public async Task Reset() { await gate.WaitAsync(); try { latest = null; store.ForgetSync(); } finally { gate.Release(); } }

    public async Task<SyncOutcome> Run(IRemoteStore remote, IEnumerable<string> centers)
    {
        await gate.WaitAsync().ConfigureAwait(false);
        try
        {
            for (var n = 1; ; n++)
            {
                try { return await Attempt(remote, centers).ConfigureAwait(false); }
                catch (RemoteException e) when (e.Fault == RemoteFault.Moved && n < 3) { latest = null; }
            }
        }
        finally { gate.Release(); }
    }

    private async Task<SyncOutcome> Attempt(IRemoteStore remote, IEnumerable<string> centers)
    {
        var now = clock?.Invoke() ?? DateTimeOffset.UtcNow;
        var head = await remote.Head().ConfigureAwait(false);
        var snapshot = latest?.Commit == head ? latest : latest = await remote.Read(head).ConfigureAwait(false);

        var events = store.Snapshot(Kind.Events);
        var eventBase = store.Base(Kind.Events);
        var baseMonths = eventBase.ToDictionary(r => r.Id, Kind.Events.FileOf);
        var edited = events.Values.Where(e => e.Dirty).SelectMany(e => new[] { Kind.Events.FileOf(e.Rec), baseMonths.GetValueOrDefault(e.Rec.Id) }).OfType<string>();

        var files = new Dictionary<string, DataFile?>();
        async Task Load(IEnumerable<string> names) { foreach (var m in names) files[m] = await Fetch(remote, snapshot, Kind.Events, m).ConfigureAwait(false); }
        await Load(Merger.SyncMonths(centers.Concat(edited))).ConfigureAwait(false);
        MergeResult eventMerge;
        while (true)
        {
            eventMerge = Merger.Merge(Kind.Events, now, eventBase, events.Values.Select(e => e.Rec), files);
            // 범위 밖으로 옮겨 간 일정은 그 달을 받아 다시 병합한다.
            var more = eventMerge.Need.Except(files.Keys).ToList();
            if (more.Count == 0) break;
            await Load(more).ConfigureAwait(false);
        }
        var parts = new List<(Kind Kind, Dictionary<string, (Rec Rec, bool Dirty)> Then, List<Rec> OldBase, MergeResult Merged)> { (Kind.Events, events, eventBase, eventMerge) };
        // 리마인더와 반복 일정은 파일 하나에 모두 있다.
        foreach (var kind in new[] { Kind.Todos, Kind.Repeats })
        {
            var (then, oldBase) = (store.Snapshot(kind), store.Base(kind));
            var file = new Dictionary<string, DataFile?> { [kind.Array] = await Fetch(remote, snapshot, kind, kind.Array).ConfigureAwait(false) };
            parts.Add((kind, then, oldBase, Merger.Merge(kind, now, oldBase, then.Values.Select(t => t.Rec), file)));
        }

        var upload = parts.SelectMany(p => p.Merged.Push.Select(f => (f.Key, Text: p.Kind.Serialize(f.Value)))).ToDictionary(p => Path(p.Key), p => p.Text);
        if (upload.Count > 0)
        {
            latest = await remote.Commit(snapshot, upload, "일정 동기화").ConfigureAwait(false);
            foreach (var (path, content) in upload) if (latest.Files.TryGetValue(path, out var sha)) store.PutFile(path, sha, content);
        }
        var changed = store.Apply([.. parts]);
        return new(changed, [.. parts.SelectMany(p => p.Merged.Blocked)]);
    }

    private async Task<DataFile?> Fetch(IRemoteStore remote, Snapshot snapshot, Kind kind, string name)
    {
        if (!snapshot.Files.TryGetValue(Path(name), out var sha)) return null;
        var content = store.File(Path(name), sha);
        if (content is null) { content = await remote.Blob(sha).ConfigureAwait(false); store.PutFile(Path(name), sha, content); }
        return DataFile.Read(kind, content);
    }
}
