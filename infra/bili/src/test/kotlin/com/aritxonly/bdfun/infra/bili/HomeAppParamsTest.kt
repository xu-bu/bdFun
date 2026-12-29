package com.aritxonly.bdfun.infra.bili

import org.junit.Assert.*
import org.junit.Test

class HomeAppParamsTest {
    @Test fun refreshAsksForFreshBatchAndLaterPagesDoNot() {
        assertEquals("true", homeAppParams(0)["pull"])
        assertEquals("0", homeAppParams(0)["idx"])
        assertEquals("false", homeAppParams(3)["pull"])
        assertEquals("3", homeAppParams(3)["idx"])
    }

    @Test fun identityMatchesTheHdClientThatIssuedTheLoginKey() {
        val params = homeAppParams(0)
        assertEquals(HdClientIdentity.mobiApp, params["mobi_app"])
        // 签名时带上扫码登录保存的 access_key，服务端按账号推荐。
        AppRequestSigner({ it }, { 1_700_000_000_000 }).sign(params, BILI_APP_KEY, BILI_APP_SEC, "token")
        assertEquals("token", params["access_key"])
        assertEquals(BILI_APP_KEY, params["appkey"])
        assertTrue(params["sign"].orEmpty().isNotBlank())
    }

    @Test fun expiredLoginCodesAreRecognised() {
        assertTrue(isAppLoginExpired(-101))
        assertTrue(isAppLoginExpired(-2))
        assertFalse(isAppLoginExpired(-352)) // 风控不是登录过期
        assertFalse(isAppLoginExpired(0))
    }

    @Test fun withoutAppKeyButWithWebLoginUseWebRecommendations() {
        assertTrue(preferWebRecommend(web = false, hasAccessKey = false, hasWebSession = true))
        assertFalse(preferWebRecommend(web = false, hasAccessKey = true, hasWebSession = true))
        // 没登录：保持原来的 App 来源。
        assertFalse(preferWebRecommend(web = false, hasAccessKey = false, hasWebSession = false))
        assertTrue(preferWebRecommend(web = true, hasAccessKey = true, hasWebSession = true))
    }
}
