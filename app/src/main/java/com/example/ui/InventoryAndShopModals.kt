package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.GameCatalog
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishingLocation
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldCatch
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudGlassStrong
import com.example.ui.theme.InkLight
import com.example.ui.theme.InkMuted
import com.example.ui.theme.OceanCyan
import com.example.ui.theme.OceanDeep
import com.example.ui.theme.OceanSurfaceVariant
import com.example.viewmodel.GameUiState
import com.example.viewmodel.GameViewModel

@Composable
fun ModalFrame(
    title: String,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = HudGlassStrong,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, HudBorder),
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = 620.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkLight
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = InkMuted
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
fun BagAndRodsModal(
    state: GameUiState,
    viewModel: GameViewModel
) {
    var tab by remember { mutableIntStateOf(0) }
    val totalValue = remember(state.save.inventory) {
        state.save.inventory.sumOf { it.valueCoins }
    }

    ModalFrame(title = "Tas & Perlengkapan", onClose = { viewModel.closeModal() }) {
        TabRow(
            selectedTabIndex = tab,
            containerColor = OceanSurfaceVariant,
            contentColor = OceanCyan
        ) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = { Text("Tas Ikan (${state.save.inventory.size})") }
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = { Text("Ganti Joran (${state.save.ownedRodIds.size})") }
            )
        }
        Spacer(Modifier.height(10.dp))

        if (tab == 0) {
            if (state.save.inventory.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tas masih kosong. Lempar kail untuk mulai memancing!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 350.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.save.inventory, key = { it.id }) { fish ->
                        val rarity = FishRarity.fromId(fish.rarityId)
                        val mutation = FishMutation.fromId(fish.mutationId)
                        Surface(
                            color = OceanSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(rarity.colorHex).copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = fish.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = InkLight
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        RarityBadge(rarity.label, Color(rarity.colorHex))
                                        if (mutation != FishMutation.NORMAL) {
                                            RarityBadge(mutation.label, Color(mutation.badgeColorHex))
                                        }
                                        RarityBadge("${fish.weightKg} kg", InkMuted)
                                    }
                                }
                                Text(
                                    text = "+${fish.valueCoins}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AmberGold
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.sellAllFish() },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberGold, contentColor = OceanDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sell_all_button")
                ) {
                    Icon(Icons.Default.Sell, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Jual Semua (+$totalValue Koin)", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            val ownedRods = GameCatalog.rodsList.filter { it.id in state.save.ownedRodIds }
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ownedRods, key = { it.id }) { rod ->
                    val equipped = rod.id == state.save.equippedRodId
                    val rarityColor = Color(rod.rarity.colorHex)
                    Surface(
                        color = OceanSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (equipped) EmeraldCatch else rarityColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(rod.name, style = MaterialTheme.typography.titleSmall, color = InkLight)
                                Text(
                                    "Luck ${rod.luckMultiplier}x  |  Stabilitas +${(rod.stabilityBonus * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OceanCyan
                                )
                            }
                            if (equipped) {
                                RarityBadge("Dipasang", EmeraldCatch)
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.buyOrEquipRod(rod.id) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Pasang")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RodShopModal(
    state: GameUiState,
    viewModel: GameViewModel
) {
    val shopRods = remember { GameCatalog.rodsList.filter { !it.gachaExclusive } }
    ModalFrame(title = "Toko Joran", onClose = { viewModel.closeModal() }) {
        Text(
            text = "Koin Anda: ${state.save.coins}",
            style = MaterialTheme.typography.titleSmall,
            color = AmberGold
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(shopRods, key = { it.id }) { rod ->
                val owned = rod.id in state.save.ownedRodIds
                val equipped = rod.id == state.save.equippedRodId
                val rColor = Color(rod.rarity.colorHex)
                Surface(
                    color = OceanSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, rColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(rod.name, style = MaterialTheme.typography.titleSmall, color = InkLight)
                                RarityBadge(rod.rarity.label, rColor)
                            }
                            Text(rod.description, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            Text(
                                "Luck ${rod.luckMultiplier}x  |  Stabilitas +${(rod.stabilityBonus * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = OceanCyan
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.buyOrEquipRod(rod.id) },
                            enabled = !equipped && (owned || state.save.coins >= rod.priceCoins),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (owned) EmeraldCatch else AmberGold,
                                contentColor = OceanDeep
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("shop_rod_${rod.id}")
                        ) {
                            Text(
                                text = when {
                                    equipped -> "Aktif"
                                    owned -> "Pasang"
                                    else -> "${rod.priceCoins}"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MapTravelModal(
    state: GameUiState,
    viewModel: GameViewModel
) {
    ModalFrame(title = "Peta Lokasi Nusantara", onClose = { viewModel.closeModal() }) {
        Text(
            text = "Cuaca saat ini: ${state.weatherForecast.currentWeather.displayName} (Bonus Luck ${state.weatherForecast.currentWeather.luckMultiplier}x)",
            style = MaterialTheme.typography.bodySmall,
            color = OceanCyan
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(FishingLocation.entries, key = { it.id }) { loc ->
                val isCurrent = loc == state.location
                val speciesCount = GameCatalog.speciesByLocation(loc).size
                val unlockedCount = GameCatalog.speciesByLocation(loc).count { it.id in state.save.fishdex }
                Surface(
                    color = OceanSurfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, if (isCurrent) EmeraldCatch else Color(loc.waterShallowColor))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Place, contentDescription = null, tint = Color(loc.waterShallowColor), modifier = Modifier.size(18.dp))
                                Text(loc.title, style = MaterialTheme.typography.titleMedium, color = InkLight)
                            }
                            Text(loc.subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            Text(
                                "Fishdex: $unlockedCount / $speciesCount Spesies",
                                style = MaterialTheme.typography.labelMedium,
                                color = OceanCyan
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.travelToLocation(loc) },
                            enabled = !isCurrent,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isCurrent) EmeraldCatch else OceanCyan,
                                contentColor = OceanDeep
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("travel_${loc.id}")
                        ) {
                            Text(if (isCurrent) "Di Sini" else "Berangkat")
                        }
                    }
                }
            }
        }
    }
}
