package com.aritxonly.bdfun.core.domain

import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.model.library.FavoriteFolder

interface VideoActionsRepository {
    suspend fun like(aid: Long, enabled: Boolean): Outcome<Unit>
    suspend fun dislike(aid: Long, enabled: Boolean): Outcome<Unit>
    /** 投币；[alsoLike] 对应 B 站 `select_like`，投币时同时点赞。 */
    suspend fun coin(aid: Long, count: Int, alsoLike: Boolean = false): Outcome<Unit>
    suspend fun follow(mid: Long, enabled: Boolean): Outcome<Unit>
    suspend fun watchLater(aid: Long): Outcome<Boolean>
    suspend fun folders(): Outcome<List<FavoriteFolder>>
    suspend fun folderIds(aid: Long): Outcome<Set<Long>>
    suspend fun setFavorite(aid: Long, folderId: Long, enabled: Boolean): Outcome<Boolean>
    suspend fun removeFavorites(aid: Long, folderIds: Set<Long>): Outcome<Unit>
    /** 当前账号对视频所属 UGC 合集的订阅态；false 表示未订阅或未登录。 */
    suspend fun seasonFav(bvid: String, aid: Long): Outcome<Boolean>
    /** 订阅 / 取消订阅整个 UGC 合集，seasonId 取详情里的 collectionSeasonId。 */
    suspend fun setSeasonFav(seasonId: Long, enabled: Boolean): Outcome<Unit>
}
