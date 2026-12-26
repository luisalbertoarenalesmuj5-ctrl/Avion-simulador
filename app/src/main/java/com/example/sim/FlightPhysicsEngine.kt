package com.example.sim

import com.example.data.AircraftSpec
import com.example.data.AirportSpec
import com.example.data.FlightControls
import com.example.data.FlightSummary
import com.example.data.FlightTelemetry
import com.example.data.GameMode
import com.example.data.TimeOfDay
import com.example.data.WaypointGate
import com.example.data.WeatherPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full 3D flight dynamics engine running on a fixed/clamped timestep.
 * Coordinates:
 *   +Z = North (Runway takeoff runs from Z = +halfLen towards Z = -halfLen, heading 000° / 360°)
 *   +X = East
 *   +Y = Altitude above airport ground level (meters)
 * Wait: to keep heading 0° = -Z (forward down runway):
 *   heading 0° -> forward = (0, 0, -1)
 *   heading 90° -> forward = (1, 0, 0)
 *   so forwardX = sin(yaw), forwardZ = -cos(yaw)
 */
class FlightPhysicsEngine(
    var aircraft: AircraftSpec,
    var airport: AirportSpec,
    var mode: GameMode,
    var weather: WeatherPreset,
    var timeOfDay: TimeOfDay,
    private val onGearCue: () -> Unit = {},
    private val onFlapCue: () -> Unit = {},
    private val onTouchdownCue: () -> Unit = {},
    private val onGateCue: () -> Unit = {},
    private val onLandingSuccess: (FlightSummary) -> Unit = {}
) {
    // Position & orientation
    var x = 0f
    var y = 0f
    var z = 0f
    var pitchRad = 0f      // positive = nose up
    var rollRad = 0f       // positive = bank right
    var yawRad = 0f        // 0 = looking along -Z (heading 000°)

    // Linear velocity
    var speedMs = 0f
    var vyMs = 0f

    // Controls state
    @Volatile var controls = FlightControls()
    private var prevGearDown = true
    private var prevFlapsLevel = 1

    // Aircraft systems
    var gearProgress = 1f
    var fuelPercent = 100f
    var comfortPercent = 100f
    var gForce = 1f
    var propAngleRad = 0f
    var onGround = true
    var isStalling = false
    var hasTakenOff = false
    var landingCompleted = false
    var lastTouchdownFpm = 0
    var landingGrade = "LIBRE"
    private var summaryEmitted = false

    // Stats
    var elapsedSec = 0f
    var distanceM = 0f
    var maxAltitudeFt = 0f
    var maxSpeedKts = 0f

    // Atmosphere & alerts
    private var alertText: String? = null
    private var alertTimer = 0f
    private var lastAltitudeCallout = -1
    var lightningFlash = 0f
    private var lightningCooldown = 6f
    private var simClock = 0f

    // Autopilot target
    private var apTargetAltM = 280f
    private var apTargetYawRad = 0f

    // Mission rings
    val gates = mutableListOf<WaypointGate>()

    init {
        reset()
    }

    fun reset() {
        val halfRunway = airport.runwayLengthM * 0.5f
        gates.clear()
        summaryEmitted = false
        landingCompleted = false
        lastTouchdownFpm = 0
        landingGrade = "LIBRE"
        elapsedSec = 0f
        distanceM = 0f
        maxAltitudeFt = 0f
        maxSpeedKts = 0f
        fuelPercent = 100f
        comfortPercent = 100f
        gForce = 1f
        isStalling = false
        lastAltitudeCallout = -1
        lightningFlash = 0f
        lightningCooldown = 5f
        simClock = 0f

        when (mode) {
            GameMode.LANDING_TRAINING -> {
                // Spawn aligned on final approach ~1850m south of runway threshold, descending gently
                x = 0f
                z = halfRunway + 1850f
                y = 195f // ~640 ft AGL
                yawRad = 0f
                pitchRad = -0.055f
                rollRad = 0f
                speedMs = ktsToMs(aircraft.stallSpeedKts * 1.38f)
                vyMs = -3.8f
                onGround = false
                hasTakenOff = true
                gearProgress = 1f
                controls = FlightControls(throttle = 0.42f, gearDown = true, flapsLevel = 2, autopilot = false)
                showAlert("APROXIMACIÓN FINAL — SIGUE LAS LUCES PAPI", 4.0f)
            }
            GameMode.MISSIONS -> {
                // Spawn airborne climbing out of runway facing 5 glowing aerial waypoint rings
                x = 0f
                z = -halfRunway + 200f
                y = 120f
                yawRad = 0f
                pitchRad = 0.04f
                rollRad = 0f
                speedMs = ktsToMs(aircraft.cruiseSpeedKts * 0.62f)
                vyMs = 1.5f
                onGround = false
                hasTakenOff = true
                gearProgress = 0f
                controls = FlightControls(throttle = 0.68f, gearDown = false, flapsLevel = 0, autopilot = false)
                buildMissionGates()
                showAlert("MISIÓN: ATRAVIESA LOS 5 ANILLOS", 4.0f)
            }
            else -> {
                // Spawn on runway threshold ready for takeoff
                x = 0f
                z = halfRunway - 160f
                y = 0f
                yawRad = 0f
                pitchRad = 0f
                rollRad = 0f
                speedMs = 0f
                vyMs = 0f
                onGround = true
                hasTakenOff = false
                gearProgress = 1f
                controls = FlightControls(
                    throttle = 0f,
                    gearDown = true,
                    flapsLevel = 1,
                    brakes = false,
                    autopilot = false
                )
                val msg = when (mode) {
                    GameMode.CARGO -> "CARGA PESADA: SUBE POTENCIA AL 100%"
                    GameMode.PASSENGERS -> "PASAJEROS A BORDO: DESPEGA SUAVE"
                    GameMode.PILOT -> "MODO PILOTO: CHECKLIST COMPLETO"
                    else -> "ACELERA PARA DESPEGAR (${aircraft.takeoffSpeedKts.toInt()} KT)"
                }
                showAlert(msg, 3.8f)
            }
        }
        prevGearDown = controls.gearDown
        prevFlapsLevel = controls.flapsLevel
    }

    private fun buildMissionGates() {
        gates.clear()
        val halfLen = airport.runwayLengthM * 0.5f
        // Scenic curving loop guiding the pilot around the airport and back toward final approach
        gates.add(WaypointGate(0, 0f, 155f, -halfLen - 900f, 95f))
        gates.add(WaypointGate(1, 520f, 225f, -halfLen - 2050f, 100f))
        gates.add(WaypointGate(2, 1300f, 260f, -halfLen - 1400f, 105f))
        gates.add(WaypointGate(3, 1280f, 210f, 650f, 105f))
        gates.add(WaypointGate(4, 280f, 135f, halfLen + 1150f, 110f))
    }

    fun updateControls(newControls: FlightControls) {
        if (newControls.gearDown != prevGearDown) {
            prevGearDown = newControls.gearDown
            if (!onGround || newControls.gearDown) {
                onGearCue()
                showAlert(if (newControls.gearDown) "TREN ABAJO" else "TREN ARRIBA", 1.8f)
            }
        }
        if (newControls.flapsLevel != prevFlapsLevel) {
            prevFlapsLevel = newControls.flapsLevel
            onFlapCue()
            val deg = flapsDegrees(newControls.flapsLevel)
            showAlert("FLAPS $deg°", 1.6f)
        }
        if (newControls.autopilot && !controls.autopilot) {
            apTargetAltM = max(y, 180f)
            apTargetYawRad = yawRad
            showAlert("PILOTO AUTOMÁTICO ACTIVADO", 2.0f)
        } else if (!newControls.autopilot && controls.autopilot) {
            showAlert("PILOTO AUTOMÁTICO DESACTIVADO", 1.8f)
        }
        controls = newControls
    }

    fun showAlert(msg: String, durationSec: Float = 2.2f) {
        alertText = msg
        alertTimer = durationSec
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        simClock += dt
        if (!landingCompleted) {
            elapsedSec += dt
        }
        if (alertTimer > 0f) {
            alertTimer -= dt
            if (alertTimer <= 0f) alertText = null
        }

        // Storm lightning simulation
        if (weather == WeatherPreset.STORM) {
            lightningCooldown -= dt
            if (lightningCooldown <= 0f) {
                lightningFlash = 1.0f
                lightningCooldown = 4.5f + ((sin(simClock * 13.7f) + 1f) * 3.8f)
            }
        }
        if (lightningFlash > 0f) {
            lightningFlash = (lightningFlash - dt * 2.6f).coerceAtLeast(0f)
        }

        // Retractable landing gear animation
        val gearTarget = if (controls.gearDown || onGround) 1f else 0f
        gearProgress += (gearTarget - gearProgress) * (dt * 2.2f).coerceAtMost(1f)

        // Propeller spinning speed
        val propRps = 4f + controls.throttle * 26f + speedMs * 0.08f
        propAngleRad = (propAngleRad + propRps * dt * (2f * PI.toFloat())) % (2f * PI.toFloat())

        // Cargo mode increases effective mass for authentic inertia
        val cargoFactor = if (mode == GameMode.CARGO) 1.24f else 1.0f

        // Turbulence & wind gusts
        val windNorm = weather.windKts * 0.514444f
        val turbAmp = weather.turbulence * (if (onGround) 0.1f else 1.0f)
        val gustPitch = (sin(simClock * 2.1f) * 0.009f + sin(simClock * 5.3f) * 0.005f) * turbAmp
        val gustRoll = (sin(simClock * 1.7f + 1.2f) * 0.018f + cos(simClock * 4.1f) * 0.008f) * turbAmp
        val crosswindX = windNorm * (0.45f + 0.35f * sin(simClock * 0.35f))

        // Fuel consumption
        if (controls.throttle > 0.02f && fuelPercent > 0f) {
            val burnRate = (0.018f + controls.throttle * 0.055f) * (if (mode == GameMode.PILOT) 1.35f else 0.7f)
            fuelPercent = (fuelPercent - burnRate * dt).coerceAtLeast(0f)
        }
        val effectiveThrottle = if (fuelPercent > 0.1f) controls.throttle else 0f

        // Autopilot inputs override manual stick gently
        var pitchCmd = controls.pitchInput
        var rollCmd = controls.rollInput
        var yawCmd = controls.yawInput
        var thrCmd = effectiveThrottle

        if (controls.autopilot && !onGround) {
            val altErr = apTargetAltM - y
            val targetPitch = (altErr * 0.0035f).coerceIn(-0.22f, 0.22f)
            pitchCmd = ((targetPitch - pitchRad) * 3.8f).coerceIn(-0.85f, 0.85f)

            val yawErr = normalizeAngleRad(apTargetYawRad - yawRad)
            val targetRoll = (yawErr * 1.4f).coerceIn(-0.42f, 0.42f)
            rollCmd = ((targetRoll - rollRad) * 3.5f).coerceIn(-0.85f, 0.85f)

            val cruiseMs = ktsToMs(aircraft.cruiseSpeedKts * 0.72f)
            thrCmd = (0.55f + (cruiseMs - speedMs) * 0.018f).coerceIn(0.25f, 0.92f)
        }

        val speedKts = msToKts(speedMs)
        val flapsFactor = controls.flapsLevel / 3f
        val takeoffMs = ktsToMs(aircraft.takeoffSpeedKts) * (1f - flapsFactor * 0.12f) * sqrt(cargoFactor)
        val stallMs = ktsToMs(aircraft.stallSpeedKts) * (1f - flapsFactor * 0.22f) * sqrt(cargoFactor)
        val maxMs = ktsToMs(aircraft.maxSpeedKts)

        // Aerodynamic drag & thrust
        val thrustAccel = aircraft.thrustToWeight * 9.81f * thrCmd * 1.35f / cargoFactor
        val speedRatio = (speedMs / maxMs).coerceIn(0f, 1.4f)
        val gearDrag = gearProgress * 0.014f
        val flapDrag = flapsFactor * 0.022f
        val aeroDrag = (0.004f + speedRatio * speedRatio * 0.095f + gearDrag + flapDrag) * speedMs
        val gravityAlongPath = -sin(pitchRad) * 9.81f * 0.52f

        if (onGround) {
            val rollingDrag = 0.008f * speedMs + 0.12f
            val brakeDecel = if (controls.brakes) 13.5f / cargoFactor else 0f
            val accel = thrustAccel - aeroDrag - rollingDrag - brakeDecel
            speedMs = (speedMs + accel * dt).coerceAtLeast(0f)

            // Nose-wheel steering on ground
            val steerAuth = (speedMs / 18f).coerceIn(0.2f, 1.0f)
            val turnRate = (rollCmd * 0.55f + yawCmd * 0.85f) * steerAuth * aircraft.agility
            yawRad = normalizeAngleRad(yawRad + turnRate * dt)

            // Auto-level wings on ground
            rollRad *= (1f - dt * 8f).coerceAtLeast(0f)

            // Rotate pitch up above 65% of Vr
            val canRotate = speedMs >= takeoffMs * 0.65f
            if (canRotate && pitchCmd > 0.05f) {
                pitchRad = (pitchRad + pitchCmd * 0.55f * dt).coerceIn(0f, 0.28f)
            } else {
                pitchRad *= (1f - dt * 5f).coerceAtLeast(0f)
            }

            // Takeoff liftoff condition!
            if (speedMs >= takeoffMs && (pitchRad > 0.045f || speedMs >= takeoffMs * 1.24f)) {
                onGround = false
                hasTakenOff = true
                if (pitchRad < 0.07f) pitchRad = 0.08f
                vyMs = sin(pitchRad) * speedMs
                showAlert("¡DESPEGUE! RETRAE EL TREN", 2.5f)
            } else {
                y = 0f
                vyMs = 0f
            }

            // Move aircraft horizontally along runway
            val fwdX = sin(yawRad)
            val fwdZ = -cos(yawRad)
            x += fwdX * speedMs * dt
            z += fwdZ * speedMs * dt
            distanceM += speedMs * dt
            gForce += (1f - gForce) * (dt * 6f).coerceAtMost(1f)
            isStalling = false

            // Check completion if we already took off and rolled to a stop on runway
            if (hasTakenOff && !summaryEmitted && speedKts < 18f) {
                landingCompleted = true
                summaryEmitted = true
                emitSummary()
            }
        } else {
            // IN FLIGHT
            val airAuth = (speedMs / takeoffMs).coerceIn(0.35f, 1.25f) * aircraft.agility
            val targetPitchRate = pitchCmd * 0.92f * airAuth + gustPitch * 2.5f
            val targetRollRate = rollCmd * 1.65f * airAuth + gustRoll * 2.8f

            pitchRad = (pitchRad + targetPitchRate * dt).coerceIn(-0.92f, 0.92f)
            if (abs(pitchCmd) < 0.05f && !controls.autopilot) {
                // Slight natural pitch damping for stable mobile play
                pitchRad *= (1f - dt * 0.35f).coerceAtLeast(0f)
            }

            rollRad = (rollRad + targetRollRate * dt).coerceIn(-1.18f, 1.18f)
            if (abs(rollCmd) < 0.05f && !controls.autopilot) {
                // Natural dihedral stability gently levels wings
                rollRad *= (1f - dt * 0.65f).coerceAtLeast(0f)
            }

            // Coordinated banking turn + direct rudder yaw
            val bankTurnRate = sin(rollRad) * (0.48f + 0.16f * aircraft.agility) * (1f / (speedRatio + 0.45f))
            yawRad = normalizeAngleRad(yawRad + (bankTurnRate + yawCmd * 0.42f) * dt)

            // Forward speed update
            val totalAccel = thrustAccel - aeroDrag + gravityAlongPath
            speedMs = (speedMs + totalAccel * dt).coerceIn(16f, maxMs * 1.08f)

            // Stall detection
            val angleOfAttack = pitchRad - atan2(vyMs, max(1f, speedMs))
            isStalling = speedMs < stallMs || (angleOfAttack > 0.34f && speedMs < stallMs * 1.25f)

            val liftRatio = ((speedMs / takeoffMs) * (speedMs / takeoffMs)).coerceIn(0.15f, 2.2f) *
                (1f + flapsFactor * 0.25f)
            val climbTargetVy = sin(pitchRad) * speedMs * liftRatio.coerceIn(0.4f, 1.15f)
            val sinkFromBank = abs(sin(rollRad)) * 2.4f
            val stallSink = if (isStalling) 11.5f else 0f
            val targetVy = (climbTargetVy - sinkFromBank - stallSink + gustPitch * 22f)
                .coerceIn(-48f, 46f)

            vyMs += (targetVy - vyMs) * (dt * 3.2f).coerceAtMost(1f)

            // Altitude ceiling clamp
            val maxAltM = aircraft.maxAltitudeFt * 0.3048f
            y += vyMs * dt
            if (y > maxAltM) {
                y = maxAltM
                if (vyMs > 0f) vyMs = 0f
            }

            // World horizontal position + crosswind drift
            val fwdX = sin(yawRad)
            val fwdZ = -cos(yawRad)
            val stepX = fwdX * speedMs * dt + crosswindX * dt * 0.35f
            val stepZ = fwdZ * speedMs * dt
            x += stepX
            z += stepZ
            distanceM += sqrt(stepX * stepX + stepZ * stepZ)

            // G-force and passenger comfort simulation
            val instantG = (1f / max(0.35f, cos(rollRad)) + targetPitchRate * speedMs * 0.012f)
                .coerceIn(0.4f, 3.8f)
            gForce += (instantG - gForce) * (dt * 5f).coerceAtMost(1f)
            if (abs(gForce - 1f) > 0.45f) {
                val penalty = (abs(gForce - 1f) - 0.45f) * dt * 8.5f
                comfortPercent = (comfortPercent - penalty).coerceAtLeast(10f)
            }

            // GPWS altitude callouts when descending toward landing
            val altFt = (y * 3.28084f).toInt()
            if (vyMs < -1.0f && altFt in 10..600) {
                when {
                    altFt <= 50 && lastAltitudeCallout != 50 -> {
                        lastAltitudeCallout = 50
                        showAlert("50 FT — RETARD", 1.5f)
                    }
                    altFt in 95..110 && lastAltitudeCallout != 100 -> {
                        lastAltitudeCallout = 100
                        showAlert("100 FT", 1.2f)
                    }
                    altFt in 240..260 && lastAltitudeCallout != 250 -> {
                        lastAltitudeCallout = 250
                        showAlert("250 FT", 1.2f)
                    }
                    altFt in 490..515 && lastAltitudeCallout != 500 -> {
                        lastAltitudeCallout = 500
                        showAlert("500 FT — CHECK TREN", 1.8f)
                    }
                }
            }

            // Stall alert
            if (isStalling && (alertText == null || !alertText!!.contains("STALL"))) {
                showAlert("¡STALL! BAJA EL MORRO", 1.2f)
            }

            // Mission waypoint ring check
            if (mode == GameMode.MISSIONS) {
                val next = gates.firstOrNull { !it.passed }
                if (next != null) {
                    val dx = x - next.x
                    val dy = y - next.y
                    val dz = z - next.z
                    val dist = sqrt(dx * dx + dy * dy + dz * dz)
                    if (dist <= next.radius) {
                        val idx = gates.indexOf(next)
                        gates[idx] = next.copy(passed = true)
                        onGateCue()
                        val count = gates.count { it.passed }
                        if (count >= gates.size) {
                            showAlert("¡TODOS LOS ANILLOS! ATERRIZA EN ${airport.icao}", 4.0f)
                        } else {
                            showAlert("ANILLO $count/${gates.size} COMPLETADO", 2.0f)
                        }
                    }
                }
            }

            // Ground contact / touchdown detection!
            val groundElev = getTerrainHeight(x, z, airport)
            if (y <= groundElev) {
                y = groundElev
                val vsFpm = (abs(vyMs) * 196.8504f).toInt()
                lastTouchdownFpm = vsFpm
                onGround = true
                vyMs = 0f
                pitchRad = pitchRad.coerceIn(0f, 0.14f)
                rollRad *= 0.25f
                onTouchdownCue()

                val onRunway = isOnRunway(x, z)
                landingGrade = when {
                    !controls.gearDown -> "SIN TREN"
                    !onRunway -> "FUERA DE PISTA"
                    vsFpm <= 145 -> "PERFECTO"
                    vsFpm <= 270 -> "SUAVE"
                    vsFpm <= 440 -> "BUENO"
                    else -> "DURO"
                }

                if (mode == GameMode.LANDING_TRAINING) {
                    showAlert("¡TOQUE $vsFpm FPM — $landingGrade!", 4.5f)
                    if (!summaryEmitted) {
                        landingCompleted = true
                        summaryEmitted = true
                        emitSummary()
                    }
                } else {
                    showAlert("TOQUE: $vsFpm FPM ($landingGrade)", 3.2f)
                }
            }
        }

        // Update session peaks
        val altFtNow = y * 3.28084f
        val ktsNow = msToKts(speedMs)
        if (altFtNow > maxAltitudeFt) maxAltitudeFt = altFtNow
        if (ktsNow > maxSpeedKts) maxSpeedKts = ktsNow

        // Keep aircraft within a vast 18km playable box (gentle soft turn-back near edge)
        val bound = 16000f
        if (x > bound) x = -bound * 0.8f
        if (x < -bound) x = bound * 0.8f
        if (z > bound) z = -bound * 0.8f
        if (z < -bound) z = bound * 0.8f
    }

    fun isOnRunway(px: Float, pz: Float): Boolean {
        val halfW = airport.runwayWidthM * 0.5f + 12f
        val halfL = airport.runwayLengthM * 0.5f + 80f
        return abs(px) <= halfW && abs(pz) <= halfL
    }

    fun buildCurrentSummary(): FlightSummary {
        val gatesPassed = gates.count { it.passed }
        val totalGates = gates.size
        val baseScore = mode.baseXpReward * 10
        val landingBonus = when (landingGrade) {
            "PERFECTO" -> 600
            "SUAVE" -> 420
            "BUENO" -> 250
            "DURO" -> 100
            else -> 0
        }
        val gateBonus = gatesPassed * 250
        val comfortBonus = if (mode == GameMode.PASSENGERS) (comfortPercent * 3).toInt() else 0
        val totalScore = (baseScore + landingBonus + gateBonus + comfortBonus + (distanceM / 100f).toInt() * 5)
            .coerceIn(0, 500000)
        val xpEarned = (mode.baseXpReward + landingBonus / 4 + gateBonus / 3 + comfortBonus / 4)
            .coerceIn(25, 1200)

        return FlightSummary(
            aircraftId = aircraft.id,
            airportId = airport.id,
            mode = mode,
            durationSec = elapsedSec.toInt().coerceAtLeast(1),
            maxAltitudeFt = maxAltitudeFt.toInt(),
            maxSpeedKts = maxSpeedKts.toInt(),
            distanceNm = (distanceM / 1852f).toInt(),
            landingFpm = lastTouchdownFpm,
            grade = if (lastTouchdownFpm > 0) landingGrade else "LIBRE",
            score = totalScore,
            xpEarned = xpEarned,
            comfortPercent = comfortPercent.toInt(),
            gatesPassed = gatesPassed,
            totalGates = totalGates,
            weather = weather,
            timeOfDay = timeOfDay
        )
    }

    private fun emitSummary() {
        onLandingSuccess(buildCurrentSummary())
    }

    fun snapshotTelemetry(): FlightTelemetry {
        val headingDeg = ((yawRad * 180f / PI.toFloat()) % 360f + 360f) % 360f
        val halfRunway = airport.runwayLengthM * 0.5f
        val distToThreshold = z - halfRunway
        val distToRunway = sqrt(x * x + distToThreshold * distToThreshold)

        // PAPI 3° glideslope ratio: ideal slope tan(3°) ≈ 0.0524
        val papiRatio = if (distToThreshold > 60f) {
            val glideAngle = atan2(y, distToThreshold)
            ((glideAngle - 0.032f) / 0.055f).coerceIn(0f, 1f)
        } else 0.5f

        val localizer = (x / 180f).coerceIn(-1f, 1f)

        val nextGate = gates.firstOrNull { !it.passed }
        var nextHdg = 0f
        var nextDist = 0f
        if (nextGate != null) {
            val dx = nextGate.x - x
            val dz = nextGate.z - z
            nextDist = sqrt(dx * dx + dz * dz)
            nextHdg = ((atan2(dx, -dz) * 180f / PI.toFloat()) % 360f + 360f) % 360f
        }

        val aoaDeg = if (onGround) pitchRad * 57.2958f else (pitchRad - atan2(vyMs, max(1f, speedMs))) * 57.2958f

        return FlightTelemetry(
            x = x,
            y = y,
            z = z,
            pitchDeg = pitchRad * 57.2958f,
            rollDeg = rollRad * 57.2958f,
            headingDeg = headingDeg,
            speedKts = msToKts(speedMs),
            altitudeFt = y * 3.28084f,
            verticalSpeedFpm = vyMs * 196.8504f,
            throttlePercent = (controls.throttle * 100f).toInt().coerceIn(0, 100),
            fuelPercent = fuelPercent,
            gForce = gForce,
            comfortPercent = comfortPercent,
            angleOfAttackDeg = aoaDeg,
            onGround = onGround,
            isStalling = isStalling,
            gearDown = controls.gearDown,
            gearProgress = gearProgress,
            flapsLevel = controls.flapsLevel,
            brakes = controls.brakes,
            autopilot = controls.autopilot,
            distanceNm = distanceM / 1852f,
            elapsedSec = elapsedSec,
            maxAltitudeFt = maxAltitudeFt,
            maxSpeedKts = maxSpeedKts,
            windKts = weather.windKts,
            papiRatio = papiRatio,
            localizerOffset = localizer,
            distToRunwayM = distToRunway,
            gatesPassed = gates.count { it.passed },
            totalGates = gates.size,
            nextGateHeadingDeg = nextHdg,
            nextGateDistM = nextDist,
            hasTakenOff = hasTakenOff,
            landingCompleted = landingCompleted,
            lastTouchdownFpm = lastTouchdownFpm,
            alertMessage = alertText,
            runwaySurface = isOnRunway(x, z),
            lightningFlash = lightningFlash
        )
    }

    companion object {
        fun ktsToMs(kts: Float): Float = kts * 0.514444f
        fun msToKts(ms: Float): Float = ms / 0.514444f

        fun flapsDegrees(level: Int): Int = when (level.coerceIn(0, 3)) {
            0 -> 0
            1 -> 15
            2 -> 30
            else -> 40
        }

        private fun normalizeAngleRad(angle: Float): Float {
            var a = angle
            while (a > PI) a -= (2f * PI.toFloat())
            while (a < -PI) a += (2f * PI.toFloat())
            return a
        }

        /**
         * Shared deterministic terrain height function so physics ground contact and 3D terrain mesh match 100%.
         * Airport flat zone stays strictly at y = 0m around the runway and apron.
         */
        fun getTerrainHeight(x: Float, z: Float, airport: AirportSpec): Float {
            val halfL = airport.runwayLengthM * 0.5f + 420f
            val flatW = 680f
            val dx = max(0f, abs(x) - flatW)
            val dz = max(0f, abs(z) - halfL)
            val distFromAirport = sqrt(dx * dx + dz * dz)
            if (distFromAirport <= 0f) return 0f

            val blend = ((distFromAirport) / 1400f).coerceIn(0f, 1f)
            val smoothBlend = blend * blend * (3f - 2f * blend)

            // Keep water bay side low for coastal airports
            val waterMask = if (airport.waterEnabled && x < -700f) 0f else 1f

            val ridge1 = (sin(x * 0.0012f + 0.5f) * cos(z * 0.0011f - 0.3f) + 1f) * 0.5f
            val ridge2 = (sin(x * 0.0029f - z * 0.0021f) + 1f) * 0.5f
            val ridge3 = (cos(z * 0.0007f + 1.1f) + 1f) * 0.5f

            val rawHeight = (ridge1 * 0.52f + ridge2 * 0.28f + ridge3 * 0.20f) * airport.mountainHeight
            return rawHeight * smoothBlend * waterMask
        }
    }
}
