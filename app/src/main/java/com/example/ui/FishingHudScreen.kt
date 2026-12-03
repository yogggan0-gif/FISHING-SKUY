package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GameCatalog
import com.example.engine.Fish3DPreviewCanvas
import com.example.engine.Fishing3DViewport
import com.example.model.CaughtFish
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishingPhase
import com.example.model.GachaOutcome
import com.example.model.GlobalCatchAnnouncement
import com.example.model.WeatherType
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldCatch
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudGlass
import com.example.ui.theme.HudGlassStrong
import com.example.ui.theme.InkLight
import com.example.ui.theme.InkMuted
import com.example.ui.theme.OceanCyan
import com.example.ui.theme.OceanDeep
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.GameUiState
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.delay

@Composable
fun FishingHudScreen(
    state: GameUiState,
    viewModel: GameViewModel,
    onSignOutRequested: () -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    if (state.activeModal != ActiveModal.NONE) {
        BackHandler { viewModel.closeModal() }
    }

    LaunchedEffect(state.statusMessage, state.networkError) {
        if (state.statusMessage != null || state.networkError != null) {
            delay(3200L)
            viewModel.clearStatusMessage()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Full-bleed OpenGL ES 3D Stylized Low-Poly World with 360 Touch Orbit Camera
        Fishing3DViewport(
            sceneState = state.toSceneState(),
            modifier = Modifier
                .fillMaxSize()
                .testTag("viewport_3d")
        )

        // 2. Top Status & Atmospheric HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopHudBar(
                state = state,
                onWeatherClick = { viewModel.cycleWeatherManually() },
                onMultiplayerClick = { viewModel.openModal(ActiveModal.MULTIPLAYER) },
                onMuteClick = { viewModel.toggleMute() }
            )

            // Global Server Announcement Banner for Legendary+ catches
            AnimatedVisibility(
                visible = state.activeAnnouncement != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                state.activeAnnouncement?.let { ann ->
                    GlobalAnnouncementBanner(ann)
                }
            }

            // Status / Auto-save Toast
            val toastText = state.networkError ?: state.statusMessage
            AnimatedVisibility(visible = toastText != null, enter = fadeIn(), exit = fadeOut()) {
                if (toastText != null) {
                    Surface(
                        color = HudGlassStrong,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (state.networkError != null) CoralAlert else OceanCyan)
                    ) {
                        Text(
                            text = toastText,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkLight,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Multiplayer Room Compact Leaderboard + Toggleable Chat
            if (state.currentRoom != null) {
                MultiplayerSideHud(
                    state = state,
                    onToggleChat = { viewModel.toggleChat() },
                    onSendChat = { msg -> viewModel.sendChat(msg) }
                )
            }
        }

        // 3. Center Overlay for Catch Reveal / Gacha Reveal
        if (state.fishingPhase == FishingPhase.CAUGHT && state.lastCatch != null) {
            CatchShowcaseOverlay(
                caught = state.lastCatch,
                onDismiss = { viewModel.dismissCatchBanner() },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 20.dp)
            )
        }

        if (state.gachaOutcome != null && !state.gachaVisualActive) {
            GachaResultOverlay(
                outcome = state.gachaOutcome,
                onDismiss = { viewModel.dismissGachaResult() },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            )
        }

        // 4. Bottom Action Controls + Quick Toolbar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.activeModal == ActiveModal.NONE && !state.gachaVisualActive) {
                FishingActionArea(
                    state = state,
                    onActionTap = { viewModel.onCastOrActionTapped() },
                    onHoldChange = { holding -> viewModel.setHoldingReel(holding) }
                )
            }

            BottomQuickToolbar(
                bagCount = state.save.inventory.size,
                activeModal = state.activeModal,
                onSelectModal = { modal -> viewModel.openModal(modal) }
            )
        }

        // 5. Modal Sheets / Dialogs
        when (state.activeModal) {
            ActiveModal.BAG -> BagAndRodsModal(state, viewModel)
            ActiveModal.SHOP -> RodShopModal(state, viewModel)
            ActiveModal.MAP_TRAVEL -> MapTravelModal(state, viewModel)
            ActiveModal.FISHDEX -> FishdexModal(state, viewModel)
            ActiveModal.GACHA_SPIN -> GachaAndSpinModal(state, viewModel)
            ActiveModal.MULTIPLAYER -> MultiplayerAccountModal(
                state = state,
                viewModel = viewModel,
                onSignOutRequested = onSignOutRequested,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError
            )
            ActiveModal.NONE -> Unit
        }
    }
}

@Composable
private fun TopHudBar(
    state: GameUiState,
    onWeatherClick: () -> Unit,
    onMultiplayerClick: () -> Unit,
    onMuteClick: () -> Unit
) {
    val weather = state.weatherForecast.currentWeather
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Location + Weather Pill
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = HudGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HudBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = "Lokasi",
                        tint = OceanCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = state.location.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = InkLight,
                            maxLines = 1
                        )
                        Text(
                            text = state.lastSaveLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }
            }

            Surface(
                onClick = onWeatherClick,
                color = HudGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("weather_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = weatherIcon(weather),
                        contentDescription = weather.displayName,
                        tint = AmberGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = weather.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = InkLight
                        )
                        Text(
                            text = "Luck ${weather.luckMultiplier}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldCatch
                        )
                    }
                }
            }
        }

        // Coins, Multiplayer Status & Audio Toggle
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = HudGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MonetizationOn,
                        contentDescription = "Koin",
                        tint = AmberGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${state.save.coins}",
                        style = MaterialTheme.typography.labelLarge,
                        color = AmberGold
                    )
                }
            }

            Surface(
                onClick = onMultiplayerClick,
                color = HudGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (state.currentRoom != null) EmeraldCatch else HudBorder
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("multiplayer_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (state.isOnlineSignedIn) Icons.Default.Groups else Icons.Default.CloudOff,
                        contentDescription = "Mode Multiplayer",
                        tint = if (state.currentRoom != null) EmeraldCatch else if (state.isOnlineSignedIn) OceanCyan else InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = state.currentRoom?.let { "${it.memberCount}/5" }
                            ?: if (state.isOnlineSignedIn) "Online" else "Offline",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkLight
                    )
                }
            }

            Surface(
                color = HudGlass,
                shape = CircleShape,
                border = BorderStroke(1.dp, HudBorder)
            ) {
                IconButton(
                    onClick = onMuteClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audio_toggle_button")
                ) {
                    Icon(
                        imageVector = if (state.isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = if (state.isMuted) "Nyalakan Suara" else "Bisukan Suara",
                        tint = if (state.isMuted) InkMuted else OceanCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun GlobalAnnouncementBanner(ann: GlobalCatchAnnouncement) {
    val rarityColor = Color(ann.rarity.colorHex)
    Surface(
        color = HudGlassStrong,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, rarityColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(rarityColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PENGUMUMAN SERVER - ${ann.rarity.label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = rarityColor
                )
                val mutText = if (ann.mutation != FishMutation.NORMAL) " [${ann.mutation.label}]" else ""
                Text(
                    text = "${ann.playerName} menangkap ${ann.fishName}$mutText (${ann.weightKg} kg) di ${ann.locationName} (1 dari ${ann.oddsDenominator})",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkLight,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MultiplayerSideHud(
    state: GameUiState,
    onToggleChat: () -> Unit,
    onSendChat: (String) -> Unit
) {
    var chatInput by remember { mutableStateOf("") }
    val room = state.currentRoom ?: return
    val sortedLeaderboard = remember(state.roomPlayers) {
        state.roomPlayers.sortedByDescending { it.heaviestCatchKg * 1000f + it.coins }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        // Compact 5-player Leaderboard
        Surface(
            color = HudGlass,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, HudBorder),
            modifier = Modifier.widthIn(max = 215.dp)
        ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Leaderboard,
                        contentDescription = "Leaderboard",
                        tint = AmberGold,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Room ${room.roomCode} (${room.memberCount}/5)",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkLight
                    )
                }
                sortedLeaderboard.take(5).forEachIndexed { idx, player ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${idx + 1}. ${player.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (player.userId == state.currentUserId) OceanCyan else InkLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (player.heaviestCatchKg > 0f) "${player.heaviestCatchKg}kg" else "${player.coins}c",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold
                        )
                    }
                }
            }
        }

        // Toggleable Chat Box
        Column(horizontalAlignment = Alignment.End) {
            Surface(
                onClick = onToggleChat,
                color = HudGlass,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("chat_toggle_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ChatBubble,
                        contentDescription = "Chat",
                        tint = OceanCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.isChatExpanded) "Tutup Chat" else "Chat (${state.chatMessages.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkLight
                    )
                }
            }

            AnimatedVisibility(visible = state.isChatExpanded) {
                Surface(
                    color = HudGlassStrong,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .width(240.dp)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(state.chatMessages, key = { it.id }) { msg ->
                                Text(
                                    text = "${msg.senderName}: ${msg.text}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkLight
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedTextField(
                                value = chatInput,
                                onValueChange = { chatInput = it },
                                placeholder = { Text("Tulis pesan...", style = MaterialTheme.typography.labelSmall) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_input")
                            )
                            IconButton(
                                onClick = {
                                    if (chatInput.isNotBlank()) {
                                        onSendChat(chatInput)
                                        chatInput = ""
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chat_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Kirim Pesan",
                                    tint = OceanCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FishingActionArea(
    state: GameUiState,
    onActionTap: () -> Unit,
    onHoldChange: (Boolean) -> Unit
) {
    val rod = remember(state.save.equippedRodId) {
        GameCatalog.findRod(state.save.equippedRodId)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.widthIn(max = 420.dp)
    ) {
        when (state.fishingPhase) {
            FishingPhase.IDLE -> {
                Surface(
                    color = HudGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(rod.rarity.colorHex).copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "${rod.name}  |  Luck ${rod.luckMultiplier}x  |  Usap layar untuk kamera 360",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkLight,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Button(
                    onClick = onActionTap,
                    colors = ButtonDefaults.buttonColors(containerColor = OceanCyan, contentColor = OceanDeep),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .widthIn(min = 210.dp)
                        .testTag("cast_button")
                ) {
                    Icon(Icons.Default.Phishing, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("LEMPAR KAIL", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }

            FishingPhase.CASTING, FishingPhase.WAITING -> {
                OutlinedButton(
                    onClick = onActionTap,
                    border = BorderStroke(1.dp, OceanCyan),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = HudGlassStrong,
                        contentColor = InkLight
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("cancel_cast_button")
                ) {
                    Text(
                        text = if (state.fishingPhase == FishingPhase.CASTING) "Melempar Kail..." else "Menunggu Gigitan (Ketuk untuk Batal)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            FishingPhase.BITING -> {
                Button(
                    onClick = onActionTap,
                    colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = OceanDeep),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .height(60.dp)
                        .widthIn(min = 230.dp)
                        .testTag("bite_strike_button")
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("TARIK SEKARANG!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }

            FishingPhase.REELING -> {
                Surface(
                    color = HudGlassStrong,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, Color(state.targetFishRarity.colorHex)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Ketegangan Senar",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkLight
                            )
                            Text(
                                text = "Progres ${(state.reelProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldCatch
                            )
                        }

                        // Tension bar with safe zone markers
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF1E293B))
                                .border(1.dp, HudBorder, RoundedCornerShape(9.dp))
                        ) {
                            // Safe zone indicator (22%..82%)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.60f)
                                    .height(18.dp)
                                    .align(Alignment.Center)
                                    .background(EmeraldCatch.copy(alpha = 0.28f))
                            )
                            // Current tension bar
                            val barColor = when {
                                state.reelTension > 0.84f || state.reelTension < 0.20f -> CoralAlert
                                else -> OceanCyan
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(state.reelTension.coerceIn(0.02f, 1f))
                                    .height(18.dp)
                                    .background(barColor)
                            )
                        }

                        LinearProgressIndicator(
                            progress = { state.reelProgress },
                            color = EmeraldCatch,
                            trackColor = Color(0xFF1E293B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        // Touch-hold pad
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        if (state.isHoldingReel) listOf(AmberGold, OceanCyan)
                                        else listOf(OceanCyan.copy(alpha = 0.85f), Color(0xFF0284C7))
                                    )
                                )
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        onHoldChange(true)
                                        waitForUpOrCancellation()
                                        onHoldChange(false)
                                    }
                                }
                                .testTag("reel_hold_pad")
                        ) {
                            Text(
                                text = if (state.isHoldingReel) "MENARIK SENAR..." else "TAHAN UNTUK MENARIK",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OceanDeep
                            )
                        }
                    }
                }
            }

            FishingPhase.CAUGHT -> Unit
        }
    }
}

@Composable
private fun CatchShowcaseOverlay(
    caught: CaughtFish,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val species = GameCatalog.findSpecies(caught.speciesId)
    val rarity = FishRarity.fromId(caught.rarityId)
    val mutation = FishMutation.fromId(caught.mutationId)
    val rarityColor = Color(rarity.colorHex)

    Card(
        colors = CardDefaults.cardColors(containerColor = HudGlassStrong),
        border = BorderStroke(2.dp, rarityColor),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.widthIn(max = 360.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "TANGKAPAN BARU",
                style = MaterialTheme.typography.labelMedium,
                color = rarityColor
            )
            if (species != null) {
                Fish3DPreviewCanvas(
                    species = species,
                    mutation = mutation,
                    isSilhouette = false,
                    interactive = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                )
            }
            Text(
                text = caught.name,
                style = MaterialTheme.typography.headlineSmall,
                color = InkLight
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RarityBadge(rarity.label, rarityColor)
                if (mutation != FishMutation.NORMAL) {
                    RarityBadge(mutation.label, Color(mutation.badgeColorHex))
                }
                RarityBadge("1 dari ${caught.oddsDenominator}", OceanCyan)
            }
            Text(
                text = "Berat: ${caught.weightKg} kg  |  Nilai: ${caught.valueCoins} Koin",
                style = MaterialTheme.typography.bodyMedium,
                color = AmberGold
            )
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = OceanCyan, contentColor = OceanDeep),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("catch_dismiss_button")
            ) {
                Text("Simpan ke Tas", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun GachaResultOverlay(
    outcome: GachaOutcome,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = Color(outcome.rarity.colorHex)
    Card(
        colors = CardDefaults.cardColors(containerColor = HudGlassStrong),
        border = BorderStroke(2.dp, color),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.widthIn(max = 350.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "HASIL GACHA 3D - ${outcome.rarity.label.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
                color = color
            )
            if (outcome.rod != null) {
                Text(
                    text = outcome.rod.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkLight
                )
                Text(
                    text = if (outcome.isDuplicate) {
                        "Joran sudah dimiliki. Kompensasi +${outcome.compensationCoins} Koin."
                    } else {
                        "Luck ${outcome.rod.luckMultiplier}x  |  Otomatis dipasang!"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberGold
                )
            } else {
                Text(
                    text = "+${outcome.bonusCoins} Koin Harta Karun",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AmberGold
                )
            }
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = OceanDeep),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("gacha_dismiss_button")
            ) {
                Text("Tutup", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun BottomQuickToolbar(
    bagCount: Int,
    activeModal: ActiveModal,
    onSelectModal: (ActiveModal) -> Unit
) {
    Surface(
        color = HudGlassStrong,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, HudBorder),
        modifier = Modifier.widthIn(max = 540.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarItem(
                icon = Icons.Default.Backpack,
                label = if (bagCount > 0) "Tas ($bagCount)" else "Tas",
                selected = activeModal == ActiveModal.BAG,
                tag = "toolbar_bag",
                onClick = { onSelectModal(ActiveModal.BAG) }
            )
            ToolbarItem(
                icon = Icons.Default.MenuBook,
                label = "Fishdex",
                selected = activeModal == ActiveModal.FISHDEX,
                tag = "toolbar_fishdex",
                onClick = { onSelectModal(ActiveModal.FISHDEX) }
            )
            ToolbarItem(
                icon = Icons.Default.ShoppingBag,
                label = "Toko",
                selected = activeModal == ActiveModal.SHOP,
                tag = "toolbar_shop",
                onClick = { onSelectModal(ActiveModal.SHOP) }
            )
            ToolbarItem(
                icon = Icons.Default.Casino,
                label = "Gacha/Spin",
                selected = activeModal == ActiveModal.GACHA_SPIN,
                tag = "toolbar_gacha",
                onClick = { onSelectModal(ActiveModal.GACHA_SPIN) }
            )
            ToolbarItem(
                icon = Icons.Default.Map,
                label = "Peta",
                selected = activeModal == ActiveModal.MAP_TRAVEL,
                tag = "toolbar_map",
                onClick = { onSelectModal(ActiveModal.MAP_TRAVEL) }
            )
        }
    }
}

@Composable
private fun ToolbarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) OceanCyan.copy(alpha = 0.22f) else Color.Transparent,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) OceanCyan else InkLight,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) OceanCyan else InkMuted
            )
        }
    }
}

@Composable
fun RarityBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private fun weatherIcon(weather: WeatherType): ImageVector = when (weather) {
    WeatherType.CERAH -> Icons.Default.WbSunny
    WeatherType.MENDUNG -> Icons.Default.WbCloudy
    WeatherType.HUJAN -> Icons.Default.WaterDrop
    WeatherType.BADAI -> Icons.Default.Thunderstorm
    WeatherType.MALAM_BERBINTANG -> Icons.Default.NightsStay
}
