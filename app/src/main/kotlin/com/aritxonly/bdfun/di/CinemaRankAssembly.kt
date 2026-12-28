package com.aritxonly.bdfun.di

import com.aritxonly.bdfun.data.BiliApi
import com.aritxonly.bdfun.feature.pgc.application.BangumiRankSectionSpec
import com.aritxonly.bdfun.feature.pgc.application.BangumiRankStateHolder
import com.aritxonly.bdfun.infra.bili.BiliPgcRankRepository

/** 首页「影视」段的榜单：复用番剧榜的状态，只换成电影/电视剧/纪录片/综艺。 */
internal fun createCinemaRankState(api: BiliApi) = BangumiRankStateHolder(
    BiliPgcRankRepository(api),
    indexIds = listOf(2, 5, 3, 7),
    seasonTypes = listOf(2, 5, 3, 7),
    mergedTitle = "热门影视榜",
    sectionSpecs = listOf(
        BangumiRankSectionSpec("电影榜", 2),
        BangumiRankSectionSpec("动画榜", 2, "动画"),
        BangumiRankSectionSpec("喜剧榜", 2, "喜剧"),
        BangumiRankSectionSpec("动作榜", 2, "动作"),
        BangumiRankSectionSpec("电视剧榜", 5),
        BangumiRankSectionSpec("纪录片榜", 3),
        BangumiRankSectionSpec("综艺榜", 7),
    ),
)
