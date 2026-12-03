package com.aritxonly.bdfun.feature.update.application

import com.aritxonly.bdfun.core.common.*
import com.aritxonly.bdfun.core.domain.update.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UpdateStateHolderTest {
    @Test fun channelAndUpgradeRules() = runBlocking {

        val repository = object : UpdateRepository {
            override suspend fun releases(): Outcome<List<UpdateRelease>> {
                return Outcome.Success(listOf(UpdateRelease(AppVersion.parse("1.1.0")!!, "日志", "", null)))
            }
        }
        val old = UpdateStateHolder(repository, AppVersion.parse("preview-5.0")!!)
        old.check()
        assertNotNull(old.state.value.release)
        val same = UpdateStateHolder(repository, AppVersion.parse("1.1.0")!!)
        same.check()
        assertNull(same.state.value.release)
        assertTrue(same.state.value.checked)
        assertEquals("日志", same.state.value.currentRelease?.notes)
        same.showHistory(true)
        assertTrue(same.state.value.history)
    }
    @Test fun discoveredUpdateStaysUntilInstalled() = runBlocking {
        var outcome: Outcome<List<UpdateRelease>> = Outcome.Success(listOf(
            UpdateRelease(AppVersion.parse("preview-7.18")!!, "日志", "", null)))
        val repository = object : UpdateRepository {
            override suspend fun releases(): Outcome<List<UpdateRelease>> = outcome
        }
        val holder = UpdateStateHolder(repository, AppVersion.parse("preview-7.16")!!)
        holder.check()
        assertNotNull(holder.state.value.release)

        // 空结果与失败都不能把已发现的 banner 冲掉。
        outcome = Outcome.Success(emptyList())
        holder.check()
        assertEquals("preview-7.18", holder.state.value.release?.version?.name)
        outcome = Outcome.Failure(com.aritxonly.bdfun.core.common.AppError.Network("限流"))
        holder.check()
        assertEquals("preview-7.18", holder.state.value.release?.version?.name)

        // 当前版本追上后，即使 API 仍返回该版本也不再提示。
        outcome = Outcome.Success(listOf(UpdateRelease(AppVersion.parse("preview-7.18")!!, "日志", "", null)))
        val upgraded = UpdateStateHolder(repository, AppVersion.parse("preview-7.18")!!)
        upgraded.check()
        assertNull(upgraded.state.value.release)
    }
    @Test fun cancellationReleasesBusy() = runBlocking {
        val holder = UpdateStateHolder(object : UpdateRepository {
            override suspend fun releases(): Outcome<List<UpdateRelease>> = throw CancellationException()
        }, AppVersion.parse("preview-5.0")!!)
        try { holder.check(); fail("must propagate cancellation") } catch (_: CancellationException) { }
        assertFalse(holder.state.value.checking)
    }
}
