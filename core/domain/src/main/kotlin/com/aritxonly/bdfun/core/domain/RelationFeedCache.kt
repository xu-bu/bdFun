package com.aritxonly.bdfun.core.domain

import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.model.user.RelationUser

/**
 * 关注/粉丝列表的首屏缓存。key 必须包含登录账号：attribute 描述的是"我"与对方的关系。
 * 缓存只用于秒开，不阻断网络刷新；失败也不能清空已有行。
 */
interface RelationFeedCache {
    suspend fun read(viewer: Long, target: Long, fans: Boolean, frequent: Boolean): Outcome<List<RelationUser>>
    suspend fun write(
        viewer: Long, target: Long, fans: Boolean, frequent: Boolean, items: List<RelationUser>,
    ): Outcome<Unit>
}
