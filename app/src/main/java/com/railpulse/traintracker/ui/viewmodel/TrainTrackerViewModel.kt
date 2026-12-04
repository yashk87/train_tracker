package com.railpulse.traintracker.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.railpulse.traintracker.data.model.AppSettings
import com.railpulse.traintracker.data.model.DataSourceMode
import com.railpulse.traintracker.data.model.DateRecommendation
import com.railpulse.traintracker.data.model.Station
import com.railpulse.traintracker.data.model.StationCatalog
import com.railpulse.traintracker.data.model.TrackedRoute
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import com.railpulse.traintracker.data.provider.CustomBackendProvider
import com.railpulse.traintracker.data.provider.DemoTrainProvider
import com.railpulse.traintracker.data.provider.FetchResult
import com.railpulse.traintracker.data.provider.RapidApiIrctcProvider
import com.railpulse.traintracker.data.repository.TrackerPreferencesRepository
import com.railpulse.traintracker.domain.RecommendationEngine
import com.railpulse.traintracker.ui.haptics.HapticEvent
import com.railpulse.traintracker.ui.haptics.HapticManager
import com.railpulse.traintracker.worker.NotificationScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

data class SearchUiState(
    val fromStation: Station = StationCatalog.stations.first(),
    val toStation: Station = StationCatalog.stations[1],
    val desiredDate: LocalDate = LocalDate.now().plusDays(1),
    val selectedClassFilter: TrainClass? = null,
    val isLoading: Boolean = false,
    val trains: List<TrainAvailability> = emptyList(),
    val recommendations: List<DateRecommendation> = emptyList(),
    val totalVacantSeats: Int = 0,
    val sourceLabel: String = "",
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val hasSearched: Boolean = false
)

class TrainTrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = TrackerPreferencesRepository(application)
    private val haptics = HapticManager(application)

    val settings: StateFlow<AppSettings> = repo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings()
    )

    val trackedRoutes: StateFlow<List<TrackedRoute>> = repo.trackedRoutesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    init {
        searchTrains(triggerHaptic = false)
    }

    fun selectFromStation(station: Station) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        _searchState.update { it.copy(fromStation = station) }
    }

    fun selectToStation(station: Station) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        _searchState.update { it.copy(toStation = station) }
    }

    fun swapStations() {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        _searchState.update {
            it.copy(fromStation = it.toStation, toStation = it.fromStation)
        }
        searchTrains(triggerHaptic = false)
    }

    fun selectDate(date: LocalDate) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        _searchState.update { it.copy(desiredDate = date) }
        searchTrains(triggerHaptic = false)
    }

    fun selectClassFilter(trainClass: TrainClass?) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        _searchState.update { it.copy(selectedClassFilter = trainClass) }
    }

    fun jumpToRecommendedDate(dateIso: String) {
        val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return
        haptics.perform(HapticEvent.SEARCH_TRIGGERED, settings.value.hapticsEnabled)
        _searchState.update { it.copy(desiredDate = parsed) }
        searchTrains(triggerHaptic = false)
    }

    fun searchTrains(triggerHaptic: Boolean = true) {
        val state = _searchState.value
        if (triggerHaptic) {
            haptics.perform(HapticEvent.SEARCH_TRIGGERED, settings.value.hapticsEnabled)
        }
        viewModelScope.launch {
            _searchState.update { it.copy(isLoading = true, errorMessage = null, statusBanner = null) }

            val activeSettings = repo.getSettings()
            val provider = when (activeSettings.dataSourceMode) {
                DataSourceMode.DEMO -> DemoTrainProvider()
                DataSourceMode.RAPID_API -> RapidApiIrctcProvider { repo.getSettings().rapidApiKey }
                DataSourceMode.CUSTOM_BACKEND -> CustomBackendProvider { repo.getSettings().customBackendUrl }
            }
            val engine = RecommendationEngine(provider)

            val windowDays = when (activeSettings.dataSourceMode) {
                DataSourceMode.DEMO -> 3
                DataSourceMode.CUSTOM_BACKEND -> 2
                DataSourceMode.RAPID_API -> 1
            }
            when (val res = engine.searchWithRecommendations(
                fromCode = state.fromStation.code,
                toCode = state.toStation.code,
                desiredDate = state.desiredDate,
                windowDays = windowDays
            )) {
                is FetchResult.Success -> {
                    val bundle = res.data
                    if (triggerHaptic) {
                        if (bundle.totalVacantOnDesiredDate > 0) {
                            haptics.perform(HapticEvent.SEATS_FOUND, activeSettings.hapticsEnabled)
                        } else {
                            haptics.perform(HapticEvent.WAITLIST_ALERT, activeSettings.hapticsEnabled)
                        }
                    }
                    _searchState.update {
                        it.copy(
                            isLoading = false,
                            trains = bundle.trains,
                            recommendations = bundle.recommendations,
                            totalVacantSeats = bundle.totalVacantOnDesiredDate,
                            sourceLabel = bundle.sourceLabel,
                            hasSearched = true,
                            errorMessage = null
                        )
                    }
                }
                is FetchResult.Error -> {
                    if (triggerHaptic) {
                        haptics.perform(HapticEvent.WAITLIST_ALERT, activeSettings.hapticsEnabled)
                    }
                    _searchState.update {
                        it.copy(
                            isLoading = false,
                            trains = emptyList(),
                            recommendations = emptyList(),
                            totalVacantSeats = 0,
                            hasSearched = true,
                            errorMessage = res.message
                        )
                    }
                }
            }
        }
    }

    fun trackCurrentRoute() {
        val state = _searchState.value
        haptics.perform(HapticEvent.ROUTE_SAVED, settings.value.hapticsEnabled)
        viewModelScope.launch {
            val summary = if (state.totalVacantSeats > 0) {
                "${state.totalVacantSeats} vacant seats found"
            } else {
                "Waitlisted — watching for cancellations & nearby dates"
            }
            val route = TrackedRoute(
                id = UUID.randomUUID().toString(),
                fromCode = state.fromStation.code,
                fromName = state.fromStation.name,
                toCode = state.toStation.code,
                toName = state.toStation.name,
                desiredDateIso = state.desiredDate.toString(),
                alertsEnabled = true,
                lastCheckedSummary = summary,
                lastVacantCount = state.totalVacantSeats
            )
            repo.addOrUpdateTrackedRoute(route)
            _searchState.update {
                it.copy(statusBanner = "Tracking ${route.fromCode} → ${route.toCode} on ${route.desiredDateIso} for daily alerts")
            }
        }
    }

    fun clearStatusBanner() {
        _searchState.update { it.copy(statusBanner = null) }
    }

    fun toggleRouteAlert(routeId: String) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        viewModelScope.launch { repo.toggleRouteAlerts(routeId) }
    }

    fun deleteRoute(routeId: String) {
        haptics.perform(HapticEvent.SELECTION_TICK, settings.value.hapticsEnabled)
        viewModelScope.launch { repo.deleteTrackedRoute(routeId) }
    }

    fun runImmediateNotificationCheck() {
        haptics.perform(HapticEvent.SEARCH_TRIGGERED, settings.value.hapticsEnabled)
        NotificationScheduler.triggerImmediateCheck(getApplication(), isManualTest = true)
    }

    fun updateHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateSettings { it.copy(hapticsEnabled = enabled) }
            if (enabled) {
                haptics.perform(HapticEvent.SEATS_FOUND, enabled = true)
            }
        }
    }

    fun updateDataSource(mode: DataSourceMode, rapidApiKey: String, customBackendUrl: String) {
        haptics.perform(HapticEvent.ROUTE_SAVED, settings.value.hapticsEnabled)
        viewModelScope.launch {
            repo.updateSettings {
                it.copy(
                    dataSourceMode = mode,
                    rapidApiKey = rapidApiKey.trim(),
                    customBackendUrl = customBackendUrl.trim()
                )
            }
            searchTrains(triggerHaptic = false)
        }
    }

    fun updateDailyNotificationTime(hour: Int, minute: Int) {
        haptics.perform(HapticEvent.ROUTE_SAVED, settings.value.hapticsEnabled)
        viewModelScope.launch {
            repo.updateSettings {
                it.copy(dailyNotificationHour = hour, dailyNotificationMinute = minute)
            }
            NotificationScheduler.scheduleDailyCheck(getApplication(), hour, minute)
        }
    }
}
