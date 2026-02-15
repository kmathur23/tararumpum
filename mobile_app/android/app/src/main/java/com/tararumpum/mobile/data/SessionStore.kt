package com.tararumpum.mobile.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "session_store")

class SessionStore(private val context: Context) {
    private val userIdKey = longPreferencesKey("user_id")
    private val nominatimUrlKey = stringPreferencesKey("nominatim_url")
    private val osrmUrlKey = stringPreferencesKey("osrm_url")
    private val overpassEndpointsKey = stringPreferencesKey("overpass_endpoints")
    private val ollamaUrlKey = stringPreferencesKey("ollama_url")
    private val llamaModelKey = stringPreferencesKey("llama_model")
    private val onDeviceModelUrlKey = stringPreferencesKey("ondevice_model_url")
    private val onDeviceModelFileKey = stringPreferencesKey("ondevice_model_file")

    val loggedInUserId: Flow<Long?> = context.sessionDataStore.data.map { prefs -> prefs[userIdKey] }

    suspend fun setLoggedInUser(id: Long) {
        context.sessionDataStore.edit { prefs -> prefs[userIdKey] = id }
    }

    suspend fun logout() {
        context.sessionDataStore.edit { prefs -> prefs.remove(userIdKey) }
    }

    suspend fun saveEndpoints(
        nominatimUrl: String,
        osrmUrl: String,
        overpassEndpoints: String,
        ollamaUrl: String,
        llamaModel: String,
        onDeviceModelUrl: String = "",
        onDeviceModelFile: String = "",
    ) {
        context.sessionDataStore.edit { prefs ->
            prefs[nominatimUrlKey] = nominatimUrl.trim()
            prefs[osrmUrlKey] = osrmUrl.trim()
            prefs[overpassEndpointsKey] = overpassEndpoints.trim()
            prefs[ollamaUrlKey] = ollamaUrl.trim()
            prefs[llamaModelKey] = llamaModel.trim()
            prefs[onDeviceModelUrlKey] = onDeviceModelUrl.trim()
            prefs[onDeviceModelFileKey] = onDeviceModelFile.trim()
        }
    }

    val endpointSettings: Flow<EndpointSettings> = context.sessionDataStore.data.map { prefs ->
        EndpointSettings(
            nominatimUrl = prefs[nominatimUrlKey],
            osrmUrl = prefs[osrmUrlKey],
            overpassEndpointsCsv = prefs[overpassEndpointsKey],
            ollamaUrl = prefs[ollamaUrlKey],
            llamaModel = prefs[llamaModelKey],
            onDeviceModelUrl = prefs[onDeviceModelUrlKey],
            onDeviceModelFile = prefs[onDeviceModelFileKey],
        )
    }
}

data class EndpointSettings(
    val nominatimUrl: String? = null,
    val osrmUrl: String? = null,
    val overpassEndpointsCsv: String? = null,
    val ollamaUrl: String? = null,
    val llamaModel: String? = null,
    val onDeviceModelUrl: String? = null,
    val onDeviceModelFile: String? = null,
)
