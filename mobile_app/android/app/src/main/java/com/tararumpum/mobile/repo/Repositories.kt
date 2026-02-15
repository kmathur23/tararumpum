package com.tararumpum.mobile.repo

import android.content.Context
import com.tararumpum.mobile.BuildConfig
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.data.SessionStore
import com.tararumpum.mobile.data.local.AppDatabase
import com.tararumpum.mobile.data.local.SearchHistoryEntity
import com.tararumpum.mobile.data.local.UserEntity
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import com.tararumpum.mobile.planner.NativePlannerEngine
import com.tararumpum.mobile.util.SecurityUtils
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class AuthResult(
    val success: Boolean,
    val message: String,
    val userId: Long? = null,
)

data class AuthUser(
    val id: Long,
    val fullName: String,
    val email: String,
)

class AuthRepository(
    private val db: AppDatabase,
    private val sessionStore: SessionStore,
) {
    private val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")

    suspend fun register(fullName: String, email: String, password: String): AuthResult {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ").take(80)
        val cleanEmail = email.trim().lowercase().take(254)
        if (cleanName.length < 2 || cleanName.length > 80) {
            return AuthResult(false, "Please enter a valid full name.")
        }
        if (!emailRegex.matches(cleanEmail)) {
            return AuthResult(false, "Please enter a valid email address.")
        }
        if (password.length < 8 || password.length > 128) {
            return AuthResult(false, "Password must be at least 8 characters.")
        }
        val existing = db.userDao().findByEmail(cleanEmail)
        if (existing != null) {
            return AuthResult(false, "This email is already registered.")
        }
        val hash = SecurityUtils.createPasswordHash(password)
        val userId = db.userDao().insert(
            UserEntity(
                fullName = cleanName,
                email = cleanEmail,
                passwordHash = hash,
                salt = "",
                createdAt = Instant.now().toString(),
            ),
        )
        sessionStore.setLoggedInUser(userId)
        return AuthResult(true, "Registered successfully.", userId = userId)
    }

    suspend fun login(email: String, password: String): AuthResult {
        val cleanEmail = email.trim().lowercase().take(254)
        val user = db.userDao().findByEmail(cleanEmail)
            ?: return AuthResult(false, "Invalid credentials.")
        val valid = SecurityUtils.verifyPassword(password, user.passwordHash, user.salt)
        if (!valid) {
            return AuthResult(false, "Invalid credentials.")
        }
        if (SecurityUtils.isLegacyHash(user.passwordHash)) {
            runCatching {
                db.userDao().updatePasswordHash(
                    userId = user.id,
                    passwordHash = SecurityUtils.createPasswordHash(password),
                    salt = "",
                )
            }
        }
        sessionStore.setLoggedInUser(user.id)
        return AuthResult(true, "Login successful.", userId = user.id)
    }

    fun loggedInUserId(): Flow<Long?> = sessionStore.loggedInUserId

    suspend fun getUserById(id: Long): AuthUser? =
        db.userDao().findById(id)?.let { AuthUser(it.id, it.fullName, it.email) }

    suspend fun logout() {
        sessionStore.logout()
    }
}

data class SearchHistoryItem(
    val id: Long,
    val source: String,
    val destination: String,
    val startDateIso: String,
    val days: Int,
    val viaStops: List<ViaStop>,
    val createdAt: String,
)

class HistoryRepository(private val db: AppDatabase) {
    suspend fun saveSearch(userId: Long, request: TripRequest) {
        val viaJson = request.viaStops.joinToString("|") { "${it.city}::${it.days}" }
        db.historyDao().insert(
            SearchHistoryEntity(
                userId = userId,
                source = request.source,
                destination = request.destination,
                startDateIso = request.startDate.toString(),
                days = request.days,
                viaJson = viaJson,
                createdAt = Instant.now().toString(),
            ),
        )
    }

    fun recentSearches(userId: Long, limit: Int = 3): Flow<List<SearchHistoryItem>> =
        db.historyDao().recentForUser(userId, limit).map { rows ->
            rows.map { row ->
                SearchHistoryItem(
                    id = row.id,
                    source = row.source,
                    destination = row.destination,
                    startDateIso = row.startDateIso,
                    days = row.days,
                    viaStops = decodeVia(row.viaJson),
                    createdAt = row.createdAt,
                )
            }
        }

    private fun decodeVia(raw: String): List<ViaStop> {
        if (raw.isBlank()) {
            return emptyList()
        }
        return raw.split("|").mapNotNull { part ->
            val chunks = part.split("::")
            if (chunks.size != 2) {
                return@mapNotNull null
            }
            val days = chunks[1].toIntOrNull() ?: return@mapNotNull null
            ViaStop(chunks[0], days)
        }
    }
}

class PlannerRepository(
    private val plannerEngine: NativePlannerEngine,
) {
    suspend fun generatePlan(request: TripRequest, endpointSettings: EndpointSettings): ItineraryPlan =
        plannerEngine.generate(request, endpointSettings)
}

class AppContainer(context: Context) {
    private val appDb = AppDatabase.get(context)
    private val sessionStore = SessionStore(context)

    val authRepository = AuthRepository(appDb, sessionStore)
    val historyRepository = HistoryRepository(appDb)
    val plannerRepository = PlannerRepository(
        NativePlannerEngine(
            context = context,
            defaultNominatimUrl = BuildConfig.NOMINATIM_URL,
            defaultOsrmUrl = BuildConfig.OSRM_URL,
            defaultOverpassEndpointsCsv = BuildConfig.OVERPASS_ENDPOINTS,
            defaultOllamaUrl = BuildConfig.OLLAMA_URL,
            defaultLlamaModel = BuildConfig.LOCAL_LLM_MODEL,
            defaultOnDeviceModelUrl = BuildConfig.ONDEVICE_MODEL_URL,
            defaultOnDeviceModelFile = BuildConfig.ONDEVICE_MODEL_FILE,
            userAgent = BuildConfig.APP_USER_AGENT,
        ),
    )
    val session = sessionStore
}
