package app.calender.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val notes: String, val url: String, val sha256: String?)

data class UpdateState(
    val version: String, val available: Release? = null, val checking: Boolean = false,
    val checked: Boolean = false, val progress: Int? = null, val error: String? = null,
)

/** GitHub의 최신 Release에서 새 버전을 찾아 내려받고, 시스템 설치 화면을 연다. */
class Updater(private val context: Context) {
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    val state = MutableStateFlow(UpdateState(current, prefs.getString("found", null)?.let(::newer)))

    private fun newer(json: String) = runCatching { parseRelease(json) }.getOrNull()?.takeIf { isNewer(it.version, current) }

    suspend fun checkDaily() { if (System.currentTimeMillis() - prefs.getLong("at", 0) > DAY) check() }

    suspend fun check() {
        if (state.value.checking || state.value.progress != null) return
        state.update { it.copy(checking = true, error = null) }
        try {
            val json = withContext(Dispatchers.IO) { latest() }
            prefs.edit().putString("found", json).putLong("at", System.currentTimeMillis()).apply()
            state.update { it.copy(available = json?.let(::newer), checked = true) }
        } catch (e: IOException) {
            state.update { it.copy(error = "새 버전을 확인하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.") }
        } finally {
            state.update { it.copy(checking = false) }
        }
    }

    suspend fun install() {
        val release = state.value.available ?: return
        if (state.value.progress != null) return
        state.update { it.copy(progress = 0, error = null) }
        try {
            val file = withContext(Dispatchers.IO) { download(release) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.update { it.copy(error = "업데이트를 받지 못했어요. 잠시 뒤 다시 눌러 주세요.") }
        } finally {
            state.update { it.copy(progress = null) }
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000
        setRequestProperty("User-Agent", "Calender")
    }

    /** 아직 배포한 적이 없으면 null. */
    private fun latest(): String? {
        val c = open(LATEST)
        try {
            return when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().readText()
                404 -> null
                else -> throw IOException("HTTP ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }

    private fun download(release: Release): File {
        val folder = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, "Calender-${release.version}.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        val c = open(release.url)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var done = 0L
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n); hash.update(buffer, 0, n); done += n
                        if (total > 0) state.update { it.copy(progress = (done * 100 / total).toInt()) }
                    }
                }
            }
        } finally { c.disconnect() }
        val sum = hash.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && release.sha256 != sum) throw IOException("받은 파일이 배포한 파일과 다름")
        // 서명이 다르면 시스템이 막는다. 이름이 다른 앱이 새로 깔리는 것은 여기서 막는다.
        if (context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName != context.packageName) throw IOException("다른 앱의 파일")
        return file
    }

    private companion object {
        const val LATEST = "https://api.github.com/repos/mini030922/Calender/releases/latest"
        const val DAY = 24 * 60 * 60 * 1000L
    }
}

/** APK가 없는 배포는 무시한다. */
fun parseRelease(json: String): Release? {
    val root = Json.parseToJsonElement(json).jsonObject
    fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    val apk = root["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { it.str("name").orEmpty().endsWith(".apk") } ?: return null
    return Release(
        root.str("tag_name")?.removePrefix("v") ?: return null, root.str("body").orEmpty().trim(), apk.str("browser_download_url") ?: return null,
        apk.str("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
    )
}

fun isNewer(version: String, than: String): Boolean {
    fun parts(v: String) = v.split(".").map { it.toIntOrNull() ?: 0 }
    val (a, b) = parts(version) to parts(than)
    for (i in 0 until maxOf(a.size, b.size)) (a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
    return false
}
