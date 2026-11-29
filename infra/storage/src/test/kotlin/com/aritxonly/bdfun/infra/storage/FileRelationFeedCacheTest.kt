package com.aritxonly.bdfun.infra.storage

import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.model.user.RelationUser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileRelationFeedCacheTest {
    @Test fun roundTripIsBoundedAndSeparatesViewerTabAndOrder() = runBlocking {
        val dir = Files.createTempDirectory("relation-cache").toFile()
        try {
            val cache = FileRelationFeedCache(dir)
            val users = (1..25).map {
                RelationUser(it.toLong(), "name$it", "face$it", "sign$it", if (it == 1) null else 2)
            }
            assertEquals(Outcome.Success(Unit), cache.write(1L, 10L, false, false, users))
            assertEquals(Outcome.Success(users.take(20)), cache.read(1L, 10L, false, false))
            assertEquals(Outcome.Success(emptyList<RelationUser>()), cache.read(2L, 10L, false, false))
            assertEquals(Outcome.Success(emptyList<RelationUser>()), cache.read(1L, 10L, true, false))
            assertEquals(Outcome.Success(emptyList<RelationUser>()), cache.read(1L, 10L, false, true))
            File(dir, "1_10_following_recent.json").writeText("invalid")
            assertTrue(cache.read(1L, 10L, false, false) is Outcome.Failure)
        } finally { dir.deleteRecursively() }
    }
}
