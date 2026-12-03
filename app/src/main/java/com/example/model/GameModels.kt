package com.example.model

import com.squareup.moshi.JsonClass

enum class FishingLocation(
    val id: String,
    val title: String,
    val subtitle: String,
    val waterDeepColor: Long,
    val waterShallowColor: Long,
    val terrainColor: Long,
    val waveAmplitude: Float,
    val waveSpeed: Float
) {
    SUWUK(
        id = "SUWUK",
        title = "Pantai Suwuk",
        subtitle = "Ombak selatan dan gugusan karang vulkanik",
        waterDeepColor = 0xFF0A4F6E,
        waterShallowColor = 0xFF1A8CA8,
        terrainColor = 0xFFD9B882,
        waveAmplitude = 0.28f,
        waveSpeed = 2.1f
    ),
    SEMPOR(
        id = "SEMPOR",
        title = "Waduk Sempor",
        subtitle = "Perairan tenang di antara perbukitan hijau",
        waterDeepColor = 0xFF145E63,
        waterShallowColor = 0xFF2B8C84,
        terrainColor = 0xFF3E7D44,
        waveAmplitude = 0.09f,
        waveSpeed = 1.1f
    ),
    WADASLINTANG(
        id = "WADASLINTANG",
        title = "Wadaslintang",
        subtitle = "Bendungan air dalam dan tebing bebatuan",
        waterDeepColor = 0xFF0B2F52,
        waterShallowColor = 0xFF1D527A,
        terrainColor = 0xFF5A6572,
        waveAmplitude = 0.14f,
        waveSpeed = 1.4f
    ),
    SUNGAI(
        id = "SUNGAI",
        title = "Sungai Serayu",
        subtitle = "Arus sedang di bawah rindang pepohonan",
        waterDeepColor = 0xFF17665B,
        waterShallowColor = 0xFF32997E,
        terrainColor = 0xFF4C8C4A,
        waveAmplitude = 0.16f,
        waveSpeed = 2.6f
    );

    companion object {
        fun fromId(id: String): FishingLocation =
            entries.firstOrNull { it.id == id } ?: SUWUK
    }
}

enum class WeatherType(
    val id: String,
    val displayName: String,
    val luckMultiplier: Float,
    val mutationBonus: Float,
    val skyTopColor: Long,
    val skyHorizonColor: Long,
    val ambientFactor: Float
) {
    CERAH(
        id = "CERAH",
        displayName = "Cerah",
        luckMultiplier = 1.0f,
        mutationBonus = 0.08f,
        skyTopColor = 0xFF1D74B8,
        skyHorizonColor = 0xFF93D5F5,
        ambientFactor = 1.0f
    ),
    MENDUNG(
        id = "MENDUNG",
        displayName = "Mendung",
        luckMultiplier = 1.25f,
        mutationBonus = 0.16f,
        skyTopColor = 0xFF475569,
        skyHorizonColor = 0xFF94A3B8,
        ambientFactor = 0.78f
    ),
    HUJAN(
        id = "HUJAN",
        displayName = "Hujan",
        luckMultiplier = 1.55f,
        mutationBonus = 0.28f,
        skyTopColor = 0xFF2B3A4D,
        skyHorizonColor = 0xFF64748B,
        ambientFactor = 0.65f
    ),
    BADAI(
        id = "BADAI",
        displayName = "Badai",
        luckMultiplier = 2.15f,
        mutationBonus = 0.45f,
        skyTopColor = 0xFF111827,
        skyHorizonColor = 0xFF334155,
        ambientFactor = 0.50f
    ),
    MALAM_BERBINTANG(
        id = "MALAM_BERBINTANG",
        displayName = "Malam Berbintang",
        luckMultiplier = 1.85f,
        mutationBonus = 0.36f,
        skyTopColor = 0xFF050B1A,
        skyHorizonColor = 0xFF172554,
        ambientFactor = 0.56f
    );

    companion object {
        fun fromId(id: String): WeatherType =
            entries.firstOrNull { it.id == id } ?: CERAH
    }
}

enum class FishRarity(
    val id: String,
    val label: String,
    val colorHex: Long,
    val reelDifficulty: Float,
    val isAnnouncedGlobally: Boolean
) {
    COMMON("COMMON", "Common", 0xFF94A3B8, 0.25f, false),
    UNCOMMON("UNCOMMON", "Uncommon", 0xFF22C55E, 0.38f, false),
    RARE("RARE", "Rare", 0xFF3B82F6, 0.52f, false),
    EPIC("EPIC", "Epic", 0xFFA855F7, 0.68f, false),
    LEGENDARY("LEGENDARY", "Legendary", 0xFFF59E0B, 0.82f, true),
    MYTHIC("MYTHIC", "Mythic", 0xFFEC4899, 0.94f, true),
    SECRET("SECRET", "Secret", 0xFF2DD4BF, 1.05f, true);

    companion object {
        fun fromId(id: String): FishRarity =
            entries.firstOrNull { it.id == id } ?: COMMON
    }
}

enum class FishMutation(
    val id: String,
    val label: String,
    val shaderMode: Int,
    val valueMultiplier: Float,
    val badgeColorHex: Long
) {
    NORMAL("NORMAL", "Normal", 0, 1.0f, 0xFFCBD5E1),
    ALBINO("ALBINO", "Albino", 1, 2.2f, 0xFFF8FAFC),
    GOLDEN("GOLDEN", "Golden", 2, 3.5f, 0xFFFBBF24),
    ELECTRIC("ELECTRIC", "Electric", 3, 4.5f, 0xFF22D3EE),
    ABYSSAL("ABYSSAL", "Abyssal", 4, 6.0f, 0xFF818CF8);

    companion object {
        fun fromId(id: String): FishMutation =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

data class FishSpecies(
    val id: String,
    val name: String,
    val location: FishingLocation,
    val rarity: FishRarity,
    val oddsDenominator: Int,
    val minWeightKg: Float,
    val maxWeightKg: Float,
    val basePrice: Int,
    val primaryColorHex: Long,
    val secondaryColorHex: Long,
    val bodyLength: Float = 1.0f,
    val bodyHeight: Float = 0.52f,
    val bodyWidth: Float = 0.34f,
    val description: String = ""
)

data class FishingRod(
    val id: String,
    val name: String,
    val rarity: FishRarity,
    val priceCoins: Int,
    val luckMultiplier: Float,
    val stabilityBonus: Float,
    val gachaExclusive: Boolean = false,
    val primaryColorHex: Long,
    val accentColorHex: Long,
    val description: String
)

@JsonClass(generateAdapter = true)
data class CaughtFish(
    val id: String,
    val speciesId: String,
    val name: String,
    val locationId: String,
    val rarityId: String,
    val mutationId: String,
    val weightKg: Float,
    val valueCoins: Int,
    val oddsDenominator: Int,
    val caughtAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class FishdexRecord(
    val speciesId: String,
    val bestWeightKg: Float,
    val catchCount: Int,
    val unlockedMutations: List<String>
)

@JsonClass(generateAdapter = true)
data class PlayerSaveData(
    val displayName: String = "Pemancing",
    val coins: Int = 250,
    val equippedRodId: String = "rod_bambu",
    val ownedRodIds: List<String> = listOf("rod_bambu"),
    val currentLocationId: String = FishingLocation.SUWUK.id,
    val inventory: List<CaughtFish> = emptyList(),
    val fishdex: Map<String, FishdexRecord> = emptyMap(),
    val heaviestCatchKg: Float = 0f,
    val heaviestCatchName: String = "",
    val totalCatches: Int = 0,
    val spinTokens: Int = 2,
    val lastSpinEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
)

enum class FishingPhase(val id: String) {
    IDLE("IDLE"),
    CASTING("CASTING"),
    WAITING("WAITING"),
    BITING("BITING"),
    REELING("REELING"),
    CAUGHT("CAUGHT")
}

data class SpinSegment(
    val id: String,
    val label: String,
    val rarity: FishRarity,
    val rewardCoins: Int = 0,
    val rewardRodId: String? = null,
    val rewardSpinTokens: Int = 0,
    val weight: Int = 10,
    val colorHex: Long
)

data class GachaOutcome(
    val rod: FishingRod?,
    val bonusCoins: Int,
    val rarity: FishRarity,
    val isDuplicate: Boolean,
    val compensationCoins: Int
)

data class WeatherForecastState(
    val currentWeather: WeatherType = WeatherType.CERAH,
    val secondsRemaining: Int = 90
)

data class RoomSummary(
    val roomId: String,
    val roomCode: String,
    val roomName: String,
    val hostUid: String,
    val visibility: String,
    val memberCount: Int,
    val maxPlayers: Int,
    val memberUids: List<String>,
    val locationId: String,
    val weatherId: String
)

data class RemotePlayerAvatar(
    val userId: String,
    val displayName: String,
    val posX: Float,
    val posZ: Float,
    val yawDeg: Float,
    val fishingState: String,
    val rodId: String,
    val locationId: String,
    val coins: Int,
    val heaviestCatchKg: Float,
    val heaviestCatchName: String
)

data class ChatMessageItem(
    val id: String,
    val userId: String,
    val senderName: String,
    val text: String,
    val createdAtMs: Long
)

data class GlobalCatchAnnouncement(
    val id: String,
    val playerName: String,
    val fishName: String,
    val rarity: FishRarity,
    val mutation: FishMutation,
    val weightKg: Float,
    val oddsDenominator: Int,
    val locationName: String
)
