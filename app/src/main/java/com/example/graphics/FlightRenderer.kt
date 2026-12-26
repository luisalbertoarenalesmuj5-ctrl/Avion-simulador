package com.example.graphics

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.audio.FlightAudioEngine
import com.example.data.AircraftSpec
import com.example.data.AirportSpec
import com.example.data.CameraMode
import com.example.data.FlightControls
import com.example.data.FlightSummary
import com.example.data.FlightTelemetry
import com.example.data.GameMode
import com.example.data.TimeOfDay
import com.example.data.WeatherPreset
import com.example.sim.FlightPhysicsEngine
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class FlightRenderer(
    initialAircraft: AircraftSpec,
    initialAirport: AirportSpec,
    initialMode: GameMode,
    initialWeather: WeatherPreset,
    initialTimeOfDay: TimeOfDay,
    private val audioEngine: FlightAudioEngine,
    private val onTelemetryUpdate: (FlightTelemetry) -> Unit,
    private val onFlightCompleted: (FlightSummary) -> Unit,
    private val customAircraftMesh: GlMesh? = null
) : GLSurfaceView.Renderer {

    private val physics = FlightPhysicsEngine(
        aircraft = initialAircraft,
        airport = initialAirport,
        mode = initialMode,
        weather = initialWeather,
        timeOfDay = initialTimeOfDay,
        onGearCue = { audioEngine.playGearCue() },
        onFlapCue = { audioEngine.playFlapCue() },
        onTouchdownCue = { audioEngine.playTouchdownCue() },
        onGateCue = { audioEngine.playGateChime() },
        onLandingSuccess = { summary ->
            audioEngine.playLandingSuccessCue()
            onFlightCompleted(summary)
        }
    )

    @Volatile var paused = false
    @Volatile var cameraMode = CameraMode.EXTERIOR
    @Volatile var orbitYawDeg = 0f
    @Volatile var orbitPitchDeg = 0f
    @Volatile var desiredWeather = initialWeather
    @Volatile var desiredTimeOfDay = initialTimeOfDay

    private var litShader: ShaderProgram? = null
    private var skyShader: ShaderProgram? = null
    private var simpleShader: ShaderProgram? = null

    private var runwayTex = 0
    private var groundTex = 0
    private var glassTex = 0

    private var aircraftMeshes: AircraftMeshSet? = null
    private var runwayMesh: GlMesh? = null
    private var terrainMesh: GlMesh? = null
    private var airportMeshes: SceneMeshes.AirportComplexMeshes? = null
    private var cloudMesh: GlMesh? = null
    private var ringMesh: GlMesh? = null
    private var cockpitFrame: GlMesh? = null
    private var throttleLeverMesh: GlMesh? = null
    private var yokeMesh: GlMesh? = null
    private var towerRadarMesh: GlMesh? = null
    private var followMeVanMesh: GlMesh? = null
    private var windsockMesh: GlMesh? = null
    private var unitCube: GlMesh? = null
    private var skyDome: GlMesh? = null
    private var rainMesh: GlMesh? = null

    private val cloudPositions = ArrayList<Triple<Float, Float, Float>>()

    // Reusable matrices to keep GC quiet at 60 fps
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val aircraftMatrix = FloatArray(16)
    private val subMatrix = FloatArray(16)
    private val skyVpMatrix = FloatArray(16)

    private var lastFrameNs = 0L
    private var telemetryAccum = 0f
    private var animClock = 0f
    private var smoothCamX = 0f
    private var smoothCamY = 12f
    private var smoothCamZ = 1400f
    private var camInitialized = false

    @Volatile private var pendingReset = false

    init {
        audioEngine.setEngineType(initialAircraft.engineType)
        val rng = Random(4242)
        for (i in 0 until 26) {
            val cx = (rng.nextFloat() - 0.5f) * 9000f
            val cy = 420f + rng.nextFloat() * 520f
            val cz = (rng.nextFloat() - 0.5f) * 9000f
            cloudPositions.add(Triple(cx, cy, cz))
        }
    }

    fun updateControls(controls: FlightControls) {
        physics.updateControls(controls)
    }

    fun requestReset() {
        pendingReset = true
    }

    fun buildSummaryNow(): FlightSummary = physics.buildCurrentSummary()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glClearColor(0.06f, 0.12f, 0.22f, 1f)

        litShader = ShaderProgram(ShaderProgram.LIT_VERT, ShaderProgram.LIT_FRAG)
        skyShader = ShaderProgram(ShaderProgram.SKY_VERT, ShaderProgram.SKY_FRAG)
        simpleShader = ShaderProgram(ShaderProgram.SIMPLE_VERT, ShaderProgram.SIMPLE_FRAG)

        runwayTex = ProceduralTextures.createRunwayTexture()
        groundTex = ProceduralTextures.createGroundDetailTexture()
        glassTex = ProceduralTextures.createTerminalGlassTexture()

        aircraftMeshes = SceneMeshes.buildAircraft(physics.aircraft)
        runwayMesh = SceneMeshes.buildRunwayMesh(physics.airport)
        terrainMesh = SceneMeshes.buildTerrainMesh(physics.airport)
        airportMeshes = SceneMeshes.buildAirportComplex(physics.airport)
        cloudMesh = SceneMeshes.buildCloudCluster()
        ringMesh = SceneMeshes.buildWaypointRing()
        cockpitFrame = SceneMeshes.buildCockpitFrame()
        throttleLeverMesh = SceneMeshes.buildThrottleLeverMesh()
        yokeMesh = SceneMeshes.buildYokeMesh()
        towerRadarMesh = SceneMeshes.buildTowerRadarMesh()
        followMeVanMesh = SceneMeshes.buildFollowMeVanMesh()
        windsockMesh = SceneMeshes.buildWindsockMesh()
        unitCube = SceneMeshes.buildUnitCube()
        skyDome = SceneMeshes.buildSkyDome()
        rainMesh = SceneMeshes.buildRainStreaks()

        lastFrameNs = System.nanoTime()
        camInitialized = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 56f, aspect, 0.35f, 18000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 0.016f else (now - lastFrameNs) / 1_000_000_000f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.05f)

        if (pendingReset) {
            pendingReset = false
            physics.reset()
            camInitialized = false
            orbitYawDeg = 0f
            orbitPitchDeg = 0f
        }

        physics.weather = desiredWeather
        physics.timeOfDay = desiredTimeOfDay

        if (!paused) {
            physics.step(dt)
            animClock += dt
        }

        // Update synthesized engine/wind/rain audio
        val tele = physics.snapshotTelemetry()
        audioEngine.updateState(
            throttle = if (paused) 0f else physics.controls.throttle,
            airspeedKts = if (paused) 0f else tele.speedKts,
            rainIntensity = if (paused) 0f else physics.weather.rainIntensity,
            stalling = !paused && tele.isStalling,
            onGround = tele.onGround
        )

        // Push telemetry to Compose HUD ~18 Hz
        telemetryAccum += dt
        if (telemetryAccum >= 0.055f) {
            telemetryAccum = 0f
            onTelemetryUpdate(tele)
        }

        val meshSet = aircraftMeshes ?: return
        val planeBaseY = physics.y + meshSet.groundClearanceY

        // Build aircraft world transform matrix
        Matrix.setIdentityM(aircraftMatrix, 0)
        Matrix.translateM(aircraftMatrix, 0, physics.x, planeBaseY, physics.z)
        Matrix.rotateM(aircraftMatrix, 0, -physics.yawRad * 57.2958f, 0f, 1f, 0f)
        Matrix.rotateM(aircraftMatrix, 0, physics.pitchRad * 57.2958f, 1f, 0f, 0f)
        Matrix.rotateM(aircraftMatrix, 0, -physics.rollRad * 57.2958f, 0f, 0f, 1f)

        // Compute camera position & look-at target based on active camera mode
        val camPos = FloatArray(3)
        val lookAt = FloatArray(3)
        val upVec = floatArrayOf(0f, 1f, 0f)

        val sinY = sin(physics.yawRad)
        val cosY = cos(physics.yawRad)

        when (cameraMode) {
            CameraMode.COCKPIT -> {
                val eyeLocal = floatArrayOf(0f, meshSet.cockpitY, meshSet.cockpitZ, 1f)
                val targetLocal = floatArrayOf(0f, meshSet.cockpitY - 0.12f, meshSet.cockpitZ - 40f, 1f)
                val upLocal = floatArrayOf(0f, 1f, 0f, 0f)
                val eyeWorld = FloatArray(4)
                val tgtWorld = FloatArray(4)
                val upWorld = FloatArray(4)
                Matrix.multiplyMV(eyeWorld, 0, aircraftMatrix, 0, eyeLocal, 0)
                Matrix.multiplyMV(tgtWorld, 0, aircraftMatrix, 0, targetLocal, 0)
                Matrix.multiplyMV(upWorld, 0, aircraftMatrix, 0, upLocal, 0)
                camPos[0] = eyeWorld[0]; camPos[1] = eyeWorld[1]; camPos[2] = eyeWorld[2]
                lookAt[0] = tgtWorld[0]; lookAt[1] = tgtWorld[1]; lookAt[2] = tgtWorld[2]
                upVec[0] = upWorld[0]; upVec[1] = upWorld[1]; upVec[2] = upWorld[2]
            }
            CameraMode.SIDE -> {
                val sideDist = meshSet.cameraChaseDist * 0.92f
                val tgtX = physics.x + cosY * sideDist
                val tgtY = planeBaseY + 2.8f
                val tgtZ = physics.z + sinY * sideDist
                camPos[0] = tgtX; camPos[1] = tgtY; camPos[2] = tgtZ
                lookAt[0] = physics.x; lookAt[1] = planeBaseY + 0.5f; lookAt[2] = physics.z
            }
            CameraMode.CINEMATIC -> {
                val orbit = animClock * 0.32f + orbitYawDeg * 0.01745f
                val dist = meshSet.cameraChaseDist * 1.18f
                camPos[0] = physics.x + sin(orbit) * dist
                camPos[1] = planeBaseY + meshSet.cameraChaseHeight * 0.85f + sin(animClock * 0.5f) * 3.5f
                camPos[2] = physics.z + cos(orbit) * dist
                lookAt[0] = physics.x; lookAt[1] = planeBaseY + 0.6f; lookAt[2] = physics.z
            }
            CameraMode.EXTERIOR -> {
                val extraYaw = orbitYawDeg * 0.017453f
                val effYaw = physics.yawRad + extraYaw
                val dist = meshSet.cameraChaseDist
                val pitchOff = (orbitPitchDeg.coerceIn(-18f, 38f) * 0.22f)
                val targetCamX = physics.x - sin(effYaw) * dist
                val targetCamY = (planeBaseY + meshSet.cameraChaseHeight + pitchOff).coerceAtLeast(1.8f)
                val targetCamZ = physics.z + cos(effYaw) * dist

                if (!camInitialized) {
                    smoothCamX = targetCamX; smoothCamY = targetCamY; smoothCamZ = targetCamZ
                    camInitialized = true
                } else {
                    val lerp = (dt * 7.2f).coerceAtMost(1f)
                    smoothCamX += (targetCamX - smoothCamX) * lerp
                    smoothCamY += (targetCamY - smoothCamY) * lerp
                    smoothCamZ += (targetCamZ - smoothCamZ) * lerp
                }
                camPos[0] = smoothCamX; camPos[1] = smoothCamY; camPos[2] = smoothCamZ
                lookAt[0] = physics.x + sinY * 8f
                lookAt[1] = planeBaseY + 1.0f
                lookAt[2] = physics.z - cosY * 8f
            }
        }

        Matrix.setLookAtM(viewMatrix, 0, camPos[0], camPos[1], camPos[2], lookAt[0], lookAt[1], lookAt[2], upVec[0], upVec[1], upVec[2])
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Atmosphere palette for Time of Day + Weather + Storm Lightning
        val atmos = computeAtmosphere(physics.timeOfDay, physics.weather, physics.lightningFlash)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // 1. Draw Sky Dome (depth write off)
        drawSkyDome(atmos)

        // 2. Configure Lit Shader
        val lit = litShader ?: return
        lit.use()
        val uMvp = lit.uniform("uMvp")
        val uModel = lit.uniform("uModel")
        val uSunDir = lit.uniform("uSunDir")
        val uSunColor = lit.uniform("uSunColor")
        val uAmbient = lit.uniform("uAmbientColor")
        val uFogColor = lit.uniform("uFogColor")
        val uFogDensity = lit.uniform("uFogDensity")
        val uCamPos = lit.uniform("uCamPos")
        val uUseTex = lit.uniform("uUseTexture")
        val uTex = lit.uniform("uTexture")
        val uSpec = lit.uniform("uSpecular")
        val uEmissive = lit.uniform("uEmissive")
        val uAlpha = lit.uniform("uAlpha")
        val aPos = lit.attrib("aPos")
        val aNorm = lit.attrib("aNormal")
        val aUv = lit.attrib("aUv")
        val aCol = lit.attrib("aColor")

        GLES20.glUniform3f(uSunDir, atmos.sunDir[0], atmos.sunDir[1], atmos.sunDir[2])
        GLES20.glUniform3f(uSunColor, atmos.sunCol[0], atmos.sunCol[1], atmos.sunCol[2])
        GLES20.glUniform3f(uAmbient, atmos.ambCol[0], atmos.ambCol[1], atmos.ambCol[2])
        GLES20.glUniform3f(uFogColor, atmos.horizonCol[0], atmos.horizonCol[1], atmos.horizonCol[2])
        GLES20.glUniform1f(uFogDensity, atmos.fogDensity)
        GLES20.glUniform3f(uCamPos, camPos[0], camPos[1], camPos[2])
        GLES20.glUniform1i(uTex, 0)

        fun drawMesh(
            mesh: GlMesh?,
            mat: FloatArray,
            texId: Int = 0,
            specular: Float = 0.08f,
            emissive: Float = 0f,
            alpha: Float = 1f
        ) {
            if (mesh == null) return
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, mat, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, mat, 0)
            if (texId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                GLES20.glUniform1f(uUseTex, 1f)
            } else {
                GLES20.glUniform1f(uUseTex, 0f)
            }
            GLES20.glUniform1f(uSpec, specular)
            GLES20.glUniform1f(uEmissive, emissive)
            GLES20.glUniform1f(uAlpha, alpha)
            mesh.draw(aPos, aNorm, aUv, aCol)
        }

        // Identity world matrix for static scenery
        Matrix.setIdentityM(modelMatrix, 0)

        // 3. Terrain Heightfield
        drawMesh(terrainMesh, modelMatrix, texId = groundTex, specular = 0.04f, emissive = 0f)

        // 4. Textured Runway Asphalt
        drawMesh(runwayMesh, modelMatrix, texId = runwayTex, specular = 0.16f, emissive = 0f)

        // 5. Airport Buildings, Terminals, Tower, Lights
        val ap = airportMeshes
        if (ap != null) {
            drawMesh(ap.concreteAndBuildings, modelMatrix, specular = 0.10f)
            val nightGlow = if (physics.timeOfDay == TimeOfDay.NIGHT) 0.72f else if (physics.timeOfDay == TimeOfDay.SUNSET) 0.35f else 0.10f
            drawMesh(ap.glassTerminals, modelMatrix, texId = glassTex, specular = 0.45f, emissive = nightGlow)
            val lightGlow = if (physics.timeOfDay == TimeOfDay.NIGHT) 1.35f else 0.85f
            drawMesh(ap.lightsWhite, modelMatrix, emissive = lightGlow)
            val blink = 0.65f + 0.35f * sin(animClock * 4.5f)
            drawMesh(ap.lightsAmber, modelMatrix, emissive = lightGlow * blink)

            // Dynamic PAPI lights (4 lights left of runway threshold turning red/white by glideslope)
            drawPapiLights(tele.papiRatio, ::drawMesh)

            // Animated airport ground props (radar dish, windsock + pole, patrolling follow-me van)
            drawAirportAnimatedProps(::drawMesh)
        }

        // 6. Draw 3D Aircraft (hidden fuselage in cockpit mode so windshield stays crystal clear)
        if (cameraMode != CameraMode.COCKPIT) {
            if (customAircraftMesh != null) {
                drawMesh(customAircraftMesh, aircraftMatrix, specular = 0.42f, emissive = 0.05f)
            } else {
                drawMesh(meshSet.body, aircraftMatrix, specular = 0.48f, emissive = 0.04f)

                // Animated Flaps
                val flapDeg = -physics.controls.flapsLevel * 12f
                Matrix.setIdentityM(subMatrix, 0)
                Matrix.multiplyMM(subMatrix, 0, aircraftMatrix, 0, subMatrix, 0)
                Matrix.rotateM(subMatrix, 0, flapDeg, 1f, 0f, 0f)
                drawMesh(meshSet.flapsLeft, subMatrix, specular = 0.25f)
                drawMesh(meshSet.flapsRight, subMatrix, specular = 0.25f)

                // Animated Retractable Landing Gear
                if (physics.gearProgress > 0.04f) {
                    Matrix.setIdentityM(subMatrix, 0)
                    Matrix.translateM(subMatrix, 0, 0f, (1f - physics.gearProgress) * 1.4f, 0f)
                    Matrix.scaleM(subMatrix, 0, 1f, physics.gearProgress.coerceAtLeast(0.1f), 1f)
                    val gearWorld = FloatArray(16)
                    Matrix.multiplyMM(gearWorld, 0, aircraftMatrix, 0, subMatrix, 0)
                    drawMesh(meshSet.gear, gearWorld, specular = 0.15f)
                }

                // Spinning Propellers
                if (meshSet.propeller != null) {
                    val deg = physics.propAngleRad * 57.2958f
                    for (pos in meshSet.propPositions) {
                        val local = FloatArray(16)
                        val world = FloatArray(16)
                        Matrix.setIdentityM(local, 0)
                        Matrix.translateM(local, 0, pos.first, pos.second, pos.third)
                        Matrix.rotateM(local, 0, deg, 0f, 0f, 1f)
                        Matrix.multiplyMM(world, 0, aircraftMatrix, 0, local, 0)
                        drawMesh(meshSet.propeller, world, specular = 0.35f)
                    }
                }
            }

            // Blinking Nav & Strobe Lights
            val strobeGlow = if (((animClock * 1.6f) % 1f) < 0.18f) 1.8f else 0.9f
            drawMesh(meshSet.navLights, aircraftMatrix, emissive = strobeGlow)
        } else {
            // Cockpit interior pillars + animated dual-horn yoke + throttle levers
            drawCockpitInterior(meshSet, ::drawMesh)
        }

        // 7. Mission Waypoint Rings
        if (physics.mode == GameMode.MISSIONS) {
            for (gate in physics.gates) {
                if (gate.passed) continue
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, gate.x, gate.y, gate.z)
                Matrix.rotateM(modelMatrix, 0, animClock * 42f + gate.index * 30f, 0f, 0f, 1f)
                drawMesh(ringMesh, modelMatrix, emissive = 1.1f, alpha = 0.85f)
            }
        }

        // 8. Volumetric 3D Cloud Bank
        val cloudCount = (cloudPositions.size * physics.weather.cloudDensity).toInt().coerceAtLeast(5)
        GLES20.glDepthMask(false)
        for (i in 0 until cloudCount) {
            val cp = cloudPositions[i]
            val driftX = ((cp.first + animClock * 8f + 4500f) % 9000f) - 4500f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, driftX, cp.second, cp.third)
            val s = 1.0f + (i % 3) * 0.35f
            Matrix.scaleM(modelMatrix, 0, s, s * 0.75f, s)
            val cloudEmissive = if (physics.timeOfDay == TimeOfDay.NIGHT) 0.05f else 0.22f
            drawMesh(cloudMesh, modelMatrix, specular = 0f, emissive = cloudEmissive, alpha = 0.62f)
        }
        GLES20.glDepthMask(true)

        // 9. Falling 3D Rain Streaks
        if (physics.weather.rainIntensity > 0.1f) {
            drawRain(camPos)
        }
    }

    private fun drawSkyDome(atmos: Atmosphere) {
        val sky = skyShader ?: return
        val dome = skyDome ?: return
        GLES20.glDepthMask(false)
        sky.use()
        // Remove translation from view matrix so sky stays infinitely far
        val rotOnlyView = viewMatrix.copyOf()
        rotOnlyView[12] = 0f; rotOnlyView[13] = 0f; rotOnlyView[14] = 0f
        Matrix.multiplyMM(skyVpMatrix, 0, projMatrix, 0, rotOnlyView, 0)

        GLES20.glUniformMatrix4fv(sky.uniform("uVp"), 1, false, skyVpMatrix, 0)
        GLES20.glUniform3f(sky.uniform("uZenithColor"), atmos.zenithCol[0], atmos.zenithCol[1], atmos.zenithCol[2])
        GLES20.glUniform3f(sky.uniform("uHorizonColor"), atmos.horizonCol[0], atmos.horizonCol[1], atmos.horizonCol[2])
        GLES20.glUniform3f(sky.uniform("uSunDir"), atmos.sunDir[0], atmos.sunDir[1], atmos.sunDir[2])
        GLES20.glUniform3f(sky.uniform("uSunColor"), atmos.sunCol[0], atmos.sunCol[1], atmos.sunCol[2])
        GLES20.glUniform1f(sky.uniform("uNightAmount"), atmos.nightAmount)

        val aPos = sky.attrib("aPos")
        dome.buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12 * 4, dome.buffer)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, dome.vertexCount)
        GLES20.glDepthMask(true)
    }

    private fun drawPapiLights(
        papiRatio: Float,
        draw: (GlMesh?, FloatArray, Int, Float, Float, Float) -> Unit
    ) {
        val cube = unitCube ?: return
        val hw = physics.airport.runwayWidthM * 0.5f
        val hl = physics.airport.runwayLengthM * 0.5f
        val pz = hl - 310f
        // 4 bulbs: ratio < 0.25 -> 4 red, 0.25..0.4 -> 3R 1W, 0.4..0.6 -> 2R 2W (ideal!), 0.6..0.75 -> 1R 3W, > 0.75 -> 4W
        val whiteCount = when {
            papiRatio > 0.78f -> 4
            papiRatio > 0.60f -> 3
            papiRatio > 0.40f -> 2
            papiRatio > 0.22f -> 1
            else -> 0
        }
        val shader = simpleShader ?: return
        shader.use()
        val uMvp = shader.uniform("uMvp")
        val aPos = shader.attrib("aPos")
        val aCol = shader.attrib("aColor")

        for (i in 0 until 4) {
            val isWhite = i < whiteCount
            val px = -hw - 16f - i * 8.5f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, px, 2.2f, pz)
            Matrix.scaleM(modelMatrix, 0, 3.8f, 2.8f, 2.8f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

            cube.buffer.position(0)
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12 * 4, cube.buffer)
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glDisableVertexAttribArray(aCol)
            if (isWhite) {
                GLES20.glVertexAttrib4f(aCol, 1f, 0.96f, 0.85f, 1f)
            } else {
                GLES20.glVertexAttrib4f(aCol, 1f, 0.14f, 0.12f, 1f)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cube.vertexCount)
        }
        // Re-bind lit shader for subsequent draws
        litShader?.use()
    }

    private fun drawCockpitInterior(
        meshSet: AircraftMeshSet,
        draw: (GlMesh?, FloatArray, Int, Float, Float, Float) -> Unit
    ) {
        val local = FloatArray(16)
        val world = FloatArray(16)
        Matrix.setIdentityM(local, 0)
        Matrix.translateM(local, 0, 0f, meshSet.cockpitY, meshSet.cockpitZ)
        Matrix.multiplyMM(world, 0, aircraftMatrix, 0, local, 0)
        draw(cockpitFrame, world, 0, 0.12f, 0.02f, 1f)

        // Animated yoke rotating with roll & shifting with pitch
        val yokeLocal = FloatArray(16)
        val yokeWorld = FloatArray(16)
        Matrix.setIdentityM(yokeLocal, 0)
        Matrix.translateM(
            yokeLocal, 0, 0f,
            meshSet.cockpitY - 0.34f,
            meshSet.cockpitZ - 0.92f + physics.controls.pitchInput * 0.10f
        )
        Matrix.rotateM(yokeLocal, 0, -physics.controls.rollInput * 42f, 0f, 0f, 1f)
        Matrix.multiplyMM(yokeWorld, 0, aircraftMatrix, 0, yokeLocal, 0)
        draw(yokeMesh, yokeWorld, 0, 0.2f, 0.04f, 1f)

        // Animated throttle quadrant levers mounted on the central pedestal
        val throttleLocal = FloatArray(16)
        val throttleWorld = FloatArray(16)
        Matrix.setIdentityM(throttleLocal, 0)
        Matrix.translateM(throttleLocal, 0, 0f, meshSet.cockpitY - 0.58f, meshSet.cockpitZ - 0.80f)
        Matrix.rotateM(throttleLocal, 0, 26f - physics.controls.throttle * 52f, 1f, 0f, 0f)
        Matrix.multiplyMM(throttleWorld, 0, aircraftMatrix, 0, throttleLocal, 0)
        draw(throttleLeverMesh, throttleWorld, 0, 0.35f, 0.06f, 1f)
    }

    private fun drawAirportAnimatedProps(
        draw: (GlMesh?, FloatArray, Int, Float, Float, Float) -> Unit
    ) {
        val hw = physics.airport.runwayWidthM * 0.5f
        val hl = physics.airport.runwayLengthM * 0.5f

        // Spinning radar bar atop the control tower
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, hw + 260f, 82.6f, -390f)
        Matrix.rotateM(modelMatrix, 0, animClock * 48f, 0f, 1f, 0f)
        draw(towerRadarMesh, modelMatrix, 0, 0.32f, 0.08f, 1f)

        // Windsock mast and swaying windsock near the runway threshold
        val wsX = -hw - 26f
        val wsZ = hl - 180f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wsX, 4.75f, wsZ)
        Matrix.scaleM(modelMatrix, 0, 0.45f, 9.5f, 0.45f)
        draw(unitCube, modelMatrix, 0, 0.25f, 0.02f, 1f)

        val windSway = sin(animClock * 2.2f) * (6f + physics.weather.windKts * 0.35f)
        val sockDroop = (16f - physics.weather.windKts * 0.65f).coerceIn(2f, 18f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wsX, 9.5f, wsZ)
        Matrix.rotateM(modelMatrix, 0, 32f + windSway, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, sockDroop, 1f, 0f, 0f)
        draw(windsockMesh, modelMatrix, 0, 0.12f, 0.06f, 1f)

        // Animated Follow-Me van patrolling the parallel taxiway
        val patrolPhase = animClock * 0.075f
        val vanZ = sin(patrolPhase) * (hl * 0.36f)
        val vanHeadingDeg = if (cos(patrolPhase) < 0f) 0f else 180f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, hw + 95f, 0.12f, vanZ)
        Matrix.rotateM(modelMatrix, 0, vanHeadingDeg, 0f, 1f, 0f)
        draw(followMeVanMesh, modelMatrix, 0, 0.35f, 0.14f, 1f)
    }

    private fun drawRain(camPos: FloatArray) {
        val s = simpleShader ?: return
        val rain = rainMesh ?: return
        s.use()
        val uMvp = s.uniform("uMvp")
        val aPos = s.attrib("aPos")
        val aCol = s.attrib("aColor")

        val dropOffsetY = (animClock * 46f) % 40f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camPos[0], camPos[1] - dropOffsetY + 20f, camPos[2])
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        rain.draw(aPos, -1, -1, aCol, GLES20.GL_LINES)
    }

    private data class Atmosphere(
        val zenithCol: FloatArray,
        val horizonCol: FloatArray,
        val sunDir: FloatArray,
        val sunCol: FloatArray,
        val ambCol: FloatArray,
        val fogDensity: Float,
        val nightAmount: Float
    )

    private fun computeAtmosphere(tod: TimeOfDay, weather: WeatherPreset, flash: Float): Atmosphere {
        val overcast = (weather.cloudDensity - 0.35f).coerceIn(0f, 1f) * 0.65f
        val (zen, hor, sunD, sunC, ambC, night) = when (tod) {
            TimeOfDay.DAY -> AtmosTuple(
                floatArrayOf(0.11f, 0.39f, 0.78f),
                floatArrayOf(0.62f, 0.78f, 0.93f),
                floatArrayOf(0.45f, 0.72f, -0.52f),
                floatArrayOf(1.0f, 0.96f, 0.88f),
                floatArrayOf(0.46f, 0.52f, 0.62f),
                0f
            )
            TimeOfDay.SUNSET -> AtmosTuple(
                floatArrayOf(0.11f, 0.16f, 0.38f),
                floatArrayOf(0.95f, 0.52f, 0.27f),
                floatArrayOf(-0.35f, 0.18f, -0.92f),
                floatArrayOf(1.0f, 0.64f, 0.34f),
                floatArrayOf(0.44f, 0.32f, 0.36f),
                0.35f
            )
            TimeOfDay.NIGHT -> AtmosTuple(
                floatArrayOf(0.02f, 0.04f, 0.10f),
                floatArrayOf(0.08f, 0.13f, 0.22f),
                floatArrayOf(0.32f, 0.58f, -0.74f),
                floatArrayOf(0.55f, 0.68f, 0.88f),
                floatArrayOf(0.16f, 0.22f, 0.32f),
                1.0f
            )
        }
        val stormTint = floatArrayOf(0.36f, 0.41f, 0.48f)
        for (i in 0..2) {
            zen[i] = (zen[i] * (1f - overcast) + stormTint[i] * overcast + flash * 0.55f).coerceIn(0f, 1f)
            hor[i] = (hor[i] * (1f - overcast) + stormTint[i] * overcast + flash * 0.65f).coerceIn(0f, 1f)
            ambC[i] = (ambC[i] + flash * 0.45f).coerceIn(0f, 1f)
        }
        val baseFog = when (weather) {
            WeatherPreset.CLEAR -> 0.00014f
            WeatherPreset.OVERCAST -> 0.00024f
            WeatherPreset.RAIN -> 0.00038f
            WeatherPreset.STORM -> 0.00050f
        }
        return Atmosphere(zen, hor, sunD, sunC, ambC, baseFog, night * (1f - overcast * 0.6f))
    }

    private data class AtmosTuple(
        val zenith: FloatArray,
        val horizon: FloatArray,
        val sunDir: FloatArray,
        val sunCol: FloatArray,
        val ambCol: FloatArray,
        val night: Float
    )
}
