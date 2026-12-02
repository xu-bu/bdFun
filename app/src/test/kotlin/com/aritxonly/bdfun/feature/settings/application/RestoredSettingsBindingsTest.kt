package com.aritxonly.bdfun.feature.settings.application

import com.aritxonly.bdfun.core.model.settings.SettingValue
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RestoredSettingsBindingsTest {
    @Test fun restoredRowsReadExistingPreferencesAndKeepExitFlagsConsistent() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            // 模拟已完成一次性默认值迁移后，用户重新启用Web推荐的配置。
            val prefs = MemorySettingsPreferences(mutableMapOf("recommend_web_migrated_36" to true, "recommend_app_v2" to true, "recommend_web" to true, "home_card_style" to 1,
                "stop_on_video_page_exit" to true))
            val original = SettingsStateHolder.create(prefs, TestHistoryCodec, scope)
            val bindings = indexedSettingBindings(original)
            assertEquals(SettingValue.Number(1), bindings.getValue("home_card_style").read())
            assertEquals(SettingValue.Flag(true), bindings.getValue("recommend_web").read())
            bindings.getValue("recommend_web").write(SettingValue.Flag(false))
            assertEquals(false, prefs.values["recommend_web"])
            // 历史 pref key 仍用于「退出后进画中画」，并与「退出即停止」互斥。
            val continued = bindings.getValue("show_disc_after_video")
            assertEquals(SettingValue.Flag(false), continued.read())
            continued.write(SettingValue.Flag(true))
            assertTrue(original.continuePlaybackAfterVideo)
            assertFalse(original.stopOnVideoPageExit)
            continued.write(SettingValue.Flag(false))
            assertFalse(original.continuePlaybackAfterVideo)
            assertTrue(original.stopOnVideoPageExit)
            bindings.getValue("home_card_style").write(SettingValue.Number(0))
            assertEquals(0, prefs.values["home_card_style"])
        } finally { scope.cancel() }
    }
}
