package com.aritxonly.bdfun.core.application

import com.aritxonly.bdfun.core.domain.videoLinkTokens

/**
 * 从剪贴板文本里取出可打开的视频链接。
 *
 * 微信里复制的分享文案通常夹着标题和引导语，链接不在开头；这里只做文本提取，
 * 网络解析仍交给 VideoLinkResolver，保持本层纯 JVM 可测试。
 */
fun clipboardVideoLink(text: String): String? = videoLinkTokens(text).firstOrNull()
