package com.aritxonly.bdfun.infra.storage

import com.aritxonly.bdfun.core.common.AppError
import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.domain.RelationFeedCache
import com.aritxonly.bdfun.core.model.user.RelationUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 关注列表落盘缓存：同目录临时文件原子替换，写坏了也保留上一份完整列表。 */
class FileRelationFeedCache(private val directory: File) : RelationFeedCache {
    private val lock = Mutex()

    override suspend fun read(
        viewer: Long, target: Long, fans: Boolean, frequent: Boolean,
    ): Outcome<List<RelationUser>> = access file@{
        val source = file(viewer, target, fans, frequent)
        if (!source.exists()) return@file emptyList()
        val rows = JSONObject(source.readText()).optJSONArray("items") ?: JSONArray()
        (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val mid = row.optLong("mid", 0L)
            if (mid <= 0L) return@mapNotNull null
            val attribute = if (row.isNull("attribute")) null else row.optInt("attribute")
            RelationUser(mid, row.optString("name"), row.optString("face"), row.optString("sign"), attribute)
        }
    }

    override suspend fun write(
        viewer: Long, target: Long, fans: Boolean, frequent: Boolean, items: List<RelationUser>,
    ): Outcome<Unit> = access {
        check(directory.isDirectory || directory.mkdirs())
        val rows = JSONArray()
        items.take(20).forEach { user ->
            rows.put(JSONObject()
                .put("mid", user.mid)
                .put("name", user.name)
                .put("face", user.face)
                .put("sign", user.sign)
                .put("attribute", user.attribute ?: JSONObject.NULL))
        }
        val source = file(viewer, target, fans, frequent)
        val temporary = File(directory, "${source.name}.tmp")
        try {
            temporary.writeText(JSONObject().put("version", 1).put("items", rows).toString())
            Files.move(temporary.toPath(), source.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally { temporary.delete() }
    }

    private fun file(viewer: Long, target: Long, fans: Boolean, frequent: Boolean) = File(
        directory,
        "${viewer.coerceAtLeast(0L)}_${target}_${if (fans) "fans" else "following"}_${if (frequent) "frequent" else "recent"}.json",
    )

    private suspend fun <T> access(action: () -> T): Outcome<T> = withContext(Dispatchers.IO) {
        lock.withLock {
            try { Outcome.Success(action()) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Outcome.Failure(AppError.Unknown(error.message ?: "关注列表缓存读写失败")) }
        }
    }
}
