package com.aritxonly.bdfun.core.domain

/**
 * 每个 UP 主投稿列表上次选的排序（0 从新到旧 / 1 播放最多 / 2 从旧到新），下次进同一个空间直接沿用。
 * 只按 mid 记，默认排序不占存储。
 */
interface SpaceVideoOrderStorage {
    fun read(mid: Long): Int
    fun write(mid: Long, order: Int)
}

/** 读出的排序越界（旧版本/损坏）时退回默认的从新到旧。 */
fun normalizeSpaceVideoOrder(order: Int): Int = order.takeIf { it in 0..2 } ?: 0
