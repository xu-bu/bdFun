package com.aritxonly.bdfun.di

import android.content.Context
import com.aritxonly.bdfun.cast.NvaCastClient
import com.aritxonly.bdfun.infra.cast.CastKeepAlive
import com.aritxonly.bdfun.infra.cast.NvaClient
import com.aritxonly.bdfun.presentation.cast.CastKeepAlivePort
import com.aritxonly.bdfun.presentation.cast.CastSessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** 进程级投屏会话：独立 SupervisorJob，避免页面销毁导致电视收不到 Stop/遥控指令。 */
internal fun AppContainer.createCastSession(context: Context?) = CastSessionController(
    videoRepository = videoRepository,
    videoPlaybackRepository = videoPlaybackRepository,
    // NVA 的 Play 需要 access_key 才能让电视取到高清流与弹幕（TV 端另需登录）。
    accessKey = { api.cookieJar.value("access_key") },
    // 每次投屏会话创建一个 NVA 长连接客户端；会话结束由 CastSessionController 关闭。
    clientFactory = { NvaCastClient(NvaClient()) },
    syncDanmakuConfig = { config -> videoMetadataRepository.syncDanmakuConfig(config) },
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    keepAlive = context?.let { ctx ->
        val port = CastKeepAlive(ctx)
        object : CastKeepAlivePort {
            override fun acquire() = port.acquire()
            override fun release() = port.release()
        }
    },
)
