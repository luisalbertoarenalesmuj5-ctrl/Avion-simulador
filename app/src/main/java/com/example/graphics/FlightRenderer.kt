package com.example.graphics

import android.content.Context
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class FlightRenderer(
    private val context: Context,
    initialAircraft: AircraftSpec,
    initialAirport: AirportSpec,
    initialMode: GameMode,
    initialWeather: WeatherPreset,
    initialTimeOfDay: TimeOfDay,
    private val audioEngine: FlightAudioEngine,
    private val onTelemetryUpdate: (FlightTelemetry) -> Unit,
    private val onFlightCompleted: (FlightSummary) -> Unit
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
    private var texQuadShader: ShaderProgram? = null

    private var runwayTex = 0
    private var groundTex = 0
    private var glassTex = 0
    private var shadowTex = 0

    private var aircraftMeshes: AircraftMeshSet? = null
    private var glbAircraft: LoadedGlbModel? = null
    private var glbParkedA320: LoadedGlbModel? = null
    private var glbParkedB787: LoadedGlbModel? = null
    private var glbHelicopter: LoadedGlbModel? = null
    private var glbEvtol: LoadedGlbModel? = null
    private var glbDrone: LoadedGlbModel? = null
    private var glbBalloon: LoadedGlbModel? = null
    private var glbWoodTower: LoadedGlbModel? = null
    private var glbServiceTruck: LoadedGlbModel? = null
    private var pilotHuman: SkinnedGlbModel? = null
    private var crewHuman: SkinnedGlbModel? = null
    private var runwayMesh: GlMesh? = null
    private var terrainMesh: GlMesh? = null
    private var airportMeshes: SceneMeshes.AirportComplexMeshes? = null
    private var cloudMesh: GlMesh? = null
    private var shadowQuad: GlMesh? = null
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

    // Wingtip contrail / vortex history buffers (zero-GC pre-allocated)
    private val maxTrailPts = 36
    private val leftTrail = Array(maxTrailPts) { FloatArray(3) }
    private val rightTrail = Array(maxTrailPts) { FloatArray(3) }
    private var trailCount = 0
    private var trailAccum = 0f
    private val trailBuf: java.nio.FloatBuffer = java.nio.ByteBuffer
        .allocateDirect(maxTrailPts * 7 * 4)
        .order(java.nio.ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Reusable matrices to keep GC quiet at 60 fps
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val aircraftMatrix = FloatArray(16)
    private val subMatrix = FloatArray(16)
    private val skyVpMatrix = FloatArray(16)

    private var surfaceAspect = 16f / 9f
    private var currentFov = 55f
    private var lastFrameNs = 0L
    private var telemetryAccum = 0f
    private var animClock = 0f
    private var smoothCamX = 0f
    private var smoothCamY = 12f
    private var smoothCamZ = 1400f
    private var camInitialized = false

    @Volatile private var pendingReset = false

    // On-foot 3D human pilot state (exit / walk / run / inspect / board aircraft)
    @Volatile var onFoot = false
        private set
    @Volatile private var walkStickX = 0f
    @Volatile private var walkStickY = 0f
    @Volatile private var walkSprinting = false
    private var pilotX = 0f
    private var pilotY = 0f
    private var pilotZ = 0f
    private var pilotYawRad = 0f
    private var pilotSpeed = 0f
    private var pilotCamInitialized = false
    private var smoothPilotCamX = 0f
    private var smoothPilotCamY = 2.5f
    private var smoothPilotCamZ = 0f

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

    fun updateWalkInput(stickX: Float, stickY: Float, sprinting: Boolean) {
        walkStickX = stickX.coerceIn(-1f, 1f)
        walkStickY = stickY.coerceIn(-1f, 1f)
        walkSprinting = sprinting
    }

    fun toggleOnFoot() {
        if (!onFoot) {
            val speedKts = FlightPhysicsEngine.msToKts(physics.speedMs)
            if (!physics.onGround || speedKts > 15f) {
                physics.showAlert("DETÉN EL AVIÓN PARA SALIR", 2.2f)
                return
            }
            val sideOffset = (physics.aircraft.wingspanM * 0.32f + 4.0f).coerceIn(6f, 18f)
            val cosY = cos(physics.yawRad)
            val sinY = sin(physics.yawRad)
            // Step out beside the left wing/door facing the airport apron
            pilotX = physics.x - cosY * sideOffset
            pilotZ = physics.z - sinY * sideOffset
            pilotY = FlightPhysicsEngine.getTerrainHeight(pilotX, pilotZ, physics.airport)
            pilotYawRad = physics.yawRad + 0.55f
            orbitYawDeg = pilotYawRad * 57.2958f
            orbitPitchDeg = 8f
            pilotSpeed = 0f
            pilotCamInitialized = false
            onFoot = true
            physics.controls = physics.controls.copy(throttle = 0f, brakes = true, pitchInput = 0f, rollInput = 0f, yawInput = 0f)
            physics.showAlert("A PIE — EXPLORA O VUELVE AL AVIÓN", 2.8f)
        } else {
            val dist = pilotDistanceToAircraft()
            val boardRadius = (physics.aircraft.wingspanM * 0.6f + 12f).coerceIn(18f, 38f)
            if (dist > boardRadius) {
                physics.showAlert("ACÉRCATE AL AVIÓN (${dist.toInt()}m)", 2.0f)
                return
            }
            onFoot = false
            walkStickX = 0f
            walkStickY = 0f
            walkSprinting = false
            orbitYawDeg = 0f
            orbitPitchDeg = 0f
            camInitialized = false
            physics.showAlert("EN CABINA — LISTO PARA VOLAR", 2.2f)
        }
    }

    private fun pilotDistanceToAircraft(): Float {
        val dx = pilotX - physics.x
        val dz = pilotZ - physics.z
        return sqrt(dx * dx + dz * dz)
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
        texQuadShader = ShaderProgram(ShaderProgram.TEX_QUAD_VERT, ShaderProgram.TEX_QUAD_FRAG)

        runwayTex = ProceduralTextures.createRunwayTexture(physics.airport.runwayLabel)
        groundTex = ProceduralTextures.createGroundDetailTexture()
        glassTex = ProceduralTextures.createTerminalGlassTexture()
        shadowTex = ProceduralTextures.createContactShadowTexture()

        aircraftMeshes = SceneMeshes.buildAircraft(physics.aircraft)
        // Load real downloaded 3D .GLB aircraft & airport assets (CC BY 4.0 & Apache 2.0)
        glbAircraft = Bundled3DAssets.aircraftAssetForId(physics.aircraft.id)?.let {
            ModelLoader.loadGlbFromAsset(context, it, alignBottomToZero = true)
        }
        glbParkedA320 = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.parkedAirlinerA320, alignBottomToZero = true)
        glbParkedB787 = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.parkedAirlinerB787, alignBottomToZero = true)
        glbHelicopter = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.parkedHelicopter, alignBottomToZero = true)
        glbEvtol = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.parkedEvtol, alignBottomToZero = true)
        glbDrone = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.patrolDrone, alignBottomToZero = true)
        glbBalloon = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.hotAirBalloon, alignBottomToZero = true)
        glbWoodTower = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.lookoutTower, alignBottomToZero = true)
        glbServiceTruck = ModelLoader.loadGlbFromAsset(context, Bundled3DAssets.airportServiceTruck, alignBottomToZero = true)
        pilotHuman = SkinnedGlbModel.loadFromAsset(context, Bundled3DAssets.PILOT_HUMAN_ASSET)
        crewHuman = SkinnedGlbModel.loadFromAsset(context, Bundled3DAssets.PILOT_HUMAN_ASSET)?.apply {
            updateAnimation(0.4f, "Idle")
        }

        runwayMesh = SceneMeshes.buildRunwayMesh(physics.airport)
        terrainMesh = SceneMeshes.buildTerrainMesh(physics.airport)
        airportMeshes = SceneMeshes.buildAirportComplex(physics.airport)
        cloudMesh = SceneMeshes.buildCloudCluster()
        shadowQuad = SceneMeshes.buildShadowQuad()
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

        trailCount = 0
        lastFrameNs = System.nanoTime()
        camInitialized = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        surfaceAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, currentFov, surfaceAspect, 0.35f, 20000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 0.016f else (now - lastFrameNs) / 1_000_000_000f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.05f)

        if (pendingReset) {
            pendingReset = false
            onFoot = false
            walkStickX = 0f
            walkStickY = 0f
            walkSprinting = false
            pilotCamInitialized = false
            physics.reset()
            camInitialized = false
            trailCount = 0
            orbitYawDeg = 0f
            orbitPitchDeg = 0f
        }

        physics.weather = desiredWeather
        physics.timeOfDay = desiredTimeOfDay

        if (!paused) {
            if (!onFoot) {
                physics.step(dt)
            } else {
                stepPilotOnFoot(dt)
            }
            animClock += dt
        }

        // Update synthesized engine/wind/rain audio
        val baseTele = physics.snapshotTelemetry()
        val pDist = if (onFoot) pilotDistanceToAircraft() else 0f
        val boardRadius = (physics.aircraft.wingspanM * 0.6f + 12f).coerceIn(18f, 38f)
        val tele = baseTele.copy(
            onFoot = onFoot,
            pilotDistToAircraftM = pDist,
            canBoard = onFoot && pDist <= boardRadius
        )
        audioEngine.updateState(
            throttle = if (paused || onFoot) 0f else physics.controls.throttle,
            airspeedKts = if (paused || onFoot) 0f else tele.speedKts,
            rainIntensity = if (paused) 0f else physics.weather.rainIntensity,
            stalling = !paused && !onFoot && tele.isStalling,
            onGround = onFoot || tele.onGround
        )

        // Push telemetry to Compose HUD ~18 Hz
        telemetryAccum += dt
        if (telemetryAccum >= 0.055f) {
            telemetryAccum = 0f
            onTelemetryUpdate(tele)
        }

        val meshSet = aircraftMeshes ?: return
        val activeGlb = glbAircraft
        val planeBaseY = if (activeGlb != null) physics.y else physics.y + meshSet.groundClearanceY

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

        if (onFoot) {
            val camYaw = orbitYawDeg * 0.017453f
            val dist = 5.4f
            val pitchOff = (orbitPitchDeg.coerceIn(-12f, 36f) * 0.09f)
            val tgtX = pilotX - sin(camYaw) * dist
            val tgtY = (pilotY + 2.15f + pitchOff).coerceAtLeast(1.1f)
            val tgtZ = pilotZ + cos(camYaw) * dist
            if (!pilotCamInitialized) {
                smoothPilotCamX = tgtX; smoothPilotCamY = tgtY; smoothPilotCamZ = tgtZ
                pilotCamInitialized = true
            } else {
                val lerp = (dt * 9.5f).coerceAtMost(1f)
                smoothPilotCamX += (tgtX - smoothPilotCamX) * lerp
                smoothPilotCamY += (tgtY - smoothPilotCamY) * lerp
                smoothPilotCamZ += (tgtZ - smoothPilotCamZ) * lerp
            }
            camPos[0] = smoothPilotCamX; camPos[1] = smoothPilotCamY; camPos[2] = smoothPilotCamZ
            lookAt[0] = pilotX
            lookAt[1] = pilotY + 1.32f
            lookAt[2] = pilotZ
        } else {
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
        }

        // Dynamic speed-based camera FOV (subtle wide-angle exhilaration at high speeds)
        val speedNorm = if (onFoot) 0f else (tele.speedKts / physics.aircraft.maxSpeedKts.coerceAtLeast(120f)).coerceIn(0f, 1f)
        val targetFov = when {
            onFoot -> if (pilotSpeed > 6f) 60f else 56f
            cameraMode == CameraMode.COCKPIT -> 58f + speedNorm * 4f
            else -> 53f + speedNorm * 10f
        }
        currentFov += (targetFov - currentFov) * (dt * 4f).coerceAtMost(1f)
        Matrix.perspectiveM(projMatrix, 0, currentFov, surfaceAspect, 0.35f, 20000f)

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
        val uGroundBounce = lit.uniform("uGroundBounceColor")
        val uFogColor = lit.uniform("uFogColor")
        val uFogDensity = lit.uniform("uFogDensity")
        val uCamPos = lit.uniform("uCamPos")
        val uUseTex = lit.uniform("uUseTexture")
        val uTex = lit.uniform("uTexture")
        val uSpec = lit.uniform("uSpecular")
        val uFresnel = lit.uniform("uFresnel")
        val uEmissive = lit.uniform("uEmissive")
        val uAlpha = lit.uniform("uAlpha")
        val aPos = lit.attrib("aPos")
        val aNorm = lit.attrib("aNormal")
        val aUv = lit.attrib("aUv")
        val aCol = lit.attrib("aColor")

        GLES20.glUniform3f(uSunDir, atmos.sunDir[0], atmos.sunDir[1], atmos.sunDir[2])
        GLES20.glUniform3f(uSunColor, atmos.sunCol[0], atmos.sunCol[1], atmos.sunCol[2])
        GLES20.glUniform3f(uAmbient, atmos.ambCol[0], atmos.ambCol[1], atmos.ambCol[2])
        GLES20.glUniform3f(uGroundBounce, atmos.groundBounceCol[0], atmos.groundBounceCol[1], atmos.groundBounceCol[2])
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
            alpha: Float = 1f,
            fresnel: Float = 0.14f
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
            GLES20.glUniform1f(uFresnel, fresnel)
            GLES20.glUniform1f(uEmissive, emissive)
            GLES20.glUniform1f(uAlpha, alpha)
            mesh.draw(aPos, aNorm, aUv, aCol)
        }

        // Identity world matrix for static scenery
        Matrix.setIdentityM(modelMatrix, 0)

        // 3. Terrain Heightfield (slight specular glint on coastal water)
        val terrainSpec = if (physics.airport.waterEnabled) 0.16f else 0.05f
        drawMesh(terrainMesh, modelMatrix, texId = groundTex, specular = terrainSpec, emissive = 0f, fresnel = 0.06f)

        // 4. High-Resolution Textured Runway Asphalt (rain increases glossy wet sheen!)
        val wetSpec = 0.18f + physics.weather.rainIntensity * 0.65f
        drawMesh(runwayMesh, modelMatrix, texId = runwayTex, specular = wetSpec, emissive = 0f, fresnel = 0.12f + physics.weather.rainIntensity * 0.28f)

        // 5. Dynamic Contact Ground Shadow directly underneath aircraft (and pilot when on foot)
        drawGroundContactShadow(physics.x, physics.y, physics.z, physics.yawRad, physics.aircraft.wingspanM)
        if (onFoot) {
            drawGroundContactShadow(pilotX, 0.05f, pilotZ, pilotYawRad, 1.4f)
        }
        lit.use()

        // 6. Airport Buildings, Terminals, Tower, Lights
        val ap = airportMeshes
        if (ap != null) {
            drawMesh(ap.concreteAndBuildings, modelMatrix, specular = 0.14f, fresnel = 0.10f)
            val nightGlow = if (physics.timeOfDay == TimeOfDay.NIGHT) 0.85f else if (physics.timeOfDay == TimeOfDay.SUNSET) 0.42f else 0.12f
            drawMesh(ap.glassTerminals, modelMatrix, texId = glassTex, specular = 0.72f, emissive = nightGlow, fresnel = 0.45f)
            val lightGlow = if (physics.timeOfDay == TimeOfDay.NIGHT) 1.55f else 0.92f
            drawMesh(ap.lightsWhite, modelMatrix, emissive = lightGlow, fresnel = 0f)
            val blink = 0.65f + 0.35f * sin(animClock * 4.5f)
            drawMesh(ap.lightsAmber, modelMatrix, emissive = lightGlow * blink, fresnel = 0f)

            // Dynamic PAPI lights (4 lights left of runway threshold turning red/white by glideslope)
            drawPapiLights(tele.papiRatio) { m, mat, t, sp, em, al -> drawMesh(m, mat, t, sp, em, al, 0f) }

            // Sequential "Running Rabbit" approach centerline strobe lights
            drawApproachStrobeSequence()
            lit.use()

            // Animated airport ground props (radar dish, windsock + pole, real parked airliners, heli, eVTOL, drone, balloon, tower, truck)
            drawAirportAnimatedProps { m, mat, t, sp, em, al -> drawMesh(m, mat, t, sp, em, al, 0.28f) }

            // Standing ground crew near apron jetbridge & helipad (real rigged 3D humans)
            crewHuman?.let { crew ->
                val hw = physics.airport.runwayWidthM * 0.5f
                drawSkinnedHuman(crew, hw + 178f, 0f, -162f, -1.2f, uMvp, uModel, uUseTex, uTex, uSpec, uFresnel, uEmissive, uAlpha, aPos, aNorm, aUv, aCol)
                drawSkinnedHuman(crew, hw + 108f, 0f, 248f, -1.8f, uMvp, uModel, uUseTex, uTex, uSpec, uFresnel, uEmissive, uAlpha, aPos, aNorm, aUv, aCol)
            }
        }

        // 7. Update & Draw Wingtip Contrails / Vortex Ribbons
        if (!paused && !onFoot) {
            updateContrails(dt, tele.speedKts, physics.aircraft.wingspanM * 0.46f)
        }

        // 8. Draw 3D Aircraft (always visible when on foot so pilot can walk around & board it!)
        if (onFoot || cameraMode != CameraMode.COCKPIT) {
            if (activeGlb != null) {
                for (sub in activeGlb.subMeshes) {
                    drawMesh(
                        sub.mesh, aircraftMatrix,
                        texId = sub.glTextureId,
                        specular = 0.64f,
                        emissive = 0.05f,
                        fresnel = 0.38f
                    )
                }
            } else {
                drawMesh(meshSet.body, aircraftMatrix, specular = 0.68f, emissive = 0.05f, fresnel = 0.38f)

                // Animated Flaps
                val flapDeg = -physics.controls.flapsLevel * 12f
                Matrix.setIdentityM(subMatrix, 0)
                Matrix.multiplyMM(subMatrix, 0, aircraftMatrix, 0, subMatrix, 0)
                Matrix.rotateM(subMatrix, 0, flapDeg, 1f, 0f, 0f)
                drawMesh(meshSet.flapsLeft, subMatrix, specular = 0.35f, fresnel = 0.22f)
                drawMesh(meshSet.flapsRight, subMatrix, specular = 0.35f, fresnel = 0.22f)

                // Animated Retractable Landing Gear
                if (physics.gearProgress > 0.04f) {
                    Matrix.setIdentityM(subMatrix, 0)
                    Matrix.translateM(subMatrix, 0, 0f, (1f - physics.gearProgress) * 1.4f, 0f)
                    Matrix.scaleM(subMatrix, 0, 1f, physics.gearProgress.coerceAtLeast(0.1f), 1f)
                    val gearWorld = FloatArray(16)
                    Matrix.multiplyMM(gearWorld, 0, aircraftMatrix, 0, subMatrix, 0)
                    drawMesh(meshSet.gear, gearWorld, specular = 0.22f, fresnel = 0.12f)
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
                        drawMesh(meshSet.propeller, world, specular = 0.45f, fresnel = 0.18f)
                    }
                }
            }

            // Blinking Nav & Strobe Lights
            val strobeGlow = if (((animClock * 1.6f) % 1f) < 0.18f) 2.1f else 0.95f
            drawMesh(meshSet.navLights, aircraftMatrix, emissive = strobeGlow, fresnel = 0f)

            // Draw live fading wingtip vortex trails behind the wings
            drawContrails()
            lit.use()
        } else {
            // Cockpit interior pillars + animated dual-horn yoke + throttle levers
            drawCockpitInterior(meshSet) { m, mat, t, sp, em, al -> drawMesh(m, mat, t, sp, em, al, 0.20f) }
        }

        // 8b. Draw Real Animated 3D Human Pilot Avatar when on foot
        if (onFoot) {
            pilotHuman?.let { avatar ->
                drawSkinnedHuman(avatar, pilotX, pilotY, pilotZ, pilotYawRad, uMvp, uModel, uUseTex, uTex, uSpec, uFresnel, uEmissive, uAlpha, aPos, aNorm, aUv, aCol)
            }
        }

        // 9. Mission Waypoint Rings
        if (physics.mode == GameMode.MISSIONS) {
            for (gate in physics.gates) {
                if (gate.passed) continue
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, gate.x, gate.y, gate.z)
                Matrix.rotateM(modelMatrix, 0, animClock * 42f + gate.index * 30f, 0f, 0f, 1f)
                drawMesh(ringMesh, modelMatrix, emissive = 1.25f, alpha = 0.88f, fresnel = 0.35f)
            }
        }

        // 10. Sculpted Smooth 3D Volumetric Cumulus Cloud Bank
        val cloudCount = (cloudPositions.size * physics.weather.cloudDensity).toInt().coerceAtLeast(6)
        GLES20.glDepthMask(false)
        for (i in 0 until cloudCount) {
            val cp = cloudPositions[i]
            val driftX = ((cp.first + animClock * 8f + 4500f) % 9000f) - 4500f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, driftX, cp.second, cp.third)
            val s = 1.0f + (i % 3) * 0.38f
            Matrix.scaleM(modelMatrix, 0, s, s * 0.78f, s)
            val cloudEmissive = if (physics.timeOfDay == TimeOfDay.NIGHT) 0.04f else 0.16f
            drawMesh(cloudMesh, modelMatrix, specular = 0f, emissive = cloudEmissive, alpha = 0.70f, fresnel = 0.26f)
        }
        GLES20.glDepthMask(true)

        // 11. Falling 3D Rain Streaks
        if (physics.weather.rainIntensity > 0.1f) {
            drawRain(camPos)
        }
    }

    private fun drawGroundContactShadow(px: Float, py: Float, pz: Float, yawRad: Float, wingspan: Float) {
        val shader = texQuadShader ?: return
        val quad = shadowQuad ?: return
        if (shadowTex == 0 || py > 260f) return
        val altFade = (1f - (py / 240f)).coerceIn(0f, 1f)
        val alpha = 0.62f * altFade * altFade
        if (alpha <= 0.01f) return
        val scale = wingspan * (1.15f + (py / 120f) * 0.8f)

        GLES20.glDepthMask(false)
        shader.use()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, px, 0.28f, pz)
        Matrix.rotateM(modelMatrix, 0, -yawRad * 57.2958f, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, scale, 1f, scale * 1.15f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(shader.uniform("uMvp"), 1, false, mvpMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowTex)
        GLES20.glUniform1i(shader.uniform("uTexture"), 0)
        GLES20.glUniform1f(shader.uniform("uAlpha"), alpha)

        val aPos = shader.attrib("aPos")
        val aUv = shader.attrib("aUv")
        quad.buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12 * 4, quad.buffer)
        GLES20.glEnableVertexAttribArray(aPos)
        quad.buffer.position(6)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 12 * 4, quad.buffer)
        GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, quad.vertexCount)
        GLES20.glDepthMask(true)
    }

    private fun drawApproachStrobeSequence() {
        val shader = simpleShader ?: return
        val cube = unitCube ?: return
        val hl = physics.airport.runwayLengthM * 0.5f
        val seqIdx = ((animClock * 9f).toInt()) % 10
        shader.use()
        val uMvp = shader.uniform("uMvp")
        val aPos = shader.attrib("aPos")
        val aCol = shader.attrib("aColor")

        val strobePos = 10 - seqIdx // races south -> north toward runway threshold
        val az = hl + strobePos * 95f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 3.2f, az)
        Matrix.scaleM(modelMatrix, 0, 5.2f, 3.6f, 3.6f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

        cube.buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12 * 4, cube.buffer)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aCol)
        GLES20.glVertexAttrib4f(aCol, 1f, 0.98f, 0.92f, 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cube.vertexCount)
    }

    private fun updateContrails(dt: Float, speedKts: Float, halfSpan: Float) {
        if (speedKts < 125f || physics.y < 14f) {
            trailCount = 0
            return
        }
        trailAccum += dt
        if (trailAccum < 0.045f) return
        trailAccum = 0f

        val lLocal = floatArrayOf(-halfSpan, 1.8f, 3.5f, 1f)
        val rLocal = floatArrayOf(halfSpan, 1.8f, 3.5f, 1f)
        val lw = FloatArray(4)
        val rw = FloatArray(4)
        Matrix.multiplyMV(lw, 0, aircraftMatrix, 0, lLocal, 0)
        Matrix.multiplyMV(rw, 0, aircraftMatrix, 0, rLocal, 0)

        if (trailCount < maxTrailPts) {
            trailCount++
        }
        for (i in trailCount - 1 downTo 1) {
            System.arraycopy(leftTrail[i - 1], 0, leftTrail[i], 0, 3)
            System.arraycopy(rightTrail[i - 1], 0, rightTrail[i], 0, 3)
        }
        leftTrail[0][0] = lw[0]; leftTrail[0][1] = lw[1]; leftTrail[0][2] = lw[2]
        rightTrail[0][0] = rw[0]; rightTrail[0][1] = rw[1]; rightTrail[0][2] = rw[2]
    }

    private fun drawContrails() {
        if (trailCount < 2) return
        val s = simpleShader ?: return
        s.use()
        GLES20.glLineWidth(3.2f)
        GLES20.glUniformMatrix4fv(s.uniform("uMvp"), 1, false, vpMatrix, 0)
        val aPos = s.attrib("aPos")
        val aCol = s.attrib("aColor")

        fun renderRibbon(pts: Array<FloatArray>) {
            trailBuf.clear()
            for (i in 0 until trailCount) {
                val fade = (1f - i.toFloat() / trailCount).coerceIn(0f, 1f) * 0.48f
                trailBuf.put(pts[i][0]).put(pts[i][1]).put(pts[i][2])
                trailBuf.put(0.95f).put(0.97f).put(1f).put(fade)
            }
            trailBuf.position(0)
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 7 * 4, trailBuf)
            GLES20.glEnableVertexAttribArray(aPos)
            trailBuf.position(3)
            GLES20.glVertexAttribPointer(aCol, 4, GLES20.GL_FLOAT, false, 7 * 4, trailBuf)
            GLES20.glEnableVertexAttribArray(aCol)
            GLES20.glDrawArrays(GLES20.GL_LINE_STRIP, 0, trailCount)
        }

        renderRibbon(leftTrail)
        renderRibbon(rightTrail)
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
        GLES20.glUniform1f(sky.uniform("uCloudCover"), physics.weather.cloudDensity)
        GLES20.glUniform1f(sky.uniform("uTime"), animClock)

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

        // Real textured 3D airliners parked at terminal jetbridges (A320 & B787 from amvlab CC BY 4.0)
        val parkedA320 = glbParkedA320
        if (parkedA320 != null) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, hw + 206f, 0.12f, -190f)
            Matrix.rotateM(modelMatrix, 0, -90f, 0f, 1f, 0f)
            for (sub in parkedA320.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.36f, 0.03f, 1f)
            }
        }
        val parkedB787 = glbParkedB787
        if (parkedB787 != null) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, hw + 206f, 0.12f, 190f)
            Matrix.rotateM(modelMatrix, 0, -90f, 0f, 1f, 0f)
            for (sub in parkedB787.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.36f, 0.03f, 1f)
            }
        }

        // Animated ground service truck (real textured truck.glb Apache 2.0) patrolling the parallel taxiway
        val patrolPhase = animClock * 0.075f
        val vanZ = sin(patrolPhase) * (hl * 0.36f)
        val vanHeadingDeg = if (cos(patrolPhase) < 0f) 0f else 180f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, hw + 95f, 0.12f, vanZ)
        Matrix.rotateM(modelMatrix, 0, vanHeadingDeg, 0f, 1f, 0f)
        val truck = glbServiceTruck
        if (truck != null) {
            for (sub in truck.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.28f, 0.05f, 1f)
            }
        } else {
            draw(followMeVanMesh, modelMatrix, 0, 0.35f, 0.14f, 1f)
        }

        // Real AW101 Merlin helicopter parked beside the terminal apron (helicopter.glb CC BY 4.0)
        glbHelicopter?.let { heli ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, hw + 124f, 0.12f, 260f)
            Matrix.rotateM(modelMatrix, 0, -58f, 0f, 1f, 0f)
            for (sub in heli.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.42f, 0.04f, 1f)
            }
        }

        // Real eVTOL electric air taxi parked on the north apron pad (evtol.glb CC BY 4.0)
        glbEvtol?.let { evtol ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, hw + 124f, 0.18f, -260f)
            Matrix.rotateM(modelMatrix, 0, -110f, 0f, 1f, 0f)
            for (sub in evtol.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.56f, 0.06f, 1f)
            }
        }

        // Real quadcopter drone orbiting slowly around the control tower (drone.glb CC BY 4.0)
        glbDrone?.let { drone ->
            val dAng = animClock * 0.42f
            val dx = hw + 260f + cos(dAng) * 58f
            val dz = -390f + sin(dAng) * 58f
            val dy = 68f + sin(animClock * 1.4f) * 3.5f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, dx, dy, dz)
            Matrix.rotateM(modelMatrix, 0, -dAng * 57.2958f, 0f, 1f, 0f)
            for (sub in drone.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.45f, 0.08f, 1f)
            }
        }

        // Real textured hot air balloon drifting over the airfield valley (balloon.glb Apache 2.0)
        glbBalloon?.let { balloon ->
            val bY = 92f + sin(animClock * 0.35f) * 8f
            val bZ = sin(animClock * 0.04f) * 320f - 280f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -hw - 420f, bY, bZ)
            Matrix.rotateM(modelMatrix, 0, animClock * 6f, 0f, 1f, 0f)
            for (sub in balloon.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.16f, 0.06f, 1f)
            }
        }

        // Real observation/lookout tower on the west perimeter (wood_tower.glb Apache 2.0)
        glbWoodTower?.let { tower ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -hw - 195f, 0f, -hl * 0.18f)
            for (sub in tower.subMeshes) {
                draw(sub.mesh, modelMatrix, sub.glTextureId, 0.12f, 0.03f, 1f)
            }
        }
    }

    private fun stepPilotOnFoot(dt: Float) {
        val sx = walkStickX
        val sy = walkStickY
        val mag = sqrt(sx * sx + sy * sy).coerceAtMost(1f)
        if (mag > 0.08f) {
            val camYaw = orbitYawDeg * 0.017453f
            val fwdX = sin(camYaw)
            val fwdZ = -cos(camYaw)
            val rightX = cos(camYaw)
            val rightZ = sin(camYaw)
            // Joystick UP (negative sy) walks forward
            val moveX = rightX * sx + fwdX * (-sy)
            val moveZ = rightZ * sx + fwdZ * (-sy)
            val mLen = sqrt(moveX * moveX + moveZ * moveZ).coerceAtLeast(1e-4f)
            val nx = moveX / mLen
            val nz = moveZ / mLen
            val isRunning = walkSprinting || mag > 0.78f
            val targetSpeed = if (isRunning) 8.4f * mag else 4.2f * mag
            pilotSpeed += (targetSpeed - pilotSpeed) * (dt * 10f).coerceAtMost(1f)
            pilotX += nx * pilotSpeed * dt
            pilotZ += nz * pilotSpeed * dt
            pilotY = FlightPhysicsEngine.getTerrainHeight(pilotX, pilotZ, physics.airport)

            val desiredYaw = atan2(nx, -nz)
            var diff = desiredYaw - pilotYawRad
            while (diff > PI) diff -= (2f * PI.toFloat())
            while (diff < -PI) diff += (2f * PI.toFloat())
            pilotYawRad += diff * (dt * 11f).coerceAtMost(1f)

            val clip = if (isRunning) "Run" else "Walk"
            pilotHuman?.updateAnimation(dt, clip)
        } else {
            pilotSpeed *= (1f - dt * 10f).coerceAtLeast(0f)
            pilotHuman?.updateAnimation(dt, "Idle")
        }
    }

    private fun drawSkinnedHuman(
        human: SkinnedGlbModel,
        px: Float, py: Float, pz: Float,
        yawRad: Float,
        uMvp: Int, uModel: Int,
        uUseTex: Int, uTex: Int,
        uSpec: Int, uFresnel: Int,
        uEmissive: Int, uAlpha: Int,
        aPos: Int, aNorm: Int, aUv: Int, aCol: Int
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, px, py, pz)
        Matrix.rotateM(modelMatrix, 0, -yawRad * 57.2958f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniform1f(uEmissive, 0.04f)
        GLES20.glUniform1f(uAlpha, 1f)
        human.draw(aPos, aNorm, aUv, aCol, uUseTex, uTex, uSpec, uFresnel)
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
        val groundBounceCol: FloatArray,
        val fogDensity: Float,
        val nightAmount: Float
    )

    private fun computeAtmosphere(tod: TimeOfDay, weather: WeatherPreset, flash: Float): Atmosphere {
        val overcast = (weather.cloudDensity - 0.35f).coerceIn(0f, 1f) * 0.65f
        val (zen, hor, sunD, sunC, ambC, night) = when (tod) {
            TimeOfDay.DAY -> AtmosTuple(
                floatArrayOf(0.08f, 0.36f, 0.80f),
                floatArrayOf(0.64f, 0.80f, 0.96f),
                floatArrayOf(0.45f, 0.72f, -0.52f),
                floatArrayOf(1.08f, 0.99f, 0.88f),
                floatArrayOf(0.44f, 0.56f, 0.72f),
                0f
            )
            TimeOfDay.SUNSET -> AtmosTuple(
                floatArrayOf(0.09f, 0.14f, 0.38f),
                floatArrayOf(0.98f, 0.48f, 0.24f),
                floatArrayOf(-0.35f, 0.16f, -0.92f),
                floatArrayOf(1.18f, 0.62f, 0.30f),
                floatArrayOf(0.42f, 0.32f, 0.44f),
                0.35f
            )
            TimeOfDay.NIGHT -> AtmosTuple(
                floatArrayOf(0.015f, 0.03f, 0.09f),
                floatArrayOf(0.07f, 0.12f, 0.22f),
                floatArrayOf(0.32f, 0.58f, -0.74f),
                floatArrayOf(0.55f, 0.68f, 0.92f),
                floatArrayOf(0.14f, 0.20f, 0.32f),
                1.0f
            )
        }
        val groundBounce = when (tod) {
            TimeOfDay.DAY -> floatArrayOf(0.34f, 0.33f, 0.28f)
            TimeOfDay.SUNSET -> floatArrayOf(0.36f, 0.24f, 0.19f)
            TimeOfDay.NIGHT -> floatArrayOf(0.07f, 0.09f, 0.13f)
        }
        val stormTint = floatArrayOf(0.34f, 0.39f, 0.47f)
        for (i in 0..2) {
            zen[i] = (zen[i] * (1f - overcast) + stormTint[i] * overcast + flash * 0.55f).coerceIn(0f, 1.3f)
            hor[i] = (hor[i] * (1f - overcast) + stormTint[i] * overcast + flash * 0.65f).coerceIn(0f, 1.3f)
            ambC[i] = (ambC[i] + flash * 0.45f).coerceIn(0f, 1.2f)
            groundBounce[i] = (groundBounce[i] + flash * 0.25f).coerceIn(0f, 1.0f)
        }
        val baseFog = when (weather) {
            WeatherPreset.CLEAR -> 0.00012f
            WeatherPreset.OVERCAST -> 0.00022f
            WeatherPreset.RAIN -> 0.00035f
            WeatherPreset.STORM -> 0.00046f
        }
        return Atmosphere(zen, hor, sunD, sunC, ambC, groundBounce, baseFog, night * (1f - overcast * 0.6f))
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
