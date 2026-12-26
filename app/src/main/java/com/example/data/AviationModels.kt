package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AircraftCategory(val labelEs: String) {
    COMMERCIAL("Comercial"),
    PRIVATE("Privado"),
    SMALL("Pequeño"),
    PASSENGER("Regional"),
    CARGO("Carga"),
    TRAINER("Entrenamiento")
}

enum class EngineType {
    JET_TWIN,
    JET_QUAD,
    PROP_SINGLE,
    TURBOPROP_TWIN
}

data class AircraftSpec(
    val id: String,
    val name: String,
    val callsign: String,
    val category: AircraftCategory,
    val engineType: EngineType,
    val description: String,
    val cruiseSpeedKts: Float,
    val maxSpeedKts: Float,
    val stallSpeedKts: Float,
    val takeoffSpeedKts: Float,
    val maxAltitudeFt: Float,
    val thrustToWeight: Float,
    val wingAreaM2: Float,
    val massKg: Float,
    val fuelCapacityL: Float,
    val rangeNm: Int,
    val capacityLabel: String,
    val agility: Float,
    val wingspanM: Float,
    val lengthM: Float,
    val requiredXp: Int,
    val primaryColorHex: Long,
    val accentColorHex: Long,
    val liveryStripeHex: Long,
    val statSpeed: Float,
    val statRange: Float,
    val statPayload: Float,
    val statHandling: Float
)

data class AirportSpec(
    val id: String,
    val icao: String,
    val name: String,
    val city: String,
    val country: String,
    val runwayLabel: String,
    val runwayLengthM: Float,
    val runwayWidthM: Float,
    val elevationFt: Float,
    val difficultyLabel: String,
    val terrainType: TerrainType,
    val groundColorRgb: Triple<Float, Float, Float>,
    val mountainColorRgb: Triple<Float, Float, Float>,
    val waterEnabled: Boolean,
    val mountainHeight: Float,
    val skylineEnabled: Boolean,
    val description: String
)

enum class TerrainType {
    PLATEAU,
    COASTAL_BAY,
    HARBOR_CITY,
    ALPINE_SNOW,
    DESERT_DUNES
}

enum class GameMode(
    val wireValue: String,
    val titleEs: String,
    val shortEs: String,
    val descriptionEs: String,
    val baseXpReward: Int,
    val spawnInAir: Boolean
) {
    FREE_FLIGHT(
        wireValue = "FREE_FLIGHT",
        titleEs = "Vuelo Libre",
        shortEs = "Libre",
        descriptionEs = "Explora cielos abiertos, practica maniobras y aterriza donde quieras.",
        baseXpReward = 80,
        spawnInAir = false
    ),
    PILOT(
        wireValue = "PILOT",
        titleEs = "Modo Piloto",
        shortEs = "Piloto",
        descriptionEs = "Realismo total: gestiona combustible, flaps, tren, viento y turbulencias.",
        baseXpReward = 150,
        spawnInAir = false
    ),
    MISSIONS(
        wireValue = "MISSIONS",
        titleEs = "Misiones de Vuelo",
        shortEs = "Misiones",
        descriptionEs = "Atraviesa los 5 anillos de navegación aérea y completa el aterrizaje.",
        baseXpReward = 220,
        spawnInAir = true
    ),
    PASSENGERS(
        wireValue = "PASSENGERS",
        titleEs = "Transporte de Pasajeros",
        shortEs = "Pasajeros",
        descriptionEs = "Cuida el confort G-force de la cabina y realiza una toma de contacto suave.",
        baseXpReward = 200,
        spawnInAir = false
    ),
    CARGO(
        wireValue = "CARGO",
        titleEs = "Transporte de Carga",
        shortEs = "Carga",
        descriptionEs = "Despega y aterriza con carga pesada, mayor inercia y distancia de frenado.",
        baseXpReward = 210,
        spawnInAir = false
    ),
    LANDING_TRAINING(
        wireValue = "LANDING_TRAINING",
        titleEs = "Entrenamiento de Aterrizaje",
        shortEs = "Aterrizaje",
        descriptionEs = "Inicia en aproximación final alineado con las luces PAPI. ¡Busca un toque perfecto!",
        baseXpReward = 180,
        spawnInAir = true
    );

    companion object {
        fun fromWire(raw: String): GameMode =
            entries.firstOrNull { it.wireValue == raw } ?: FREE_FLIGHT
    }
}

enum class CameraMode(val shortEs: String, val labelEs: String) {
    EXTERIOR("EXT", "Exterior"),
    COCKPIT("CAB", "Cabina"),
    SIDE("LAT", "Lateral"),
    CINEMATIC("CIN", "Cinemática")
}

enum class WeatherPreset(
    val wireValue: String,
    val labelEs: String,
    val cloudDensity: Float,
    val rainIntensity: Float,
    val windKts: Float,
    val turbulence: Float,
    val visibilityMeters: Float
) {
    CLEAR("CLEAR", "Despejado", 0.35f, 0f, 4f, 0.12f, 22000f),
    OVERCAST("OVERCAST", "Nublado", 0.85f, 0f, 11f, 0.32f, 12000f),
    RAIN("RAIN", "Lluvia", 0.92f, 0.72f, 17f, 0.55f, 7500f),
    STORM("STORM", "Tormenta", 1.0f, 1.0f, 26f, 0.92f, 4800f);

    companion object {
        fun next(current: WeatherPreset): WeatherPreset =
            entries[(current.ordinal + 1) % entries.size]
    }
}

enum class TimeOfDay(
    val wireValue: String,
    val labelEs: String,
    val normalizedHour: Float
) {
    DAY("DAY", "Día", 13.5f),
    SUNSET("SUNSET", "Atardecer", 18.4f),
    NIGHT("NIGHT", "Noche", 23.0f);

    companion object {
        fun next(current: TimeOfDay): TimeOfDay =
            entries[(current.ordinal + 1) % entries.size]
    }
}

data class WaypointGate(
    val index: Int,
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val passed: Boolean = false
)

data class FlightControls(
    val pitchInput: Float = 0f,      // -1 nose down .. +1 nose up
    val rollInput: Float = 0f,       // -1 bank left .. +1 bank right
    val yawInput: Float = 0f,        // -1 left .. +1 right
    val throttle: Float = 0f,        // 0..1
    val brakes: Boolean = false,
    val gearDown: Boolean = true,
    val flapsLevel: Int = 1,         // 0=0°, 1=15°, 2=30°, 3=40°
    val autopilot: Boolean = false
)

data class FlightTelemetry(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val headingDeg: Float = 0f,
    val speedKts: Float = 0f,
    val altitudeFt: Float = 0f,
    val verticalSpeedFpm: Float = 0f,
    val throttlePercent: Int = 0,
    val fuelPercent: Float = 100f,
    val gForce: Float = 1.0f,
    val comfortPercent: Float = 100f,
    val angleOfAttackDeg: Float = 0f,
    val onGround: Boolean = true,
    val isStalling: Boolean = false,
    val gearDown: Boolean = true,
    val gearProgress: Float = 1f,    // 0 retracted .. 1 deployed
    val flapsLevel: Int = 1,
    val brakes: Boolean = false,
    val autopilot: Boolean = false,
    val distanceNm: Float = 0f,
    val elapsedSec: Float = 0f,
    val maxAltitudeFt: Float = 0f,
    val maxSpeedKts: Float = 0f,
    val windKts: Float = 4f,
    val papiRatio: Float = 0.5f,     // 0=too low (4 red) .. 1=too high (4 white), 0.5=ideal (2R 2W)
    val localizerOffset: Float = 0f, // -1 left .. +1 right of runway centerline
    val distToRunwayM: Float = 0f,
    val gatesPassed: Int = 0,
    val totalGates: Int = 0,
    val nextGateHeadingDeg: Float = 0f,
    val nextGateDistM: Float = 0f,
    val hasTakenOff: Boolean = false,
    val landingCompleted: Boolean = false,
    val lastTouchdownFpm: Int = 0,
    val alertMessage: String? = null,
    val runwaySurface: Boolean = true,
    val lightningFlash: Float = 0f,
    val onFoot: Boolean = false,
    val pilotDistToAircraftM: Float = 0f,
    val canBoard: Boolean = false
)

data class FlightSummary(
    val aircraftId: String,
    val airportId: String,
    val mode: GameMode,
    val durationSec: Int,
    val maxAltitudeFt: Int,
    val maxSpeedKts: Int,
    val distanceNm: Int,
    val landingFpm: Int,
    val grade: String,
    val score: Int,
    val xpEarned: Int,
    val comfortPercent: Int,
    val gatesPassed: Int,
    val totalGates: Int,
    val weather: WeatherPreset,
    val timeOfDay: TimeOfDay,
    val newlyUnlockedAircraft: String? = null
)

@Keep
@IgnoreExtraProperties
data class PilotProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Piloto",
    val totalFlightMinutes: Long = 0L,
    val totalLandings: Long = 0L,
    val perfectLandings: Long = 0L,
    val bestLandingFpm: Long = 9999L,
    val missionsCompleted: Long = 0L,
    val distanceNm: Long = 0L,
    val xp: Long = 0L,
    val selectedAircraftId: String = "c172_skyhawk",
    val selectedAirportId: String = "lemd",
    val unlockedAircraftIds: List<String> = listOf("c172_skyhawk", "at76_regional", "b738_commercial"),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun rankLabel(): String = when {
        xp >= 4500 -> "Comandante Instructor"
        xp >= 2500 -> "Capitán Internacional"
        xp >= 1200 -> "Primer Oficial"
        xp >= 500 -> "Piloto Comercial"
        xp >= 150 -> "Piloto Privado"
        else -> "Cadete de Vuelo"
    }
}

@Keep
@IgnoreExtraProperties
data class FlightLogEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val aircraftId: String = "",
    val airportId: String = "",
    val mode: String = GameMode.FREE_FLIGHT.wireValue,
    val durationSec: Long = 0L,
    val maxAltitudeFt: Long = 0L,
    val maxSpeedKts: Long = 0L,
    val distanceNm: Long = 0L,
    val landingFpm: Long = 0L,
    val grade: String = "LIBRE",
    val score: Long = 0L,
    val weather: String = WeatherPreset.CLEAR.wireValue,
    val timeOfDay: String = TimeOfDay.DAY.wireValue,
    @ServerTimestamp val createdAt: Timestamp? = null
)

object AviationCatalog {

    val aircraft: List<AircraftSpec> = listOf(
        AircraftSpec(
            id = "c172_skyhawk",
            name = "Cessna 172 Skyhawk",
            callsign = "EC-SKY",
            category = AircraftCategory.SMALL,
            engineType = EngineType.PROP_SINGLE,
            description = "Avión pequeño de ala alta ideal para entrenamiento, vuelo visual y aterrizajes cortos.",
            cruiseSpeedKts = 122f,
            maxSpeedKts = 163f,
            stallSpeedKts = 48f,
            takeoffSpeedKts = 60f,
            maxAltitudeFt = 14000f,
            thrustToWeight = 0.28f,
            wingAreaM2 = 16.2f,
            massKg = 1157f,
            fuelCapacityL = 212f,
            rangeNm = 640,
            capacityLabel = "4 asientos",
            agility = 1.25f,
            wingspanM = 11.0f,
            lengthM = 8.3f,
            requiredXp = 0,
            primaryColorHex = 0xFFF2F6FC,
            accentColorHex = 0xFF1E88E5,
            liveryStripeHex = 0xFFFFB833,
            statSpeed = 0.30f,
            statRange = 0.25f,
            statPayload = 0.20f,
            statHandling = 0.95f
        ),
        AircraftSpec(
            id = "t6_trainer",
            name = "Texan II Entrenador",
            callsign = "TR-06",
            category = AircraftCategory.TRAINER,
            engineType = EngineType.TURBOPROP_TWIN,
            description = "Avión de entrenamiento avanzado turbohélice con cabina en tándem, alta agilidad y maniobras acrobáticas.",
            cruiseSpeedKts = 270f,
            maxSpeedKts = 316f,
            stallSpeedKts = 74f,
            takeoffSpeedKts = 92f,
            maxAltitudeFt = 31000f,
            thrustToWeight = 0.42f,
            wingAreaM2 = 16.5f,
            massKg = 2948f,
            fuelCapacityL = 677f,
            rangeNm = 900,
            capacityLabel = "2 pilotos",
            agility = 1.45f,
            wingspanM = 10.2f,
            lengthM = 10.2f,
            requiredXp = 0,
            primaryColorHex = 0xFFFFFFFF,
            accentColorHex = 0xFFFF6D00,
            liveryStripeHex = 0xFF0B1F37,
            statSpeed = 0.62f,
            statRange = 0.46f,
            statPayload = 0.18f,
            statHandling = 1.0f
        ),
        AircraftSpec(
            id = "f15_eagle",
            name = "F-15 Eagle Interceptor",
            callsign = "EG-15",
            category = AircraftCategory.TRAINER,
            engineType = EngineType.JET_TWIN,
            description = "Caza bimotor supersónico en modelo 3D real con empuje extremo, alta agilidad y cabina táctica.",
            cruiseSpeedKts = 540f,
            maxSpeedKts = 760f,
            stallSpeedKts = 110f,
            takeoffSpeedKts = 138f,
            maxAltitudeFt = 55000f,
            thrustToWeight = 0.78f,
            wingAreaM2 = 56.5f,
            massKg = 20240f,
            fuelCapacityL = 13450f,
            rangeNm = 2100,
            capacityLabel = "1 piloto",
            agility = 1.55f,
            wingspanM = 13.05f,
            lengthM = 19.43f,
            requiredXp = 0,
            primaryColorHex = 0xFF788496,
            accentColorHex = 0xFF38D4FF,
            liveryStripeHex = 0xFF0E1A2B,
            statSpeed = 1.0f,
            statRange = 0.72f,
            statPayload = 0.30f,
            statHandling = 1.0f
        ),
        AircraftSpec(
            id = "at76_regional",
            name = "ATR 72-600 Regional",
            callsign = "IB-REG",
            category = AircraftCategory.PASSENGER,
            engineType = EngineType.TURBOPROP_TWIN,
            description = "Avión de pasajeros bimotor turbohélice con gran sustentación y cabina panorámica.",
            cruiseSpeedKts = 275f,
            maxSpeedKts = 320f,
            stallSpeedKts = 82f,
            takeoffSpeedKts = 108f,
            maxAltitudeFt = 25000f,
            thrustToWeight = 0.31f,
            wingAreaM2 = 61.0f,
            massKg = 23000f,
            fuelCapacityL = 6370f,
            rangeNm = 825,
            capacityLabel = "72 pasajeros",
            agility = 0.92f,
            wingspanM = 27.0f,
            lengthM = 27.2f,
            requiredXp = 0,
            primaryColorHex = 0xFFEAF2FB,
            accentColorHex = 0xFF00ACC1,
            liveryStripeHex = 0xFF0D47A1,
            statSpeed = 0.56f,
            statRange = 0.48f,
            statPayload = 0.62f,
            statHandling = 0.78f
        ),
        AircraftSpec(
            id = "b738_commercial",
            name = "AeroLiners 737-800",
            callsign = "AV-738",
            category = AircraftCategory.COMMERCIAL,
            engineType = EngineType.JET_TWIN,
            description = "Reactor comercial bimotor con winglets, cabina de cristal y gran estabilidad en crucero.",
            cruiseSpeedKts = 450f,
            maxSpeedKts = 510f,
            stallSpeedKts = 115f,
            takeoffSpeedKts = 142f,
            maxAltitudeFt = 41000f,
            thrustToWeight = 0.36f,
            wingAreaM2 = 124.6f,
            massKg = 79015f,
            fuelCapacityL = 26020f,
            rangeNm = 2935,
            capacityLabel = "189 pasajeros",
            agility = 0.76f,
            wingspanM = 35.8f,
            lengthM = 39.5f,
            requiredXp = 0,
            primaryColorHex = 0xFFFFFFFF,
            accentColorHex = 0xFF0288D1,
            liveryStripeHex = 0xFF34E39A,
            statSpeed = 0.84f,
            statRange = 0.76f,
            statPayload = 0.80f,
            statHandling = 0.68f
        ),
        AircraftSpec(
            id = "g650_private",
            name = "Jet Privado G650",
            callsign = "VIP-65",
            category = AircraftCategory.PRIVATE,
            engineType = EngineType.JET_TWIN,
            description = "Reactor ejecutivo de cola en T, ascenso veloz, máxima agilidad y alcance intercontinental.",
            cruiseSpeedKts = 516f,
            maxSpeedKts = 590f,
            stallSpeedKts = 104f,
            takeoffSpeedKts = 132f,
            maxAltitudeFt = 51000f,
            thrustToWeight = 0.45f,
            wingAreaM2 = 119.2f,
            massKg = 45178f,
            fuelCapacityL = 22000f,
            rangeNm = 7000,
            capacityLabel = "16 VIP",
            agility = 1.05f,
            wingspanM = 30.4f,
            lengthM = 30.4f,
            requiredXp = 300,
            primaryColorHex = 0xFF212C3D,
            accentColorHex = 0xFFFFB833,
            liveryStripeHex = 0xFF38D4FF,
            statSpeed = 0.96f,
            statRange = 0.95f,
            statPayload = 0.45f,
            statHandling = 0.88f
        ),
        AircraftSpec(
            id = "b74f_cargo",
            name = "Cargo Heavy 747-F",
            callsign = "CG-74F",
            category = AircraftCategory.CARGO,
            engineType = EngineType.JET_QUAD,
            description = "Carguero cuatrimotor de gran fuselaje con enorme capacidad y aproximación pesada.",
            cruiseSpeedKts = 485f,
            maxSpeedKts = 535f,
            stallSpeedKts = 128f,
            takeoffSpeedKts = 158f,
            maxAltitudeFt = 45000f,
            thrustToWeight = 0.31f,
            wingAreaM2 = 554.0f,
            massKg = 396890f,
            fuelCapacityL = 216840f,
            rangeNm = 4445,
            capacityLabel = "137 t carga",
            agility = 0.56f,
            wingspanM = 68.4f,
            lengthM = 76.3f,
            requiredXp = 600,
            primaryColorHex = 0xFFDCE5EF,
            accentColorHex = 0xFFFF6D00,
            liveryStripeHex = 0xFF1A237E,
            statSpeed = 0.88f,
            statRange = 0.86f,
            statPayload = 1.0f,
            statHandling = 0.48f
        )
    )

    val airports: List<AirportSpec> = listOf(
        AirportSpec(
            id = "lemd",
            icao = "LEMD",
            name = "Madrid-Barajas",
            city = "Madrid",
            country = "España",
            runwayLabel = "RWY 32L",
            runwayLengthM = 2800f,
            runwayWidthM = 64f,
            elevationFt = 2000f,
            difficultyLabel = "Normal",
            terrainType = TerrainType.PLATEAU,
            groundColorRgb = Triple(0.35f, 0.42f, 0.24f),
            mountainColorRgb = Triple(0.49f, 0.44f, 0.36f),
            waterEnabled = false,
            mountainHeight = 220f,
            skylineEnabled = true,
            description = "Pista ancha en la meseta ibérica con vistas a la Sierra de Guadarrama y terminales modernas."
        ),
        AirportSpec(
            id = "rjtt",
            icao = "RJTT",
            name = "Tokio-Haneda",
            city = "Tokio",
            country = "Japón",
            runwayLabel = "RWY 34L",
            runwayLengthM = 2700f,
            runwayWidthM = 60f,
            elevationFt = 21f,
            difficultyLabel = "Media",
            terrainType = TerrainType.COASTAL_BAY,
            groundColorRgb = Triple(0.24f, 0.38f, 0.29f),
            mountainColorRgb = Triple(0.30f, 0.36f, 0.44f),
            waterEnabled = true,
            mountainHeight = 280f,
            skylineEnabled = true,
            description = "Aproximación sobre la bahía de Tokio rodeada de luces urbanas y viento costero."
        ),
        AirportSpec(
            id = "kjfk",
            icao = "KJFK",
            name = "Nueva York-JFK",
            city = "Nueva York",
            country = "EE. UU.",
            runwayLabel = "RWY 31L",
            runwayLengthM = 3000f,
            runwayWidthM = 66f,
            elevationFt = 13f,
            difficultyLabel = "Media",
            terrainType = TerrainType.HARBOR_CITY,
            groundColorRgb = Triple(0.27f, 0.39f, 0.26f),
            mountainColorRgb = Triple(0.36f, 0.39f, 0.45f),
            waterEnabled = true,
            mountainHeight = 140f,
            skylineEnabled = true,
            description = "Pista intercontinental de gran longitud junto al horizonte de rascacielos y la bahía."
        ),
        AirportSpec(
            id = "lowi",
            icao = "LOWI",
            name = "Innsbruck Alpes",
            city = "Innsbruck",
            country = "Austria",
            runwayLabel = "RWY 26",
            runwayLengthM = 2200f,
            runwayWidthM = 50f,
            elevationFt = 1906f,
            difficultyLabel = "Experto",
            terrainType = TerrainType.ALPINE_SNOW,
            groundColorRgb = Triple(0.30f, 0.45f, 0.31f),
            mountainColorRgb = Triple(0.84f, 0.89f, 0.95f),
            waterEnabled = false,
            mountainHeight = 520f,
            skylineEnabled = false,
            description = "Desafiante aproximación entre altas cumbres nevadas de los Alpes tiroleses."
        ),
        AirportSpec(
            id = "omdb",
            icao = "OMDB",
            name = "Dubái Internacional",
            city = "Dubái",
            country = "EAU",
            runwayLabel = "RWY 30L",
            runwayLengthM = 3100f,
            runwayWidthM = 68f,
            elevationFt = 62f,
            difficultyLabel = "Fácil",
            terrainType = TerrainType.DESERT_DUNES,
            groundColorRgb = Triple(0.76f, 0.63f, 0.44f),
            mountainColorRgb = Triple(0.68f, 0.54f, 0.36f),
            waterEnabled = true,
            mountainHeight = 110f,
            skylineEnabled = true,
            description = "Pista de clase mundial en el desierto dorado con rascacielos iluminados al anochecer."
        )
    )

    fun aircraftById(id: String): AircraftSpec =
        aircraft.firstOrNull { it.id == id } ?: aircraft.first()

    fun airportById(id: String): AirportSpec =
        airports.firstOrNull { it.id == id } ?: airports.first()
}
