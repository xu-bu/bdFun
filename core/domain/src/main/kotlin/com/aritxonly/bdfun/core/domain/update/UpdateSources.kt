package com.aritxonly.bdfun.core.domain.update

/** 发布源固定为本仓库；保留旧上游前缀仅为兼容历史 Release 链接。 */
const val RELEASES_API_URL = "https://api.github.com/repos/xu-bu/bdFun/releases"

/** 静态更新清单：直读文件，绕开 api.github.com 的匿名 60 次/小时限流。 */
const val UPDATE_MANIFEST_URL = "https://raw.githubusercontent.com/xu-bu/bdFun/main/updates.json"
const val UPDATE_MANIFEST_MIRROR = "https://cdn.jsdelivr.net/gh/xu-bu/bdFun@main/updates.json"

private const val CURRENT_DOWNLOAD_PREFIX = "https://github.com/xu-bu/bdFun/releases/download/"
private const val LEGACY_DOWNLOAD_PREFIX = "https://github.com/QxTeak/bdFun/releases/download/"

private val RELEASE_DOWNLOAD_PREFIXES = listOf(CURRENT_DOWNLOAD_PREFIX, LEGACY_DOWNLOAD_PREFIX)

fun isReleaseDownloadUrl(url: String): Boolean =
    url.endsWith(".apk", ignoreCase = true) && RELEASE_DOWNLOAD_PREFIXES.any(url::startsWith)
