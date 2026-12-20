package com.aritxonly.bdfun.core.application

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardLinkReaderTest {
    @Test fun extractsWechatShareTextWithLeadingTitleAndTrailingHint() {
        val text = "【视频标题】 https://b23.tv/AbCdEf 复制此链接，打开哔哩哔哩"
        assertEquals("https://b23.tv/AbCdEf", clipboardVideoLink(text))
    }

    @Test fun extractsBvidUrlEmbeddedInShareText() {
        val text = "看看这个 https://www.bilibili.com/video/BV1orW46aEba?p=1 很有意思"
        assertEquals("https://www.bilibili.com/video/BV1orW46aEba?p=1", clipboardVideoLink(text))
    }

    @Test fun plainTextHasNoLink() {
        assertNull(clipboardVideoLink("今晚吃什么"))
    }
}
