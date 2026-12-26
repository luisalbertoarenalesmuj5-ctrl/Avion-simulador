package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.min

class PilotRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("El piloto debe iniciar sesión con Google antes de acceder a Firestore.")
    }

    fun observeProfile(expectedUid: String): Flow<PilotProfile?> = flow {
        val uid = requireUserId()
        require(uid == expectedUid) { "UID mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            PilotProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeFlightLogs(expectedUid: String): Flow<List<FlightLogEntry>> = flow {
        val uid = requireUserId()
        require(uid == expectedUid) { "UID mismatch" }
        val path = "users/$uid/flights"
        emitAll(
            db.collection("users").document(uid).collection("flights")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FlightLogEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(displayName: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val snapshot = ref.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().ifBlank { "Piloto" }.take(60)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "totalFlightMinutes" to 0L,
                    "totalLandings" to 0L,
                    "perfectLandings" to 0L,
                    "bestLandingFpm" to 9999L,
                    "missionsCompleted" to 0L,
                    "distanceNm" to 0L,
                    "xp" to 0L,
                    "selectedAircraftId" to "b738_commercial",
                    "selectedAirportId" to "lemd",
                    "unlockedAircraftIds" to listOf("c172_skyhawk", "at76_regional", "b738_commercial"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSelection(
        selectedAircraftId: String,
        selectedAirportId: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            ref.update(
                mapOf(
                    "selectedAircraftId" to selectedAircraftId.take(40),
                    "selectedAirportId" to selectedAirportId.take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordFlight(
        currentProfile: PilotProfile?,
        summary: FlightSummary
    ): Result<String?> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/flights"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val logRef = userRef.collection("flights").document()
            docPath = logRef.path

            val safeDuration = summary.durationSec.coerceIn(0, 86400).toLong()
            val safeAlt = summary.maxAltitudeFt.coerceIn(0, 65000).toLong()
            val safeSpeed = summary.maxSpeedKts.coerceIn(0, 1200).toLong()
            val safeDist = summary.distanceNm.coerceIn(0, 20000).toLong()
            val safeFpm = summary.landingFpm.coerceIn(0, 10000).toLong()
            val safeScore = summary.score.coerceIn(0, 500000).toLong()
            val safeGrade = summary.grade.ifBlank { "LIBRE" }.take(24)

            val logPayload = mapOf(
                "userId" to uid,
                "aircraftId" to summary.aircraftId.take(40),
                "airportId" to summary.airportId.take(40),
                "mode" to summary.mode.wireValue,
                "durationSec" to safeDuration,
                "maxAltitudeFt" to safeAlt,
                "maxSpeedKts" to safeSpeed,
                "distanceNm" to safeDist,
                "landingFpm" to safeFpm,
                "grade" to safeGrade,
                "score" to safeScore,
                "weather" to summary.weather.wireValue,
                "timeOfDay" to summary.timeOfDay.wireValue,
                "createdAt" to FieldValue.serverTimestamp()
            )
            logRef.set(logPayload).await()

            val prevXp = currentProfile?.xp ?: 0L
            val newXp = (prevXp + summary.xpEarned.coerceAtLeast(0)).coerceAtMost(100000000L)
            val prevUnlocked = (currentProfile?.unlockedAircraftIds
                ?: listOf("c172_skyhawk", "at76_regional", "b738_commercial")).toMutableSet()
            var newlyUnlocked: String? = null
            for (plane in AviationCatalog.aircraft) {
                if (newXp >= plane.requiredXp && !prevUnlocked.contains(plane.id)) {
                    prevUnlocked.add(plane.id)
                    if (newlyUnlocked == null) newlyUnlocked = plane.name
                }
            }
            val boundedUnlocked = prevUnlocked.toList().take(10)

            val prevMinutes = currentProfile?.totalFlightMinutes ?: 0L
            val addedMinutes = (safeDuration / 60L).coerceAtLeast(if (safeDuration >= 10L) 1L else 0L)
            val prevLandings = currentProfile?.totalLandings ?: 0L
            val didLand = safeFpm > 0L
            val prevPerfect = currentProfile?.perfectLandings ?: 0L
            val isPerfect = didLand && safeFpm <= 160L
            val prevBest = currentProfile?.bestLandingFpm ?: 9999L
            val newBest = if (didLand) min(prevBest, safeFpm).coerceIn(0L, 9999L) else prevBest
            val prevMissions = currentProfile?.missionsCompleted ?: 0L
            val missionWon = summary.mode == GameMode.MISSIONS && summary.gatesPassed >= summary.totalGates && summary.totalGates > 0
            val prevDist = currentProfile?.distanceNm ?: 0L

            docPath = userRef.path
            userRef.update(
                mapOf(
                    "totalFlightMinutes" to (prevMinutes + addedMinutes).coerceAtMost(1000000L),
                    "totalLandings" to (prevLandings + if (didLand) 1L else 0L).coerceAtMost(100000L),
                    "perfectLandings" to (prevPerfect + if (isPerfect) 1L else 0L).coerceAtMost(100000L),
                    "bestLandingFpm" to newBest,
                    "missionsCompleted" to (prevMissions + if (missionWon) 1L else 0L).coerceAtMost(100000L),
                    "distanceNm" to (prevDist + safeDist).coerceAtMost(10000000L),
                    "xp" to newXp,
                    "unlockedAircraftIds" to boundedUnlocked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(newlyUnlocked)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFlightLog(flightId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/flights/$flightId"
        return try {
            val uid = requireUserId()
            require(flightId.isNotBlank()) { "Flight ID cannot be blank" }
            val ref = db.collection("users").document(uid).collection("flights").document(flightId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
