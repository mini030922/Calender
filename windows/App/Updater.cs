using Microsoft.UI.Dispatching;
using Velopack;
using Velopack.Sources;

namespace Calender.App;

/// <summary>GitHub Release에서 새 버전을 찾아 설치한다. 화면 스레드에서만 쓴다.</summary>
public sealed class Updater
{
    private const string Repo = "https://github.com/mini030922/Calender";
    private readonly UpdateManager manager;
    private readonly DispatcherQueue queue;
    private UpdateInfo? found;

    /// <summary>설치 파일로 설치한 앱만 스스로 업데이트할 수 있다.</summary>
    public bool Supported => manager.IsInstalled;
    public string Version => manager.CurrentVersion?.ToString() ?? typeof(Updater).Assembly.GetName().Version?.ToString(3) ?? "";
    public string? Available => found?.TargetFullRelease.Version.ToString();
    public string Notes => found?.TargetFullRelease.NotesMarkdown?.Trim() ?? "";
    public bool Checking { get; private set; }
    public int? Progress { get; private set; }
    public DateTime? Checked { get; private set; }
    public string? Error { get; private set; }
    public event Action? Changed;

    public Updater(DispatcherQueue queue)
    {
        this.queue = queue;
        // 자동 검사에서는 폴더에 있는 배포 파일로 확인한다.
        manager = Environment.GetEnvironmentVariable("CALENDER_UPDATE_SOURCE") is { Length: > 0 } folder ? new(folder) : new(new GithubSource(Repo, null, false));
    }

    public async Task Check()
    {
        if (!Supported || Checking || Progress is not null) return;
        (Checking, Error) = (true, null);
        Changed?.Invoke();
        try { found = await manager.CheckForUpdatesAsync(); Checked = DateTime.Now; }
        catch (Exception e) { App.Log(e); Error = "새 버전을 확인하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요."; }
        Checking = false;
        Changed?.Invoke();
    }

    /// <summary>내려받은 뒤 앱을 끝내면 새 버전으로 바뀌고 다시 켜진다.</summary>
    public async Task Install(Action quit)
    {
        if (found is null || Progress is not null) return;
        (Progress, Error) = (0, null);
        Changed?.Invoke();
        try
        {
            await manager.DownloadUpdatesAsync(found, p => queue.TryEnqueue(() => { if (Progress is null || p < Progress + 5) return; Progress = p; Changed?.Invoke(); }));
            manager.WaitExitThenApplyUpdates(found.TargetFullRelease, silent: true, restart: true);
            quit();
        }
        catch (Exception e) { App.Log(e); (Progress, Error) = (null, "업데이트하지 못했어요. 잠시 뒤 다시 눌러 주세요."); Changed?.Invoke(); }
    }
}
