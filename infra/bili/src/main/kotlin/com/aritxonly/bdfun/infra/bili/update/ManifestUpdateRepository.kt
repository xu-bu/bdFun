package com.aritxonly.bdfun.infra.bili.update

import com.aritxonly.bdfun.core.common.AppError
import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.domain.update.UPDATE_MANIFEST_MIRROR
import com.aritxonly.bdfun.core.domain.update.UPDATE_MANIFEST_URL
import com.aritxonly.bdfun.core.domain.update.UpdateRelease
import com.aritxonly.bdfun.core.domain.update.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 直读仓库里的 updates.json，不经过 GitHub API——匿名 API 每小时只有 60 次配额，
 * 国内共享出口 IP 极易耗尽，导致"检查更新"直接失败。静态文件可由 CDN 缓存，
 * 主源 raw 失败时回退到 jsdelivr 镜像。
 */
class ManifestUpdateRepository(
    private val sources: List<String> = listOf(UPDATE_MANIFEST_URL, UPDATE_MANIFEST_MIRROR),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS).build(),
) : UpdateRepository {
    override suspend fun releases(): Outcome<List<UpdateRelease>> = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        for (url in sources) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", "bdFun").build()
                val text = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        errors += "$url HTTP ${response.code}"
                        return@use null
                    }
                    requireNotNull(response.body).string()
                } ?: continue
                val array = JSONObject(text).optJSONArray("releases") ?: JSONArray()
                val releases = (0 until array.length()).mapNotNull { manifestRelease(array.getJSONObject(it)) }
                if (releases.isNotEmpty()) return@withContext Outcome.Success(
                    releases.sortedByDescending { it.version.code })
                errors += "$url 无有效版本"
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { errors += "${url}: ${e.message ?: "解析失败"}" }
        }
        Outcome.Failure(AppError.Network(errors.joinToString("; ").ifBlank { "更新清单不可用" }))
    }
}
