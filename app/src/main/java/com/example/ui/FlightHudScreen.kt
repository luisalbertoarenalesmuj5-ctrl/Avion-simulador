package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FlightLand
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.FlightAudioEngine
import com.example.data.CameraMode
import com.example.data.FlightControls
import com.example.data.FlightSummary
import com.example.data.FlightTelemetry
import com.example.data.GameMode
import com.example.data.TimeOfDay
import com.example.data.WeatherPreset
import com.example.graphics.FlightGLSurfaceView
import com.example.graphics.FlightRenderer
import com.example.sim.FlightPhysicsEngine
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.CautionAmber
import com.example.ui.theme.CockpitOutline
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.HudGlass
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.SkyVoid
import com.example.ui.theme.StallCrimson

@Composable
fun FlightHudScreen(
    config: FlightSessionConfig,
    onSaveSummary: (FlightSummary, (String?) -> Unit) -> Unit,
    onExitToHub: () -> Unit
) {
    var telemetry by remember { mutableStateOf(FlightTelemetry()) }
    var isPaused by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var cameraMode by remember { mutableStateOf(CameraMode.EXTERIOR) }
    var weather by remember { mutableStateOf(config.weather) }
    var timeOfDay by remember { mutableStateOf(config.timeOfDay) }

    var pitchInput by remember { mutableFloatStateOf(0f) }
    var rollInput by remember { mutableFloatStateOf(0f) }
    var yawInput by remember { mutableFloatStateOf(0f) }
    var throttle by remember { mutableFloatStateOf(if (config.mode.spawnInAir) 0.55f else 0f) }
    var gearDown by remember { mutableStateOf(config.mode != GameMode.MISSIONS) }
    var flapsLevel by remember { mutableIntStateOf(if (config.mode == GameMode.LANDING_TRAINING) 2 else if (config.mode == GameMode.MISSIONS) 0 else 1) }
    var brakes by remember { mutableStateOf(false) }
    var autopilot by remember { mutableStateOf(false) }
    var walkX by remember { mutableFloatStateOf(0f) }
    var walkY by remember { mutableFloatStateOf(0f) }
    var sprinting by remember { mutableStateOf(false) }

    var completedSummary by remember { mutableStateOf<FlightSummary?>(null) }
    var unlockedAircraftBanner by remember { mutableStateOf<String?>(null) }
    var savingState by remember { mutableStateOf(false) }

    val context = LocalContext.current.applicationContext
    val audioEngine = remember(config.sessionId) { FlightAudioEngine() }
    val renderer = remember(config.sessionId) {
        FlightRenderer(
            context = context,
            initialAircraft = config.aircraft,
            initialAirport = config.airport,
            initialMode = config.mode,
            initialWeather = config.weather,
            initialTimeOfDay = config.timeOfDay,
            audioEngine = audioEngine,
            onTelemetryUpdate = { telemetry = it },
            onFlightCompleted = { summary ->
                completedSummary = summary
                savingState = true
                onSaveSummary(summary) { unlocked ->
                    unlockedAircraftBanner = unlocked
                    savingState = false
                }
            }
        )
    }

    DisposableEffect(config.sessionId) {
        audioEngine.start()
        onDispose {
            audioEngine.stop()
        }
    }

    // Sync controls to physics engine
    LaunchedEffect(pitchInput, rollInput, yawInput, throttle, gearDown, flapsLevel, brakes, autopilot) {
        renderer.updateControls(
            FlightControls(
                pitchInput = pitchInput,
                rollInput = rollInput,
                yawInput = yawInput,
                throttle = throttle,
                brakes = brakes,
                gearDown = gearDown,
                flapsLevel = flapsLevel,
                autopilot = autopilot
            )
        )
    }
    LaunchedEffect(walkX, walkY, sprinting) {
        renderer.updateWalkInput(walkX, walkY, sprinting)
    }

    LaunchedEffect(isPaused, completedSummary) {
        renderer.paused = isPaused || completedSummary != null
    }
    LaunchedEffect(cameraMode) {
        renderer.cameraMode = cameraMode
        renderer.orbitYawDeg = 0f
        renderer.orbitPitchDeg = 0f
    }
    LaunchedEffect(weather) { renderer.desiredWeather = weather }
    LaunchedEffect(timeOfDay) { renderer.desiredTimeOfDay = timeOfDay }
    LaunchedEffect(isMuted) { audioEngine.setMuted(isMuted) }

    BackHandler {
        if (completedSummary != null) {
            onExitToHub()
        } else {
            isPaused = !isPaused
        }
    }

    fun restartFlight() {
        completedSummary = null
        unlockedAircraftBanner = null
        isPaused = false
        pitchInput = 0f
        rollInput = 0f
        yawInput = 0f
        throttle = if (config.mode.spawnInAir) 0.55f else 0f
        gearDown = config.mode != GameMode.MISSIONS
        flapsLevel = if (config.mode == GameMode.LANDING_TRAINING) 2 else if (config.mode == GameMode.MISSIONS) 0 else 1
        brakes = false
        autopilot = false
        walkX = 0f
        walkY = 0f
        sprinting = false
        renderer.requestReset()
    }

    Box(modifier = Modifier.fillMaxSize().background(SkyVoid)) {
        // 60 FPS Full-Screen 3D OpenGL Viewport
        FlightGLSurfaceView(
            renderer = renderer,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle stall warning red edge tint
        if (telemetry.isStalling && !telemetry.onGround) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(6.dp, StallCrimson.copy(alpha = 0.72f))
            )
        }

        // HUD OVERLAY
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP BAR: Quick actions & primary numeric tape
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left compact pills: Camera / Weather / Time
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudActionChip(
                            label = cameraMode.shortEs,
                            icon = Icons.Rounded.Videocam,
                            active = cameraMode == CameraMode.COCKPIT,
                            onClick = {
                                val nextIdx = (cameraMode.ordinal + 1) % CameraMode.entries.size
                                cameraMode = CameraMode.entries[nextIdx]
                            },
                            testTag = "hud_camera_button"
                        )
                        HudActionChip(
                            label = weather.labelEs.take(4).uppercase(),
                            icon = Icons.Rounded.Cloud,
                            active = weather != WeatherPreset.CLEAR,
                            onClick = { weather = WeatherPreset.next(weather) },
                            testTag = "hud_weather_button"
                        )
                        HudActionChip(
                            label = timeOfDay.labelEs.take(3).uppercase(),
                            icon = Icons.Rounded.WbTwilight,
                            active = timeOfDay != TimeOfDay.DAY,
                            onClick = { timeOfDay = TimeOfDay.next(timeOfDay) },
                            testTag = "hud_time_button"
                        )
                    }

                    // Right compact pills: Audio & Pause
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudActionChip(
                            label = if (isMuted) "OFF" else "SFX",
                            icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            active = !isMuted,
                            onClick = { isMuted = !isMuted },
                            testTag = "hud_audio_button"
                        )
                        HudActionChip(
                            label = "PAUSA",
                            icon = Icons.Rounded.Pause,
                            active = isPaused,
                            onClick = { isPaused = true },
                            testTag = "hud_pause_button"
                        )
                    }
                }

                // Telemetry Bar + PFD Mini Artificial Horizon (or compact badge when walking on foot)
                if (!telemetry.onFoot) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryPill("VEL", "${telemetry.speedKts.toInt()} KT", if (telemetry.isStalling) StallCrimson else AvionicsCyan)
                        Box(modifier = Modifier.size(64.dp)) {
                            AttitudeIndicatorPfd(
                                pitchDeg = telemetry.pitchDeg,
                                rollDeg = telemetry.rollDeg,
                                localizerOffset = telemetry.localizerOffset,
                                papiRatio = telemetry.papiRatio,
                                isStalling = telemetry.isStalling
                            )
                        }
                        TelemetryPill("ALT", "${telemetry.altitudeFt.toInt()} FT", SafeEmerald)
                        TelemetryPill("V/S", "${telemetry.verticalSpeedFpm.toInt()}", if (telemetry.verticalSpeedFpm < -600f) CautionAmber else Color.White)
                        TelemetryPill("HDG", "${telemetry.headingDeg.toInt().toString().padStart(3, '0')}°", AvionicsCyan)
                    }

                    // Secondary Systems Status Strip (Fuel, Gear, Flaps, Wind, Mission Progress)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = HudGlass,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(1.dp, CockpitOutline.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "FUEL ${telemetry.fuelPercent.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (telemetry.fuelPercent < 20f) StallCrimson else SafeEmerald
                                )
                                Text("G ${String.format("%.1f", telemetry.gForce)}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                Text("VTO ${telemetry.windKts.toInt()} KT", style = MaterialTheme.typography.labelSmall, color = AvionicsCyan)
                                if (config.mode == GameMode.PASSENGERS) {
                                    Text("CONF ${telemetry.comfortPercent.toInt()}%", style = MaterialTheme.typography.labelSmall, color = CautionAmber)
                                }
                                if (config.mode == GameMode.MISSIONS && telemetry.totalGates > 0) {
                                    Text(
                                        "ANILLOS ${telemetry.gatesPassed}/${telemetry.totalGates} (${telemetry.nextGateDistM.toInt()}m)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CautionAmber
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            color = HudGlass,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(1.dp, SafeEmerald.copy(alpha = 0.75f), RoundedCornerShape(999.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, contentDescription = null, tint = SafeEmerald, modifier = Modifier.size(16.dp))
                                Text(
                                    "A PIE · ${telemetry.pilotDistToAircraftM.toInt()}m DE ${config.aircraft.callsign}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // CENTER ALERT BANNER (GPWS / STALL / GATE / TAKEOFF)
            AnimatedVisibility(
                visible = telemetry.alertMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                val msg = telemetry.alertMessage ?: ""
                val col = when {
                    msg.contains("STALL") || msg.contains("SIN TREN") || msg.contains("DURO") -> StallCrimson
                    msg.contains("RETARD") || msg.contains("500") || msg.contains("ANILLO") -> CautionAmber
                    else -> SafeEmerald
                }
                Surface(
                    color = SkyVoid.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.border(1.5.dp, col, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelLarge,
                        color = col,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // BOTTOM CONTROLS: Flight Mode vs On-Foot Pilot Mode
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (telemetry.onFoot) {
                    // ON-FOOT WALK / RUN / BOARD CONTROLS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        VirtualJoystick(
                            onMove = { rx, py ->
                                walkX = rx
                                walkY = py
                            },
                            modifier = Modifier
                                .size(134.dp)
                                .testTag("walk_joystick")
                        )

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HoldActionButton(
                                label = "CORRER",
                                color = CautionAmber,
                                onPressedChange = { sprinting = it },
                                testTag = "walk_sprint_button"
                            )
                            Surface(
                                onClick = {
                                    walkX = 0f
                                    walkY = 0f
                                    sprinting = false
                                    renderer.toggleOnFoot()
                                },
                                color = if (telemetry.canBoard) SafeEmerald.copy(alpha = 0.28f) else HudGlass,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .border(
                                        1.5.dp,
                                        if (telemetry.canBoard) SafeEmerald else CockpitOutline,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("board_aircraft_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Flight,
                                        contentDescription = "Subir al avión",
                                        tint = if (telemetry.canBoard) SafeEmerald else Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (telemetry.canBoard) "SUBIR AL AVIÓN" else "SUBIR (${telemetry.pilotDistToAircraftM.toInt()}m)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (telemetry.canBoard) SafeEmerald else Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Quick Flight Systems Row (Gear / Flaps / Autopilot / Brakes / Exit when stopped)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudToggleButton(
                            label = if (gearDown) "TREN ↓" else "TREN ↑",
                            active = gearDown,
                            activeColor = SafeEmerald,
                            onClick = { gearDown = !gearDown },
                            testTag = "hud_gear_button"
                        )
                        HudToggleButton(
                            label = "FLAP ${FlightPhysicsEngine.flapsDegrees(flapsLevel)}°",
                            active = flapsLevel > 0,
                            activeColor = CautionAmber,
                            onClick = { flapsLevel = (flapsLevel + 1) % 4 },
                            testTag = "hud_flaps_button"
                        )
                        HudToggleButton(
                            label = if (autopilot) "AP ON" else "AP OFF",
                            active = autopilot,
                            activeColor = AvionicsCyan,
                            onClick = { autopilot = !autopilot },
                            testTag = "hud_autopilot_button"
                        )
                        HoldActionButton(
                            label = "FRENO",
                            color = StallCrimson,
                            onPressedChange = { brakes = it },
                            testTag = "hud_brake_button"
                        )
                        if (telemetry.onGround && telemetry.speedKts < 15f) {
                            HudToggleButton(
                                label = "SALIR",
                                active = true,
                                activeColor = SafeEmerald,
                                onClick = {
                                    throttle = 0f
                                    brakes = true
                                    pitchInput = 0f
                                    rollInput = 0f
                                    yawInput = 0f
                                    renderer.toggleOnFoot()
                                },
                                testTag = "exit_aircraft_button"
                            )
                        }
                    }

                    // Bottom-left Joystick | Center Rudder | Bottom-right Vertical Throttle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        // Virtual Joystick (pitch & roll)
                        VirtualJoystick(
                            onMove = { rx, py ->
                                rollInput = rx
                                pitchInput = py
                                if (autopilot && (kotlin.math.abs(rx) > 0.25f || kotlin.math.abs(py) > 0.25f)) {
                                    autopilot = false
                                }
                            },
                            modifier = Modifier
                                .size(134.dp)
                                .testTag("virtual_joystick")
                        )

                        // Rudder buttons
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("TIMÓN", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HoldActionButton("◀", AvionicsCyan, { yawInput = if (it) -1f else 0f }, "rudder_left")
                                HoldActionButton("▶", AvionicsCyan, { yawInput = if (it) 1f else 0f }, "rudder_right")
                            }
                        }

                        // Throttle Control Card
                        Column(
                            modifier = Modifier
                                .width(104.dp)
                                .background(HudGlass, RoundedCornerShape(16.dp))
                                .border(1.dp, CockpitOutline, RoundedCornerShape(16.dp))
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "POT ${(throttle * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (throttle > 0.85f) CautionAmber else AvionicsCyan
                            )
                            Box(
                                modifier = Modifier
                                    .height(106.dp)
                                    .width(56.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Slider(
                                    value = throttle,
                                    onValueChange = { throttle = it.coerceIn(0f, 1f) },
                                    colors = SliderDefaults.colors(
                                        thumbColor = SafeEmerald,
                                        activeTrackColor = SafeEmerald,
                                        inactiveTrackColor = SkyVoid
                                    ),
                                    modifier = Modifier
                                        .width(104.dp)
                                        .rotate(-90f)
                                        .testTag("throttle_slider")
                                )
                            }
                        }
                    }
                }
            }
        }

        // PAUSE MODAL
        if (isPaused && completedSummary == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SkyVoid.copy(alpha = 0.76f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .padding(24.dp)
                        .fillMaxWidth()
                        .border(1.dp, AvionicsCyan.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("VUELO EN PAUSA", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                        Text(
                            "${config.aircraft.name} · ${config.airport.icao} · ${config.mode.titleEs}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AvionicsCyan
                        )
                        Button(
                            onClick = { isPaused = false },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald, contentColor = SkyVoid)
                        ) {
                            Text("Reanudar vuelo", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = { restartFlight() },
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("Reiniciar desde cabecera")
                        }
                        Button(
                            onClick = {
                                val summary = renderer.buildSummaryNow()
                                completedSummary = summary
                                savingState = true
                                onSaveSummary(summary) { unlocked ->
                                    unlockedAircraftBanner = unlocked
                                    savingState = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AvionicsCyan, contentColor = SkyVoid)
                        ) {
                            Text("Finalizar y guardar en bitácora")
                        }
                        OutlinedButton(
                            onClick = onExitToHub,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Salir sin guardar")
                        }
                    }
                }
            }
        }

        // POST-FLIGHT DEBRIEF / RESULT SUMMARY
        val sum = completedSummary
        if (sum != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SkyVoid.copy(alpha = 0.84f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitPanel),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .padding(22.dp)
                        .fillMaxWidth()
                        .border(1.5.dp, SafeEmerald, RoundedCornerShape(24.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.FlightLand, contentDescription = null, tint = SafeEmerald, modifier = Modifier.size(36.dp))
                        Text("REPORTE DE VUELO", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                        Surface(
                            color = SafeEmerald.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "${sum.grade}  ·  +${sum.xpEarned} XP",
                                style = MaterialTheme.typography.labelLarge,
                                color = SafeEmerald,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat("DURACIÓN", "${sum.durationSec}s", Modifier.weight(1f))
                            SummaryStat("ALT MÁX", "${sum.maxAltitudeFt} ft", Modifier.weight(1f))
                            SummaryStat("VEL MÁX", "${sum.maxSpeedKts} kt", Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat("TOQUE", if (sum.landingFpm > 0) "${sum.landingFpm} fpm" else "—", Modifier.weight(1f))
                            SummaryStat("DISTANCIA", "${sum.distanceNm} NM", Modifier.weight(1f))
                            SummaryStat("PUNTOS", "${sum.score}", Modifier.weight(1f))
                        }

                        if (unlockedAircraftBanner != null) {
                            Text(
                                "¡Aeronave desbloqueada: $unlockedAircraftBanner!",
                                style = MaterialTheme.typography.titleMedium,
                                color = CautionAmber
                            )
                        }

                        Text(
                            text = if (savingState) "Guardando en la nube…" else "Progreso guardado en tu bitácora",
                            style = MaterialTheme.typography.labelSmall,
                            color = AvionicsCyan
                        )

                        Button(
                            onClick = { restartFlight() },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AvionicsCyan, contentColor = SkyVoid)
                        ) {
                            Text("Volar de nuevo", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onExitToHub,
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("Volver al Hangar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(SkyVoid.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun TelemetryPill(label: String, value: String, color: Color) {
    Column(
        modifier = Modifier
            .background(HudGlass, RoundedCornerShape(10.dp))
            .border(1.dp, CockpitOutline.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun HudActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        color = if (active) AvionicsCyan.copy(alpha = 0.25f) else HudGlass,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .height(48.dp)
            .border(1.dp, if (active) AvionicsCyan else CockpitOutline, RoundedCornerShape(10.dp))
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (active) AvionicsCyan else Color.White, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = if (active) AvionicsCyan else Color.White)
        }
    }
}

@Composable
private fun HudToggleButton(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        color = if (active) activeColor.copy(alpha = 0.24f) else HudGlass,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .height(48.dp)
            .border(1.2.dp, if (active) activeColor else CockpitOutline, RoundedCornerShape(12.dp))
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) activeColor else Color.White)
        }
    }
}

@Composable
private fun HoldActionButton(
    label: String,
    color: Color,
    onPressedChange: (Boolean) -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        onPressedChange(pressed)
    }
    Surface(
        onClick = {},
        interactionSource = interactionSource,
        color = if (pressed) color.copy(alpha = 0.4f) else HudGlass,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .height(48.dp)
            .border(1.2.dp, if (pressed) color else CockpitOutline, RoundedCornerShape(12.dp))
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (pressed) Color.White else color)
        }
    }
}

@Composable
private fun VirtualJoystick(
    onMove: (rollX: Float, pitchY: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .background(HudGlass, CircleShape)
            .border(1.5.dp, AvionicsCyan.copy(alpha = 0.55f), CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {},
                    onDragEnd = {
                        knobX = 0f; knobY = 0f
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        knobX = 0f; knobY = 0f
                        onMove(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val maxR = size.width * 0.36f
                        val nx = (knobX + dragAmount.x).coerceIn(-maxR, maxR)
                        val ny = (knobY + dragAmount.y).coerceIn(-maxR, maxR)
                        knobX = nx
                        knobY = ny
                        // Right = bank right (+roll), pull down = pitch up (+pitch like a real flight yoke!)
                        onMove((nx / maxR).coerceIn(-1f, 1f), (ny / maxR).coerceIn(-1f, 1f))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            drawCircle(AvionicsCyan.copy(alpha = 0.2f), radius = size.width * 0.22f, center = Offset(cx, cy), style = Stroke(2f))
            drawLine(AvionicsCyan.copy(alpha = 0.18f), Offset(cx, 18f), Offset(cx, size.height - 18f), 1.5f)
            drawLine(AvionicsCyan.copy(alpha = 0.18f), Offset(18f, cy), Offset(size.width - 18f, cy), 1.5f)

            drawCircle(
                color = AvionicsCyan.copy(alpha = 0.85f),
                radius = size.width * 0.16f,
                center = Offset(cx + knobX, cy + knobY)
            )
            drawCircle(
                color = SkyVoid,
                radius = size.width * 0.08f,
                center = Offset(cx + knobX, cy + knobY)
            )
        }
    }
}
