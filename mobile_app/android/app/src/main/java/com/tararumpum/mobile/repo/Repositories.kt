package com.tararumpum.mobile.repo

import android.content.Context
import com.tararumpum.mobile.BuildConfig
import com.tararumpum.mobile.auth.ProviderAuthManager
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.data.SessionStore
import com.tararumpum.mobile.data.karnataka.KarnatakaPackRepository
import com.tararumpum.mobile.data.local.AppDatabase
import com.tararumpum.mobile.data.local.SearchHistoryEntity
import com.tararumpum.mobile.data.local.UserEntity
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import com.tararumpum.mobile.planner.NativePlannerEngine
import com.tararumpum.mobile.planner.PlannerProgressUpdate
import com.tararumpum.mobile.util.SecurityUtils
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

data class AuthResult(
    val success: Boolean,
    val message: String,
    val userId: Long? = null,
)

data class AuthUser(
    val id: Long,
    val fullName: String,
    val email: String,
    val age: Int?,
    val phoneNumber: String?,
    val authProvider: String,
)

class AuthRepository(
    private val db: AppDatabase,
    private val sessionStore: SessionStore,
) {
    private val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")

    suspend fun register(fullName: String, email: String, password: String, age: Int?, phoneNumber: String?): AuthResult {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ").take(80)
        val cleanEmail = email.trim().lowercase().take(254)
        val cleanPhone = phoneNumber?.filter { it.isDigit() || it == '+' }?.takeIf { it.isNotBlank() }?.take(20)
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
                age = age?.coerceIn(12, 100),
                phoneNumber = cleanPhone,
                authProvider = "email",
                createdAt = Instant.now().toString(),
            ),
        )
        sessionStore.setLoggedInUser(userId)
        sessionStore.setBiometricEnabled(true)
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
        sessionStore.setBiometricEnabled(true)
        return AuthResult(true, "Login successful.", userId = user.id)
    }

    suspend fun loginWithProvider(provider: String, fullName: String, email: String): AuthResult {
        val cleanProvider = provider.trim().lowercase().ifBlank { "email" }
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ").take(80).ifBlank { "Traveler" }
        val cleanEmail = email.trim().lowercase().take(254)
        if (!emailRegex.matches(cleanEmail)) {
            return AuthResult(false, "Please enter a valid email address.")
        }
        val existing = db.userDao().findByEmail(cleanEmail)
        val userId = if (existing != null) {
            existing.id
        } else {
            db.userDao().insert(
                UserEntity(
                    fullName = cleanName,
                    email = cleanEmail,
                    passwordHash = SecurityUtils.createPasswordHash("oauth:$cleanProvider:${Instant.now()}"),
                    salt = "",
                    authProvider = cleanProvider,
                    createdAt = Instant.now().toString(),
                ),
            )
        }
        sessionStore.setLoggedInUser(userId)
        sessionStore.setBiometricEnabled(true)
        return AuthResult(true, "Signed in with ${cleanProvider.replaceFirstChar { it.uppercase() }}.", userId = userId)
    }

    fun loggedInUserId(): Flow<Long?> = sessionStore.loggedInUserId

    fun biometricCandidateUserId(): Flow<Long?> = sessionStore.biometricCandidateUserId

    suspend fun biometricLogin(): AuthResult {
        val userId = sessionStore.biometricCandidateUserIdNow()
            ?: return AuthResult(false, "Biometric login is not set up on this device.")
        val user = db.userDao().findById(userId)
            ?: return AuthResult(false, "Saved user not found. Please login with password once.")
        sessionStore.setLoggedInUser(user.id)
        return AuthResult(true, "Biometric login successful.", userId = user.id)
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        sessionStore.setBiometricEnabled(enabled)
    }

    suspend fun getUserById(id: Long): AuthUser? =
        db.userDao().findById(id)?.let {
            AuthUser(
                id = it.id,
                fullName = it.fullName,
                email = it.email,
                age = it.age,
                phoneNumber = it.phoneNumber,
                authProvider = it.authProvider,
            )
        }

    suspend fun updateProfile(userId: Long, fullName: String, age: Int?, phoneNumber: String?): AuthResult {
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ").take(80)
        if (cleanName.length < 2 || cleanName.length > 80) {
            return AuthResult(false, "Please enter a valid full name.")
        }
        val cleanPhone = phoneNumber
            ?.filter { it.isDigit() || it == '+' }
            ?.takeIf { it.isNotBlank() }
            ?.take(20)
        db.userDao().updateProfile(
            userId = userId,
            fullName = cleanName,
            age = age?.coerceIn(12, 100),
            phoneNumber = cleanPhone,
        )
        return AuthResult(true, "Profile updated.")
    }

    suspend fun logout() {
        sessionStore.logout()
    }
}

data class SearchHistoryItem(
    val id: Long,
    val searchKey: String,
    val source: String,
    val destination: String,
    val startDateIso: String,
    val days: Int,
    val viaStops: List<ViaStop>,
    val createdAt: String,
    val cachedPlan: ItineraryPlan? = null,
)

class HistoryRepository(private val db: AppDatabase) {
    suspend fun saveSearch(userId: Long, request: TripRequest, plan: ItineraryPlan?) {
        val viaJson = request.viaStops.joinToString("|") { "${it.city}::${it.days}" }
        val searchKey = buildSearchKey(request)
        db.historyDao().insert(
            SearchHistoryEntity(
                userId = userId,
                searchKey = searchKey,
                source = request.source,
                destination = request.destination,
                startDateIso = request.startDate.toString(),
                days = request.days,
                viaJson = viaJson,
                itineraryJson = plan?.let { ItineraryPlanCodec.encode(it) },
                createdAt = Instant.now().toString(),
            ),
        )
        db.historyDao().trimToLatest(userId, keep = 5)
    }

    suspend fun cachedPlanFor(userId: Long, request: TripRequest): ItineraryPlan? {
        val row = db.historyDao().latestBySearchKey(userId = userId, searchKey = buildSearchKey(request)) ?: return null
        return ItineraryPlanCodec.decode(row.itineraryJson)
    }

    fun recentSearches(userId: Long, limit: Int = 5): Flow<List<SearchHistoryItem>> =
        db.historyDao().recentForUser(userId, limit).map { rows ->
            rows.map { row ->
                SearchHistoryItem(
                    id = row.id,
                    searchKey = row.searchKey,
                    source = row.source,
                    destination = row.destination,
                    startDateIso = row.startDateIso,
                    days = row.days,
                    viaStops = decodeVia(row.viaJson),
                    createdAt = row.createdAt,
                    cachedPlan = ItineraryPlanCodec.decode(row.itineraryJson),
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

    private fun buildSearchKey(request: TripRequest): String {
        val via = request.viaStops.joinToString("|") { "${it.city.trim().lowercase()}::${it.days}" }
        val interests = request.interests.map { it.trim().lowercase() }.sorted().joinToString("|")
        return listOf(
            request.source.trim().lowercase(),
            request.destination.trim().lowercase(),
            request.startDate.toString(),
            request.days.toString(),
            request.travelers.toString(),
            request.preferredHotelStars.toString(),
            request.pace.trim().lowercase(),
            interests,
            request.optimizeWaypoints.toString(),
            request.avoidNightDriving.toString(),
            via,
        ).joinToString("||")
    }
}

class PlannerRepository(
    private val plannerEngine: NativePlannerEngine,
    private val fastApiPlannerClient: FastApiPlannerClient,
) {
    private val _remoteContext = MutableStateFlow<RemoteTripContext?>(null)
    val remoteContext = _remoteContext.asStateFlow()

    suspend fun generatePlan(
        request: TripRequest,
        endpointSettings: EndpointSettings,
        userName: String,
        userEmail: String,
        onProgress: ((PlannerProgressUpdate) -> Unit)? = null,
    ): ItineraryPlan {
        val canUseRemote = fastApiPlannerClient.isConfigured() && userEmail.isNotBlank()
        if (canUseRemote) {
            val remote = withTimeoutOrNull(8_000) {
                runCatching {
                    fastApiPlannerClient.createTrip(
                        request = request,
                        userName = userName.ifBlank { "Traveler" },
                        userEmail = userEmail,
                    )
                }.getOrNull()
            }
            if (remote != null) {
                _remoteContext.value = remote.context
                return remote.plan
            }
        }
        _remoteContext.value = null
        return plannerEngine.generate(request, endpointSettings, onProgress = onProgress)
    }

    suspend fun submitFeedback(
        tripId: String,
        remoteUserId: String,
        rating: Int,
        answers: Map<String, String>,
        comments: String,
    ): RemoteFeedbackResult =
        fastApiPlannerClient.submitFeedback(
            tripId = tripId,
            remoteUserId = remoteUserId,
            rating = rating,
            answers = answers,
            comments = comments,
        )

    suspend fun tokenBalance(remoteUserId: String): RemoteTokenBalance =
        fastApiPlannerClient.tokenBalance(remoteUserId)

    suspend fun redeemTrial(remoteUserId: String): RemoteRedeemResult =
        fastApiPlannerClient.redeemTrial(remoteUserId)

    fun refreshOfflineBundles(): Int = plannerEngine.refreshOfflineBundles()
}

class AppContainer(context: Context) {
    private val appDb = AppDatabase.get(context)
    private val sessionStore = SessionStore(context)
    val karnatakaPackRepository = KarnatakaPackRepository(context)
    val providerAuthManager = ProviderAuthManager(context)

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
            defaultLoraModel = BuildConfig.LOCAL_LORA_MODEL,
            defaultLlamaCppBinPath = BuildConfig.LOCAL_LLAMACPP_BIN,
            defaultLlamaCppGpuLayers = BuildConfig.LOCAL_LLAMACPP_GPU_LAYERS,
            defaultLlamaCppThreads = BuildConfig.LOCAL_LLAMACPP_THREADS,
            defaultOllamaNumCtx = BuildConfig.OLLAMA_NUM_CTX,
            defaultOllamaNumKeep = BuildConfig.OLLAMA_NUM_KEEP,
            defaultOnDeviceModelUrl = BuildConfig.ONDEVICE_MODEL_URL,
            defaultOnDeviceModelFile = BuildConfig.ONDEVICE_MODEL_FILE,
            userAgent = BuildConfig.APP_USER_AGENT,
            enableLoraStylePass = BuildConfig.ENABLE_LORA_STYLE_PASS,
        ),
        fastApiPlannerClient = FastApiPlannerClient(
            baseApiUrl = BuildConfig.FASTAPI_BASE_URL,
            userAgent = BuildConfig.APP_USER_AGENT,
        ),
    )
    val session = sessionStore
}
