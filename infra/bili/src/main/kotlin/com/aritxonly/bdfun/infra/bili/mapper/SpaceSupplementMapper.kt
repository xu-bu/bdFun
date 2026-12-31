package com.aritxonly.bdfun.infra.bili.mapper

import com.aritxonly.bdfun.core.model.user.*
import com.aritxonly.bdfun.core.model.video.*
import com.aritxonly.bdfun.core.model.feed.*
import com.aritxonly.bdfun.infra.bili.biliImage as image
import com.aritxonly.bdfun.infra.bili.biliAvatar as avatar
import com.aritxonly.bdfun.infra.bili.parseBiliDurationText as parseDurationText
import org.json.JSONObject

internal fun readSpaceBrief(data: JSONObject): Pair<String, String>? {
    val name = data.s("name")
    return if (name.isBlank()) null else name to avatar(data.s("face"), 120)
}

/**
 * App `/x/v2/space` 的 IP 属地：`card.space_tag`（没有再看 `space_tag_bottom`）里 `type=location` 的标签，
 * 标题形如「IP属地：上海」，这里只返回地名。需要扫码登录的 access_key，否则接口不下发，返回空串。
 */
internal fun readSpaceIpLocation(appSpace: JSONObject?): String {
    val card = appSpace?.optJSONObject("card") ?: return ""
    return listOf("space_tag", "space_tag_bottom").firstNotNullOfOrNull { key ->
        card.optJSONArray(key).objects().firstOrNull { it.s("type") == "location" }
            ?.s("title")?.removePrefix("IP属地")?.trimStart('：', ':', ' ')?.trim()?.takeIf { it.isNotEmpty() }
    }.orEmpty()
}
internal fun readSpaceVideoCount(data: JSONObject): Long = data.l("video")
internal fun readSpaceLikeCount(data: JSONObject?): Long = data?.l("likes") ?: 0L
