package com.aritxonly.bdfun.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.android.purebilibili.danmaku.engine.DanmakuMaskFrame
import com.android.purebilibili.danmaku.engine.DanmakuRenderConfig
import com.android.purebilibili.danmaku.engine.DanmakuRenderView
import com.android.purebilibili.danmaku.engine.DanmakuWindow
import com.aritxonly.bdfun.BuildConfig
import com.aritxonly.bdfun.data.LogCollector
import kotlinx.coroutines.delay
import java.util.Locale


@Composable
internal fun BindDanmakuEngineEffects(renderView: DanmakuRenderView, window: DanmakuWindow,
    masks: List<DanmakuMaskFrame>, config: DanmakuRenderConfig, playing: Boolean, positionMs: () -> Long,
    lowRefresh: Boolean, reservedTopPx: Float) {
    val engine = renderView.engine
    // 降低弹幕刷新率：默认开启（60 帧），关闭后交给屏幕刷新率。
    LaunchedEffect(lowRefresh) {
        renderView.setMaxFrameRate(if (lowRefresh) 60 else 0)
    }
    if (BuildConfig.DEBUG) BindDanmakuFrameRateLog(renderView, playing)

    // 顶部让位只影响后续新弹幕，不触发重新排版，也不移动屏上已有弹幕。
    LaunchedEffect(reservedTopPx) {
        engine.setReservedTop(reservedTopPx)
    }

    LaunchedEffect(config) {
        engine.updateConfig(config)
    }

    LaunchedEffect(window) {
        engine.replaceWindow(window, positionMs().coerceAtLeast(0L))
        if (playing) {
            engine.start(positionMs().coerceAtLeast(0L))
        } else {
            engine.pause()
        }
    }

    LaunchedEffect(masks) {
        engine.replaceMaskFrames(masks, positionMs().coerceAtLeast(0L))
    }

    LaunchedEffect(playing) {
        if (playing) {
            engine.start(positionMs().coerceAtLeast(0L))
        } else {
            engine.pause()
        }
    }

    BindDanmakuEngineClock(engine, playing, positionMs)
}

/**
 * 调试探针：每 5 秒记录一次弹幕实际绘制帧率和窗口刷新率。
 * 限帧改的是调度节奏，只有真正 draw 的次数才能证明「稳定 60」，所以拿帧计数算，
 * 而不是拿请求次数算；只在 debug 包生效，release 不产生任何开销。
 */
@Composable
private fun BindDanmakuFrameRateLog(renderView: DanmakuRenderView, playing: Boolean) {
    val playingNow by rememberUpdatedState(playing)
    LaunchedEffect(renderView) {
        var lastFrames = renderView.renderedFrameCount
        var lastAt = SystemClock.elapsedRealtime()
        while (true) {
            delay(5_000L)
            val now = SystemClock.elapsedRealtime()
            val frames = renderView.renderedFrameCount - lastFrames
            val elapsed = (now - lastAt).coerceAtLeast(1L)
            // 暂停时本来就没有新帧，采样窗里混进暂停会得到假的低帧率，直接跳过。
            if (playingNow) {
                val fps = frames * 1_000.0 / elapsed
                val hz = renderView.display?.refreshRate ?: 0f
                LogCollector.record(
                    "DM_FPS",
                    String.format(Locale.US, "fps=%.1f frames=%d hz=%.1f", fps, frames, hz),
                )
            }
            lastFrames += frames
            lastAt = now
        }
    }
}

