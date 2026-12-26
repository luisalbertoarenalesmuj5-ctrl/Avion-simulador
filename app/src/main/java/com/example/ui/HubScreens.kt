package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.signOut
import com.example.data.AircraftSpec
import com.example.data.AirportSpec
import com.example.data.AssetCategoryFilter
import com.example.data.AviationCatalog
import com.example.data.FlightLogEntry
import com.example.data.GameMode
import com.example.data.ModelSourcesCatalog
import com.example.data.PilotProfile
import com.example.data.TimeOfDay
import com.example.data.WeatherPreset
import com.example.graphics.LoadedModelResult
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.CautionAmber
import com.example.ui.theme.CockpitOutline
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.CockpitPanelElevated
import com.example.ui.theme.CockpitSlate
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.SkyVoid
import com.example.ui.theme.StallCrimson

@Composable
fun HubScaffold(
    viewModel: MainViewModel,
    onSignedOut: () -> Unit
) {
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val logsState by viewModel.flightLogsState.collectAsStateWithLifecycle()
    val selectedAircraftId by viewModel.selectedAircraftId.collectAsStateWithLifecycle()
    val selectedAirportId by viewModel.selectedAirportId.collectAsStateWithLifecycle()
    val selectedMode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val selectedWeather by viewModel.selectedWeather.collectAsStateWithLifecycle()
    val selectedTime by viewModel.selectedTimeOfDay.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val customModel by viewModel.customModel.collectAsStateWithLifecycle()
    val isImportingModel by viewModel.isImportingModel.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val unlockedSet = remember(profile) {
        (profile?.unlockedAircraftIds ?: listOf("c172_skyhawk", "at76_regional", "b738_commercial")).toSet()
    }
    val selectedAircraft = AviationCatalog.aircraftById(selectedAircraftId)
    val selectedAirport = AviationCatalog.airportById(selectedAirportId)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(SkyVoid)) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = SkyVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = CockpitSlate,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        HubTab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { viewModel.selectTab(t) },
                                icon = { Icon(tabIcon(t), contentDescription = t.labelEs) },
                                label = {
                                    Text(
                                        t.labelEs,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SkyVoid,
                                    selectedTextColor = AvionicsCyan,
                                    indicatorColor = AvionicsCyan,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("tab_${t.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CockpitSlate,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HubTab.entries.forEach { t ->
                            NavigationRailItem(
                                selected = tab == t,
                                onClick = { viewModel.selectTab(t) },
                                icon = { Icon(tabIcon(t), contentDescription = t.labelEs) },
                                label = {
                                    Text(
                                        t.labelEs,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("rail_${t.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                    ) {
                        if (banner != null) {
                            Surface(
                                color = CockpitPanelElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .border(1.dp, AvionicsCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .clickable { viewModel.clearBanner() }
                            ) {
                                Text(
                                    text = banner ?: "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AvionicsCyan,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        when (tab) {
                            HubTab.HANGAR -> HangarTab(
                                profile = profile,
                                selectedAircraft = selectedAircraft,
                                selectedAirport = selectedAirport,
                                selectedMode = selectedMode,
                                selectedWeather = selectedWeather,
                                selectedTime = selectedTime,
                                unlockedIds = unlockedSet,
                                customModel = customModel,
                                onClearCustomModel = viewModel::clearCustomModel,
                                onSelectAircraft = viewModel::selectAircraft,
                                onSelectWeather = viewModel::selectWeather,
                                onSelectTime = viewModel::selectTimeOfDay,
                                onFlyClick = { viewModel.launchFlight() }
                            )
                            HubTab.AIRPORTS -> AirportsTab(
                                selectedAirportId = selectedAirportId,
                                onSelectAirport = viewModel::selectAirport,
                                onFlyHere = {
                                    viewModel.selectAirport(it)
                                    viewModel.launchFlight()
                                }
                            )
                            HubTab.MODES -> ModesTab(
                                selectedMode = selectedMode,
                                selectedAircraft = selectedAircraft,
                                selectedAirport = selectedAirport,
                                onLaunchMode = { mode -> viewModel.launchFlight(mode) }
                            )
                            HubTab.MODELS -> ModelsTab(
                                customModel = customModel,
                                isImporting = isImportingModel,
                                onImportModel = viewModel::importCustomModel,
                                onClearCustomModel = viewModel::clearCustomModel,
                                onTestFlight = { viewModel.launchFlight() }
                            )
                            HubTab.LOGBOOK -> LogbookTab(
                                profileState = profileState,
                                logsState = logsState,
                                onDeleteLog = viewModel::deleteFlightLog,
                                onSignedOut = onSignedOut
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: HubTab): ImageVector = when (tab) {
    HubTab.HANGAR -> Icons.Rounded.AirplanemodeActive
    HubTab.AIRPORTS -> Icons.Rounded.Public
    HubTab.MODES -> Icons.Rounded.Flag
    HubTab.MODELS -> Icons.Rounded.ViewInAr
    HubTab.LOGBOOK -> Icons.Rounded.History
}

@Composable
private fun HangarTab(
    profile: PilotProfile?,
    selectedAircraft: AircraftSpec,
    selectedAirport: AirportSpec,
    selectedMode: GameMode,
    selectedWeather: WeatherPreset,
    selectedTime: TimeOfDay,
    unlockedIds: Set<String>,
    customModel: LoadedModelResult?,
    onClearCustomModel: () -> Unit,
    onSelectAircraft: (String) -> Unit,
    onSelectWeather: (WeatherPreset) -> Unit,
    onSelectTime: (TimeOfDay) -> Unit,
    onFlyClick: () -> Unit
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hangar_hero_1798242866909)
    } else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 8.5f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, CockpitOutline, RoundedCornerShape(20.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_hangar_hero_1798242866909,
                    contentDescription = "Aeropuerto internacional al amanecer",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.55f to SkyVoid.copy(alpha = 0.48f),
                                1f to SkyVoid.copy(alpha = 0.92f)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = profile?.rankLabel()?.uppercase() ?: "CADETE DE VUELO",
                        style = MaterialTheme.typography.labelMedium,
                        color = AvionicsCyan
                    )
                    Text(
                        text = "AVIÓN SIMULATOR 3D",
                        style = MaterialTheme.typography.displayMedium,
                        color = Color.White
                    )
                    Text(
                        text = "${selectedAirport.icao} · ${selectedAirport.city}  •  ${selectedMode.titleEs}  •  ${profile?.xp ?: 0} XP",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Active imported 3D model indicator (when user imports .OBJ / .GLB)
        if (customModel != null) {
            item {
                Surface(
                    color = CockpitPanelElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SafeEmerald.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = SafeEmerald, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MODELO 3D ACTIVO: ${customModel.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = SafeEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${customModel.formatLabel} · ${customModel.triangleCount} triángulos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onClearCustomModel,
                            modifier = Modifier.testTag("hangar_clear_custom_model")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Restaurar avión integrado", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Fleet horizontal selector
        item {
            Text(
                text = "FLOTA DISPONIBLE (${AviationCatalog.aircraft.size} AERONAVES)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(AviationCatalog.aircraft, key = { it.id }) { plane ->
                    val unlocked = unlockedIds.contains(plane.id) || (profile?.xp ?: 0L) >= plane.requiredXp
                    val isSelected = plane.id == selectedAircraft.id
                    AircraftCard(
                        spec = plane,
                        isSelected = isSelected,
                        isUnlocked = unlocked,
                        onClick = {
                            if (unlocked) onSelectAircraft(plane.id)
                        }
                    )
                }
            }
        }

        // Selected Aircraft Specs Detail Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CockpitOutline, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedAircraft.name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            Text(
                                "${selectedAircraft.category.labelEs} · ${selectedAircraft.capacityLabel} · ${selectedAircraft.rangeNm} NM",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AvionicsCyan
                            )
                        }
                        Surface(
                            color = CockpitPanelElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                selectedAircraft.callsign,
                                style = MaterialTheme.typography.labelMedium,
                                color = CautionAmber,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Text(
                        selectedAircraft.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SpecBar("VEL", selectedAircraft.statSpeed, AvionicsCyan, Modifier.weight(1f))
                        SpecBar("ALC", selectedAircraft.statRange, SafeEmerald, Modifier.weight(1f))
                        SpecBar("CAR", selectedAircraft.statPayload, CautionAmber, Modifier.weight(1f))
                        SpecBar("MAN", selectedAircraft.statHandling, Color(0xFFB388FF), Modifier.weight(1f))
                    }
                }
            }
        }

        // Dynamic Weather & Day/Night selector
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CockpitOutline, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("CLIMA DINÁMICO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WeatherPreset.entries) { wp ->
                            val icon = when (wp) {
                                WeatherPreset.CLEAR -> Icons.Rounded.WbSunny
                                WeatherPreset.OVERCAST -> Icons.Rounded.Cloud
                                WeatherPreset.RAIN -> Icons.Rounded.Thunderstorm
                                WeatherPreset.STORM -> Icons.Rounded.Thunderstorm
                            }
                            FilterChip(
                                selected = wp == selectedWeather,
                                onClick = { onSelectWeather(wp) },
                                label = { Text(wp.labelEs) },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AvionicsCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = AvionicsCyan,
                                    selectedLeadingIconColor = AvionicsCyan
                                )
                            )
                        }
                    }

                    Text("HORARIO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeOfDay.entries.forEach { tod ->
                            val icon = when (tod) {
                                TimeOfDay.DAY -> Icons.Rounded.WbSunny
                                TimeOfDay.SUNSET -> Icons.Rounded.WbTwilight
                                TimeOfDay.NIGHT -> Icons.Rounded.NightsStay
                            }
                            FilterChip(
                                selected = tod == selectedTime,
                                onClick = { onSelectTime(tod) },
                                label = { Text(tod.labelEs) },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CautionAmber.copy(alpha = 0.22f),
                                    selectedLabelColor = CautionAmber,
                                    selectedLeadingIconColor = CautionAmber
                                )
                            )
                        }
                    }
                }
            }
        }

        // Launch Takeoff CTA
        item {
            Button(
                onClick = onFlyClick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SafeEmerald,
                    contentColor = SkyVoid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("launch_flight_button")
            ) {
                Icon(Icons.Rounded.FlightTakeoff, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "${stringResource(R.string.action_fly)} — ${selectedAirport.icao}",
                    style = MaterialTheme.typography.headlineMedium
                )
            }
        }
    }
}

@Composable
private fun AircraftCard(
    spec: AircraftSpec,
    isSelected: Boolean,
    isUnlocked: Boolean,
    onClick: () -> Unit
) {
    val borderCol = when {
        isSelected -> AvionicsCyan
        isUnlocked -> CockpitOutline
        else -> CockpitOutline.copy(alpha = 0.45f)
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) CockpitPanelElevated else CockpitPanel
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(164.dp)
            .border(if (isSelected) 2.dp else 1.dp, borderCol, RoundedCornerShape(16.dp))
            .clickable(enabled = isUnlocked, onClick = onClick)
            .testTag("aircraft_card_${spec.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(SkyVoid.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                AircraftSilhouette(spec = spec, modifier = Modifier.fillMaxSize().padding(6.dp))
                if (!isUnlocked) {
                    Surface(
                        color = SkyVoid.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Bloqueado", tint = CautionAmber, modifier = Modifier.size(14.dp))
                            Text("${spec.requiredXp} XP", style = MaterialTheme.typography.labelSmall, color = CautionAmber)
                        }
                    }
                }
            }
            Text(spec.category.labelEs.uppercase(), style = MaterialTheme.typography.labelSmall, color = AvionicsCyan)
            Text(
                spec.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (isUnlocked) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${spec.cruiseSpeedKts.toInt()} KT · ${spec.rangeNm} NM",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SpecBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            color = color,
            trackColor = SkyVoid,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}

@Composable
private fun AirportsTab(
    selectedAirportId: String,
    onSelectAirport: (String) -> Unit,
    onFlyHere: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("AEROPUERTOS INTERNACIONALES", style = MaterialTheme.typography.headlineLarge, color = Color.White)
            Text(
                "Elige tu pista de salida y aproximación entre 5 escenarios 3D únicos.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(AviationCatalog.airports, key = { it.id }) { ap ->
            val isSelected = ap.id == selectedAirportId
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) CockpitPanelElevated else CockpitPanel
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(if (isSelected) 2.dp else 1.dp, if (isSelected) AvionicsCyan else CockpitOutline, RoundedCornerShape(16.dp))
                    .clickable { onSelectAirport(ap.id) }
                    .testTag("airport_card_${ap.id}")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(ap.icao, style = MaterialTheme.typography.headlineMedium, color = AvionicsCyan)
                                if (isSelected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Seleccionado", tint = SafeEmerald, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text("${ap.name} · ${ap.country}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        Surface(
                            color = SkyVoid,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                ap.difficultyLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ap.difficultyLabel == "Experto") StallCrimson else CautionAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(ap.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${ap.runwayLabel} · ${ap.runwayLengthM.toInt()} m · Elev ${ap.elevationFt.toInt()} ft",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onFlyHere(ap.id) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald, contentColor = SkyVoid)
                        ) {
                            Text("Volar", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModesTab(
    selectedMode: GameMode,
    selectedAircraft: AircraftSpec,
    selectedAirport: AirportSpec,
    onLaunchMode: (GameMode) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("MODOS DE JUEGO", style = MaterialTheme.typography.headlineLarge, color = Color.White)
            Text(
                "Aeronave activa: ${selectedAircraft.name} en ${selectedAirport.icao}.",
                style = MaterialTheme.typography.bodyMedium,
                color = AvionicsCyan
            )
        }
        items(GameMode.entries, key = { it.name }) { mode ->
            val isSelected = mode == selectedMode
            Card(
                colors = CardDefaults.cardColors(containerColor = if (isSelected) CockpitPanelElevated else CockpitPanel),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(if (isSelected) 2.dp else 1.dp, if (isSelected) SafeEmerald else CockpitOutline, RoundedCornerShape(16.dp))
                    .testTag("mode_card_${mode.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(mode.titleEs, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Text(mode.descriptionEs, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+${mode.baseXpReward} XP base", style = MaterialTheme.typography.labelMedium, color = CautionAmber)
                    }
                    Button(
                        onClick = { onLaunchMode(mode) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AvionicsCyan, contentColor = SkyVoid)
                    ) {
                        Text("Jugar", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelsTab(
    customModel: LoadedModelResult?,
    isImporting: Boolean,
    onImportModel: (android.content.Context, Uri, String) -> Unit,
    onClearCustomModel: () -> Unit,
    onTestFlight: () -> Unit
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf(AssetCategoryFilter.ALL) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            var resolvedName = "modelo_personalizado.glb"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val value = cursor.getString(idx)
                        if (!value.isNullOrBlank()) resolvedName = value
                    }
                }
            }
            onImportModel(context, uri, resolvedName)
        }
    }

    val filteredResources = remember(selectedFilter) {
        if (selectedFilter == AssetCategoryFilter.ALL) {
            ModelSourcesCatalog.resources
        } else {
            ModelSourcesCatalog.resources.filter { it.category == selectedFilter }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("MODELOS 3D E IMPORTADOR", style = MaterialTheme.typography.headlineLarge, color = Color.White)
            Text(
                "Importa archivos .OBJ o .GLB reales directamente al simulador o explora catálogos gratuitos verificados.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Import & Active Custom 3D Model Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitPanelElevated),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (customModel != null) 1.5.dp else 1.dp,
                        color = if (customModel != null) SafeEmerald else CockpitOutline,
                        shape = RoundedCornerShape(18.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = AvionicsCyan, modifier = Modifier.size(26.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = customModel?.displayName ?: "Malla 3D integrada activa",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (customModel != null) {
                                    "${customModel.formatLabel} · ${customModel.triangleCount} triángulos · ${customModel.vertexCount} vértices"
                                } else {
                                    "Soporta Wavefront .OBJ y glTF binario .GLB (auto-escalado para móvil)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (customModel != null) SafeEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            enabled = !isImporting,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AvionicsCyan, contentColor = SkyVoid),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_3d_model_button")
                        ) {
                            if (isImporting) {
                                CircularProgressIndicator(color = SkyVoid, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Importar .OBJ / .GLB", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (customModel != null) {
                            OutlinedButton(
                                onClick = onClearCustomModel,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("clear_3d_model_button")
                            ) {
                                Text("Revertir")
                            }
                        }
                    }

                    if (customModel != null) {
                        Button(
                            onClick = onTestFlight,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald, contentColor = SkyVoid),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("test_flight_custom_model_button")
                        ) {
                            Icon(Icons.Rounded.FlightTakeoff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Probar vuelo con este modelo 3D")
                        }
                    }
                }
            }
        }

        // Category filter chips
        item {
            Text(
                text = "BIBLIOTECAS GRATUITAS VERIFICADAS",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AssetCategoryFilter.entries) { filter ->
                    FilterChip(
                        selected = filter == selectedFilter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.labelEs) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AvionicsCyan.copy(alpha = 0.22f),
                            selectedLabelColor = AvionicsCyan
                        ),
                        modifier = Modifier.testTag("model_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Verified Catalog Cards
        items(filteredResources, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CockpitOutline, RoundedCornerShape(16.dp))
                    .testTag("asset_source_${item.id}")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.source.uppercase(), style = MaterialTheme.typography.labelSmall, color = AvionicsCyan)
                            Text(item.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        Surface(
                            color = SkyVoid,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = item.formats,
                                style = MaterialTheme.typography.labelSmall,
                                color = CautionAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = SafeEmerald.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = item.license,
                                style = MaterialTheme.typography.labelSmall,
                                color = SafeEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.url))
                                runCatching { context.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("open_source_${item.id}")
                        ) {
                            Text("Abrir")
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Abrir ${item.source}", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogbookTab(
    profileState: UiState<PilotProfile?>,
    logsState: UiState<List<FlightLogEntry>>,
    onDeleteLog: (String) -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profile = (profileState as? UiState.Success)?.data
    val logs = (logsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("BITÁCORA EN LA NUBE", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                    Text(
                        profile?.displayName ?: "Sincronizando perfil…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AvionicsCyan
                    )
                }
                OutlinedButton(
                    onClick = {
                        signOut(credentialManager, scope, onSignOutComplete = onSignedOut)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Salir")
                }
            }
        }

        // Career Stats Grid
        item {
            val hours = (profile?.totalFlightMinutes ?: 0L) / 60f
            val bestFpm = profile?.bestLandingFpm?.let { if (it >= 9999L) "—" else "$it fpm" } ?: "—"
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    CareerStatBox("HORAS", String.format("%.1f h", hours), AvionicsCyan, Modifier.weight(1f))
                    CareerStatBox("ATERRIZAJES", "${profile?.totalLandings ?: 0}", SafeEmerald, Modifier.weight(1f))
                    CareerStatBox("MEJOR TOQUE", bestFpm, CautionAmber, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    CareerStatBox("XP TOTAL", "${profile?.xp ?: 0}", AvionicsCyan, Modifier.weight(1f))
                    CareerStatBox("MISIONES", "${profile?.missionsCompleted ?: 0}", SafeEmerald, Modifier.weight(1f))
                    CareerStatBox("DISTANCIA", "${profile?.distanceNm ?: 0} NM", CautionAmber, Modifier.weight(1f))
                }
            }
        }

        item {
            Text("HISTORIAL DE VUELOS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        when (logsState) {
            is UiState.Loading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AvionicsCyan)
                }
            }
            is UiState.Error -> item {
                Text(logsState.message, color = StallCrimson, style = MaterialTheme.typography.bodyMedium)
            }
            is UiState.Success -> {
                if (logs.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Aún no tienes vuelos registrados. ¡Despega en tu primera misión para llenar tu bitácora!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(logs, key = { it.id }) { log ->
                        val plane = AviationCatalog.aircraftById(log.aircraftId)
                        val ap = AviationCatalog.airportById(log.airportId)
                        val mode = GameMode.fromWire(log.mode)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, CockpitOutline, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${plane.name} · ${ap.icao}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(
                                        "${mode.shortEs} · ${log.durationSec}s · ${log.maxAltitudeFt} ft · ${log.distanceNm} NM",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(log.grade, style = MaterialTheme.typography.labelMedium, color = SafeEmerald)
                                        if (log.landingFpm > 0) {
                                            Text("${log.landingFpm} fpm", style = MaterialTheme.typography.labelMedium, color = CautionAmber)
                                        }
                                        Text("${log.score} pts", style = MaterialTheme.typography.labelMedium, color = AvionicsCyan)
                                    }
                                }
                                IconButton(onClick = { onDeleteLog(log.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Eliminar registro",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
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
private fun CareerStatBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(CockpitPanel, RoundedCornerShape(14.dp))
            .border(1.dp, CockpitOutline, RoundedCornerShape(14.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
