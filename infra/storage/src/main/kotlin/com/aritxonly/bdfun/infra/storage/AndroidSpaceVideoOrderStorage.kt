package com.aritxonly.bdfun.infra.storage

import android.content.Context
import com.aritxonly.bdfun.core.domain.SpaceVideoOrderStorage

/** 独立 space_video_order 文件：键为 UP 主 mid，值为投稿排序；选回默认排序时删除该键。 */
class AndroidSpaceVideoOrderStorage(context: Context) : SpaceVideoOrderStorage {
    private val prefs = context.applicationContext.getSharedPreferences("space_video_order", Context.MODE_PRIVATE)
    override fun read(mid: Long): Int = prefs.getInt(mid.toString(), 0)
    override fun write(mid: Long, order: Int) {
        prefs.edit().apply { if (order == 0) remove(mid.toString()) else putInt(mid.toString(), order) }.apply()
    }
}
