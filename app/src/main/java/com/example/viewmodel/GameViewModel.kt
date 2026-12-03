package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirebaseGameRepository
import com.example.data.GameCatalog
import com.example.data.LocalSaveRepository
import com.example.engine.AudioManager
import com.example.engine.FishingRngEngine
import com.example.engine.SceneRenderState
import com.example.engine.SoundEffect
import com.example.engine.TextFilter
import com.example.model.CaughtFish
import com.example.model.ChatMessageItem
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishdexRecord
import com.example.model.FishingLocation
import com.example.model.FishingPhase
import com.example.model.GachaOutcome
import com.example.model.GlobalCatchAnnouncement
import com.example.model.PlayerSaveData
import com.example.model.RemotePlayerAvatar
import com.example.model.RoomSummary
import com.example.model.SpinSegment
import com.example.model.WeatherForecastState
import com.example.model.WeatherType
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class ActiveModal {
    NONE,
    BAG,
    FISHDEX,
    SHOP,
    GACHA_SPIN,
    MAP_TRAVEL,
    MULTIPLAYER
}

data class GameUiState(
    val save: PlayerSaveData = PlayerSaveData(),
    val location: FishingLocation = FishingLocation.SUWUK,
    val weatherForecast: WeatherForecastState = WeatherForecastState(),
    val fishingPhase: FishingPhase = FishingPhase.IDLE,
    val reelTension: Float = 0.5f,
    val reelProgress: Float = 0f,
    val targetFishRarity: FishRarity = FishRarity.COMMON,
    val isHoldingReel: Boolean = false,
    val lastCatch: CaughtFish? = null,
    val activeModal: ActiveModal = ActiveModal.NONE,
    val gachaVisualActive: Boolean = false,
    val gachaOutcome: GachaOutcome? = null,
    val spinWinningIndex: Int? = null,
    val spinRewardMessage: String? = null,
    val isSpinningWheel: Boolean = false,
    val isMuted: Boolean = false,
    val statusMessage: String? = null,
    val lastSaveLabel: String = "Auto-Save Aktif",
    val isOnlineSignedIn: Boolean = false,
    val currentUserId: String? = null,
    val currentRoom: RoomSummary? = null,
    val publicRooms: List<RoomSummary> = emptyList(),
    val roomPlayers: List<RemotePlayerAvatar> = emptyList(),
    val chatMessages: List<ChatMessageItem> = emptyList(),
    val isChatExpanded: Boolean = false,
    val activeAnnouncement: GlobalCatchAnnouncement? = null,
    val networkError: String? = null
) {
    fun toSceneState(): SceneRenderState {
        val catchSpecies = lastCatch?.let { GameCatalog.findSpecies(it.speciesId) }
        val catchMutation = lastCatch?.let { FishMutation.fromId(it.mutationId) } ?: FishMutation.NORMAL
        return SceneRenderState(
            location = location,
            weather = weatherForecast.currentWeather,
            fishingPhase = fishingPhase,
            equippedRodId = save.equippedRodId,
            reelTension = reelTension,
            remotePlayers = roomPlayers.filter { it.userId != currentUserId },
            gachaActive = gachaVisualActive,
            gachaRarity = gachaOutcome?.rarity ?: FishRarity.EPIC,
            gachaMutation = catchMutation,
            showcaseSpecies = catchSpecies
        )
    }
}

class GameViewModel(
    private val localRepo: LocalSaveRepository,
    private val firebaseRepo: FirebaseGameRepository,
    val audioManager: AudioManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private var fishingLoopJob: Job? = null
    private var weatherJob: Job? = null
    private var roomSyncJobs: MutableList<Job> = mutableListOf()
    private var lastAnnouncementId: String? = null

    init {
        audioManager.startBgm()
        viewModelScope.launch {
            val loaded = localRepo.loadSave()
            val loc = FishingLocation.fromId(loaded.currentLocationId)
            _uiState.update {
                it.copy(
                    save = loaded,
                    location = loc
                )
            }
            audioManager.updateEnvironment(loc, _uiState.value.weatherForecast.currentWeather)
        }
        startWeatherCycle()
    }

    fun onAuthChanged(userId: String?, displayName: String?) {
        stopOnlineListeners()
        if (userId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    isOnlineSignedIn = false,
                    currentUserId = null,
                    currentRoom = null,
                    publicRooms = emptyList(),
                    roomPlayers = emptyList(),
                    chatMessages = emptyList(),
                    activeAnnouncement = null,
                    lastSaveLabel = "Auto-Save Lokal"
                )
            }
            return
        }

        val cleanName = TextFilter.sanitizeDisplayName(displayName ?: _uiState.value.save.displayName)
        _uiState.update {
            it.copy(
                isOnlineSignedIn = true,
                currentUserId = userId,
                save = it.save.copy(displayName = cleanName),
                lastSaveLabel = "Sinkron Cloud..."
            )
        }

        // Sync local & cloud save seamlessly
        viewModelScope.launch {
            val cloudResult = firebaseRepo.loadCloudSave()
            cloudResult.onSuccess { cloud ->
                val local = _uiState.value.save
                val merged = if (cloud == null) {
                    local.copy(displayName = cleanName)
                } else if (cloud.totalCatches >= local.totalCatches && cloud.coins >= local.coins) {
                    cloud
                } else {
                    // Merge rods & fishdex so offline progress is never lost
                    val mergedRods = (local.ownedRodIds + cloud.ownedRodIds).distinct()
                    val mergedDex = (local.fishdex.keys + cloud.fishdex.keys).associateWith { spId ->
                        val a = local.fishdex[spId]
                        val b = cloud.fishdex[spId]
                        when {
                            a == null -> b!!
                            b == null -> a
                            else -> FishdexRecord(
                                speciesId = spId,
                                bestWeightKg = maxOf(a.bestWeightKg, b.bestWeightKg),
                                catchCount = maxOf(a.catchCount, b.catchCount),
                                unlockedMutations = (a.unlockedMutations + b.unlockedMutations).distinct()
                            )
                        }
                    }
                    local.copy(
                        displayName = cleanName,
                        ownedRodIds = mergedRods,
                        fishdex = mergedDex
                    )
                }
                val loc = FishingLocation.fromId(merged.currentLocationId)
                _uiState.update {
                    it.copy(
                        save = merged,
                        location = loc,
                        lastSaveLabel = "Cloud Tersinkron"
                    )
                }
                localRepo.save(merged)
                firebaseRepo.upsertPlayerProfile(merged)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        lastSaveLabel = "Auto-Save Lokal",
                        networkError = err.localizedMessage
                    )
                }
            }
        }

        startGlobalOnlineListeners()
    }

    private fun startGlobalOnlineListeners() {
        val roomsJob = viewModelScope.launch {
            firebaseRepo.observePublicRooms()
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    Log.w("GameVM", "Public rooms listener error", fe ?: error)
                }
                .collect { rooms ->
                    _uiState.update { it.copy(publicRooms = rooms) }
                }
        }
        val annJob = viewModelScope.launch {
            firebaseRepo.observeGlobalAnnouncements()
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    Log.w("GameVM", "Announcement listener error", fe ?: error)
                }
                .collect { list ->
                    val newest = list.firstOrNull()
                    if (newest != null && newest.id != lastAnnouncementId) {
                        lastAnnouncementId = newest.id
                        _uiState.update { it.copy(activeAnnouncement = newest) }
                        launch {
                            delay(6500L)
                            if (_uiState.value.activeAnnouncement?.id == newest.id) {
                                _uiState.update { it.copy(activeAnnouncement = null) }
                            }
                        }
                    }
                }
        }
        roomSyncJobs.add(roomsJob)
        roomSyncJobs.add(annJob)
    }

    private fun attachRoomListeners(roomId: String) {
        val rJob = viewModelScope.launch {
            firebaseRepo.observeRoom(roomId)
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    Log.w("GameVM", "Room observer error", fe ?: error)
                }
                .collect { summary ->
                    if (summary != null) {
                        val loc = FishingLocation.fromId(summary.locationId)
                        val weather = WeatherType.fromId(summary.weatherId)
                        _uiState.update {
                            it.copy(
                                currentRoom = summary,
                                location = if (summary.hostUid != it.currentUserId) loc else it.location,
                                weatherForecast = if (summary.hostUid != it.currentUserId) {
                                    it.weatherForecast.copy(currentWeather = weather)
                                } else it.weatherForecast
                            )
                        }
                    }
                }
        }
        val pJob = viewModelScope.launch {
            firebaseRepo.observeRoomPlayers(roomId)
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    Log.w("GameVM", "Players observer error", fe ?: error)
                }
                .collect { players ->
                    _uiState.update { it.copy(roomPlayers = players) }
                }
        }
        val cJob = viewModelScope.launch {
            firebaseRepo.observeChatMessages(roomId)
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    Log.w("GameVM", "Chat observer error", fe ?: error)
                }
                .collect { msgs ->
                    _uiState.update { it.copy(chatMessages = msgs) }
                }
        }
        roomSyncJobs.addAll(listOf(rJob, pJob, cJob))
    }

    private fun stopOnlineListeners() {
        roomSyncJobs.forEach { it.cancel() }
        roomSyncJobs.clear()
    }

    private fun startWeatherCycle() {
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val curr = _uiState.value.weatherForecast
                if (curr.secondsRemaining <= 1) {
                    val next = WeatherType.entries[Random.nextInt(WeatherType.entries.size)]
                    _uiState.update {
                        it.copy(weatherForecast = WeatherForecastState(next, 75))
                    }
                    audioManager.updateEnvironment(_uiState.value.location, next)
                    syncRoomEnvIfHost()
                } else {
                    _uiState.update {
                        it.copy(weatherForecast = curr.copy(secondsRemaining = curr.secondsRemaining - 1))
                    }
                }
            }
        }
    }

    fun cycleWeatherManually() {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        val entries = WeatherType.entries
        val currIdx = entries.indexOf(_uiState.value.weatherForecast.currentWeather)
        val next = entries[(currIdx + 1) % entries.size]
        _uiState.update {
            it.copy(weatherForecast = WeatherForecastState(next, 75))
        }
        audioManager.updateEnvironment(_uiState.value.location, next)
        syncRoomEnvIfHost()
    }

    fun onCastOrActionTapped() {
        when (_uiState.value.fishingPhase) {
            FishingPhase.IDLE -> startCastSequence()
            FishingPhase.WAITING -> cancelFishing()
            FishingPhase.BITING -> startReelingMinigame()
            FishingPhase.CAUGHT -> dismissCatchBanner()
            else -> Unit
        }
    }

    fun setHoldingReel(holding: Boolean) {
        _uiState.update { it.copy(isHoldingReel = holding) }
    }

    private fun startCastSequence() {
        fishingLoopJob?.cancel()
        audioManager.playSfx(SoundEffect.CAST_WHOOSH)
        _uiState.update {
            it.copy(
                fishingPhase = FishingPhase.CASTING,
                lastCatch = null,
                statusMessage = null
            )
        }
        syncAvatarPhase("CASTING")

        fishingLoopJob = viewModelScope.launch {
            delay(550L)
            audioManager.playSfx(SoundEffect.WATER_SPLASH)
            _uiState.update { it.copy(fishingPhase = FishingPhase.WAITING) }
            syncAvatarPhase("WAITING")

            // Wait for bite (2.0s - 4.4s)
            val waitMs = Random.nextLong(2000L, 4400L)
            delay(waitMs)

            audioManager.playSfx(SoundEffect.BITE_ALERT)
            _uiState.update { it.copy(fishingPhase = FishingPhase.BITING) }
            syncAvatarPhase("BITING")

            // Bite window (2.4s)
            delay(2400L)
            if (_uiState.value.fishingPhase == FishingPhase.BITING) {
                _uiState.update {
                    it.copy(
                        fishingPhase = FishingPhase.IDLE,
                        statusMessage = "Ikan terlepas karena terlambat ditarik."
                    )
                }
                syncAvatarPhase("IDLE")
            }
        }
    }

    private fun cancelFishing() {
        fishingLoopJob?.cancel()
        audioManager.playSfx(SoundEffect.UI_CLICK)
        _uiState.update { it.copy(fishingPhase = FishingPhase.IDLE) }
        syncAvatarPhase("IDLE")
    }

    private fun startReelingMinigame() {
        fishingLoopJob?.cancel()
        val rod = GameCatalog.findRod(_uiState.value.save.equippedRodId)
        val previewCatch = FishingRngEngine.rollCatch(
            location = _uiState.value.location,
            weather = _uiState.value.weatherForecast.currentWeather,
            rod = rod
        )
        val rarity = FishRarity.fromId(previewCatch.rarityId)

        _uiState.update {
            it.copy(
                fishingPhase = FishingPhase.REELING,
                reelTension = 0.48f,
                reelProgress = 0.16f,
                targetFishRarity = rarity,
                isHoldingReel = false
            )
        }
        syncAvatarPhase("REELING")

        fishingLoopJob = viewModelScope.launch {
            var tension = 0.48f
            var progress = 0.16f
            var tickCounter = 0
            val diff = rarity.reelDifficulty
            val stability = rod.stabilityBonus

            while (isActive && _uiState.value.fishingPhase == FishingPhase.REELING) {
                delay(50L)
                tickCounter++
                val holding = _uiState.value.isHoldingReel

                val pullDown = (0.017f + diff * 0.015f) * (1f - stability * 0.45f)
                val surge = if (tickCounter % 18 == 0) (Random.nextFloat() - 0.35f) * (0.06f + diff * 0.05f) else 0f
                val pullUp = if (holding) (0.044f + stability * 0.012f) else 0f

                tension = (tension - pullDown + pullUp + surge).coerceIn(0f, 1f)

                val inSweetSpot = tension in 0.22f..0.82f
                progress = if (inSweetSpot) {
                    (progress + (0.028f - diff * 0.008f)).coerceAtMost(1f)
                } else {
                    (progress - 0.016f).coerceAtLeast(0f)
                }

                if (holding && tickCounter % 4 == 0) {
                    audioManager.playSfx(SoundEffect.REEL_TICK)
                }

                _uiState.update {
                    it.copy(reelTension = tension, reelProgress = progress)
                }

                if (tension >= 0.99f || tension <= 0.01f || progress <= 0f) {
                    _uiState.update {
                        it.copy(
                            fishingPhase = FishingPhase.IDLE,
                            isHoldingReel = false,
                            statusMessage = if (tension >= 0.99f) "Senar putus karena ketegangan berlebih!" else "Ikan berhasil meloloskan diri!"
                        )
                    }
                    syncAvatarPhase("IDLE")
                    return@launch
                }

                if (progress >= 1.0f) {
                    completeCatch(previewCatch)
                    return@launch
                }
            }
        }
    }

    private fun completeCatch(caught: CaughtFish) {
        audioManager.playSfx(SoundEffect.CATCH_FANFARE)
        val currSave = _uiState.value.save
        val existingDex = currSave.fishdex[caught.speciesId]
        val nextMuts = ((existingDex?.unlockedMutations ?: emptyList()) + caught.mutationId).distinct()
        val updatedDexEntry = FishdexRecord(
            speciesId = caught.speciesId,
            bestWeightKg = maxOf(existingDex?.bestWeightKg ?: 0f, caught.weightKg),
            catchCount = (existingDex?.catchCount ?: 0) + 1,
            unlockedMutations = nextMuts
        )
        val isNewRecord = caught.weightKg > currSave.heaviestCatchKg
        val nextSave = currSave.copy(
            inventory = listOf(caught) + currSave.inventory.take(99),
            fishdex = currSave.fishdex + (caught.speciesId to updatedDexEntry),
            heaviestCatchKg = if (isNewRecord) caught.weightKg else currSave.heaviestCatchKg,
            heaviestCatchName = if (isNewRecord) caught.name else currSave.heaviestCatchName,
            totalCatches = currSave.totalCatches + 1
        )

        _uiState.update {
            it.copy(
                save = nextSave,
                fishingPhase = FishingPhase.CAUGHT,
                isHoldingReel = false,
                lastCatch = caught
            )
        }
        autoSaveAll(nextSave, newlyCaught = caught, newDexRecord = updatedDexEntry)

        // Trigger Global Announcement if Legendary, Mythic, or Secret!
        val rarity = FishRarity.fromId(caught.rarityId)
        if (rarity.isAnnouncedGlobally) {
            val locName = _uiState.value.location.title
            if (_uiState.value.isOnlineSignedIn) {
                viewModelScope.launch {
                    firebaseRepo.publishLegendaryAnnouncement(nextSave.displayName, caught, locName)
                }
            } else {
                val localBanner = GlobalCatchAnnouncement(
                    id = caught.id,
                    playerName = nextSave.displayName,
                    fishName = caught.name,
                    rarity = rarity,
                    mutation = FishMutation.fromId(caught.mutationId),
                    weightKg = caught.weightKg,
                    oddsDenominator = caught.oddsDenominator,
                    locationName = locName
                )
                _uiState.update { it.copy(activeAnnouncement = localBanner) }
            }
        }
        syncAvatarPhase("CAUGHT")
    }

    fun dismissCatchBanner() {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        _uiState.update { it.copy(fishingPhase = FishingPhase.IDLE, lastCatch = null) }
        syncAvatarPhase("IDLE")
    }

    fun sellAllFish() {
        val inv = _uiState.value.save.inventory
        if (inv.isEmpty()) return
        audioManager.playSfx(SoundEffect.COIN_CLINK)
        val totalCoins = inv.sumOf { it.valueCoins }
        val nextSave = _uiState.value.save.copy(
            coins = _uiState.value.save.coins + totalCoins,
            inventory = emptyList()
        )
        _uiState.update {
            it.copy(
                save = nextSave,
                statusMessage = "Semua ikan terjual seharga +$totalCoins Koin."
            )
        }
        autoSaveAll(nextSave, clearCloudBag = true)
    }

    fun buyOrEquipRod(rodId: String) {
        val rod = GameCatalog.findRod(rodId)
        val curr = _uiState.value.save
        if (rod.id in curr.ownedRodIds) {
            audioManager.playSfx(SoundEffect.UI_CLICK)
            val next = curr.copy(equippedRodId = rod.id)
            _uiState.update { it.copy(save = next, statusMessage = "${rod.name} dipasang.") }
            autoSaveAll(next)
            return
        }
        if (rod.gachaExclusive) {
            _uiState.update { it.copy(statusMessage = "${rod.name} hanya bisa didapat dari Gacha atau Spin.") }
            return
        }
        if (curr.coins < rod.priceCoins) {
            _uiState.update { it.copy(statusMessage = "Koin tidak cukup untuk membeli ${rod.name}.") }
            return
        }
        audioManager.playSfx(SoundEffect.COIN_CLINK)
        val next = curr.copy(
            coins = curr.coins - rod.priceCoins,
            ownedRodIds = curr.ownedRodIds + rod.id,
            equippedRodId = rod.id
        )
        _uiState.update { it.copy(save = next, statusMessage = "Berhasil membeli dan memasang ${rod.name}.") }
        autoSaveAll(next)
    }

    fun travelToLocation(location: FishingLocation) {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        fishingLoopJob?.cancel()
        val nextSave = _uiState.value.save.copy(currentLocationId = location.id)
        _uiState.update {
            it.copy(
                save = nextSave,
                location = location,
                fishingPhase = FishingPhase.IDLE,
                activeModal = ActiveModal.NONE,
                statusMessage = "Berpindah ke ${location.title}."
            )
        }
        audioManager.updateEnvironment(location, _uiState.value.weatherForecast.currentWeather)
        autoSaveAll(nextSave)
        syncRoomEnvIfHost()
        syncAvatarPhase("IDLE")
    }

    fun triggerGachaPull() {
        val curr = _uiState.value.save
        val costCoins = 500
        if (curr.coins < costCoins) {
            _uiState.update { it.copy(statusMessage = "Butuh $costCoins Koin untuk melakukan Gacha.") }
            return
        }
        audioManager.playSfx(SoundEffect.UI_CLICK)
        val outcome = FishingRngEngine.rollGacha(curr.ownedRodIds.toSet())
        val earnedRod = outcome.rod
        val addedCoins = outcome.bonusCoins + outcome.compensationCoins
        val nextRods = if (earnedRod != null && earnedRod.id !in curr.ownedRodIds) {
            curr.ownedRodIds + earnedRod.id
        } else curr.ownedRodIds
        val nextEquipped = if (earnedRod != null && !outcome.isDuplicate) earnedRod.id else curr.equippedRodId

        val nextSave = curr.copy(
            coins = (curr.coins - costCoins) + addedCoins,
            ownedRodIds = nextRods,
            equippedRodId = nextEquipped
        )
        _uiState.update {
            it.copy(
                save = nextSave,
                gachaVisualActive = true,
                gachaOutcome = outcome,
                activeModal = ActiveModal.NONE
            )
        }
        autoSaveAll(nextSave)

        viewModelScope.launch {
            delay(900L)
            audioManager.playSfx(SoundEffect.GACHA_REVEAL)
            delay(2300L)
            _uiState.update { it.copy(gachaVisualActive = false) }
        }
    }

    fun dismissGachaResult() {
        _uiState.update { it.copy(gachaOutcome = null, gachaVisualActive = false) }
    }

    fun spinWheel() {
        if (_uiState.value.isSpinningWheel) return
        val curr = _uiState.value.save
        val useToken = curr.spinTokens > 0
        val spinCostCoins = 350
        if (!useToken && curr.coins < spinCostCoins) {
            _uiState.update { it.copy(statusMessage = "Butuh Token Spin atau $spinCostCoins Koin.") }
            return
        }
        val (winIndex, segment) = FishingRngEngine.rollSpinWheel()
        _uiState.update {
            it.copy(
                isSpinningWheel = true,
                spinWinningIndex = winIndex,
                spinRewardMessage = null
            )
        }
        viewModelScope.launch {
            repeat(10) {
                audioManager.playSfx(SoundEffect.SPIN_TICK)
                delay(240L)
            }
            audioManager.playSfx(SoundEffect.GACHA_REVEAL)
            applySpinReward(segment, useToken, spinCostCoins)
        }
    }

    private fun applySpinReward(segment: SpinSegment, usedToken: Boolean, coinCost: Int) {
        val curr = _uiState.value.save
        val baseCoins = if (usedToken) curr.coins else curr.coins - coinCost
        val baseTokens = if (usedToken) curr.spinTokens - 1 else curr.spinTokens

        var bonusCoins = segment.rewardCoins
        var nextRods = curr.ownedRodIds
        var rewardDesc = segment.label

        segment.rewardRodId?.let { rodId ->
            if (rodId in nextRods) {
                bonusCoins += 1800
                rewardDesc = "${GameCatalog.findRod(rodId).name} (Duplikat -> +1.800 Koin)"
            } else {
                nextRods = nextRods + rodId
                rewardDesc = "Joran Baru: ${GameCatalog.findRod(rodId).name}"
            }
        }

        val nextSave = curr.copy(
            coins = (baseCoins + bonusCoins).coerceAtLeast(0),
            spinTokens = (baseTokens + segment.rewardSpinTokens).coerceAtLeast(0),
            ownedRodIds = nextRods,
            lastSpinEpochMs = System.currentTimeMillis()
        )
        _uiState.update {
            it.copy(
                save = nextSave,
                isSpinningWheel = false,
                spinRewardMessage = "Hadiah ${segment.rarity.label}: $rewardDesc"
            )
        }
        autoSaveAll(nextSave)
    }

    fun openModal(modal: ActiveModal) {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        _uiState.update { it.copy(activeModal = modal) }
    }

    fun closeModal() {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        _uiState.update { it.copy(activeModal = ActiveModal.NONE, spinRewardMessage = null) }
    }

    fun toggleChat() {
        audioManager.playSfx(SoundEffect.UI_CLICK)
        _uiState.update { it.copy(isChatExpanded = !it.isChatExpanded) }
    }

    fun toggleMute() {
        val muted = audioManager.toggleMute()
        _uiState.update { it.copy(isMuted = muted) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, networkError = null) }
    }

    // --- Multiplayer Room Actions ---

    fun createMultiplayerRoom(roomName: String, isPublic: Boolean) {
        if (!_uiState.value.isOnlineSignedIn) return
        viewModelScope.launch {
            val res = firebaseRepo.createRoom(
                roomName = roomName,
                isPublic = isPublic,
                location = _uiState.value.location,
                weather = _uiState.value.weatherForecast.currentWeather,
                playerSave = _uiState.value.save
            )
            res.onSuccess { summary ->
                attachRoomListeners(summary.roomId)
                _uiState.update {
                    it.copy(
                        currentRoom = summary,
                        activeModal = ActiveModal.NONE,
                        statusMessage = "Room ${summary.roomCode} dibuat (maks. 5 pemain)."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(networkError = err.localizedMessage) }
            }
        }
    }

    fun joinMultiplayerRoom(code: String) {
        if (!_uiState.value.isOnlineSignedIn) return
        viewModelScope.launch {
            val res = firebaseRepo.joinRoomByCode(code, _uiState.value.save)
            res.onSuccess { summary ->
                val loc = FishingLocation.fromId(summary.locationId)
                val weather = WeatherType.fromId(summary.weatherId)
                attachRoomListeners(summary.roomId)
                _uiState.update {
                    it.copy(
                        currentRoom = summary,
                        location = loc,
                        weatherForecast = it.weatherForecast.copy(currentWeather = weather),
                        activeModal = ActiveModal.NONE,
                        statusMessage = "Bergabung ke ${summary.roomName} (${summary.roomCode})."
                    )
                }
                audioManager.updateEnvironment(loc, weather)
            }.onFailure { err ->
                _uiState.update { it.copy(networkError = err.localizedMessage) }
            }
        }
    }

    fun leaveMultiplayerRoom() {
        val room = _uiState.value.currentRoom ?: return
        viewModelScope.launch {
            firebaseRepo.leaveRoom(room.roomId)
            roomSyncJobs.forEach { it.cancel() }
            roomSyncJobs.clear()
            if (_uiState.value.isOnlineSignedIn) {
                startGlobalOnlineListeners()
            }
            _uiState.update {
                it.copy(
                    currentRoom = null,
                    roomPlayers = emptyList(),
                    chatMessages = emptyList(),
                    isChatExpanded = false,
                    statusMessage = "Keluar dari room multiplayer."
                )
            }
        }
    }

    fun sendChat(rawText: String) {
        val room = _uiState.value.currentRoom ?: return
        if (!_uiState.value.isOnlineSignedIn) return
        if (TextFilter.containsEmoji(rawText)) {
            _uiState.update { it.copy(statusMessage = "Karakter emoji diblokir di chat.") }
        }
        viewModelScope.launch {
            val res = firebaseRepo.sendChatMessage(room, _uiState.value.save.displayName, rawText)
            res.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.localizedMessage) }
            }
        }
    }

    private fun autoSaveAll(
        save: PlayerSaveData,
        newlyCaught: CaughtFish? = null,
        newDexRecord: FishdexRecord? = null,
        clearCloudBag: Boolean = false
    ) {
        viewModelScope.launch {
            localRepo.save(save)
            if (_uiState.value.isOnlineSignedIn) {
                _uiState.update { it.copy(lastSaveLabel = "Menyimpan Cloud...") }
                firebaseRepo.upsertPlayerProfile(save)
                if (newlyCaught != null && newDexRecord != null) {
                    firebaseRepo.saveCaughtFishToCloud(newlyCaught, newDexRecord)
                }
                if (clearCloudBag) {
                    firebaseRepo.clearCloudBag(emptyList())
                }
                _uiState.update { it.copy(lastSaveLabel = "Cloud Tersimpan") }
                _uiState.value.currentRoom?.let { room ->
                    firebaseRepo.upsertMyAvatarState(
                        room,
                        save,
                        _uiState.value.fishingPhase.id,
                        0f,
                        1.65f
                    )
                }
            } else {
                _uiState.update { it.copy(lastSaveLabel = "Tersimpan Lokal") }
            }
        }
    }

    private fun syncAvatarPhase(phaseId: String) {
        val room = _uiState.value.currentRoom ?: return
        if (!_uiState.value.isOnlineSignedIn) return
        viewModelScope.launch {
            firebaseRepo.upsertMyAvatarState(room, _uiState.value.save, phaseId, 0f, 1.65f)
        }
    }

    private fun syncRoomEnvIfHost() {
        val room = _uiState.value.currentRoom ?: return
        if (!_uiState.value.isOnlineSignedIn || room.hostUid != _uiState.value.currentUserId) return
        viewModelScope.launch {
            firebaseRepo.updateRoomEnvironment(
                room.roomId,
                _uiState.value.location,
                _uiState.value.weatherForecast.currentWeather
            )
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    override fun onCleared() {
        super.onCleared()
        audioManager.release()
    }
}
