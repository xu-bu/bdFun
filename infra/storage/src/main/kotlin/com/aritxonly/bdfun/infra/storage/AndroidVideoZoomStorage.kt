package com.aritxonly.bdfun.infra.storage

import android.content.Context
import com.aritxonly.bdfun.core.domain.VideoZoom
import com.aritxonly.bdfun.core.domain.VideoZoomStorage
import com.aritxonly.bdfun.core.domain.decodeVideoZoom
import com.aritxonly.bdfun.core.domain.encodeVideoZoom
import com.aritxonly.bdfun.core.domain.playbackProgressEvictions

/** 独立 video_zoom 文件：键为 BV 号，值为「缩放,横向偏移,纵向偏移,时间戳」。 */
class AndroidVideoZoomStorage(context: Context?, private val clock: () -> Long = System::currentTimeMillis) : VideoZoomStorage {
    private val prefs = context?.applicationContext?.getSharedPreferences("video_zoom", Context.MODE_PRIVATE)

    override fun read(bvid: String): VideoZoom = decodeVideoZoom(prefs?.getString(bvid, null))

    override fun write(bvid: String, zoom: VideoZoom) {
        val store = prefs ?: return
        if (bvid.isBlank()) return
        val editor = store.edit()
        if (zoom.isDefault) editor.remove(bvid) else {
            editor.putString(bvid, encodeVideoZoom(zoom, clock()))
            playbackProgressEvictions(store.all.mapValues { it.value as? String }, timestampIndex = 3).forEach(editor::remove)
        }
        editor.apply()
    }
}
