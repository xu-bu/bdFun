package com.aritxonly.bdfun.di

import android.content.Context
import com.aritxonly.bdfun.core.domain.RelationFeedCache
import com.aritxonly.bdfun.infra.storage.FileRelationFeedCache
import java.io.File

/** 关注/粉丝列表缓存按账号与 tab 分文件；放在 cacheDir，系统可随时清理。 */
internal fun createRelationFeedCache(context: Context?): RelationFeedCache? =
    context?.let { FileRelationFeedCache(File(it.cacheDir, "relation_feed")) }
