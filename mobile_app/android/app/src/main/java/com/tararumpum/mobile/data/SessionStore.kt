package com.tararumpum.mobile.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "session_store")

class SessionStore(private val context: Context) {
    private val userIdKey = longPreferencesKey("user_id")
    private val lastUserIdKey = longPreferencesKey("last_user_id")
    private val biometricEnabledKey = booleanPreferencesKey("biometric_enabled")
    private val nominatimUrlKey = stringPreferencesKey("nominatim_url")
    private val osrmUrlKey = stringPreferencesKey("osrm_url")
    private val overpassEndpointsKey = stringPreferencesKey("overpass_endpoints")
    private val ollamaUrlKey = stringPreferencesKey("ollama_url")
    private val llamaModelKey = stringPreferencesKey("llama_model")
    private val ollamaNumCtxKey = stringPreferencesKey("ollama_num_ctx")
    private val ollamaNumKeepKey = stringPreferencesKey("ollama_num_keep")
    private val onDeviceModelUrlKey = stringPreferencesKey("ondevice_model_url")
    private val onDeviceModelFileKey = stringPreferencesKey("ondevice_model_file")

    val loggedInUserId: Flow<Long?> = context.sessionDataStore.data.map { prefs -> prefs[userIdKey] }

    suspend fun setLoggedInUser(id: Long) {
        context.sessionDataStore.edit { prefs ->
            prefs[userIdKey] = id
            prefs[lastUserIdKey] = id
        }
    }

    suspend fun logout() {
        context.sessionDataStore.edit { prefs -> prefs.remove(userIdKey) }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[biometricEnabledKey] = enabled
        }
    }

    val biometricCandidateUserId: Flow<Long?> = context.sessionDataStore.data.map { prefs ->
        val enabled = prefs[biometricEnabledKey] ?: false
        if (!enabled) {
            null
        } else {
            prefs[lastUserIdKey]
        }
    }

    suspend fun biometricCandidateUserIdNow(): Long? = biometricCandidateUserId.first()

    suspend fun saveEndpoints(
        nominatimUrl: String,
        osrmUrl: String,
        overpassEndpoints: String,
        ollamaUrl: String,
        llamaModel: String,
        ollamaNumCtx: String = "",
        ollamaNumKeep: String = "",
        onDeviceModelUrl: String = "",
        onDeviceModelFile: String = "",
    ) {
        context.sessionDataStore.edit { prefs ->
            prefs[nominatimUrlKey] = nominatimUrl.trim()
            prefs[osrmUrlKey] = osrmUrl.trim()
            prefs[overpassEndpointsKey] = overpassEndpoints.trim()
            prefs[ollamaUrlKey] = ollamaUrl.trim()
            prefs[llamaModelKey] = llamaModel.trim()
            prefs[ollamaNumCtxKey] = ollamaNumCtx.trim()
            prefs[ollamaNumKeepKey] = ollamaNumKeep.trim()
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
            ollamaNumCtx = prefs[ollamaNumCtxKey],
            ollamaNumKeep = prefs[ollamaNumKeepKey],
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
    val ollamaNumCtx: String? = null,
    val ollamaNumKeep: String? = null,
    val onDeviceModelUrl: String? = null,
    val onDeviceModelFile: String? = null,
)
