package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.GameCatalog
import com.example.data.GoogleSignInButton
import com.example.engine.Fish3DPreviewCanvas
import com.example.model.FishMutation
import com.example.model.FishSpecies
import com.example.model.FishingLocation
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldCatch
import com.example.ui.theme.HudBorder
import com.example.ui.theme.InkLight
import com.example.ui.theme.InkMuted
import com.example.ui.theme.OceanCyan
import com.example.ui.theme.OceanDeep
import com.example.ui.theme.OceanSurfaceVariant
import com.example.viewmodel.GameUiState
import com.example.viewmodel.GameViewModel

@Composable
fun FishdexModal(
    state: GameUiState,
    viewModel: GameViewModel
) {
    var selectedLocIdx by remember { mutableIntStateOf(FishingLocation.entries.indexOf(state.location)) }
    val selectedLoc = FishingLocation.entries[selectedLocIdx]
    val speciesInLoc = remember(selectedLoc) { GameCatalog.speciesByLocation(selectedLoc) }
    var inspectedSpecies by remember { mutableStateOf<FishSpecies?>(null) }
    var inspectedMutation by remember { mutableStateOf(FishMutation.NORMAL) }

    ModalFrame(title = "Fishdex Nusantara", onClose = { viewModel.closeModal() }) {
        ScrollableTabRow(
            selectedTabIndex = selectedLocIdx,
            containerColor = OceanSurfaceVariant,
            contentColor = OceanCyan,
            edgePadding = 4.dp
        ) {
            FishingLocation.entries.forEachIndexed { idx, loc ->
                Tab(
                    selected = idx == selectedLocIdx,
                    onClick = {
                        selectedLocIdx = idx
                        inspectedSpecies = null
                    },
                    text = { Text(loc.title, maxLines = 1) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        val inspect = inspectedSpecies
        if (inspect != null) {
            val dexRecord = state.save.fishdex[inspect.id]
            val unlockedMuts = dexRecord?.unlockedMutations ?: emptyList()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Fish3DPreviewCanvas(
                    species = inspect,
                    mutation = inspectedMutation,
                    isSilhouette = false,
                    interactive = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                )
                Text(inspect.name, style = MaterialTheme.typography.headlineSmall, color = InkLight)
                Text(inspect.description, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RarityBadge(inspect.rarity.label, Color(inspect.rarity.colorHex))
                    RarityBadge("1 dari ${inspect.oddsDenominator}", OceanCyan)
                    if (dexRecord != null) {
                        RarityBadge("Rekor: ${dexRecord.bestWeightKg} kg", AmberGold)
                    }
                }
                Text("Pratinjau Shader Mutasi:", style = MaterialTheme.typography.labelMedium, color = InkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FishMutation.entries.forEach { mut ->
                        val unlocked = mut == FishMutation.NORMAL || mut.id in unlockedMuts
                        FilterChip(
                            selected = inspectedMutation == mut,
                            onClick = { if (unlocked) inspectedMutation = mut },
                            enabled = unlocked,
                            label = { Text(mut.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedButton(
                    onClick = { inspectedSpecies = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Kembali ke Daftar")
                }
            }
        } else {
            val unlockedCount = speciesInLoc.count { it.id in state.save.fishdex }
            Text(
                text = "Terkumpul: $unlockedCount / ${speciesInLoc.size} Spesies",
                style = MaterialTheme.typography.labelMedium,
                color = OceanCyan
            )
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 390.dp)
            ) {
                items(speciesInLoc, key = { it.id }) { sp ->
                    val record = state.save.fishdex[sp.id]
                    val caught = record != null
                    val rarityColor = Color(sp.rarity.colorHex)
                    Surface(
                        color = OceanSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (caught) rarityColor.copy(alpha = 0.65f) else Color(0xFF334155)
                        ),
                        modifier = Modifier.clickable(enabled = caught) {
                            inspectedSpecies = sp
                            inspectedMutation = FishMutation.NORMAL
                        }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Fish3DPreviewCanvas(
                                species = sp,
                                mutation = FishMutation.NORMAL,
                                isSilhouette = !caught,
                                interactive = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(78.dp)
                            )
                            Text(
                                text = if (caught) sp.name else "???",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (caught) InkLight else InkMuted,
                                maxLines = 1
                            )
                            RarityBadge("1 dari ${sp.oddsDenominator}", if (caught) rarityColor else InkMuted)
                            if (record != null) {
                                Text(
                                    text = "Mutasi: ${record.unlockedMutations.size}/5",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldCatch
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
fun GachaAndSpinModal(
    state: GameUiState,
    viewModel: GameViewModel
) {
    var tab by remember { mutableIntStateOf(0) }
    val wheelRotation = remember { Animatable(0f) }

    LaunchedEffect(state.isSpinningWheel, state.spinWinningIndex) {
        if (state.isSpinningWheel && state.spinWinningIndex != null) {
            val segCount = GameCatalog.spinSegments.size
            val segAngle = 360f / segCount
            val targetAngle = 360f * 5f - (state.spinWinningIndex * segAngle + segAngle * 0.5f)
            wheelRotation.snapTo(wheelRotation.value % 360f)
            wheelRotation.animateTo(
                targetValue = wheelRotation.value + targetAngle,
                animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing)
            )
        }
    }

    ModalFrame(title = "Gacha 3D & Roda Putar", onClose = { viewModel.closeModal() }) {
        TabRow(selectedTabIndex = tab, containerColor = OceanSurfaceVariant, contentColor = OceanCyan) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Gacha Joran 3D") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Roda Putar") })
        }
        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tarik peti Gacha 3D dengan transisi kamera dan partikel rarity untuk mendapatkan joran eksklusif Kilat & Abyssal.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkLight
                )
                Surface(
                    color = OceanSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HudBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Peluang Rarity:", style = MaterialTheme.typography.labelMedium, color = OceanCyan)
                        Text("Mythic 2.5% | Legendary 8.5% | Epic 19% | Rare 28% | Uncommon 26% | Common 16%", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                }
                Button(
                    onClick = { viewModel.triggerGachaPull() },
                    enabled = state.save.coins >= 500,
                    colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = OceanDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("gacha_pull_button")
                ) {
                    Text("Tarik Gacha 3D (500 Koin)", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Token Spin: ${state.save.spinTokens}  |  Biaya Alternatif: 350 Koin",
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberGold
                )

                // Vector Spin Wheel Canvas
                Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.size(210.dp)) {
                    val segments = GameCatalog.spinSegments
                    Canvas(modifier = Modifier.size(200.dp).align(Alignment.Center)) {
                        val sweep = 360f / segments.size
                        rotate(wheelRotation.value) {
                            segments.forEachIndexed { idx, seg ->
                                drawArc(
                                    color = Color(seg.colorHex),
                                    startAngle = idx * sweep - 90f,
                                    sweepAngle = sweep,
                                    useCenter = true,
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, size.height)
                                )
                            }
                        }
                        drawCircle(color = Color(0xFF0F172A), radius = 22f)
                    }
                    // Top Pointer Triangle
                    Canvas(modifier = Modifier.size(24.dp)) {
                        val p = Path().apply {
                            moveTo(size.width * 0.5f, size.height)
                            lineTo(0f, 0f)
                            lineTo(size.width, 0f)
                            close()
                        }
                        drawPath(p, color = AmberGold)
                    }
                }

                // Legend
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameCatalog.spinSegments.take(3).forEach { seg ->
                        RarityBadge(seg.label, Color(seg.colorHex))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameCatalog.spinSegments.drop(3).forEach { seg ->
                        RarityBadge(seg.label, Color(seg.colorHex))
                    }
                }

                state.spinRewardMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.titleSmall, color = EmeraldCatch)
                }

                Button(
                    onClick = { viewModel.spinWheel() },
                    enabled = !state.isSpinningWheel && (state.save.spinTokens > 0 || state.save.coins >= 350),
                    colors = ButtonDefaults.buttonColors(containerColor = OceanCyan, contentColor = OceanDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("spin_wheel_button")
                ) {
                    Text(
                        text = if (state.save.spinTokens > 0) "Putar Roda (1 Token)" else "Putar Roda (350 Koin)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun MultiplayerAccountModal(
    state: GameUiState,
    viewModel: GameViewModel,
    onSignOutRequested: () -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    var roomNameInput by remember { mutableStateOf("Dermaga Nusantara") }
    var joinCodeInput by remember { mutableStateOf("") }
    var isPublicRoom by remember { mutableStateOf(true) }

    ModalFrame(title = "Multiplayer 5 Pemain & Cloud", onClose = { viewModel.closeModal() }) {
        if (!state.isOnlineSignedIn) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    color = OceanSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HudBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mode Offline Aktif", style = MaterialTheme.typography.titleMedium, color = OceanCyan)
                        Text(
                            "Semua tangkapan, joran, koin, dan Fishdex tersimpan otomatis secara lokal. Masuk dengan Google untuk membuka Room Multiplayer hingga 5 pemain, leaderboard, chat, pengumuman server, dan sinkronisasi cloud.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
                GoogleSignInButton(
                    label = "Masuk dengan Google (Mode Online)",
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("google_sign_in_button")
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Surface(
                        color = OceanSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, EmeraldCatch.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(state.save.displayName, style = MaterialTheme.typography.titleSmall, color = InkLight)
                                Text("Cloud Auto-Save Aktif", style = MaterialTheme.typography.labelSmall, color = EmeraldCatch)
                            }
                            OutlinedButton(
                                onClick = onSignOutRequested,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Keluar")
                            }
                        }
                    }
                }

                if (state.currentRoom != null) {
                    item {
                        val room = state.currentRoom
                        Surface(
                            color = OceanSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.5.dp, OceanCyan)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Room Aktif: ${room.roomName}", style = MaterialTheme.typography.titleSmall, color = InkLight)
                                Text("Kode Room: ${room.roomCode}  |  Pemain: ${room.memberCount}/5 (${room.visibility})", style = MaterialTheme.typography.labelMedium, color = AmberGold)
                                Button(
                                    onClick = { viewModel.leaveMultiplayerRoom() },
                                    colors = ButtonDefaults.buttonColors(containerColor = CoralAlert, contentColor = InkLight),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Keluar dari Room")
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Surface(
                            color = OceanSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HudBorder)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Buat Room Baru (Maks. 5 Pemain)", style = MaterialTheme.typography.titleSmall, color = InkLight)
                                OutlinedTextField(
                                    value = roomNameInput,
                                    onValueChange = { roomNameInput = it },
                                    label = { Text("Nama Room") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isPublicRoom) "Room Publik (Terbuka)" else "Room Privat (Pakai Kode)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                    Switch(checked = isPublicRoom, onCheckedChange = { isPublicRoom = it })
                                }
                                Button(
                                    onClick = { viewModel.createMultiplayerRoom(roomNameInput, isPublicRoom) },
                                    colors = ButtonDefaults.buttonColors(containerColor = OceanCyan, contentColor = OceanDeep),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("create_room_button")
                                ) {
                                    Text("Buat Room")
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            color = OceanSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HudBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = joinCodeInput,
                                    onValueChange = { joinCodeInput = it.uppercase() },
                                    label = { Text("Kode Room") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { viewModel.joinMultiplayerRoom(joinCodeInput) },
                                    enabled = joinCodeInput.isNotBlank(),
                                    modifier = Modifier.height(48.dp).testTag("join_code_button")
                                ) {
                                    Text("Gabung")
                                }
                            }
                        }
                    }

                    if (state.publicRooms.isNotEmpty()) {
                        item {
                            Text("Daftar Room Publik:", style = MaterialTheme.typography.labelMedium, color = OceanCyan)
                        }
                        items(state.publicRooms, key = { it.roomId }) { room ->
                            Surface(
                                color = OceanSurfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HudBorder)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(room.roomName, style = MaterialTheme.typography.titleSmall, color = InkLight)
                                        Text(
                                            "Kode ${room.roomCode}  |  ${room.memberCount}/${room.maxPlayers} Pemain",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkMuted
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.joinMultiplayerRoom(room.roomCode) },
                                        enabled = room.memberCount < room.maxPlayers,
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (room.memberCount >= room.maxPlayers) "Penuh" else "Masuk")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
