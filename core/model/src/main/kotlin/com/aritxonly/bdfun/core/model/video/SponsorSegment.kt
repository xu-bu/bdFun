package com.aritxonly.bdfun.core.model.video

/** 空降助手片段（来自 BiliFlashDrop 社区数据库，协议同 SponsorBlock）。 */
data class SponsorSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String,
    val actionType: String,
    val uuid: String,
)
