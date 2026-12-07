package com.aritxonly.bdfun.infra.bili.update

import com.aritxonly.bdfun.core.domain.update.AppVersion
import com.aritxonly.bdfun.core.domain.update.UpdateRelease
import com.aritxonly.bdfun.core.domain.update.isReleaseDownloadUrl
import org.json.JSONObject

/** 解析 updates.json 中的一条版本记录；字段缺失时保守丢弃，不让坏数据冲掉更新提示。 */
internal fun manifestRelease(item: JSONObject): UpdateRelease? {
    val name = item.optString("name")
    if (name.isBlank()) return null
    val code = item.optInt("code", -1)
    val version = AppVersion(name, code)
    val page = item.optString("page")
    if (!page.startsWith("https://github.com/xu-bu/bdFun/releases/tag/")) return null
    val apk = item.optString("apk").takeIf(::isReleaseDownloadUrl)
    return UpdateRelease(version, item.optString("notes"), page, apk,
        item.optBoolean("prerelease") || version.name.startsWith("preview-"))
}
