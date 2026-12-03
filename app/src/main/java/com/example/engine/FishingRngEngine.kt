package com.example.engine

import com.example.data.GameCatalog
import com.example.model.CaughtFish
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishSpecies
import com.example.model.FishingLocation
import com.example.model.FishingRod
import com.example.model.GachaOutcome
import com.example.model.SpinSegment
import com.example.model.WeatherType
import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

object FishingRngEngine {

    fun rollCatch(
        location: FishingLocation,
        weather: WeatherType,
        rod: FishingRod,
        random: Random = Random.Default
    ): CaughtFish {
        val pool = GameCatalog.speciesByLocation(location)
        val totalLuck = (rod.luckMultiplier * weather.luckMultiplier).coerceAtLeast(1.0f)

        // Effective 1-in-X weights: rarer fish scale upward with Luck while preserving relative 1/X ratios
        val weights = pool.map { species ->
            val baseProb = 1.0 / species.oddsDenominator.toDouble()
            val scaledProb = if (species.rarity == FishRarity.COMMON) {
                baseProb
            } else {
                (baseProb * totalLuck.toDouble()).coerceAtMost(0.45)
            }
            scaledProb
        }
        val weightSum = weights.sum()
        var roll = random.nextDouble() * weightSum
        var selected: FishSpecies = pool.first()
        for (i in pool.indices) {
            roll -= weights[i]
            if (roll <= 0.0) {
                selected = pool[i]
                break
            }
        }

        val mutation = rollMutation(weather, rod, random)

        // Weight biased lightly towards heavier catch with higher luck
        val t = random.nextFloat().pow((1.15f - (totalLuck * 0.05f)).coerceIn(0.65f, 1.1f))
        val rawWeight = selected.minWeightKg + (selected.maxWeightKg - selected.minWeightKg) * t
        val roundedWeight = (rawWeight * 100f).roundToInt() / 100f

        val weightRatio = if (selected.maxWeightKg > selected.minWeightKg) {
            (roundedWeight - selected.minWeightKg) / (selected.maxWeightKg - selected.minWeightKg)
        } else 0.5f

        val price = (selected.basePrice * (0.85f + 0.75f * weightRatio) * mutation.valueMultiplier)
            .roundToInt()
            .coerceAtLeast(10)

        return CaughtFish(
            id = "fish_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            speciesId = selected.id,
            name = selected.name,
            locationId = location.id,
            rarityId = selected.rarity.id,
            mutationId = mutation.id,
            weightKg = roundedWeight,
            valueCoins = price,
            oddsDenominator = selected.oddsDenominator,
            caughtAtEpochMs = System.currentTimeMillis()
        )
    }

    fun rollMutation(
        weather: WeatherType,
        rod: FishingRod,
        random: Random = Random.Default
    ): FishMutation {
        val mutationChance = (weather.mutationBonus + (rod.luckMultiplier - 1f) * 0.03f)
            .coerceIn(0.06f, 0.65f)
        if (random.nextFloat() > mutationChance) {
            return FishMutation.NORMAL
        }

        val weights: Map<FishMutation, Float> = when (weather) {
            WeatherType.CERAH -> mapOf(
                FishMutation.ALBINO to 50f,
                FishMutation.GOLDEN to 35f,
                FishMutation.ELECTRIC to 10f,
                FishMutation.ABYSSAL to 5f
            )
            WeatherType.MENDUNG -> mapOf(
                FishMutation.ALBINO to 55f,
                FishMutation.GOLDEN to 20f,
                FishMutation.ELECTRIC to 15f,
                FishMutation.ABYSSAL to 10f
            )
            WeatherType.HUJAN -> mapOf(
                FishMutation.ALBINO to 25f,
                FishMutation.GOLDEN to 15f,
                FishMutation.ELECTRIC to 45f,
                FishMutation.ABYSSAL to 15f
            )
            WeatherType.BADAI -> mapOf(
                FishMutation.ALBINO to 12f,
                FishMutation.GOLDEN to 12f,
                FishMutation.ELECTRIC to 46f,
                FishMutation.ABYSSAL to 30f
            )
            WeatherType.MALAM_BERBINTANG -> mapOf(
                FishMutation.ALBINO to 18f,
                FishMutation.GOLDEN to 40f,
                FishMutation.ELECTRIC to 12f,
                FishMutation.ABYSSAL to 30f
            )
        }
        val rodElectricBoost = if (rod.id == "rod_gacha_petir") 2.2f else 1f
        val rodAbyssBoost = if (rod.id == "rod_gacha_abyss") 2.2f else 1f

        val adjusted = weights.map { (m, w) ->
            val factor = when (m) {
                FishMutation.ELECTRIC -> rodElectricBoost
                FishMutation.ABYSSAL -> rodAbyssBoost
                else -> 1f
            }
            m to (w * factor)
        }
        val total = adjusted.sumOf { it.second.toDouble() }
        var r = random.nextDouble() * total
        for ((mut, w) in adjusted) {
            r -= w
            if (r <= 0.0) return mut
        }
        return FishMutation.ALBINO
    }

    fun rollGacha(
        ownedRodIds: Set<String>,
        random: Random = Random.Default
    ): GachaOutcome {
        val roll = random.nextFloat()
        val rarity = when {
            roll < 0.025f -> FishRarity.MYTHIC
            roll < 0.11f -> FishRarity.LEGENDARY
            roll < 0.30f -> FishRarity.EPIC
            roll < 0.58f -> FishRarity.RARE
            roll < 0.84f -> FishRarity.UNCOMMON
            else -> FishRarity.COMMON
        }

        val matchingRods = GameCatalog.rodsList.filter { it.rarity == rarity && it.id != "rod_bambu" }
        val rod = if (matchingRods.isNotEmpty() && rarity.ordinal >= FishRarity.UNCOMMON.ordinal) {
            matchingRods[random.nextInt(matchingRods.size)]
        } else {
            null
        }

        return if (rod != null) {
            val isDup = ownedRodIds.contains(rod.id)
            val comp = when (rarity) {
                FishRarity.MYTHIC -> 3200
                FishRarity.LEGENDARY -> 1600
                FishRarity.EPIC -> 750
                FishRarity.RARE -> 360
                else -> 180
            }
            GachaOutcome(
                rod = rod,
                bonusCoins = 0,
                rarity = rarity,
                isDuplicate = isDup,
                compensationCoins = if (isDup) comp else 0
            )
        } else {
            val coins = when (rarity) {
                FishRarity.COMMON -> random.nextInt(140, 240)
                FishRarity.UNCOMMON -> random.nextInt(260, 420)
                else -> 500
            }
            GachaOutcome(
                rod = null,
                bonusCoins = coins,
                rarity = rarity,
                isDuplicate = false,
                compensationCoins = 0
            )
        }
    }

    fun rollSpinWheel(random: Random = Random.Default): Pair<Int, SpinSegment> {
        val segments = GameCatalog.spinSegments
        val total = segments.sumOf { it.weight }
        var r = random.nextInt(total)
        for (i in segments.indices) {
            r -= segments[i].weight
            if (r < 0) return i to segments[i]
        }
        return 0 to segments.first()
    }
}
