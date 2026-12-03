package com.example

import com.example.data.GameCatalog
import com.example.engine.FishingRngEngine
import com.example.engine.TextFilter
import com.example.model.FishRarity
import com.example.model.FishingLocation
import com.example.model.WeatherType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameSystemsUnitTest {

    @Test
    fun textFilterBlocksEmojisAndProfanity() {
        val withEmoji = "Halo \uD83C\uDFA3 ikan besar \uD83D\uDC1F anjing"
        assertTrue(TextFilter.containsEmoji(withEmoji))
        val cleaned = TextFilter.sanitizeChatInput(withEmoji)
        assertFalse(TextFilter.containsEmoji(cleaned))
        assertFalse(cleaned.contains("anjing"))
        assertTrue(cleaned.contains("******"))
    }

    @Test
    fun catalogHasLeleSempor1Dari570AndAllFourLocations() {
        val lele = GameCatalog.findSpecies("sempor_lele")
        assertEquals("Lele Sempor", lele?.name)
        assertEquals(570, lele?.oddsDenominator)
        assertEquals(4, FishingLocation.entries.size)
        assertTrue(GameCatalog.rodsList.any { it.rarity == FishRarity.MYTHIC })
    }

    @Test
    fun rngEngineGeneratesValidCatchesAndMutations() {
        val rod = GameCatalog.findRod("rod_emas_nusantara")
        val catch = FishingRngEngine.rollCatch(
            location = FishingLocation.WADASLINTANG,
            weather = WeatherType.BADAI,
            rod = rod,
            random = Random(123)
        )
        assertTrue(catch.weightKg > 0f)
        assertTrue(catch.valueCoins >= 10)
        assertTrue(catch.oddsDenominator >= 1)
    }
}
