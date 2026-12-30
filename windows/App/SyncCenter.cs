using Calender.Core;
using Microsoft.UI.Dispatching;
using Windows.Security.Credentials;

namespace Calender.App;

/// <summary>연결 정보와 상태를 들고, 언제 동기화할지 정한다. 화면 스레드에서만 쓴다.</summary>
public sealed class SyncCenter
{
    private const string Vault = "Calender.GitHub";
    private readonly Store store;
    private readonly Syncer syncer;
    private readonly DispatcherQueueTimer soon, periodic;
    private HashSet<string> covered = [];
    private string viewed = Month(DateTime.Now);
    private bool stopped, again;
    private DateTime retryAt;

    public string? Repo { get; private set; }
    public bool Running { get; private set; }
    public DateTime? Last { get; private set; }
    public string? Error { get; private set; }
    public event Action? StateChanged;

    private static string Month(DateTime d) => d.ToString("yyyy-MM", System.Globalization.CultureInfo.InvariantCulture);

    public SyncCenter(Store store, DispatcherQueue queue)
    {
        this.store = store;
        syncer = new Syncer(store);
        Repo = Saved()?.UserName;
        soon = queue.CreateTimer(); soon.IsRepeating = false; soon.Tick += (_, _) => _ = Run(false);
        periodic = queue.CreateTimer(); periodic.Interval = TimeSpan.FromSeconds(30); periodic.Tick += (_, _) => { if (DateTime.Now >= retryAt) _ = Run(false, quiet: true); };
        store.Edited += () => queue.TryEnqueue(() => Soon(3));
    }

    public void Start() { periodic.Start(); _ = Run(false); }

    private static PasswordCredential? Saved()
    {
        try { var c = new PasswordVault().FindAllByResource(Vault).FirstOrDefault(); c?.RetrievePassword(); return c; }
        catch (Exception) { return null; } // 저장된 것이 없으면 예외로 알려 준다
    }

    public async Task Connect(string repo, string token)
    {
        if (repo != Repo) await syncer.Reset();
        Forget();
        new PasswordVault().Add(new PasswordCredential(Vault, repo, token));
        (Repo, Last, Error, stopped) = (repo, null, null, false);
        await Run(true);
    }

    public void Disconnect() { Forget(); (Repo, Last, Error) = (null, null, null); StateChanged?.Invoke(); }

    private static void Forget() { while (Saved() is { } c) new PasswordVault().Remove(c); }

    /// <summary>고친 뒤 잠시 더 고치지 않으면 올린다.</summary>
    private void Soon(double seconds) { if (Repo is null) return; soon.Stop(); soon.Interval = TimeSpan.FromSeconds(seconds); soon.Start(); }

    /// <summary>아직 맞춰 보지 않은 달을 열면 받아 온다.</summary>
    public void View(DateOnly month) { viewed = month.ToString("yyyy-MM", System.Globalization.CultureInfo.InvariantCulture); if (Repo is not null && !covered.Contains(viewed)) Soon(.3); }

    /// <summary>사용자가 새 토큰을 넣어야 풀리는 문제면 자동으로는 다시 시도하지 않는다.
    /// quiet는 잦은 확인이다. 바뀐 것이 없으면 화면을 건드리지 않고, 잠깐 끊긴 것은 넘어간다.</summary>
    public async Task Run(bool manual, bool quiet = false)
    {
        if (Repo is null || stopped && !manual) return;
        if (Running) { again |= !quiet; return; }
        var before = Error;
        Running = true;
        try
        {
            if (!quiet) StateChanged?.Invoke();
            var token = Saved()?.Password ?? throw new RemoteException(RemoteFault.Unauthorized, "저장된 토큰이 없어요. 새 토큰을 넣어 주세요.");
            string[] centers = [Month(DateTime.Now), viewed];
            var remote = new GitHubStore(Repo, token);
            var outcome = await Task.Run(() => syncer.Run(remote, centers));
            covered = [.. Merger.SyncMonths(centers)];
            (Last, stopped) = (DateTime.Now, false);
            Error = outcome.Blocked.Count == 0 ? null : $"읽을 수 없는 파일이 있어 건너뛰었어요 ({string.Join(", ", outcome.Blocked)}). 앱을 업데이트하거나 저장소에서 파일을 확인해 주세요.";
        }
        catch (RemoteException e) when (quiet && e.Fault == RemoteFault.Offline && Last > DateTime.Now.AddMinutes(-5)) { }
        catch (RemoteException e) { if (e.Fault != RemoteFault.Offline) retryAt = DateTime.Now.AddMinutes(5); (Error, stopped) = (e.Message, e.NeedsUser); }
        catch (Exception e) { App.Log(e); Error = "동기화하다가 문제가 생겼어요. 잠시 뒤 다시 시도할게요."; }
        finally { Running = false; if (!quiet || Error != before) StateChanged?.Invoke(); }
        if (again) { again = false; Soon(3); }
    }
}
