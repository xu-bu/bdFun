package com.aritxonly.bdfun.infra.bili

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonFavMapperTest {
    @Test fun readsSeasonFavBoolean() {
        assertTrue(mapSeasonFav(JSONObject("""{"season_fav":true}""")))
        assertFalse(mapSeasonFav(JSONObject("""{"season_fav":false}""")))
    }

    @Test fun missingOrWrongTypeIsNotFavored() {
        assertFalse(mapSeasonFav(JSONObject("{}")))
        assertFalse(mapSeasonFav(JSONObject("""{"season_fav":"true"}""")))
        assertFalse(mapSeasonFav(JSONObject("""{"season_fav":1}""")))
    }
}
