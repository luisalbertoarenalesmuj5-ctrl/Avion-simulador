package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.data.EngineType
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time procedural aviation audio synthesizer using Android AudioTrack.
 * Generates turbine whine + rumble for jets, harmonic piston/turboprop buzz for props,
 * airspeed wind rush, rain hiss, stall warning horn, gear/flap cues, tire chirp, and gate chimes.
 */
class FlightAudioEngine {
    private val sampleRate = 22050
    private val running = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)

    private val engineTypeRef = AtomicReference(EngineType.JET_TWIN)

    @Volatile private var throttle = 0f
    @Volatile private var airspeedKts = 0f
    @Volatile private var rainIntensity = 0f
    @Volatile private var stalling = false
    @Volatile private var onGround = true

    private val gearCue = AtomicInteger(0)
    private val flapCue = AtomicInteger(0)
    private val touchdownCue = AtomicInteger(0)
    private val gateCue = AtomicInteger(0)
    private val landingSuccessCue = AtomicInteger(0)

    private var audioThread: Thread? = null

    fun setEngineType(type: EngineType) {
        engineTypeRef.set(type)
    }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
    }

    fun isMuted(): Boolean = muted.get()

    fun updateState(
        throttle: Float,
        airspeedKts: Float,
        rainIntensity: Float,
        stalling: Boolean,
        onGround: Boolean
    ) {
        this.throttle = throttle.coerceIn(0f, 1f)
        this.airspeedKts = airspeedKts.coerceIn(0f, 700f)
        this.rainIntensity = rainIntensity.coerceIn(0f, 1f)
        this.stalling = stalling
        this.onGround = onGround
    }

    fun playGearCue() {
        gearCue.set(sampleRate / 3)
    }

    fun playFlapCue() {
        flapCue.set(sampleRate / 4)
    }

    fun playTouchdownCue() {
        touchdownCue.set(sampleRate / 4)
    }

    fun playGateChime() {
        gateCue.set(sampleRate / 3)
    }

    fun playLandingSuccessCue() {
        landingSuccessCue.set((sampleRate * 0.75f).toInt())
    }

    fun start() {
        if (running.getAndSet(true)) return
        audioThread = Thread({
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            } catch (_: Exception) {
                running.set(false)
                return@Thread
            }

            try {
                track.play()
                val chunk = ShortArray(1024)
                val rng = Random(42)

                var phaseMain = 0.0
                var phaseSub = 0.0
                var phaseWhine = 0.0
                var phaseAlert = 0.0
                var smoothThrottle = 0f
                var filteredNoise = 0f
                var rumbleNoise = 0f

                while (running.get()) {
                    if (muted.get()) {
                        chunk.fill(0)
                        track.write(chunk, 0, chunk.size)
                        continue
                    }

                    val targetThr = throttle
                    val speedNorm = (airspeedKts / 320f).coerceIn(0f, 1.4f)
                    val rain = rainIntensity
                    val isStall = stalling
                    val engType = engineTypeRef.get()
                    val twoPiOverSr = 2.0 * PI / sampleRate

                    for (i in chunk.indices) {
                        smoothThrottle += (targetThr - smoothThrottle) * 0.0008f
                        val white = rng.nextFloat() * 2f - 1f
                        filteredNoise = filteredNoise * 0.86f + white * 0.14f
                        rumbleNoise = rumbleNoise * 0.965f + white * 0.035f

                        var sample = 0f

                        when (engType) {
                            EngineType.JET_TWIN, EngineType.JET_QUAD -> {
                                val quadBoost = if (engType == EngineType.JET_QUAD) 1.15f else 1.0f
                                val whineFreq = 420.0 + smoothThrottle * 980.0
                                val spoolFreq = 68.0 + smoothThrottle * 115.0
                                phaseWhine += whineFreq * twoPiOverSr
                                phaseMain += spoolFreq * twoPiOverSr
                                if (phaseWhine > 1e6) phaseWhine %= (2.0 * PI)
                                if (phaseMain > 1e6) phaseMain %= (2.0 * PI)

                                val jetWhine = sin(phaseWhine).toFloat() * (0.04f + 0.10f * smoothThrottle)
                                val jetCore = sin(phaseMain).toFloat() * (0.06f + 0.11f * smoothThrottle)
                                val jetRoar = rumbleNoise * (0.14f + 0.36f * smoothThrottle) * quadBoost
                                val jetExhaust = filteredNoise * (0.05f + 0.16f * smoothThrottle)
                                sample += jetWhine + jetCore + jetRoar + jetExhaust
                            }
                            EngineType.PROP_SINGLE -> {
                                val rpmFreq = 32.0 + smoothThrottle * 74.0
                                phaseMain += rpmFreq * twoPiOverSr
                                phaseSub += rpmFreq * 2.0 * twoPiOverSr
                                phaseWhine += rpmFreq * 3.0 * twoPiOverSr
                                if (phaseMain > 1e6) phaseMain %= (2.0 * PI)
                                if (phaseSub > 1e6) phaseSub %= (2.0 * PI)
                                if (phaseWhine > 1e6) phaseWhine %= (2.0 * PI)

                                val prop = (
                                    sin(phaseMain) * 0.55 +
                                        sin(phaseSub) * 0.30 +
                                        sin(phaseWhine) * 0.15
                                    ).toFloat()
                                sample += prop * (0.14f + 0.24f * smoothThrottle) + rumbleNoise * 0.12f
                            }
                            EngineType.TURBOPROP_TWIN -> {
                                val propFreq = 46.0 + smoothThrottle * 62.0
                                val turbineFreq = 620.0 + smoothThrottle * 680.0
                                phaseMain += propFreq * twoPiOverSr
                                phaseSub += propFreq * 2.0 * twoPiOverSr
                                phaseWhine += turbineFreq * twoPiOverSr
                                if (phaseMain > 1e6) phaseMain %= (2.0 * PI)
                                if (phaseSub > 1e6) phaseSub %= (2.0 * PI)
                                if (phaseWhine > 1e6) phaseWhine %= (2.0 * PI)

                                val blades = (sin(phaseMain) * 0.6 + sin(phaseSub) * 0.32).toFloat()
                                val whine = sin(phaseWhine).toFloat() * (0.03f + 0.06f * smoothThrottle)
                                sample += blades * (0.12f + 0.22f * smoothThrottle) + whine + rumbleNoise * 0.18f
                            }
                        }

                        // Wind rush increases with airspeed
                        val windVol = (speedNorm * speedNorm * 0.14f).coerceAtMost(0.24f)
                        sample += filteredNoise * windVol

                        // Rain hiss
                        if (rain > 0.02f) {
                            sample += white * (rain * 0.045f) + filteredNoise * (rain * 0.055f)
                        }

                        // Stall warning horn
                        if (isStall && !onGround) {
                            phaseAlert += 920.0 * twoPiOverSr
                            if (phaseAlert > 1e6) phaseAlert %= (2.0 * PI)
                            val pulse = if ((phaseAlert % 120.0) < 60.0) 1f else 0.2f
                            sample += sin(phaseAlert).toFloat() * 0.14f * pulse
                        }

                        // Landing gear hydraulic clunk
                        val gLeft = gearCue.get()
                        if (gLeft > 0) {
                            gearCue.decrementAndGet()
                            val t = gLeft.toFloat() / (sampleRate / 3f)
                            sample += rumbleNoise * 0.30f * t + sin(phaseMain * 0.8).toFloat() * 0.15f * t
                        }

                        // Flap servo whirr
                        val fLeft = flapCue.get()
                        if (fLeft > 0) {
                            flapCue.decrementAndGet()
                            val t = fLeft.toFloat() / (sampleRate / 4f)
                            phaseAlert += 340.0 * twoPiOverSr
                            sample += sin(phaseAlert).toFloat() * 0.07f * t
                        }

                        // Tire touchdown chirp
                        val tdLeft = touchdownCue.get()
                        if (tdLeft > 0) {
                            touchdownCue.decrementAndGet()
                            val t = tdLeft.toFloat() / (sampleRate / 4f)
                            phaseAlert += (1450.0 - (1f - t) * 420.0) * twoPiOverSr
                            sample += (sin(phaseAlert).toFloat() * 0.16f + white * 0.18f) * t
                        }

                        // Waypoint gate chime
                        val gtLeft = gateCue.get()
                        if (gtLeft > 0) {
                            gateCue.decrementAndGet()
                            val t = gtLeft.toFloat() / (sampleRate / 3f)
                            val freq = if (t > 0.5f) 660.0 else 880.0
                            phaseAlert += freq * twoPiOverSr
                            sample += sin(phaseAlert).toFloat() * 0.16f * t
                        }

                        // Landing success chord cue
                        val lsLeft = landingSuccessCue.get()
                        if (lsLeft > 0) {
                            landingSuccessCue.decrementAndGet()
                            val t = lsLeft.toFloat() / (sampleRate * 0.75f)
                            val freq = when {
                                t > 0.66f -> 523.25
                                t > 0.33f -> 659.25
                                else -> 783.99
                            }
                            phaseAlert += freq * twoPiOverSr
                            sample += sin(phaseAlert).toFloat() * 0.16f * t
                        }

                        val clamped = sample.coerceIn(-0.92f, 0.92f)
                        chunk[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
                    }

                    track.write(chunk, 0, chunk.size)
                }
            } catch (_: Exception) {
                // Swallow benign stop/release errors
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }, "FlightAudioSynth").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        audioThread?.interrupt()
        audioThread = null
    }
}
