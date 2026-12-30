package com.aritxonly.bdfun.infra.bili

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceVideoOldestFirstTest {
    /** page 结构取自 bilibili-API-collect 的 arc/search 响应示例（2026-12-30 查阅）：只有 pn / ps / count。 */
    @Test fun `总页数由稿件总数和每页条数算出`() {
        assertEquals(19, spaceVideoPageCount(JSONObject("""{"pn":1,"ps":42,"count":786}""")))
        assertEquals(3, spaceVideoPageCount(JSONObject("""{"pn":1,"ps":30,"count":90}""")))
        assertEquals(4, spaceVideoPageCount(JSONObject("""{"pn":1,"ps":30,"count":91}""")))
        assertEquals(0, spaceVideoPageCount(JSONObject("""{"pn":1,"ps":30,"count":0}""")))
        assertEquals(0, spaceVideoPageCount(null))
    }

    @Test fun `从旧到新第一页就是最早的投稿，翻到底覆盖全部历史`() = runBlocking {
        val source = Source(total = 75)
        val all = (1..4).map { source.load(it) }
        assertEquals((1..15).toList(), all[0])
        assertEquals((1..75).toList(), all.flatten())
        assertEquals(emptyList<Int>(), all[3])
        // 只在第一页多查一次总页数，之后每页一个请求；翻过头不再请求。
        assertEquals(listOf(1, 3, 2, 1), source.requested)
    }

    @Test fun `只有一页时不重复请求`() = runBlocking {
        val source = Source(total = 5)
        assertEquals((1..5).toList(), source.load(1))
        assertEquals(listOf(1), source.requested)
    }

    @Test fun `重新从第一页开始会刷新总页数`() = runBlocking {
        val source = Source(total = 30)
        source.load(1)
        source.total = 61
        assertEquals(listOf(1), source.load(1))
        assertEquals((2..31).toList(), source.load(2))
    }

    /** 与接口一样只会按最新在前分页；稿件编号越小越早。 */
    private class Source(var total: Int) {
        val requested = mutableListOf<Int>()
        private var pages: Int? = null
        suspend fun load(page: Int) = oldestFirstPage(page, pages.takeIf { page > 1 }, { pages = it }) { target ->
            requested += target
            (total downTo 1).drop((target - 1) * 30).take(30) to (total + 29) / 30
        }
    }
}
