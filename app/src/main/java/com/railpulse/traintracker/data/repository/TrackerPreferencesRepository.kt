package com.railpulse.traintracker.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.railpulse.traintracker.data.model.AppSettings
import com.railpulse.traintracker.data.model.TrackedRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "railpulse_prefs")

class TrackerPreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val SETTINGS = stringPreferencesKey("app_settings_json")
        val TRACKED_ROUTES = stringPreferencesKey("tracked_routes_json")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        prefs[Keys.SETTINGS]?.let { raw ->
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull()
        } ?: AppSettings()
    }

    val trackedRoutesFlow: Flow<List<TrackedRoute>> = context.dataStore.data.map { prefs ->
        prefs[Keys.TRACKED_ROUTES]?.let { raw ->
            runCatching { json.decodeFromString<List<TrackedRoute>>(raw) }.getOrNull()
        } ?: emptyList()
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SETTINGS]?.let {
                runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull()
            } ?: AppSettings()
            prefs[Keys.SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun getTrackedRoutes(): List<TrackedRoute> = trackedRoutesFlow.first()

    suspend fun addOrUpdateTrackedRoute(route: TrackedRoute) {
        context.dataStore.edit { prefs ->
            val list = prefs[Keys.TRACKED_ROUTES]?.let {
                runCatching { json.decodeFromString<List<TrackedRoute>>(it) }.getOrNull()
            }?.toMutableList() ?: mutableListOf()

            val existingIndex = list.indexOfFirst {
                it.fromCode == route.fromCode &&
                    it.toCode == route.toCode &&
                    it.desiredDateIso == route.desiredDateIso
            }
            if (existingIndex >= 0) {
                list[existingIndex] = route.copy(id = list[existingIndex].id)
            } else {
                list.add(0, route)
            }
            prefs[Keys.TRACKED_ROUTES] = json.encodeToString(list)
        }
    }

    suspend fun toggleRouteAlerts(routeId: String) {
        context.dataStore.edit { prefs ->
            val list = prefs[Keys.TRACKED_ROUTES]?.let {
                runCatching { json.decodeFromString<List<TrackedRoute>>(it) }.getOrNull()
            }?.map {
                if (it.id == routeId) it.copy(alertsEnabled = !it.alertsEnabled) else it
            } ?: emptyList()
            prefs[Keys.TRACKED_ROUTES] = json.encodeToString(list)
        }
    }

    suspend fun updateRouteCheckSummary(routeId: String, summary: String, vacantCount: Int) {
        context.dataStore.edit { prefs ->
            val list = prefs[Keys.TRACKED_ROUTES]?.let {
                runCatching { json.decodeFromString<List<TrackedRoute>>(it) }.getOrNull()
            }?.map {
                if (it.id == routeId) {
                    it.copy(lastCheckedSummary = summary, lastVacantCount = vacantCount)
                } else {
                    it
                }
            } ?: emptyList()
            prefs[Keys.TRACKED_ROUTES] = json.encodeToString(list)
        }
    }

    suspend fun deleteTrackedRoute(routeId: String) {
        context.dataStore.edit { prefs ->
            val list = prefs[Keys.TRACKED_ROUTES]?.let {
                runCatching { json.decodeFromString<List<TrackedRoute>>(it) }.getOrNull()
            }?.filterNot { it.id == routeId } ?: emptyList()
            prefs[Keys.TRACKED_ROUTES] = json.encodeToString(list)
        }
    }
}
