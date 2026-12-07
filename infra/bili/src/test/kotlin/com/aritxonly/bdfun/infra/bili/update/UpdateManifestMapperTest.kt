package com.aritxonly.bdfun.infra.bili.update

import com.aritxonly.bdfun.core.domain.update.latestRelease
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateManifestMapperTest {
    private fun entry(name: String = "preview-7.24", code: Int = 724) = JSONObject()
        .put("name", name).put("code", code)
        .put("notes", "- 修复收藏点击\n- 新增音量按钮")
        .put("page", "https://github.com/xu-bu/bdFun/releases/tag/v$name")
        .put("apk", "https://github.com/xu-bu/bdFun/releases/download/v$name/bdFun-v$name.apk")
        .put("prerelease", true)

    @Test fun manifestEntryMapsVersionNotesAndApk() {
        val release = manifestRelease(entry())!!
        assertEquals(724, release.version.code)
        assertEquals("preview-7.24", release.version.name)
        assertTrue(release.notes.contains("修复收藏点击"))
        assertTrue(release.apk!!.endsWith("bdFun-vpreview-7.24.apk"))
        assertTrue(release.prerelease)
        assertEquals(release, latestRelease(listOf(release), includePreview = true))
    }

    @Test fun previewIsExcludedFromStableCheckAndHistoryNamesSurvive() {
        val current = manifestRelease(entry())!!
        assertNull(latestRelease(listOf(current), includePreview = false))
        val legacy = manifestRelease(entry("preview-3.9.4", -1))!!
        assertEquals("preview-3.9.4", legacy.version.name)
        assertEquals(-1, legacy.version.code)
    }

    @Test fun malformedEntriesAreDropped() {
        assertNull(manifestRelease(JSONObject().put("name", "").put("code", 1)))
        assertNull(manifestRelease(entry().put("page", "https://example.com/release")))
        val withoutApk = entry()
        withoutApk.remove("apk")
        val noApk = manifestRelease(withoutApk)
        assertNotNull(noApk)
        assertNull(noApk!!.apk)
    }
}
