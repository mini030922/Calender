package app.calender.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed class RemoteError(message: String) : Exception(message) {
    /** 받는 사이 다른 기기가 먼저 올렸다. 다시 받아서 병합하면 된다. */
    class Moved : RemoteError("다른 기기가 먼저 올렸어요")
    class Offline : RemoteError("인터넷에 연결할 수 없어요")
    class Unauthorized : RemoteError("토큰이 만료됐거나 맞지 않아요. 새 토큰을 넣어 주세요.")
    class NotFound : RemoteError("저장소를 찾을 수 없어요. 저장소 이름과 토큰 권한을 확인해 주세요.")
    class Other(message: String) : RemoteError(message)
}

/** 한 시점의 저장소. files는 경로와 내용 식별자(sha)다. */
data class Snapshot(val commit: String, val tree: String, val files: Map<String, String>)

/** GitHub를 다른 서비스로 바꿀 때 이 부분만 갈아 끼운다. */
interface RemoteStore {
    suspend fun head(): String
    suspend fun snapshot(commit: String): Snapshot
    suspend fun read(sha: String): String
    /** 여러 파일을 커밋 하나로 올린다. base 뒤에 다른 커밋이 있으면 Moved. */
    suspend fun commit(base: Snapshot, files: Map<String, String>, message: String): Snapshot
}

class GitHubStore(private val repo: String, private val token: String) : RemoteStore {
    override suspend fun head(): String = get("git/ref/heads/main").getValue("object").jsonObject.str("sha")!!

    override suspend fun snapshot(commit: String): Snapshot {
        val tree = get("git/commits/$commit").getValue("tree").jsonObject.str("sha")!!
        return Snapshot(commit, tree, files(get("git/trees/$tree?recursive=1")))
    }

    private fun files(tree: JsonObject) = tree.getValue("tree").jsonArray.map { it.jsonObject }
        .filter { it.str("type") == "blob" }.associate { it.str("path")!! to it.str("sha")!! }

    override suspend fun read(sha: String): String = call("GET", "git/blobs/$sha", null, "application/vnd.github.raw+json")

    override suspend fun commit(base: Snapshot, files: Map<String, String>, message: String): Snapshot {
        val entries = files.map { (path, content) ->
            JsonObject(mapOf("path" to JsonPrimitive(path), "mode" to JsonPrimitive("100644"), "type" to JsonPrimitive("blob"), "content" to JsonPrimitive(content)))
        }
        val tree = send("POST", "git/trees", "base_tree" to JsonPrimitive(base.tree), "tree" to JsonArray(entries)).str("sha")!!
        val commit = send("POST", "git/commits", "message" to JsonPrimitive(message), "tree" to JsonPrimitive(tree), "parents" to JsonArray(listOf(JsonPrimitive(base.commit)))).str("sha")!!
        try {
            send("PATCH", "git/refs/heads/main", "sha" to JsonPrimitive(commit), "force" to JsonPrimitive(false))
        } catch (e: HttpError) {
            throw if (e.code == 409 || e.code == 422) RemoteError.Moved() else e.friendly()
        }
        return snapshot(commit)
    }

    private class HttpError(val code: Int) : IOException("HTTP $code") {
        fun friendly(): RemoteError = when (code) {
            401 -> RemoteError.Unauthorized()
            403 -> RemoteError.Other("GitHub가 요청을 거절했어요. 토큰에 Contents 쓰기 권한이 있는지 확인해 주세요.")
            404 -> RemoteError.NotFound()
            409 -> RemoteError.Other("저장소가 비어 있어요. README 파일을 하나 만들어 주세요.")
            else -> RemoteError.Other("GitHub 오류가 났어요 ($code). 잠시 뒤 다시 시도할게요.")
        }
    }

    private suspend fun get(path: String) = Json.parseToJsonElement(call("GET", path, null)).jsonObject

    private suspend fun send(method: String, path: String, vararg body: Pair<String, kotlinx.serialization.json.JsonElement>): JsonObject {
        val text = JsonObject(mapOf(*body)).toString()
        return if (method == "PATCH") Json.parseToJsonElement(raw(method, path, text)).jsonObject else Json.parseToJsonElement(call(method, path, text)).jsonObject
    }

    private suspend fun call(method: String, path: String, body: String?, accept: String = "application/vnd.github+json"): String =
        try { raw(method, path, body, accept) } catch (e: HttpError) { throw e.friendly() }

    private suspend fun raw(method: String, path: String, body: String?, accept: String = "application/vnd.github+json"): String = withContext(Dispatchers.IO) {
        try {
            val connection = URL("https://api.github.com/repos/$repo/$path").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.useCaches = false
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Accept", accept)
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                connection.setRequestProperty("User-Agent", "Calender")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                if (connection.responseCode !in 200..299) throw HttpError(connection.responseCode)
                connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } finally {
                connection.disconnect()
            }
        } catch (e: HttpError) {
            throw e
        } catch (e: IOException) {
            throw RemoteError.Offline()
        }
    }
}
