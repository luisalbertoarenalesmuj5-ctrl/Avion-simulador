package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AircraftSpec
import com.example.data.AirportSpec
import com.example.data.AviationCatalog
import com.example.data.FlightLogEntry
import com.example.data.FlightSummary
import com.example.data.GameMode
import com.example.data.PilotProfile
import com.example.data.PilotRepository
import com.example.data.TimeOfDay
import com.example.data.WeatherPreset
import com.example.graphics.LoadedModelResult
import com.example.graphics.ModelLoader
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class HubTab(val labelEs: String) {
    HANGAR("Hangar"),
    AIRPORTS("Aeropuertos"),
    MODES("Misiones"),
    MODELS("Modelos"),
    LOGBOOK("Bitácora")
}

data class FlightSessionConfig(
    val aircraft: AircraftSpec,
    val airport: AirportSpec,
    val mode: GameMode,
    val weather: WeatherPreset,
    val timeOfDay: TimeOfDay,
    val customModel: LoadedModelResult? = null,
    val sessionId: Long = System.currentTimeMillis()
)

class MainViewModel(
    private val uid: String,
    private val displayName: String,
    private val repository: PilotRepository
) : ViewModel() {

    val profileState: StateFlow<UiState<PilotProfile?>> = repository.observeProfile(uid)
        .map<PilotProfile?, UiState<PilotProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            emit(UiState.Error(root.message ?: "No se pudo sincronizar el perfil de piloto."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val flightLogsState: StateFlow<UiState<List<FlightLogEntry>>> = repository.observeFlightLogs(uid)
        .map<List<FlightLogEntry>, UiState<List<FlightLogEntry>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            emit(UiState.Error(root.message ?: "No se pudo cargar la bitácora de vuelos."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _selectedTab = MutableStateFlow(HubTab.HANGAR)
    val selectedTab: StateFlow<HubTab> = _selectedTab.asStateFlow()

    private val _selectedAircraftId = MutableStateFlow("b738_commercial")
    val selectedAircraftId: StateFlow<String> = _selectedAircraftId.asStateFlow()

    private val _selectedAirportId = MutableStateFlow("lemd")
    val selectedAirportId: StateFlow<String> = _selectedAirportId.asStateFlow()

    private val _selectedMode = MutableStateFlow(GameMode.FREE_FLIGHT)
    val selectedMode: StateFlow<GameMode> = _selectedMode.asStateFlow()

    private val _selectedWeather = MutableStateFlow(WeatherPreset.CLEAR)
    val selectedWeather: StateFlow<WeatherPreset> = _selectedWeather.asStateFlow()

    private val _selectedTimeOfDay = MutableStateFlow(TimeOfDay.DAY)
    val selectedTimeOfDay: StateFlow<TimeOfDay> = _selectedTimeOfDay.asStateFlow()

    private val _activeFlight = MutableStateFlow<FlightSessionConfig?>(null)
    val activeFlight: StateFlow<FlightSessionConfig?> = _activeFlight.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _customModel = MutableStateFlow<LoadedModelResult?>(null)
    val customModel: StateFlow<LoadedModelResult?> = _customModel.asStateFlow()

    private val _isImportingModel = MutableStateFlow(false)
    val isImportingModel: StateFlow<Boolean> = _isImportingModel.asStateFlow()

    private var appliedInitialSelection = false

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(displayName).onFailure {
                _statusBanner.value = "Modo sin conexión: el progreso se guardará al reconectar."
            }
        }
        viewModelScope.launch {
            profileState.collect { state ->
                if (state is UiState.Success && state.data != null && !appliedInitialSelection) {
                    appliedInitialSelection = true
                    _selectedAircraftId.value = state.data.selectedAircraftId
                    _selectedAirportId.value = state.data.selectedAirportId
                }
            }
        }
    }

    fun selectTab(tab: HubTab) {
        _selectedTab.value = tab
    }

    fun selectAircraft(aircraftId: String) {
        _selectedAircraftId.value = aircraftId
        viewModelScope.launch {
            repository.updateSelection(aircraftId, _selectedAirportId.value)
        }
    }

    fun selectAirport(airportId: String) {
        _selectedAirportId.value = airportId
        viewModelScope.launch {
            repository.updateSelection(_selectedAircraftId.value, airportId)
        }
    }

    fun selectMode(mode: GameMode) {
        _selectedMode.value = mode
    }

    fun selectWeather(weather: WeatherPreset) {
        _selectedWeather.value = weather
    }

    fun selectTimeOfDay(timeOfDay: TimeOfDay) {
        _selectedTimeOfDay.value = timeOfDay
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun importCustomModel(context: Context, uri: Uri, displayName: String) {
        if (_isImportingModel.value) return
        val appContext = context.applicationContext
        _isImportingModel.value = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val targetSize = AviationCatalog.aircraftById(_selectedAircraftId.value).wingspanM.coerceIn(14f, 42f)
                ModelLoader.loadFromUri(appContext, uri, displayName, targetSizeMeters = targetSize)
            }
            _isImportingModel.value = false
            result.onSuccess { loaded ->
                _customModel.value = loaded
                _statusBanner.value = "Modelo 3D cargado: ${loaded.displayName} (${loaded.triangleCount} triángulos)."
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "No se pudo importar el modelo 3D (.OBJ o .GLB)."
            }
        }
    }

    fun clearCustomModel() {
        _customModel.value = null
        _statusBanner.value = "Se restauró el modelo 3D integrado de la flota."
    }

    fun launchFlight(overrideMode: GameMode? = null) {
        val modeToUse = overrideMode ?: _selectedMode.value
        _selectedMode.value = modeToUse
        val plane = AviationCatalog.aircraftById(_selectedAircraftId.value)
        val airport = AviationCatalog.airportById(_selectedAirportId.value)
        _activeFlight.value = FlightSessionConfig(
            aircraft = plane,
            airport = airport,
            mode = modeToUse,
            weather = _selectedWeather.value,
            timeOfDay = _selectedTimeOfDay.value,
            customModel = _customModel.value,
            sessionId = System.currentTimeMillis()
        )
    }

    fun exitFlight() {
        _activeFlight.value = null
    }

    fun saveFlightSummary(
        summary: FlightSummary,
        onSaved: (newlyUnlocked: String?) -> Unit = {}
    ) {
        val currentProfile = (profileState.value as? UiState.Success)?.data
        viewModelScope.launch {
            repository.recordFlight(currentProfile, summary)
                .onSuccess { unlocked ->
                    if (unlocked != null) {
                        _statusBanner.value = "¡Nuevo avión desbloqueado: $unlocked!"
                    }
                    onSaved(unlocked)
                }
                .onFailure {
                    _statusBanner.value = "No se pudo guardar el vuelo en la nube."
                    onSaved(null)
                }
        }
    }

    fun deleteFlightLog(flightId: String) {
        viewModelScope.launch {
            repository.deleteFlightLog(flightId).onFailure {
                _statusBanner.value = "No se pudo eliminar el registro."
            }
        }
    }
}
