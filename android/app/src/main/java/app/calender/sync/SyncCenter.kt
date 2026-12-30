package app.calender.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.calender.data.CalendarDb
import app.calender.reminder.Reminders
import app.calender.syncCenter
import app.calender.widget.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.YearMonth
import java.util.concurrent.TimeUnit

data class SyncState(val repo: String?, val running: Boolean = false, val last: Instant? = null, val error: String? = null) {
    val connected get() = repo != null
}

/** 연결 정보와 상태를 들고, 언제 동기화할지 정한다. */
class SyncCenter(private val context: Context, db: CalendarDb) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val vault = TokenVault(context)
    private val syncer = Syncer(db)
    private val dao = db.sync()

    val state = MutableStateFlow(
        SyncState(prefs.getString("repo", null), last = prefs.getLong("last", 0).takeIf { it > 0 }?.let(Instant::ofEpochMilli), error = prefs.getString("error", null)),
    )
    val pending: Flow<Int> = dao.pending()
    val conflicts: Flow<List<ConflictEntity>> = dao.conflicts()

    /** 화면에서 보고 있는 달. */
    @Volatile private var viewed: YearMonth = YearMonth.now()
    @Volatile private var covered: Set<YearMonth> = emptySet()

    suspend fun connect(repo: String, token: String): Boolean {
        if (repo != prefs.getString("synced_repo", null)) syncer.reset()
        vault.save(token)
        prefs.edit().putString("repo", repo).putString("synced_repo", repo).remove("last").remove("error").remove("stopped").apply()
        state.value = SyncState(repo)
        val ok = run()
        schedulePeriodic()
        return ok
    }

    fun disconnect() {
        vault.clear()
        prefs.edit().remove("repo").remove("last").remove("error").remove("stopped").apply()
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        state.value = SyncState(null)
    }

    /** 사용자가 새 토큰을 넣어야 풀리는 문제면 자동으로는 다시 시도하지 않는다. */
    private val stopped get() = prefs.getBoolean("stopped", false)

    /** 화면을 보는 동안의 잦은 확인. 바뀐 것이 없으면 화면에 아무 표시도 하지 않고, 잠깐 끊긴 것은 넘어간다. */
    suspend fun watch() {
        while (true) {
            if (System.currentTimeMillis() >= retryAt) run(manual = false, quiet = true)
            delay(WATCH)
        }
    }

    @Volatile private var retryAt = 0L

    suspend fun run(manual: Boolean = true, quiet: Boolean = false): Boolean {
        val repo = state.value.repo ?: return false
        if (stopped && !manual) return false
        val token = vault.load() ?: return fail(RemoteError.Unauthorized())
        if (!quiet) state.value = state.value.copy(running = true)
        return try {
            val centers = setOf(YearMonth.now(), viewed)
            val outcome = syncer.sync(GitHubStore(repo, token), centers)
            covered = syncMonths(centers)
            val at = Instant.now()
            val note = outcome.blocked.takeIf { it.isNotEmpty() }?.let { "읽을 수 없는 파일이 있어 건너뛰었어요 (${it.joinToString()}). 앱을 업데이트하거나 저장소에서 파일을 확인해 주세요." }
            prefs.edit().putLong("last", at.toEpochMilli()).putString("error", note).remove("stopped").apply()
            state.value = SyncState(repo, last = at, error = note)
            if (outcome.changed) { Reminders.sync(context); Widgets.refresh(context) }
            true
        } catch (e: RemoteError) {
            val recent = state.value.last?.let { it > Instant.now().minusSeconds(300) } == true
            if (quiet && e is RemoteError.Offline && recent) return false
            // 서버가 거절하면 잦은 확인을 잠시 쉰다.
            if (e !is RemoteError.Offline) retryAt = System.currentTimeMillis() + 5 * 60_000
            fail(e)
        } catch (e: CancellationException) {
            state.value = state.value.copy(running = false)
            throw e
        }
    }

    private fun fail(e: RemoteError): Boolean {
        prefs.edit().putString("error", e.message).putBoolean("stopped", e is RemoteError.Unauthorized || e is RemoteError.NotFound).apply()
        state.value = state.value.copy(running = false, error = e.message)
        return false
    }

    /** 아직 맞춰 보지 않은 달을 열면 받아 온다. */
    fun view(month: YearMonth) {
        viewed = month
        if (state.value.connected && month !in covered) soon(0)
    }

    /** 고친 뒤 3초 동안 더 고치지 않으면 올린다. */
    fun soon(delaySeconds: Long = 3) {
        if (!state.value.connected || stopped) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            SOON, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(delaySeconds, TimeUnit.SECONDS).setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build(),
        )
    }

    fun schedulePeriodic() {
        if (!state.value.connected) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
        )
    }

    private companion object {
        const val WATCH = 30_000L
        const val SOON = "sync-soon"
        const val PERIODIC = "sync-periodic"
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val center = applicationContext.syncCenter
        return if (center.run(manual = false) || runAttemptCount >= 3) Result.success() else Result.retry()
    }
}
