package com.tararumpum.mobile.ui

import android.annotation.SuppressLint
import android.Manifest
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.tararumpum.mobile.BuildConfig
import com.tararumpum.mobile.R
import com.tararumpum.mobile.data.karnataka.KarnatakaPackRepository
import com.tararumpum.mobile.data.karnataka.PackMetadataEntity
import com.tararumpum.mobile.data.karnataka.SearchFilters
import com.tararumpum.mobile.data.karnataka.SearchResult
import com.tararumpum.mobile.data.karnataka.ValidationStats
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.AgendaItem
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import com.tararumpum.mobile.planner.OfflinePoiIndex
import com.tararumpum.mobile.planner.PlannerProgressUpdate
import com.tararumpum.mobile.repo.AppContainer
import com.tararumpum.mobile.repo.AuthUser
import com.tararumpum.mobile.repo.PlannerRepository
import com.tararumpum.mobile.repo.RemoteTripContext
import com.tararumpum.mobile.repo.SearchHistoryItem
import com.tararumpum.mobile.util.LruMap
import com.tararumpum.mobile.util.ItineraryPdfExporter
import coil.compose.AsyncImage
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.coroutines.resume

private enum class PlannerTab(val label: String) {
    Home("Home"),
    DayExperience("Day"),
    Itinerary("Trip"),
    Map("Map"),
    Booking("Book"),
    Feedback("Review"),
}

private enum class HomePlanningMode {
    DirectRoute,
    InterestDriven,
}

private enum class TransportMode {
    Car,
    Train,
    Flight,
}

private const val PlannerReadyNotificationChannelId = "planner_ready"
private const val PlannerReadyNotificationId = 4107

private enum class DayExperienceKind(
    val label: String,
    val description: String,
    val icon: ImageVector,
) {
    Dining("Dining", "Food-led day around your current location.", Icons.Filled.Restaurant),
    Picnic("Picnic", "Scenic outdoor break within an easy day radius.", Icons.Filled.Landscape),
    Heritage("Heritage", "Monuments, forts and culture-rich stops.", Icons.Filled.AccountBalance),
    TempleTrail("Temple trail", "Pilgrimage-focused day with calm pacing.", Icons.Filled.AccountBalance),
    NatureDrive("Nature drive", "Viewpoints, lakes and relaxed nature time.", Icons.Filled.TravelExplore),
    Explore("Explore", "Offbeat nearby ideas that are less tourist-heavy.", Icons.Filled.Map),
}

private enum class DiningCuisine(val label: String) {
    SouthIndian("South Indian"),
    NorthIndian("North Indian"),
    Chinese("Chinese"),
    Japanese("Japanese"),
    Multicuisine("Multicuisine"),
}

private data class DayExperienceTimelineItem(
    val time: String,
    val title: String,
    val detail: String,
    val poi: PoiPoint? = null,
    val foodMode: Boolean = false,
)

private data class DiningCuisineGroup(
    val cuisine: DiningCuisine,
    val venues: List<PoiPoint>,
)

private data class DayExperiencePlan(
    val title: String,
    val subtitle: String,
    val dateIso: String,
    val originLabel: String,
    val destinationLabel: String,
    val distanceKm: Double,
    val driveTimeText: String,
    val timeline: List<DayExperienceTimelineItem> = emptyList(),
    val mealSections: List<DayExperienceMealSection> = emptyList(),
)

private data class DayExperienceMealSection(
    val title: String,
    val options: List<PoiPoint>,
)

private data class PreciseLocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val capturedAtEpochMs: Long,
)

private val dayExperienceHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()
}

private data class TimelineNode(
    val title: String,
    val subtitle: String,
    val detail: String,
    val mode: TransportMode,
)

private data class BreakMarker(
    val timeLabel: String,
    val minutes: Int,
    val isMeal: Boolean = false,
    val mealLabel: String? = null,
    val afterDriveHours: Double = 0.0,
)

private data class MealWindow(
    val label: String,
    val startHour: Double,
    val endHour: Double,
    val mealMinutes: Int,
)

private data class BusyHourBucket(
    val label: String,
    val level: Float,
)

private data class RouteAssistantEntry(
    val title: String,
    val subtitle: String,
    val phone: String? = null,
)

private data class FeedbackEntry(
    val createdOn: String,
    val planKey: String,
    val overall: Int,
    val itineraryQuality: Int,
    val appEase: Int,
    val wouldRecommend: Boolean,
    val comments: String,
    val tokensAwarded: Int = 0,
)

private data class DynamicFeedbackQuestion(
    val id: String,
    val label: String,
)

private data class FeedbackTripChoice(
    val key: String,
    val label: String,
    val history: SearchHistoryItem? = null,
)

private data class OfflineBundlePreset(
    val key: String,
    val label: String,
    val description: String,
    val packKeys: List<String>,
)

private val AppSpacing = 8.dp
private val OfflineBundlePresets = listOf(
    OfflineBundlePreset(
        key = "karnataka_core",
        label = "Karnataka core",
        description = "Bengaluru, Nandi, Mysuru and the strongest state corridors.",
        packKeys = listOf(
            "bengaluru_locality",
            "bengaluru_mysuru_corridor",
            "mysuru_locality",
            "nandi_hills_locality",
            "mandya_srirangapatna_locality",
            "tumakuru_locality",
        ),
    ),
    OfflineBundlePreset(
        key = "karnataka_hills",
        label = "Karnataka hills",
        description = "Coorg, Chikkamagaluru, Sakleshpur, Shivamogga and Kabini/Bandipur.",
        packKeys = listOf(
            "coorg_locality",
            "chikkamagaluru_locality",
            "sakleshpur_locality",
            "shivamogga_jog_locality",
            "bandipur_kabini_locality",
        ),
    ),
    OfflineBundlePreset(
        key = "karnataka_heritage",
        label = "Karnataka heritage",
        description = "Mysuru, Hassan, Hampi, Badami, Vijayapura and Bidar heritage circuits.",
        packKeys = listOf(
            "mandya_srirangapatna_locality",
            "hassan_heritage_locality",
            "hampi_locality",
            "badami_locality",
            "vijayapura_locality",
            "kalaburagi_locality",
            "bidar_locality",
            "ballari_locality",
        ),
    ),
    OfflineBundlePreset(
        key = "karnataka_coast",
        label = "Karnataka coast",
        description = "Mangaluru, Udupi, Gokarna, Karwar and the coast highway stops.",
        packKeys = listOf(
            "mangaluru_locality",
            "udupi_locality",
            "gokarna_locality",
            "karwar_dandeli_locality",
            "sirsi_yana_locality",
            "coastal_karnataka_corridor",
        ),
    ),
    OfflineBundlePreset(
        key = "karnataka_north",
        label = "Karnataka north",
        description = "Tumakuru, Davangere, Hubballi, Belagavi, Vijayapura, Kalaburagi and Bidar.",
        packKeys = listOf(
            "tumakuru_locality",
            "davangere_chitradurga_locality",
            "hubballi_dharwad_locality",
            "belagavi_locality",
            "vijayapura_locality",
            "kalaburagi_locality",
            "bidar_locality",
            "ballari_locality",
            "north_karnataka_corridor",
        ),
    ),
    OfflineBundlePreset(
        key = "karnataka_full",
        label = "Karnataka full",
        description = "State-wide Karnataka coverage across cities, corridors, stays, food, heritage and support stops.",
        packKeys = listOf(
            "bengaluru_locality",
            "bengaluru_mysuru_corridor",
            "mysuru_locality",
            "nandi_hills_locality",
            "mandya_srirangapatna_locality",
            "tumakuru_locality",
            "coorg_locality",
            "chikkamagaluru_locality",
            "sakleshpur_locality",
            "bandipur_kabini_locality",
            "shivamogga_jog_locality",
            "davangere_chitradurga_locality",
            "hubballi_dharwad_locality",
            "belagavi_locality",
            "vijayapura_locality",
            "kalaburagi_locality",
            "bidar_locality",
            "ballari_locality",
            "hampi_locality",
            "badami_locality",
            "hassan_heritage_locality",
            "mangaluru_locality",
            "udupi_locality",
            "karwar_dandeli_locality",
            "sirsi_yana_locality",
            "gokarna_locality",
            "state_karnataka_corridor",
            "north_karnataka_corridor",
            "coastal_karnataka_corridor",
        ),
    ),
)
private val MainPlannerTabs = listOf(
    PlannerTab.Home,
    PlannerTab.DayExperience,
    PlannerTab.Itinerary,
    PlannerTab.Map,
    PlannerTab.Booking,
    PlannerTab.Feedback,
)
private val IndiaCitySuggestions = listOf(
    "Agartala",
    "Agra",
    "Ahmedabad",
    "Aizawl",
    "Ajmer",
    "Alappuzha",
    "Allahabad (Prayagraj)",
    "Almora",
    "Amritsar",
    "Aurangabad",
    "Bareilly",
    "Belagavi",
    "Bengaluru",
    "Bhavnagar",
    "Bhopal",
    "Bhubaneswar",
    "Bikaner",
    "Bilaspur",
    "Bodh Gaya",
    "Chandrapur",
    "Chandigarh",
    "Chennai",
    "Cherrapunji",
    "Cuttack",
    "Darjeeling",
    "Coimbatore",
    "Deoghar",
    "Dehradun",
    "Dharamshala",
    "Delhi",
    "Dibrugarh",
    "Diu",
    "Dwarka",
    "Ernakulam",
    "Goa",
    "Gandhinagar",
    "Gangtok",
    "Gaya",
    "Guntur",
    "Hampi",
    "Haridwar",
    "Hubballi",
    "Guwahati",
    "Hospet",
    "Imphal",
    "Itanagar",
    "Jabalpur",
    "Jaisalmer",
    "Hyderabad",
    "Jammu",
    "Indore",
    "Jaipur",
    "Jalandhar",
    "Jamshedpur",
    "Jhansi",
    "Jodhpur",
    "Kakinada",
    "Kalimpong",
    "Kannur",
    "Kanpur",
    "Kanyakumari",
    "Kargil",
    "Karnal",
    "Kasaragod",
    "Katra",
    "Kodaikanal",
    "Kochi",
    "Kohima",
    "Kolkata",
    "Kollam",
    "Kota",
    "Kozhikode",
    "Kullu",
    "Leh",
    "Lucknow",
    "Ludhiana",
    "Madikeri",
    "Madurai",
    "Manali",
    "Mangalore",
    "Mathura",
    "Meerut",
    "Mount Abu",
    "Mumbai",
    "Munnar",
    "Mysuru",
    "Nagpur",
    "Nainital",
    "Nashik",
    "Noida",
    "Ooty",
    "Panchgani",
    "Patiala",
    "Patna",
    "Pondicherry",
    "Port Blair",
    "Prayagraj",
    "Pudukkottai",
    "Pune",
    "Puri",
    "Raipur",
    "Rajkot",
    "Ranchi",
    "Rameswaram",
    "Rishikesh",
    "Rohtak",
    "Salem",
    "Shillong",
    "Shimla",
    "Siliguri",
    "Srinagar",
    "Surat",
    "Thanjavur",
    "Thiruvananthapuram",
    "Thrissur",
    "Tiruchirappalli",
    "Tirupati",
    "Trivandrum",
    "Udaipur",
    "Ujjain",
    "Vadodara",
    "Varanasi",
    "Vellore",
    "Vijayawada",
    "Visakhapatnam",
    "Warangal"
)

private val InterestSuggestions = listOf(
    "Heritage",
    "Nature",
    "Pilgrimage",
    "Mountain",
    "Snow",
    "Desert",
    "Beaches",
    "Explore",
)

@Composable
fun TaraRumPumNativeApp(
    container: AppContainer,
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
) {
    val userId = container.authRepository.loggedInUserId().collectAsState(initial = null).value
    if (userId == null) {
        AuthShell(container)
    } else {
        PlannerShell(
            container = container,
            userId = userId,
            darkTheme = darkTheme,
            onThemeChange = onThemeChange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthShell(container: AppContainer) {
    var loginMode by rememberSaveable { mutableStateOf("Email") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val componentActivity = context as? androidx.activity.ComponentActivity
    val googleConfigured = remember { container.providerAuthManager.isConfigured("gmail") }
    val facebookConfigured = remember { container.providerAuthManager.isConfigured("facebook") }
    val outlookConfigured = remember { container.providerAuthManager.isConfigured("outlook") }
    val biometricCandidateUserId = container.authRepository.biometricCandidateUserId().collectAsState(initial = null).value
    val biometricStatus = remember(context) {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
    }
    val biometricAvailable = biometricStatus == BiometricManager.BIOMETRIC_SUCCESS
    val canBiometricLogin = biometricAvailable && biometricCandidateUserId != null
    var biometricPromptStarted by rememberSaveable { mutableStateOf(false) }

    fun launchBiometricLogin(isAutomatic: Boolean) {
        val host = activity
        if (host == null) {
            message = "Biometric login unavailable on this screen."
            return
        }
        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            host,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    loading = true
                    message = ""
                    scope.launch {
                        val authResult = container.authRepository.biometricLogin()
                        message = authResult.message
                        loading = false
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val silentAutoDismiss = isAutomatic && errorCode in setOf(
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    )
                    if (!silentAutoDismiss) {
                        message = errString.toString()
                    }
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Biometric login")
            .setSubtitle("Unlock TaraRumPum")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
            .build()
        prompt.authenticate(promptInfo)
    }

    LaunchedEffect(canBiometricLogin, activity) {
        if (canBiometricLogin && activity != null && !biometricPromptStarted) {
            biometricPromptStarted = true
            launchBiometricLogin(isAutomatic = true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        Card(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(20.dp)
                .fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(AppSpacing),
            ) {
                Text(
                    "Sign in to TaraRumPum",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Use Gmail or Facebook first. Outlook stays available when it is configured. Email is the fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                var email by rememberSaveable { mutableStateOf("") }
                var password by rememberSaveable { mutableStateOf("") }

                Text("Continue with", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProviderAuthButton(
                        provider = "Gmail",
                        selected = false,
                        enabled = !loading && googleConfigured,
                        onClick = {
                            val host = componentActivity
                            if (host == null) {
                                message = "Google sign-in unavailable on this screen."
                                return@ProviderAuthButton
                            }
                            loading = true
                            message = ""
                            scope.launch {
                                when (val result = container.providerAuthManager.signIn("gmail", host)) {
                                    is com.tararumpum.mobile.auth.ProviderAuthResult.Success -> {
                                        val auth = container.authRepository.loginWithProvider(
                                            provider = result.identity.provider,
                                            fullName = result.identity.fullName,
                                            email = result.identity.email,
                                        )
                                        message = auth.message
                                    }

                                    is com.tararumpum.mobile.auth.ProviderAuthResult.Failure -> {
                                        message = result.message
                                    }

                                    com.tararumpum.mobile.auth.ProviderAuthResult.Cancelled -> {
                                        message = "Google sign-in cancelled."
                                    }
                                }
                                loading = false
                            }
                        },
                    )
                    ProviderAuthButton(
                        provider = "Facebook",
                        selected = false,
                        enabled = !loading && facebookConfigured,
                        onClick = {
                            val host = componentActivity
                            if (host == null) {
                                message = "Facebook sign-in unavailable on this screen."
                                return@ProviderAuthButton
                            }
                            loading = true
                            message = ""
                            scope.launch {
                                when (val result = container.providerAuthManager.signIn("facebook", host)) {
                                    is com.tararumpum.mobile.auth.ProviderAuthResult.Success -> {
                                        val auth = container.authRepository.loginWithProvider(
                                            provider = result.identity.provider,
                                            fullName = result.identity.fullName,
                                            email = result.identity.email,
                                        )
                                        message = auth.message
                                    }

                                    is com.tararumpum.mobile.auth.ProviderAuthResult.Failure -> {
                                        message = result.message
                                    }

                                    com.tararumpum.mobile.auth.ProviderAuthResult.Cancelled -> {
                                        message = "Facebook sign-in cancelled."
                                    }
                                }
                                loading = false
                            }
                        },
                    )
                    if (outlookConfigured) {
                        ProviderAuthButton(
                            provider = "Outlook",
                            selected = false,
                            enabled = !loading,
                            onClick = {
                                val host = componentActivity
                                if (host == null) {
                                    message = "Outlook sign-in unavailable on this screen."
                                    return@ProviderAuthButton
                                }
                                loading = true
                                message = ""
                                scope.launch {
                                    when (val result = container.providerAuthManager.signIn("outlook", host)) {
                                        is com.tararumpum.mobile.auth.ProviderAuthResult.Success -> {
                                            val auth = container.authRepository.loginWithProvider(
                                                provider = result.identity.provider,
                                                fullName = result.identity.fullName,
                                                email = result.identity.email,
                                            )
                                            message = auth.message
                                        }

                                        is com.tararumpum.mobile.auth.ProviderAuthResult.Failure -> {
                                            message = result.message
                                        }

                                        com.tararumpum.mobile.auth.ProviderAuthResult.Cancelled -> {
                                            message = "Outlook sign-in cancelled."
                                        }
                                    }
                                    loading = false
                                }
                            },
                        )
                    }
                    ProviderAuthButton(
                        provider = "Email",
                        selected = loginMode == "Email",
                        onClick = { loginMode = "Email" },
                    )
                }

                if (loginMode == "Email") {
                    OutlinedTextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") })
                    OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") })
                    Button(
                        onClick = {
                            loading = true
                            message = ""
                            scope.launch {
                                val result = container.authRepository.login(email, password)
                                message = result.message
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loading,
                    ) { Text("Continue with email") }
                    Text(
                        "Email sign-in is kept as a fallback for existing accounts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        buildString {
                            append("Provider sign-in requires configured credentials. ")
                            append("Primary: Gmail, Facebook.")
                            if (outlookConfigured) {
                                append(" Outlook is also enabled.")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (canBiometricLogin) {
                    OutlinedButton(
                        onClick = {
                            launchBiometricLogin(isAutomatic = false)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loading,
                    ) { Text("Login with biometrics") }
                }

                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                }
                CopyrightNotice()
            }
        }
    }
}

@Composable
private fun ProviderAuthButton(
    provider: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val background = if (selected) {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
            ),
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.66f),
                MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            ),
        )
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .background(background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderLogoBadge(provider = provider)
        Text(
            text = provider,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ProviderLogoBadge(provider: String) {
    when (provider) {
        "Gmail" -> Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Text("G", color = Color(0xFF4285F4), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }

        "Facebook" -> Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0xFF1877F2)),
            contentAlignment = Alignment.Center,
        ) {
            Text("f", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }

        "Outlook" -> Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0A64D0)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Email,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }

        else -> Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Email,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannerShell(
    container: AppContainer,
    userId: Long,
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
) {
    val hostContext = LocalContext.current
    val context = hostContext.applicationContext
    val scope = rememberCoroutineScope()
    var appInForeground by remember { mutableStateOf(true) }
    val notificationPermissionGranted = remember {
        mutableStateOf(hasPlannerNotificationPermission(hostContext))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationPermissionGranted.value = granted || hasPlannerNotificationPermission(hostContext)
    }

    DisposableEffect(hostContext) {
        val activity = hostContext as? androidx.activity.ComponentActivity
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START,
                    Lifecycle.Event.ON_RESUME,
                    -> appInForeground = true
                    Lifecycle.Event.ON_STOP -> appInForeground = false
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    val history = container.historyRepository.recentSearches(userId, limit = 5).collectAsState(initial = emptyList()).value
    var profileRefreshNonce by rememberSaveable { mutableIntStateOf(0) }
    val user = produceState<AuthUser?>(initialValue = null, userId, profileRefreshNonce) {
        value = container.authRepository.getUserById(userId)
    }.value
    val remoteTripContext = container.plannerRepository.remoteContext.collectAsState(initial = null).value

    var source by rememberSaveable { mutableStateOf("Bengaluru") }
    var destination by rememberSaveable { mutableStateOf("Mysuru") }
    var startDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var days by rememberSaveable { mutableIntStateOf(5) }
    var travelers by rememberSaveable { mutableIntStateOf(2) }
    var preferredHotelStars by rememberSaveable { mutableIntStateOf(3) }
    var pace by rememberSaveable { mutableStateOf("Balanced") }
    val selectedInterests = remember { mutableStateListOf("Heritage", "Nature") }
    var homePlanningMode by rememberSaveable { mutableStateOf(HomePlanningMode.DirectRoute) }
    var optimizeWaypoints by rememberSaveable { mutableStateOf(true) }
    var avoidNight by rememberSaveable { mutableStateOf(true) }
    val viaStops = remember { mutableStateListOf<ViaStop>() }
    var nextViaCity by rememberSaveable { mutableStateOf("") }
    var nextViaDays by rememberSaveable { mutableIntStateOf(1) }
    val interestCandidates = remember { mutableStateListOf<String>() }
    var selectedInterestDestination by rememberSaveable { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loadingStage by remember { mutableStateOf("") }
    var loadingProgress by remember { mutableFloatStateOf(0f) }
    var showCuratingMessage by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<ItineraryPlan?>(null) }
    val feedbackLog = remember { mutableStateListOf<FeedbackEntry>() }
    var travelCoins by rememberSaveable { mutableIntStateOf(0) }
    var premiumUntilIso by rememberSaveable { mutableStateOf<String?>(null) }
    var feedbackLockedPlanKey by rememberSaveable { mutableStateOf<String?>(null) }
    var generationNonce by rememberSaveable { mutableIntStateOf(0) }
    var planningJob by remember { mutableStateOf<Job?>(null) }
    var offlineBundleRefreshNonce by rememberSaveable { mutableIntStateOf(0) }
    val paidTripKeys = remember { mutableStateListOf<String>() }
    var activeTab by rememberSaveable { mutableStateOf(PlannerTab.Home) }
    var showProfileMenu by remember { mutableStateOf(false) }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var showPackAdminSheet by rememberSaveable { mutableStateOf(false) }
    val currentPlanKey = planPlanKey(plan)
    val isProUser = remember(premiumUntilIso, paidTripKeys.size) {
        premiumStatusLabel(premiumUntilIso, paidTripKeys.toList()) != "Free"
    }
    val proStatus = remember(premiumUntilIso, paidTripKeys.size) {
        premiumStatusLabel(premiumUntilIso, paidTripKeys.toList())
    }
    val installedBundleKeys = remember(offlineBundleRefreshNonce) {
        installedOfflineBundleKeys(context)
    }

    fun resetDraftPlanState(status: String) {
        generationNonce += 1
        planningJob?.cancel()
        planningJob = null
        loading = false
        loadingProgress = 0f
        loadingStage = ""
        showCuratingMessage = false
        plan = null
        feedbackLockedPlanKey = null
        if (status.isNotBlank()) {
            message = status
        }
    }

    fun applyDraftChange(status: String = "Trip draft updated. Build itinerary again.") {
        if (loading || planningJob != null || plan != null) {
            resetDraftPlanState(status)
        }
    }

    val onLoadFromHistory: (SearchHistoryItem) -> Unit = { row ->
        val today = LocalDate.now()
        val historyDate = runCatching { LocalDate.parse(row.startDateIso) }.getOrNull()
        source = row.source
        destination = row.destination
        homePlanningMode = HomePlanningMode.DirectRoute
        selectedInterestDestination = row.destination
        interestCandidates.clear()
        startDate = when {
            historyDate == null -> today.toString()
            historyDate.isBefore(today) -> today.toString()
            else -> historyDate.toString()
        }
        days = row.days
        viaStops.clear()
        viaStops.addAll(row.viaStops)
        plan = row.cachedPlan
        feedbackLockedPlanKey = null
        message = if (historyDate != null && historyDate.isBefore(today)) {
            "Loaded recent trip. Start date moved to today (past dates are disabled)."
        } else if (row.cachedPlan != null) {
            "Loaded full itinerary from recent searches."
        } else {
            "Loaded previous trip draft."
        }
    }

    val onFreshSearch: () -> Unit = {
        resetDraftPlanState("")
        source = "Bengaluru"
        destination = "Mysuru"
        startDate = LocalDate.now().toString()
        days = 5
        travelers = 2
        preferredHotelStars = 3
        pace = "Balanced"
        selectedInterests.clear()
        selectedInterests.addAll(listOf("Heritage", "Nature"))
        homePlanningMode = HomePlanningMode.DirectRoute
        optimizeWaypoints = true
        avoidNight = true
        viaStops.clear()
        nextViaCity = ""
        nextViaDays = 1
        interestCandidates.clear()
        selectedInterestDestination = ""
        plan = null
        feedbackLockedPlanKey = null
        message = "Started a fresh search. Intermediate stops cleared."
        activeTab = PlannerTab.Home
    }

    val onGenerate: () -> Unit = onGenerate@{
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPermissionGranted.value) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val parsedDate = try {
            LocalDate.parse(startDate)
        } catch (_: DateTimeParseException) {
            null
        }
        if (parsedDate == null) {
            message = "Invalid date format. Use YYYY-MM-DD."
            return@onGenerate
        }
        if (parsedDate.isBefore(LocalDate.now())) {
            message = "Past dates are not allowed. Pick today or a future date."
            return@onGenerate
        }
        val effectiveDestination = when (homePlanningMode) {
            HomePlanningMode.DirectRoute -> destination.trim()
            HomePlanningMode.InterestDriven -> selectedInterestDestination.trim()
        }
        if (effectiveDestination.isBlank()) {
            message = if (homePlanningMode == HomePlanningMode.InterestDriven) {
                "Search places and select one destination first."
            } else {
                "Select a destination city first."
            }
            return@onGenerate
        }
        destination = effectiveDestination

        planningJob?.cancel()
        loading = true
        message = "Planning..."
        loadingProgress = 0.06f
        loadingStage = ""
        showCuratingMessage = false
        generationNonce += 1
        val requestNonce = generationNonce
        val startedTab = activeTab
        planningJob = scope.launch {
            try {
                val req = TripRequest(
                    source = source.trim(),
                    destination = effectiveDestination,
                    viaStops = viaStops.toList(),
                    startDate = parsedDate,
                    days = days,
                    travelers = travelers,
                    preferredHotelStars = preferredHotelStars.coerceIn(2, 5),
                    pace = pace,
                    interests = selectedInterests.toList().ifEmpty { listOf("Heritage", "Nature") },
                    optimizeWaypoints = optimizeWaypoints,
                    avoidNightDriving = avoidNight,
                )
                val endpoints = container.session.endpointSettings.first()
                val (generated, loadedFromCache) = withContext(Dispatchers.IO) {
                    val cached = container.historyRepository.cachedPlanFor(userId = userId, request = req)
                    if (cached != null) {
                        cached to true
                    } else {
                        container.plannerRepository.generatePlan(
                            request = req,
                            endpointSettings = endpoints,
                            userName = user?.fullName.orEmpty(),
                            userEmail = user?.email.orEmpty(),
                            onProgress = { update: PlannerProgressUpdate ->
                                if (requestNonce != generationNonce) return@generatePlan
                                scope.launch {
                                    loadingProgress = update.progress.coerceIn(loadingProgress, 1f)
                                    loadingStage = update.stage.label
                                    if (update.showCuratingMessage || update.usedOnlineFallback) {
                                        showCuratingMessage = true
                                        message = update.message.ifBlank { "Sit back and relax — curating your itinerary…" }
                                    }
                                }
                            },
                        ) to false
                    }
                }
                if (requestNonce != generationNonce) {
                    return@launch
                }
                plan = generated
                feedbackLockedPlanKey = null
                container.historyRepository.saveSearch(userId, req, generated)
                loadingProgress = 1f
                loadingStage = "Done"
                showCuratingMessage = false
                val backendSynced = !loadedFromCache && container.plannerRepository.remoteContext.value != null
                val completionTab = activeTab
                val adaptiveNote = when (generated.telemetry?.nextMode) {
                    "fast" -> " Speed optimization is active for upcoming searches."
                    "quality" -> " Quality optimization is active for upcoming searches."
                    else -> " Adaptive balancing is active for upcoming searches."
                }
                message = if (loadedFromCache) {
                    "Loaded from recent searches cache.$adaptiveNote"
                } else if (backendSynced) {
                    "Trip ready (backend synced).$adaptiveNote"
                } else {
                    "Trip ready.$adaptiveNote"
                }
                val routeLabel = "${req.source} -> ${req.destination}"
                when {
                    !appInForeground -> {
                        showPlannerReadyNotification(
                            context = context,
                            routeLabel = routeLabel,
                            notificationPermissionGranted = notificationPermissionGranted.value,
                        )
                    }
                    completionTab != PlannerTab.Home && completionTab != PlannerTab.Itinerary -> {
                        Toast.makeText(
                            hostContext,
                            "Itinerary ready for $routeLabel",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    startedTab == PlannerTab.Home || completionTab == PlannerTab.Home -> {
                        activeTab = PlannerTab.Itinerary
                    }
                }
            } catch (_: CancellationException) {
                if (requestNonce == generationNonce) {
                    message = "Planning cancelled."
                }
            } catch (t: Throwable) {
                message = "Failed to generate itinerary: ${t.message ?: "unknown error"}"
            } finally {
                if (requestNonce != generationNonce) {
                    return@launch
                }
                delay(220)
                loading = false
                loadingProgress = 0f
                loadingStage = ""
                showCuratingMessage = false
                planningJob = null
            }
        }
    }

    val onCancelPlanning: () -> Unit = {
        generationNonce += 1
        planningJob?.cancel()
        planningJob = null
        loading = false
        loadingProgress = 0f
        loadingStage = ""
        showCuratingMessage = false
        message = "Planning cancelled."
    }

    LaunchedEffect(remoteTripContext?.remoteUserId) {
        val remoteUserId = remoteTripContext?.remoteUserId ?: return@LaunchedEffect
        runCatching { container.plannerRepository.tokenBalance(remoteUserId) }
            .onSuccess { balance ->
                travelCoins = balance.balance
                premiumUntilIso = balance.premiumUntil
            }
    }

    LaunchedEffect(loading, generationNonce) {
        if (!loading) return@LaunchedEffect
        delay(300)
        if (loading && !showCuratingMessage) {
            showCuratingMessage = true
            if (message.isBlank() || message == "Planning...") {
                message = "Sit back and relax — curating your itinerary…"
            }
            if (loadingStage.isBlank()) {
                loadingStage = "Finding places"
            }
            if (loadingProgress < 0.12f) {
                loadingProgress = 0.12f
            }
        }
    }

    val onDownloadPdf: () -> Unit = onDownloadPdf@{
        val current = plan ?: return@onDownloadPdf
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ItineraryPdfExporter.exportToDownloads(context, current)
                }
                message = "PDF saved: ${result.locationLabel}"
            } catch (t: Throwable) {
                message = "PDF export failed: ${t.message ?: "unknown error"}"
            }
        }
    }

    val onShareWhatsapp: () -> Unit = onShareWhatsapp@{
        val current = plan ?: return@onShareWhatsapp
        scope.launch {
            try {
                val shareable = withContext(Dispatchers.IO) {
                    ItineraryPdfExporter.exportToShareCache(context, current)
                }
                val direct = shareViaWhatsApp(context, shareable.uri)
                message = if (direct) "Opened WhatsApp with itinerary PDF." else "WhatsApp unavailable. Opened share sheet."
            } catch (t: Throwable) {
                message = "WhatsApp share failed: ${t.message ?: "unknown error"}"
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        val useRail = maxWidth >= 860.dp

        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (!useRail) {
                    PlannerBottomBar(selected = activeTab, onSelected = { activeTab = it })
                }
            },
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (useRail) {
                    PlannerRail(selected = activeTab, onSelected = { activeTab = it })
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(12.dp),
                ) {
                    AnimatedContent(
                        targetState = activeTab,
                        label = "tab-content",
                        transitionSpec = {
                            (slideInHorizontally(animationSpec = tween(220), initialOffsetX = { it / 5 }) + fadeIn(animationSpec = tween(220))).togetherWith(
                                slideOutHorizontally(animationSpec = tween(180), targetOffsetX = { -it / 6 }) + fadeOut(animationSpec = tween(180)),
                            )
                        },
                    ) { tab ->
                        when (tab) {
                            PlannerTab.Home -> HomeScreen(
                                source = source,
                                destination = destination,
                                planningMode = homePlanningMode,
                                interestCandidates = interestCandidates,
                                selectedInterestDestination = selectedInterestDestination,
                                startDate = startDate,
                                days = days,
                                travelers = travelers,
                                pace = pace,
                                selectedInterests = selectedInterests,
                                avoidNight = avoidNight,
                                viaStops = viaStops,
                                nextViaCity = nextViaCity,
                                nextViaDays = nextViaDays,
                                loading = loading,
                                message = message,
                                history = history,
                                onSource = {
                                    if (it != source) {
                                        applyDraftChange("Source updated. Previous search stopped.")
                                        source = it
                                    }
                                },
                                onDestination = {
                                    if (it != destination) {
                                        applyDraftChange("Destination updated. Previous search stopped.")
                                        destination = it
                                    }
                                },
                                onStartDate = {
                                    if (it != startDate) {
                                        applyDraftChange("Travel date updated. Build itinerary again.")
                                        startDate = it
                                    }
                                },
                                onDaysDelta = { delta ->
                                    val next = (days + delta).coerceIn(1, 14)
                                    if (next != days) {
                                        applyDraftChange("Trip length updated. Build itinerary again.")
                                        days = next
                                    }
                                },
                                onTravelersDelta = { delta ->
                                    val next = (travelers + delta).coerceIn(1, 12)
                                    if (next != travelers) {
                                        applyDraftChange("Traveler count updated. Build itinerary again.")
                                        travelers = next
                                    }
                                },
                                onPace = {
                                    if (it != pace) {
                                        applyDraftChange("Trip style updated. Build itinerary again.")
                                        pace = it
                                    }
                                },
                                onToggleInterest = { interest ->
                                    applyDraftChange("Interests updated. Build itinerary again.")
                                    val updated = applyInterestToggle(
                                        selected = selectedInterests.toList(),
                                        toggled = interest,
                                    )
                                    selectedInterests.clear()
                                    selectedInterests.addAll(updated.take(6))
                                },
                                onToggleAvoidNight = {
                                    applyDraftChange("Driving preference updated. Build itinerary again.")
                                    avoidNight = !avoidNight
                                },
                                onNextViaCity = { nextViaCity = it },
                                onNextViaDaysDelta = { delta ->
                                    val next = (nextViaDays + delta).coerceIn(1, 14)
                                    if (next != nextViaDays) {
                                        nextViaDays = next
                                    }
                                },
                                onAddVia = {
                                    if (nextViaCity.isNotBlank() && viaStops.size < 4) {
                                        applyDraftChange("Intermediate stops updated. Build itinerary again.")
                                        viaStops.add(ViaStop(nextViaCity.trim(), nextViaDays))
                                        nextViaCity = ""
                                        nextViaDays = 1
                                    }
                                },
                                onRemoveVia = { idx ->
                                    applyDraftChange("Intermediate stops updated. Build itinerary again.")
                                    viaStops.removeAt(idx)
                                },
                                onLoadHistory = onLoadFromHistory,
                                onFreshSearch = onFreshSearch,
                                onGenerate = onGenerate,
                                onCancelPlanning = onCancelPlanning,
                                onPlanningModeChange = {
                                    applyDraftChange("Planning mode updated. Build itinerary again.")
                                    homePlanningMode = it
                                    interestCandidates.clear()
                                    selectedInterestDestination = ""
                                },
                                onSearchInterestPlaces = {
                                    if (selectedInterests.isEmpty()) {
                                        message = "Pick at least one interest to search places."
                                    } else {
                                        val found = suggestDestinationsByInterest(
                                            fromCity = source,
                                            interests = selectedInterests.toList(),
                                        )
                                        interestCandidates.clear()
                                        interestCandidates.addAll(found)
                                        selectedInterestDestination = found.firstOrNull().orEmpty()
                                        if (found.isEmpty()) {
                                            message = "No matching places found. Try different interests."
                                        } else {
                                            message = "Select one destination from suggested places."
                                        }
                                    }
                                },
                                onSelectInterestDestination = {
                                    applyDraftChange("Destination updated. Previous search stopped.")
                                    selectedInterestDestination = it
                                    destination = it
                                },
                                loadingStage = loadingStage,
                                loadingProgress = loadingProgress,
                                showCuratingMessage = showCuratingMessage,
                            )

                            PlannerTab.DayExperience -> DayExperienceScreen(history = history)

                            PlannerTab.Itinerary -> ItineraryScreen(
                                plan = plan,
                                loading = loading,
                                onDownloadPdf = onDownloadPdf,
                                onShareWhatsapp = onShareWhatsapp,
                                onTripPaid = { key ->
                                    if (key != null && !paidTripKeys.contains(key)) {
                                        paidTripKeys.add(key)
                                        message = "Trip payment marker saved."
                                    }
                                },
                                isPaid = currentPlanKey != null && paidTripKeys.contains(currentPlanKey),
                            )

                            PlannerTab.Map -> MapScreen(plan = plan)

                            PlannerTab.Booking -> ScrollableSection {
                                val current = plan
                                if (current == null) {
                                    EmptyState(
                                        title = "No booking data",
                                        subtitle = "Generate itinerary first to access booking partners.",
                                    )
                                } else {
                                    BookingSection(
                                        plan = current,
                                        isPaid = currentPlanKey != null && paidTripKeys.contains(currentPlanKey),
                                        onTripPaid = { key ->
                                            if (key != null && !paidTripKeys.contains(key)) {
                                                paidTripKeys.add(key)
                                                message = "Trip payment marker saved."
                                            }
                                        },
                                    )
                                }
                            }

                            PlannerTab.Feedback -> FeedbackScreen(
                                travelerName = user?.fullName,
                                plan = plan,
                                planKey = currentPlanKey,
                                lockedPlanKey = feedbackLockedPlanKey,
                                history = history,
                                feedbackLog = feedbackLog,
                                plannerRepository = container.plannerRepository,
                                remoteContext = remoteTripContext,
                                paidTripKeys = paidTripKeys.toSet(),
                                onCoinsUpdated = { travelCoins = it.coerceAtLeast(0) },
                                onLockPlanFeedback = { feedbackLockedPlanKey = it },
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        IconButton(onClick = { showProfileMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(
                            expanded = showProfileMenu,
                            onDismissRequest = { showProfileMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (darkTheme) "Use light theme" else "Use dark theme")
                                },
                                onClick = {
                                    onThemeChange(!darkTheme)
                                    showProfileMenu = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Profile") },
                                onClick = {
                                    showProfileMenu = false
                                    showProfileSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Karnataka tools") },
                                onClick = {
                                    showProfileMenu = false
                                    showPackAdminSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Logout") },
                                onClick = {
                                    showProfileMenu = false
                                    scope.launch { container.authRepository.logout() }
                                },
                            )
                            DropdownMenuItem(
                                enabled = false,
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            user?.fullName?.ifBlank { "Traveler" } ?: "Traveler",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            user?.email?.ifBlank { "No email" } ?: "No email",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "Tokens: $travelCoins • $proStatus",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                },
                                onClick = {},
                            )
                        }
                    }
                }
            }
        }
    }
    if (showProfileSheet) {
        ModalBottomSheet(onDismissRequest = { showProfileSheet = false }) {
            ProfileScreen(
                user = user,
                tokenBalance = travelCoins,
                isProUser = isProUser,
                proStatus = proStatus,
                premiumUntilIso = premiumUntilIso,
                installedBundleKeys = installedBundleKeys,
                onSaveProfile = { fullName, age, phone ->
                    scope.launch {
                        val result = container.authRepository.updateProfile(
                            userId = userId,
                            fullName = fullName,
                            age = age,
                            phoneNumber = phone,
                        )
                        message = result.message
                        if (result.success) {
                            profileRefreshNonce += 1
                        }
                    }
                },
                onLogout = {
                    scope.launch { container.authRepository.logout() }
                },
                onInstallBundle = { preset ->
                    val status = installOfflineBundlePreset(context, container.plannerRepository, preset)
                    message = status
                    offlineBundleRefreshNonce += 1
                },
                onImportBundleTree = { uri ->
                    val status = importOfflineBundleTree(context, container.plannerRepository, uri)
                    message = status
                    offlineBundleRefreshNonce += 1
                },
            )
        }
    }
    if (showPackAdminSheet) {
        ModalBottomSheet(onDismissRequest = { showPackAdminSheet = false }) {
            KarnatakaPackAdminScreen(
                repository = container.karnatakaPackRepository,
                onDismiss = { showPackAdminSheet = false },
            )
        }
    }
}

@Composable
private fun PlannerBottomBar(selected: PlannerTab, onSelected: (PlannerTab) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    ) {
        MainPlannerTabs.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelected(tab) },
                icon = { PlannerTabIcon(tab = tab, selected = tab == selected) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun PlannerRail(selected: PlannerTab, onSelected: (PlannerTab) -> Unit) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    ) {
        Spacer(Modifier.height(8.dp))
        MainPlannerTabs.forEach { tab ->
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelected(tab) },
                icon = { PlannerTabIcon(tab = tab, selected = tab == selected) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun PlannerTabIcon(tab: PlannerTab, selected: Boolean) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val icon = when (tab) {
        PlannerTab.Home -> Icons.Filled.Home
        PlannerTab.DayExperience -> Icons.Filled.Restaurant
        PlannerTab.Itinerary -> Icons.Filled.TravelExplore
        PlannerTab.Map -> Icons.Filled.Map
        PlannerTab.Booking -> Icons.Filled.DirectionsCar
        PlannerTab.Feedback -> Icons.Filled.Event
    }
    Icon(
        imageVector = icon,
        contentDescription = tab.label,
        tint = tint,
    )
}

@Composable
private fun HomeScreen(
    source: String,
    destination: String,
    planningMode: HomePlanningMode,
    interestCandidates: List<String>,
    selectedInterestDestination: String,
    startDate: String,
    days: Int,
    travelers: Int,
    pace: String,
    selectedInterests: List<String>,
    avoidNight: Boolean,
    viaStops: List<ViaStop>,
    nextViaCity: String,
    nextViaDays: Int,
    loading: Boolean,
    message: String,
    history: List<SearchHistoryItem>,
    onSource: (String) -> Unit,
    onDestination: (String) -> Unit,
    onStartDate: (String) -> Unit,
    onDaysDelta: (Int) -> Unit,
    onTravelersDelta: (Int) -> Unit,
    onPace: (String) -> Unit,
    onToggleInterest: (String) -> Unit,
    onToggleAvoidNight: () -> Unit,
    onNextViaCity: (String) -> Unit,
    onNextViaDaysDelta: (Int) -> Unit,
    onAddVia: () -> Unit,
    onRemoveVia: (Int) -> Unit,
    onLoadHistory: (SearchHistoryItem) -> Unit,
    onFreshSearch: () -> Unit,
    onGenerate: () -> Unit,
    onCancelPlanning: () -> Unit,
    onPlanningModeChange: (HomePlanningMode) -> Unit,
    onSearchInterestPlaces: () -> Unit,
    onSelectInterestDestination: (String) -> Unit,
    loadingStage: String,
    loadingProgress: Float,
    showCuratingMessage: Boolean,
) {
    val compactLayout = LocalConfiguration.current.screenWidthDp < 420
    val tinyLayout = LocalConfiguration.current.screenWidthDp < 360
    val fieldSpacing = if (tinyLayout) 6.dp else 8.dp
    val effectiveDestinationView = if (planningMode == HomePlanningMode.InterestDriven) {
        selectedInterestDestination
    } else {
        destination
    }
    val distinctHistory = remember(history) {
        history
            .distinctBy { row ->
                "${row.source.trim().lowercase(Locale.US)}|${row.destination.trim().lowercase(Locale.US)}"
            }
            .take(5)
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HeroCard()
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(fieldSpacing),
                    ) {
                        Text("Itinerary builder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        OutlinedSectionPanel(title = "Planning mode") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                ToggleChip(
                                    label = "Direct route",
                                    active = planningMode == HomePlanningMode.DirectRoute,
                                    onToggle = { onPlanningModeChange(HomePlanningMode.DirectRoute) },
                                )
                                ToggleChip(
                                    label = "Interest based",
                                    active = planningMode == HomePlanningMode.InterestDriven,
                                    onToggle = { onPlanningModeChange(HomePlanningMode.InterestDriven) },
                                )
                            }
                        }
                        if (planningMode == HomePlanningMode.DirectRoute) {
                            OutlinedSectionPanel(title = "Route") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(fieldSpacing),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        CityAutoCompleteField(
                                            value = source,
                                            onValueChange = onSource,
                                            label = "From",
                                            dense = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        CityAutoCompleteField(
                                            value = destination,
                                            onValueChange = onDestination,
                                            label = "To",
                                            blocked = setOf(source.trim()),
                                            dense = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                            OutlinedSectionPanel(title = "Trip style") {
                                PaceDropdown(
                                    pace = pace,
                                    onPace = onPace,
                                    dense = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing)) {
                                    ToggleChip(label = "No night drive", active = avoidNight, onToggle = onToggleAvoidNight)
                                }
                            }
                            OutlinedSectionPanel(title = "Date and travelers") {
                                TravelDateField(
                                    value = startDate,
                                    onValueChange = onStartDate,
                                    dense = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(fieldSpacing))
                                Row(horizontalArrangement = Arrangement.spacedBy(fieldSpacing), modifier = Modifier.fillMaxWidth()) {
                                    CounterStepper(
                                        label = "Days",
                                        value = days,
                                        compact = true,
                                        modifier = Modifier.weight(1f),
                                        onMinus = { onDaysDelta(-1) },
                                        onPlus = { onDaysDelta(1) },
                                    )
                                    CounterStepper(
                                        label = "People",
                                        value = travelers,
                                        compact = true,
                                        modifier = Modifier.weight(1f),
                                        onMinus = { onTravelersDelta(-1) },
                                        onPlus = { onTravelersDelta(1) },
                                    )
                                }
                            }
                            OutlinedSectionPanel(title = "Intermediate stops") {
                                Row(horizontalArrangement = Arrangement.spacedBy(fieldSpacing), modifier = Modifier.fillMaxWidth()) {
                                    Box(modifier = Modifier.weight(0.56f)) {
                                        CityAutoCompleteField(
                                        value = nextViaCity,
                                        onValueChange = onNextViaCity,
                                        label = "Add stop",
                                        blocked = (viaStops.map { it.city } + source + destination).toSet(),
                                        dense = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    CounterStepper(
                                        label = "Stop days",
                                        value = nextViaDays,
                                        compact = true,
                                        modifier = Modifier.weight(0.44f),
                                        onMinus = { onNextViaDaysDelta(-1) },
                                        onPlus = { onNextViaDaysDelta(1) },
                                    )
                                }
                                val routeFlow = buildString {
                                    append(source.ifBlank { "A" })
                                    viaStops.forEach { stop -> append(" -> ${stop.city}") }
                                    append(" -> ${destination.ifBlank { "B" }}")
                                }
                                Text("Route: $routeFlow", style = MaterialTheme.typography.bodySmall)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(fieldSpacing),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Button(
                                        onClick = onAddVia,
                                        modifier = Modifier.weight(1f),
                                    ) { Text("Add", maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { if (viaStops.isNotEmpty()) onRemoveVia(viaStops.lastIndex) },
                                        modifier = Modifier.weight(1f),
                                        enabled = viaStops.isNotEmpty(),
                                    ) { Text("Remove", maxLines = 1) }
                                }
                            }
                        } else {
                            OutlinedSectionPanel(title = "Start from") {
                                CityAutoCompleteField(
                                    value = source,
                                    onValueChange = onSource,
                                    label = "From",
                                    dense = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            OutlinedSectionPanel(title = "Trip style") {
                                PaceDropdown(
                                    pace = pace,
                                    onPace = onPace,
                                    dense = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    ToggleChip(label = "No night drive", active = avoidNight, onToggle = onToggleAvoidNight)
                                }
                            }
                            OutlinedSectionPanel(title = "Date and travelers") {
                                TravelDateField(
                                    value = startDate,
                                    onValueChange = onStartDate,
                                    dense = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(fieldSpacing))
                                Row(horizontalArrangement = Arrangement.spacedBy(fieldSpacing), modifier = Modifier.fillMaxWidth()) {
                                    CounterStepper(
                                        label = "Days",
                                        value = days,
                                        compact = true,
                                        modifier = Modifier.weight(1f),
                                        onMinus = { onDaysDelta(-1) },
                                        onPlus = { onDaysDelta(1) },
                                    )
                                    CounterStepper(
                                        label = "People",
                                        value = travelers,
                                        compact = true,
                                        modifier = Modifier.weight(1f),
                                        onMinus = { onTravelersDelta(-1) },
                                        onPlus = { onTravelersDelta(1) },
                                    )
                                }
                            }
                            OutlinedSectionPanel(title = "Interests") {
                                InterestGrid(
                                    options = InterestSuggestions,
                                    selected = selectedInterests,
                                    onToggle = onToggleInterest,
                                )
                            }
                            Button(
                                onClick = onSearchInterestPlaces,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !loading,
                            ) {
                                Text("Search places")
                            }
                            if (interestCandidates.isNotEmpty()) {
                                OutlinedSectionPanel(title = "Select destination") {
                                    FlowChipGrid(
                                        options = interestCandidates,
                                    ) { place ->
                                        ToggleChip(
                                            label = place,
                                            active = selectedInterestDestination.equals(place, ignoreCase = true),
                                            onToggle = { onSelectInterestDestination(place) },
                                        )
                                    }
                                }
                                Text(
                                    "Chosen: ${effectiveDestinationView.ifBlank { "None" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            item {
                if (compactLayout) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(fieldSpacing),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = onFreshSearch,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loading,
                        ) {
                            Text("Fresh search")
                        }
                        Button(
                            onClick = onGenerate,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loading,
                        ) {
                            Text(if (loading) "Planning..." else "Build itinerary")
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(fieldSpacing), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onFreshSearch,
                            modifier = Modifier.weight(1f),
                            enabled = !loading,
                        ) {
                            Text("Fresh search")
                        }
                        Button(
                            onClick = onGenerate,
                            modifier = Modifier.weight(1f),
                            enabled = !loading,
                        ) {
                            Text(if (loading) "Planning..." else "Build itinerary")
                        }
                    }
                }
                Text(
                    "Fresh search clears route, dates and intermediate cities for a clean plan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (loading) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onCancelPlanning, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel planning")
                    }
                    if (showCuratingMessage) {
                        Spacer(Modifier.height(8.dp))
                        Text("Sit back and relax — curating your itinerary…", fontWeight = FontWeight.SemiBold)
                        Text(
                            loadingStage.ifBlank { "Finding places" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(
                            progress = { loadingProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing),
                    ) {
                        Text("Recent searches", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (distinctHistory.isEmpty()) {
                            Text("No previous searches yet.")
                        } else {
                            distinctHistory.forEach { row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f))
                                        .clickable { onLoadHistory(row) }
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${row.source} -> ${row.destination}", fontWeight = FontWeight.SemiBold)
                                    }
                                    Text("Use", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            item { CopyrightNotice() }
        }
    }
}

@Composable
private fun OutlinedSectionPanel(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterestGrid(
    options: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { interest ->
            ToggleChip(
                label = interest,
                active = selected.contains(interest),
                onToggle = { onToggle(interest) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChipGrid(
    options: List<String>,
    chip: @Composable (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            chip(option)
        }
    }
}

@Composable
private fun DayExperienceScreen(history: List<SearchHistoryItem>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locationClient = remember(context) { LocationServices.getFusedLocationProviderClient(context) }
    val offlinePoiIndex = remember(context) { OfflinePoiIndex.fromSeededAsset(context) }
    val karnatakaPackRepository = remember(context) { KarnatakaPackRepository(context) }
    val seededCatalog = remember { dayExperienceSeedCatalog() }
    val dayPlanCache = remember { LruMap<String, DayExperiencePlan>(18) }
    val dayPlanCacheLock = remember { Any() }
    var selectedExperience by rememberSaveable { mutableStateOf(DayExperienceKind.Dining.name) }
    var selectedCuisine by rememberSaveable { mutableStateOf(DiningCuisine.SouthIndian.name) }
    var selectedMealFocuses by rememberSaveable { mutableStateOf(listOf("Full day")) }
    var selectedPicnicFocus by rememberSaveable { mutableStateOf("Water body") }
    var currentLat by rememberSaveable { mutableStateOf<Double?>(null) }
    var currentLon by rememberSaveable { mutableStateOf<Double?>(null) }
    var currentLocationCapturedAtMs by rememberSaveable { mutableLongStateOf(0L) }
    var currentArea by rememberSaveable { mutableStateOf("Current location") }
    var statusMessage by rememberSaveable { mutableStateOf("Turn on location to build a same-day outing.") }
    var locationRefreshNonce by rememberSaveable { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    var karnatakaPackReady by remember { mutableStateOf(false) }
    var dayPlan by remember { mutableStateOf<DayExperiencePlan?>(null) }
    var selectedDiningPoi by remember { mutableStateOf<PoiPoint?>(null) }

    val locationEnabled = remember(locationRefreshNonce) { isDeviceLocationEnabled(context) }
    val permissionGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val distinctHistory = remember(history) {
        history
            .distinctBy { row ->
                "${row.source.trim().lowercase(Locale.US)}|${row.destination.trim().lowercase(Locale.US)}"
            }
            .take(5)
    }

    fun loadCurrentLocation() {
        if (!locationEnabled) {
            statusMessage = "Location services are off. Enable them to build nearby experiences."
            return
        }
        if (!permissionGranted) {
            statusMessage = "Allow location permission to use Day Experience."
            return
        }
        locating = true
        statusMessage = "Finding a precise nearby location fix."
        scope.launch {
            val fix = acquirePreciseCurrentLocation(context, locationClient)
            locating = false
            if (fix == null) {
                statusMessage = "Precise location unavailable. Move outdoors and retry."
                return@launch
            }
            currentLat = fix.latitude
            currentLon = fix.longitude
            currentLocationCapturedAtMs = fix.capturedAtEpochMs
            currentArea = withContext(Dispatchers.Default) {
                offlinePoiIndex.preloadFor(
                    lat = fix.latitude,
                    lon = fix.longitude,
                    radiusM = 15_000,
                )
                resolveCurrentAreaLabel(
                    context = context,
                    lat = fix.latitude,
                    lon = fix.longitude,
                    offlinePoiIndex = offlinePoiIndex,
                    seededCatalog = seededCatalog,
                )
            }
            val accuracyLabel = fix.accuracyMeters
                ?.takeIf { it.isFinite() }
                ?.let { " (${it.toInt()} m accuracy)" }
                .orEmpty()
            statusMessage = "Using location near $currentArea$accuracyLabel."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            statusMessage = "Location permission granted. Fetching current location."
            loadCurrentLocation()
        } else {
            statusMessage = "Location permission denied. Day Experience needs it for nearby planning."
        }
    }

    LaunchedEffect(locationEnabled, permissionGranted, locationRefreshNonce) {
        if (locationEnabled && permissionGranted && currentLat == null && !locating) {
            loadCurrentLocation()
        }
    }

    LaunchedEffect(Unit) {
        val ready = withContext(Dispatchers.IO) {
            val metadata = runCatching { karnatakaPackRepository.metadata() }.getOrNull()
            when {
                metadata != null && metadata.poiCount > 0 -> true
                else -> runCatching { karnatakaPackRepository.installBundledBaseline().poiCount > 0 }.getOrDefault(false)
            }
        }
        karnatakaPackReady = ready
    }

    val experience = remember(selectedExperience) {
        runCatching { DayExperienceKind.valueOf(selectedExperience) }.getOrElse { DayExperienceKind.Dining }
    }
    val cuisine = remember(selectedCuisine) {
        runCatching { DiningCuisine.valueOf(selectedCuisine) }.getOrElse { DiningCuisine.SouthIndian }
    }

    ScrollableSection {
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("One-day experience", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Pick a mood. We will shape the day around it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Location", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (!locationEnabled) {
                    Text(
                        "Device location is off. Enable location services to use nearby day plans.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { openLocationSettings(context) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Open settings") }
                        OutlinedButton(
                            onClick = { locationRefreshNonce += 1 },
                            modifier = Modifier.weight(1f),
                        ) { Text("I enabled it") }
                    }
                } else if (!permissionGranted) {
                    Text(
                        "Allow location once to plan from where you are right now.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Allow location") }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(currentArea, fontWeight = FontWeight.SemiBold)
                            Text(statusMessage, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = {
                            locationRefreshNonce += 1
                            loadCurrentLocation()
                        }) {
                            Text(if (locating) "Locating..." else "Refresh")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Experience", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                FlowChipGrid(options = DayExperienceKind.values().map { it.label }) { optionLabel ->
                    val option = DayExperienceKind.values().first { it.label == optionLabel }
                    ToggleChip(
                        label = option.label,
                        active = option == experience,
                        onToggle = {
                            selectedExperience = option.name
                            dayPlan = null
                        },
                    )
                }
                Text(
                    when (experience) {
                        DayExperienceKind.Dining -> "Breakfast to dinner, without wasting the day."
                        DayExperienceKind.Picnic -> "Easy escapes for a daylight reset."
                        DayExperienceKind.Heritage -> "Culture-rich hours, not crowded chaos."
                        DayExperienceKind.TempleTrail -> "A calm spiritual run with practical pacing."
                        DayExperienceKind.NatureDrive -> "Scenic road, fresh air, return before dark."
                        DayExperienceKind.Explore -> "Less touristy, more memorable."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (experience == DayExperienceKind.Dining) {
                    Text("Meal window", fontWeight = FontWeight.SemiBold)
                    FlowChipGrid(options = listOf("Full day", "Breakfast", "Lunch", "Dinner")) { meal ->
                        ToggleChip(
                            label = meal,
                            active = selectedMealFocuses.contains(meal),
                            onToggle = {
                                selectedMealFocuses = updateMealFocusSelection(selectedMealFocuses, meal)
                                dayPlan = null
                            },
                        )
                    }
                    Text("Cuisine focus", fontWeight = FontWeight.SemiBold)
                    FlowChipGrid(options = DiningCuisine.values().map { it.label }) { optionLabel ->
                        val option = DiningCuisine.values().first { it.label == optionLabel }
                        ToggleChip(
                            label = option.label,
                            active = option == cuisine,
                            onToggle = {
                                selectedCuisine = option.name
                                dayPlan = null
                            },
                        )
                    }
                }
                if (experience == DayExperienceKind.Picnic) {
                    Text("Picnic mood", fontWeight = FontWeight.SemiBold)
                    FlowChipGrid(options = listOf("Water body", "Mountain", "Museum", "Garden", "Fort")) { focus ->
                        ToggleChip(
                            label = focus,
                            active = selectedPicnicFocus == focus,
                            onToggle = {
                                selectedPicnicFocus = focus
                                dayPlan = null
                            },
                        )
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            val resolvedLocation = resolveActiveDayExperienceLocation(
                                context = context,
                                locationClient = locationClient,
                                offlinePoiIndex = offlinePoiIndex,
                                seededCatalog = seededCatalog,
                                cachedLat = currentLat,
                                cachedLon = currentLon,
                                cachedArea = currentArea,
                                cachedCapturedAtMs = currentLocationCapturedAtMs,
                                onLocatingChanged = { locating = it },
                                onStatus = { statusMessage = it },
                            )
                            if (resolvedLocation == null) {
                                statusMessage = "Fetch current location first."
                                return@launch
                            }
                            currentLat = resolvedLocation.latitude
                            currentLon = resolvedLocation.longitude
                            currentArea = resolvedLocation.areaLabel
                            currentLocationCapturedAtMs = resolvedLocation.capturedAtEpochMs
                            val cacheKey = dayExperienceCacheKey(
                                lat = resolvedLocation.latitude,
                                lon = resolvedLocation.longitude,
                                currentArea = resolvedLocation.areaLabel,
                                experience = experience,
                                cuisine = cuisine,
                                mealFocuses = selectedMealFocuses,
                                scenicFocus = selectedPicnicFocus,
                            )
                            synchronized(dayPlanCacheLock) {
                                dayPlanCache[cacheKey]
                            }?.let { cached ->
                                dayPlan = cached
                                statusMessage = "Loaded the saved nearby plan."
                                return@launch
                            }
                            planning = true
                            val repositoryForPlan = if (karnatakaPackReady) {
                                karnatakaPackRepository
                            } else {
                                val ready = withContext(Dispatchers.IO) {
                                    ensureDayExperienceKarnatakaPackReady(karnatakaPackRepository)
                                }
                                if (ready) {
                                    karnatakaPackReady = true
                                    karnatakaPackRepository
                                } else {
                                    null
                                }
                            }
                            val generated = withContext(Dispatchers.Default) {
                                buildDayExperiencePlan(
                                    lat = resolvedLocation.latitude,
                                    lon = resolvedLocation.longitude,
                                    currentArea = resolvedLocation.areaLabel,
                                    experience = experience,
                                    cuisine = cuisine,
                                    mealFocuses = selectedMealFocuses,
                                    scenicFocus = selectedPicnicFocus,
                                    karnatakaPackRepository = repositoryForPlan,
                                    offlinePoiIndex = offlinePoiIndex,
                                    seededCatalog = seededCatalog,
                                )
                            }
                            planning = false
                            if (generated == null) {
                                statusMessage = "Not enough nearby options found within 120 km. Try another experience."
                            } else {
                                synchronized(dayPlanCacheLock) {
                                    dayPlanCache[cacheKey] = generated
                                }
                                dayPlan = generated
                                statusMessage = "One-day experience ready."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !planning && locationEnabled && permissionGranted,
                ) {
                    Text(if (planning) "Building..." else "Build day experience")
                }
            }
        }

        if (planning) {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Curating a one-day plan near $currentArea.")
                }
            }
        }

        if (!planning && statusMessage.isNotBlank()) {
            Text(statusMessage, style = MaterialTheme.typography.bodySmall)
        }

        dayPlan?.let { readyPlan ->
            if (readyPlan.mealSections.isNotEmpty()) {
                DiningDayExperienceCard(
                    plan = readyPlan,
                    onViewPoi = { selectedDiningPoi = it },
                )
            } else {
                DayExperienceTimelineCard(plan = readyPlan)
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Recent searches", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (distinctHistory.isEmpty()) {
                    Text("No route history yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    distinctHistory.forEach { row ->
                        Text("${row.source} -> ${row.destination}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        selectedDiningPoi?.let { poi ->
            PoiDetailsSheet(
                poi = poi,
                section = "restaurants",
                onDismiss = { selectedDiningPoi = null },
            )
        }

        CopyrightNotice()
    }
}

@Composable
private fun ItineraryScreen(
    plan: ItineraryPlan?,
    loading: Boolean,
    onDownloadPdf: () -> Unit,
    onShareWhatsapp: () -> Unit,
    onTripPaid: (String?) -> Unit,
    isPaid: Boolean,
) {
    if (loading && plan == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Text(
                    text = "Planning in progress. Please wait for completion.",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            LoadingSkeleton()
        }
        return
    }
    if (plan == null) {
        EmptyState(
            title = "No itinerary yet",
            subtitle = "Generate a trip from Home to see day plans, services and inspiration.",
        )
        return
    }
    val context = LocalContext.current
    val compactLayout = LocalConfiguration.current.screenWidthDp < 420
    val tripKey = planPlanKey(plan)
    var paymentStatus by rememberSaveable(plan.summary.routeOverview) { mutableStateOf("") }
    var expandedSection by rememberSaveable(plan.summary.routeOverview) { mutableStateOf("summary") }

    fun toggleSection(section: String) {
        expandedSection = if (expandedSection == section) "" else section
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (loading) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Text(
                    text = "Planning in progress. Please wait for completion.",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onDownloadPdf, modifier = Modifier.weight(1f)) {
                Text("Download PDF", maxLines = 1)
            }
            OutlinedButton(onClick = onShareWhatsapp, modifier = Modifier.weight(1f)) {
                Text("Whatsapp", maxLines = 1)
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Event, contentDescription = "Best season", tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Best season suggestion: ${bestTimeForCity(plan.destination.name)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (!isPaid) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Unlock full itinerary", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Complete payment to unlock Excursion and trip feedback questions.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (compactLayout) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val started = openUpiPaymentIntent(
                                        context = context,
                                        upiId = "tararumpum@upi",
                                        payeeName = "TaraRumPum",
                                        amountInr = 49.0,
                                        note = "Trip pass ${plan.summary.routeOverview}",
                                    )
                                    paymentStatus = if (started) {
                                        "UPI app opened. Complete payment and tap Payment done."
                                    } else {
                                        "No UPI app found on this device."
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Payment link") }
                            Button(
                                onClick = {
                                    onTripPaid(tripKey)
                                    paymentStatus = "Payment marked done. Excursion unlocked."
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Payment done") }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val started = openUpiPaymentIntent(
                                        context = context,
                                        upiId = "tararumpum@upi",
                                        payeeName = "TaraRumPum",
                                        amountInr = 49.0,
                                        note = "Trip pass ${plan.summary.routeOverview}",
                                    )
                                    paymentStatus = if (started) {
                                        "UPI app opened. Complete payment and tap Payment done."
                                    } else {
                                        "No UPI app found on this device."
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Payment link") }
                            Button(
                                onClick = {
                                    onTripPaid(tripKey)
                                    paymentStatus = "Payment marked done. Excursion unlocked."
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Payment done") }
                        }
                    }
                    if (paymentStatus.isNotBlank()) {
                        Text(paymentStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        } else {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Text(
                    "Payment confirmed. Full itinerary unlocked.",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        ScrollableSection {
            CollapsibleSectionCard(
                title = "Travel summary",
                icon = Icons.Filled.Event,
                expanded = expandedSection == "summary",
                onToggle = { toggleSection("summary") },
            ) {
                TravelSummarySection(plan = plan)
            }
            CollapsibleSectionCard(
                title = "Travel itinerary",
                icon = Icons.Filled.TravelExplore,
                expanded = expandedSection == "itinerary",
                onToggle = { toggleSection("itinerary") },
            ) {
                OverviewSection(plan = plan, includeRecommendation = isPaid)
            }
            CollapsibleSectionCard(
                title = "Inspiration",
                icon = Icons.Filled.Map,
                expanded = expandedSection == "inspiration",
                onToggle = { toggleSection("inspiration") },
            ) {
                InspirationSection(plan)
            }
        }
        CopyrightNotice()
    }
}

@Composable
private fun CompactIconTabLabel(label: String, icon: ImageVector) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ScrollableSection(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(title, fontWeight = FontWeight.SemiBold)
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.Remove else Icons.Filled.Add,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MapScreen(plan: ItineraryPlan?) {
    if (plan == null) {
        EmptyState(
            title = "Map will appear here",
            subtitle = "Generate itinerary first to render route and service overlays.",
        )
        return
    }
    val context = LocalContext.current
    val compactLayout = LocalConfiguration.current.screenWidthDp < 420
    var showStops by remember { mutableStateOf(false) }
    var navigationHint by remember { mutableStateOf("") }
    val routeWindowMinutes = remember(plan.summary.roadTimeHr) {
        (plan.summary.roadTimeHr * 60.0).toInt().coerceAtLeast(70)
    }
    val selectedRouteMealStops = remember(plan.selectedRouteStops) {
        curatedPois(plan.selectedRouteStops).filter { it.category.contains("restaurant", ignoreCase = true) }
    }
    val routeRestaurants = remember(plan.summary.routeOverview, routeWindowMinutes, plan.selectedRouteStops) {
        (selectedRouteMealStops + onRoutePois(curatedPois(plan.restaurants), routeWindowMinutes))
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
            .take(5)
    }
    val routeHospitals = remember(plan.summary.routeOverview, routeWindowMinutes) {
        onRoutePois(curatedPois(plan.hospitals), routeWindowMinutes)
    }
    val routeRepairs = remember(plan.summary.routeOverview, routeWindowMinutes) {
        onRoutePois(curatedPois(plan.repairShops), routeWindowMinutes)
    }
    val routeFuel = remember(plan.summary.routeOverview, routeWindowMinutes) {
        onRoutePois(curatedPois(plan.fuelStations), routeWindowMinutes)
    }
    val routeHotels = remember(plan.summary.routeOverview, routeWindowMinutes) {
        onRoutePois(curatedPois(plan.hotels), routeWindowMinutes)
    }
    val routeAssist = remember(plan.summary.routeOverview, routeWindowMinutes) {
        buildRouteAssistantEntries(
            restaurants = routeRestaurants,
            hospitals = routeHospitals,
            repairs = routeRepairs,
            fuels = routeFuel,
        )
    }
    val locationClient = remember(context) { LocationServices.getFusedLocationProviderClient(context) }
    fun startSmartNavigation() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            navigationHint = openGoogleMapsNavigation(context, plan)
            return
        }
        locationClient.lastLocation
            .addOnSuccessListener { location ->
                navigationHint = openGoogleMapsNavigation(
                    context = context,
                    plan = plan,
                    currentLat = location?.latitude,
                    currentLon = location?.longitude,
                )
            }
            .addOnFailureListener {
                navigationHint = openGoogleMapsNavigation(context, plan)
            }
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startSmartNavigation()
        } else {
            navigationHint = "Location permission denied. Using trip source as navigation origin."
            openGoogleMapsNavigation(context, plan)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (compactLayout) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            startSmartNavigation()
                        } else {
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Start navigation")
                }
                OutlinedButton(onClick = { showStops = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Show stops")
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            startSmartNavigation()
                        } else {
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Start navigation")
                }
                OutlinedButton(onClick = { showStops = true }, modifier = Modifier.weight(1f)) {
                    Text("Show stops")
                }
            }
        }
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NativeMapSection(
                plan = plan,
                restaurants = routeRestaurants,
                hospitals = routeHospitals,
                repairs = routeRepairs,
                fuel = routeFuel,
                hotels = routeHotels,
            )
            if (routeAssist.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Route assistant", fontWeight = FontWeight.SemiBold)
                        routeAssist.forEach { entry ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(entry.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                if (entry.phone != null) {
                                    Text(
                                        entry.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { openDialer(context, entry.phone) },
                                    )
                                } else {
                                    Text(entry.subtitle, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Text(
                            "Use Show stops for all alternatives and marker-level details.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (navigationHint.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = navigationHint,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Legend()
            CopyrightNotice()
        }
    }

    if (showStops) {
        ModalBottomSheet(onDismissRequest = { showStops = false }) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("Stops", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                item {
                    StopsCategoryCard(
                        title = "Restaurants",
                        icon = Icons.Filled.TravelExplore,
                        items = routeRestaurants,
                        includePhone = false,
                    )
                }
                item {
                    StopsCategoryCard(
                        title = "Hospitals",
                        icon = Icons.Filled.Event,
                        items = routeHospitals,
                        includePhone = true,
                    )
                }
                item {
                    StopsCategoryCard(
                        title = "Repair shops",
                        icon = Icons.Filled.DirectionsCar,
                        items = routeRepairs,
                        includePhone = false,
                    )
                }
                item {
                    StopsCategoryCard(
                        title = "Fuel stations",
                        icon = Icons.Filled.Map,
                        items = routeFuel,
                        includePhone = false,
                    )
                }
                item {
                    StopsCategoryCard(
                        title = "Hotels",
                        icon = Icons.Filled.Home,
                        items = routeHotels,
                        includePhone = true,
                    )
                }
                item { Spacer(Modifier.height(6.dp)) }
            }
        }
    }
}

@Composable
private fun ProfileScreen(
    user: AuthUser?,
    tokenBalance: Int,
    isProUser: Boolean,
    proStatus: String,
    premiumUntilIso: String?,
    installedBundleKeys: Set<String>,
    onSaveProfile: (String, Int?, String) -> Unit,
    onLogout: () -> Unit,
    onInstallBundle: suspend (OfflineBundlePreset) -> Unit,
    onImportBundleTree: suspend (Uri) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var fullName by rememberSaveable(user?.id) { mutableStateOf(user?.fullName.orEmpty()) }
    var ageText by rememberSaveable(user?.id) { mutableStateOf(user?.age?.toString().orEmpty()) }
    var phoneText by rememberSaveable(user?.id) { mutableStateOf(user?.phoneNumber.orEmpty()) }
    var bundleStatus by rememberSaveable { mutableStateOf("") }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                bundleStatus = "Importing offline bundle…"
                onImportBundleTree(uri)
                bundleStatus = "Offline bundle import finished."
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user?.fullName ?: "Traveler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Card(
                                shape = RoundedCornerShape(999.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isProUser) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            ) {
                                Text(
                                    text = proStatus,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Card(
                            shape = RoundedCornerShape(999.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        ) {
                            Text(
                                text = "Tokens: $tokenBalance",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text("Sign-in: ${user?.authProvider?.replaceFirstChar { it.uppercaseChar() } ?: "Email"}")
                    if (!premiumUntilIso.isNullOrBlank()) {
                        Text(
                            "Premium until: ${premiumUntilIso.take(10)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing),
                ) {
                    Text("Profile details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Name") },
                    )
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { ageText = it.filter { ch -> ch.isDigit() }.take(3) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Age") },
                    )
                    OutlinedTextField(
                        value = user?.email.orEmpty(),
                        onValueChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = true,
                        label = { Text("Email ID") },
                    )
                    OutlinedTextField(
                        value = phoneText,
                        onValueChange = { phoneText = it.take(20) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Phone number") },
                    )
                    Button(onClick = { onSaveProfile(fullName, ageText.toIntOrNull(), phoneText) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Save profile")
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Suggested profile add-ons", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("• Emergency contacts")
                    Text("• Saved co-travelers")
                    Text("• Medical preferences")
                    Text("• Preferred meal types")
                    Text("• Vehicle/license details")
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Offline packs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Install Karnataka packs locally so nearby food and same-day experiences stay grounded even when connectivity is weak.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OfflineBundlePresets.forEach { preset ->
                        val installed = installedBundleKeys.contains(preset.key)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(preset.label, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (installed) "Installed" else "Available",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(preset.description, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        scope.launch {
                                            bundleStatus = "Installing ${preset.label}…"
                                            onInstallBundle(preset)
                                            bundleStatus = "${preset.label} is ready."
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (installed) "Reinstall ${preset.label}" else "Install ${preset.label}")
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Import external bundle")
                    }
                    if (bundleStatus.isNotBlank()) {
                        Text(bundleStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
                Text("Logout")
            }
        }
        item { CopyrightNotice() }
    }
}

@Composable
private fun KarnatakaPackAdminScreen(
    repository: KarnatakaPackRepository,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var refreshNonce by remember { mutableIntStateOf(0) }
    var status by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val metadata by produceState<PackMetadataEntity?>(initialValue = null, repository, refreshNonce) {
        value = repository.metadata()
    }
    var validation by remember(refreshNonce) { mutableStateOf<ValidationStats?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Karnataka pack tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Install the bundled baseline, trigger a background refresh, and inspect the installed pack health.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = {
                            running = true
                            scope.launch {
                                runCatching { repository.installBundledBaseline() }
                                    .onSuccess {
                                        status = "Bundled Karnataka baseline installed (${it.poiCount} POIs)."
                                        refreshNonce += 1
                                    }
                                    .onFailure {
                                        status = "Baseline install failed: ${it.message ?: "unknown error"}"
                                    }
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Install bundled baseline")
                    }
                    OutlinedButton(
                        onClick = {
                            repository.scheduleBackgroundRefresh()
                            status = "Background refresh scheduled."
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Trigger background refresh")
                    }
                    OutlinedButton(
                        onClick = {
                            repository.schedulePeriodicRefresh()
                            status = "Daily Karnataka sync scheduled."
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Enable daily sync")
                    }
                    Button(
                        onClick = {
                            running = true
                            scope.launch {
                                runCatching { repository.validate() }
                                    .onSuccess {
                                        validation = it
                                        status = "Validation complete."
                                    }
                                    .onFailure {
                                        status = "Validation failed: ${it.message ?: "unknown error"}"
                                    }
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Run validation")
                    }
                    if (status.isNotBlank()) {
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Installed pack", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (metadata == null) {
                        Text("No Karnataka baseline installed yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Version: ${metadata?.packVersion.orEmpty()}")
                        Text("POIs: ${metadata?.poiCount ?: 0}")
                        Text("Format: ${metadata?.format.orEmpty()}")
                        Text("Installed: ${metadata?.installedAt?.let { epochToDateTime(it) } ?: "-"}")
                        Text("License: ${metadata?.licenseSummary.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        validation?.let { stats ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Validation stats", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Total POIs: ${stats.totalPois}")
                        Text("Outside Karnataka boundary: ${stats.outsideBoundary}")
                        Text("Merged duplicates: ${stats.mergedPois}")
                        Text("Top cities", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        stats.cityCounts.take(5).forEach { (name, count) ->
                            Text("• $name: $count", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Top districts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        stats.districtCounts.take(5).forEach { (name, count) ->
                            Text("• $name: $count", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item {
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun BookingSection(
    plan: ItineraryPlan,
    isPaid: Boolean,
    onTripPaid: (String?) -> Unit,
) {
    val context = LocalContext.current
    val openPartnerUrl: (String) -> Unit = { url ->
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
    var upiStatus by rememberSaveable(plan.summary.routeOverview) { mutableStateOf("") }
    val tripKey = planPlanKey(plan)
    val roadTripPartners = roadTripBookingPartners(plan)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Trip payment (UPI)", fontWeight = FontWeight.SemiBold)
                Text(
                    if (isPaid) {
                        "Payment marker available for this trip."
                    } else {
                        "Paying trip pass can be used as one strong travel-completion signal."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val started = openUpiPaymentIntent(
                                context = context,
                                upiId = "tararumpum@upi",
                                payeeName = "TaraRumPum",
                                amountInr = 49.0,
                                note = "Trip pass ${plan.summary.routeOverview}",
                            )
                            upiStatus = if (started) {
                                "UPI app opened. Complete payment and mark confirmation."
                            } else {
                                "No UPI app found on device."
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Pay via UPI") }
                    Button(
                        onClick = {
                            onTripPaid(tripKey)
                            upiStatus = "Payment marked for this itinerary."
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Mark paid") }
                }
                if (upiStatus.isNotBlank()) {
                    Text(upiStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Text("Book by transport mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        BookingPartnerGroup(
            title = "Car / Road trip",
            icon = {
                Icon(
                    imageVector = Icons.Filled.DirectionsCar,
                    contentDescription = "Car booking",
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            partners = roadTripPartners,
            onOpen = openPartnerUrl,
        )
        BookingPartnerGroup(
            title = "Train",
            icon = {
                Icon(
                    imageVector = Icons.Filled.Train,
                    contentDescription = "Train booking",
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            partners = listOf(
                "IRCTC" to "https://www.irctc.co.in/",
                "ConfirmTkt" to "https://www.confirmtkt.com/",
                "RailYatri" to "https://www.railyatri.in/",
            ),
            onOpen = openPartnerUrl,
        )
        BookingPartnerGroup(
            title = "Flight",
            icon = {
                Icon(
                    imageVector = Icons.Filled.FlightTakeoff,
                    contentDescription = "Flight booking",
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            partners = listOf(
                "MakeMyTrip Flights" to "https://www.makemytrip.com/flights/",
                "ixigo Flights" to "https://www.ixigo.com/flights",
                "Cleartrip" to "https://www.cleartrip.com/flights",
            ),
            onOpen = openPartnerUrl,
        )
        BookingPartnerGroup(
            title = "Bus",
            icon = {
                Icon(
                    imageVector = Icons.Filled.TravelExplore,
                    contentDescription = "Bus booking",
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            partners = listOf(
                "RedBus" to "https://www.redbus.in/",
                "AbhiBus" to "https://www.abhibus.com/",
                "Goibibo Bus" to "https://www.goibibo.com/bus/",
            ),
            onOpen = openPartnerUrl,
        )
        BookingPartnerGroup(
            title = "Hotels",
            icon = {
                Icon(
                    imageVector = Icons.Filled.Home,
                    contentDescription = "Hotel booking",
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            partners = listOf(
                "Booking.com" to "https://www.booking.com/",
                "MakeMyTrip Hotels" to "https://www.makemytrip.com/hotels/",
                "Goibibo Hotels" to "https://www.goibibo.com/hotels/",
            ),
            onOpen = openPartnerUrl,
        )
    }
}

private fun roadTripBookingPartners(plan: ItineraryPlan): List<Pair<String, String>> {
    val standard = listOf(
        "Savaari Intercity" to "https://www.savaari.com/",
        "Zoomcar Self-drive" to "https://www.zoomcar.com/",
        "Avis India" to "https://www.avis.co.in/",
    )
    val roadPrimary = plan.summary.bestTransportMode.contains("road", ignoreCase = true) ||
        plan.summary.bestTransportMode.contains("car", ignoreCase = true) ||
        plan.travelSegments.any { it.optimalMode.contains("road", ignoreCase = true) || it.optimalMode.contains("car", ignoreCase = true) }
    if (!roadPrimary) {
        return standard
    }

    val sourceCity = plan.source.name.substringBefore(",").trim()
    val destinationCity = plan.destination.name.substringBefore(",").trim()
    val out = linkedMapOf<String, String>()

    cityCabSearchPartners(sourceCity).forEach { (label, url) -> out.putIfAbsent(label, url) }
    if (!sourceCity.equals(destinationCity, ignoreCase = true)) {
        out.putIfAbsent(
            "$sourceCity -> $destinationCity taxi",
            "https://www.google.com/search?q=${Uri.encode("$sourceCity to $destinationCity taxi booking")}",
        )
    }
    cityCabSearchPartners(destinationCity).forEach { (label, url) -> out.putIfAbsent(label, url) }
    standard.forEach { (label, url) -> out.putIfAbsent(label, url) }
    return out.entries.map { it.toPair() }
}

private fun cityCabSearchPartners(city: String): List<Pair<String, String>> {
    val cleanCity = city.trim()
    if (cleanCity.isBlank()) return emptyList()
    return listOf(
        "$cleanCity local cabs" to "https://www.google.com/search?q=${Uri.encode("$cleanCity local cab booking")}",
        "$cleanCity outstation cabs" to "https://www.google.com/search?q=${Uri.encode("$cleanCity outstation cab booking")}",
    )
}

@Composable
private fun BookingPartnerGroup(
    title: String,
    icon: @Composable () -> Unit,
    partners: List<Pair<String, String>>,
    onOpen: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
                Text(title, fontWeight = FontWeight.SemiBold)
            }
            partners.forEach { (label, url) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpen(url) }
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PartnerLogoBadge(label, url)
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Open", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun PartnerLogoBadge(label: String, url: String) {
    val initials = label
        .split(" ", "/", ".", "-")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
    val color = when {
        "IRCTC" in label -> Color(0xFF1D4ED8)
        "Booking" in label -> Color(0xFF2563EB)
        "MakeMyTrip" in label -> Color(0xFFE11D48)
        "Goibibo" in label -> Color(0xFFF97316)
        "Zoomcar" in label -> Color(0xFF10B981)
        "RedBus" in label -> Color(0xFFDC2626)
        "Savaari" in label -> Color(0xFF8B5CF6)
        else -> MaterialTheme.colorScheme.secondary
    }
    val faviconUrl = remember(url) {
        "https://www.google.com/s2/favicons?sz=128&domain_url=${Uri.encode(url)}"
    }
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
        AsyncImage(
            model = faviconUrl,
            contentDescription = "$label icon",
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Fit,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedbackTripSelector(
    options: List<FeedbackTripChoice>,
    selectedKey: String,
    onSelected: (String) -> Unit,
) {
    if (options.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.key == selectedKey } ?: options.first()
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = selected.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Trip to review") },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onSelected(option.key)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun FeedbackScreen(
    travelerName: String?,
    plan: ItineraryPlan?,
    planKey: String?,
    lockedPlanKey: String?,
    history: List<SearchHistoryItem>,
    feedbackLog: MutableList<FeedbackEntry>,
    plannerRepository: PlannerRepository,
    remoteContext: RemoteTripContext?,
    paidTripKeys: Set<String>,
    onCoinsUpdated: (Int) -> Unit,
    onLockPlanFeedback: (String?) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val currentPlanKey = planKey ?: "no-plan"
    val selectedTripOptions = remember(currentPlanKey, history) {
        buildFeedbackTripChoices(currentPlanKey = currentPlanKey, history = history)
    }
    var selectedTripKey by rememberSaveable(currentPlanKey) {
        mutableStateOf(selectedTripOptions.firstOrNull()?.key ?: currentPlanKey)
    }
    LaunchedEffect(selectedTripOptions) {
        if (selectedTripOptions.none { it.key == selectedTripKey }) {
            selectedTripKey = selectedTripOptions.firstOrNull()?.key ?: "no-plan"
        }
    }
    val selectedHistory = selectedTripOptions.firstOrNull { it.key == selectedTripKey }?.history
    val selectedPlan = if (selectedTripKey == currentPlanKey) plan else null
    val paidSelectedTrip = paidTripKeys.contains(selectedTripKey)
    val isLocked = lockedPlanKey == selectedTripKey && selectedTripKey != "no-plan"
    val questions = remember(selectedTripKey, selectedPlan, selectedHistory, paidSelectedTrip) {
        if (paidSelectedTrip) {
            buildDynamicFeedbackQuestions(selectedPlan, selectedHistory)
        } else {
            emptyList()
        }
    }
    val ratings = remember(selectedTripKey) {
        mutableStateMapOf<String, Int>().apply {
            questions.forEach { put(it.id, 4) }
        }
    }
    var recommend by rememberSaveable { mutableStateOf(true) }
    var comments by rememberSaveable(selectedTripKey) { mutableStateOf("") }
    var formMessage by rememberSaveable { mutableStateOf("") }
    var submitting by rememberSaveable { mutableStateOf(false) }
    var tokenBalance by rememberSaveable { mutableIntStateOf(0) }
    var travelEvidence by remember(selectedTripKey) {
        mutableStateOf(
            travelEvidenceSummary(
                plan = selectedPlan,
                history = selectedHistory,
                currentLat = null,
                currentLon = null,
                isPaidTrip = paidTripKeys.contains(selectedTripKey),
            ),
        )
    }
    val locationClient = remember(context) { LocationServices.getFusedLocationProviderClient(context) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            travelEvidence = "Location permission denied. Using date-based trip signal only."
            return@rememberLauncherForActivityResult
        }
        locationClient.lastLocation
            .addOnSuccessListener { location ->
                travelEvidence = travelEvidenceSummary(
                    plan = selectedPlan,
                    history = selectedHistory,
                    currentLat = location?.latitude,
                    currentLon = location?.longitude,
                    isPaidTrip = paidTripKeys.contains(selectedTripKey),
                )
            }
            .addOnFailureListener {
                travelEvidence = "Location lookup failed. Using date-based trip signal only."
            }
    }

    LaunchedEffect(selectedTripKey, paidTripKeys) {
        travelEvidence = travelEvidenceSummary(
            plan = selectedPlan,
            history = selectedHistory,
            currentLat = null,
            currentLon = null,
            isPaidTrip = paidTripKeys.contains(selectedTripKey),
        )
        formMessage = ""
        comments = ""
    }

    LaunchedEffect(remoteContext?.remoteUserId, currentPlanKey) {
        val remoteUserId = remoteContext?.remoteUserId ?: return@LaunchedEffect
        runCatching { plannerRepository.tokenBalance(remoteUserId) }
            .onSuccess { balance ->
                tokenBalance = balance.balance
                onCoinsUpdated(balance.balance)
            }
    }
    LaunchedEffect(feedbackLog.size, currentPlanKey, remoteContext?.remoteUserId) {
        if (remoteContext == null) {
            val localCoins = feedbackLog.sumOf { it.tokensAwarded }
            tokenBalance = localCoins
            onCoinsUpdated(localCoins)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Help us improve your trips", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("Share quick feedback and earn travel coins.", style = MaterialTheme.typography.bodySmall)
                    if (!travelerName.isNullOrBlank()) {
                        Text("Traveler: $travelerName", style = MaterialTheme.typography.bodySmall)
                    }
                    FeedbackTripSelector(
                        options = selectedTripOptions,
                        selectedKey = selectedTripKey,
                        onSelected = { selectedTripKey = it },
                    )
                    if (remoteContext != null) {
                        Text("Trip sync: ${remoteContext.source} -> ${remoteContext.destination}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Travel coins: $tokenBalance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (!paidSelectedTrip) {
                        Text(
                            "Payment pending for this trip. Complete payment in Itinerary to unlock feedback questions.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (isLocked) {
                        Text(
                            "Feedback already submitted for this itinerary. Generate a new trip to unlock.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!paidSelectedTrip) {
                        Text("Feedback unlocks after payment confirmation for the selected trip.")
                    } else if (selectedPlan == null && selectedHistory == null) {
                        Text("Generate an itinerary first to enable trip-specific feedback.")
                    } else {
                        questions.forEach { question ->
                            RatingSelector(
                                label = question.label,
                                rating = ratings[question.id] ?: 4,
                                enabled = !isLocked,
                                onRating = { ratings[question.id] = it },
                            )
                        }
                    }

                    Text("Would you recommend TaraRumPum?", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleChip(label = "Yes", active = recommend, enabled = !isLocked, onToggle = { recommend = true })
                        ToggleChip(label = "No", active = !recommend, enabled = !isLocked, onToggle = { recommend = false })
                    }
                    OutlinedButton(
                        onClick = {
                            val text = "Try TaraRumPum for road trips and one-day plans: ${appShareProxyUrl()}"
                            openExternalUrl(context, "https://wa.me/?text=${Uri.encode(text)}")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = recommend,
                    ) {
                        Text("Share on WhatsApp")
                    }
                    if (!recommend) {
                        Text(
                            "WhatsApp sharing is disabled when you do not recommend the app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    OutlinedTextField(
                        value = comments,
                        onValueChange = { comments = it.take(320) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Comments (optional)") },
                        minLines = 3,
                        enabled = !isLocked,
                    )

                    Button(
                        onClick = {
                            if (submitting || isLocked) return@Button
                            if (!paidSelectedTrip) {
                                formMessage = "Complete payment first to unlock feedback."
                                return@Button
                            }
                            if (selectedTripKey == "no-plan") {
                                formMessage = "Select a trip first."
                                return@Button
                            }
                            val awardedTokens = questions.size.coerceAtLeast(1)
                            val overall = ratings["overall"] ?: ratings.values.firstOrNull() ?: 4
                            val appEase = ratings["app_ease"] ?: 4
                            val itineraryQuality = if (ratings.isEmpty()) {
                                4
                            } else {
                                (ratings.values.sum() / ratings.values.size.toDouble()).toInt().coerceIn(1, 5)
                            }
                            val entry = FeedbackEntry(
                                createdOn = LocalDate.now().toString(),
                                planKey = selectedTripKey,
                                overall = overall,
                                itineraryQuality = itineraryQuality,
                                appEase = appEase,
                                wouldRecommend = recommend,
                                comments = comments.trim(),
                                tokensAwarded = awardedTokens,
                            )
                            feedbackLog.add(0, entry)
                            tokenBalance += awardedTokens
                            onCoinsUpdated(tokenBalance)
                            submitting = true
                            scope.launch {
                                val remote = remoteContext
                                val answers = questions.associate { question ->
                                    question.id to (ratings[question.id] ?: 4).toString()
                                } + mapOf("would_recommend" to recommend.toString())
                                if (remote != null) {
                                    runCatching {
                                        plannerRepository.submitFeedback(
                                            tripId = remote.tripId,
                                            remoteUserId = remote.remoteUserId,
                                            rating = overall,
                                            answers = answers,
                                            comments = comments.trim(),
                                        )
                                    }.onSuccess { result ->
                                        tokenBalance = maxOf(tokenBalance, result.newBalance)
                                        onCoinsUpdated(tokenBalance)
                                        formMessage = "Feedback submitted. +$awardedTokens travel coins."
                                        onLockPlanFeedback(selectedTripKey)
                                    }.onFailure {
                                        formMessage = "Saved locally. +$awardedTokens travel coins."
                                        onLockPlanFeedback(selectedTripKey)
                                    }
                                } else {
                                    formMessage = "Feedback saved locally. +$awardedTokens travel coins."
                                    onLockPlanFeedback(selectedTripKey)
                                }
                                submitting = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !submitting && !isLocked && paidSelectedTrip,
                    ) {
                        Text(if (submitting) "Submitting..." else "Submit feedback")
                    }

                    if (formMessage.isNotBlank()) {
                        Text(formMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (remoteContext != null) {
                        OutlinedButton(
                            onClick = {
                                if (submitting) return@OutlinedButton
                                submitting = true
                                scope.launch {
                                    runCatching {
                                        plannerRepository.redeemTrial(remoteContext.remoteUserId)
                                    }.onSuccess { redeem ->
                                        tokenBalance = redeem.balance
                                        onCoinsUpdated(redeem.balance)
                                        formMessage = redeem.message
                                    }.onFailure { err ->
                                        formMessage = "Redeem failed: ${err.message ?: "unknown error"}"
                                    }
                                    submitting = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !submitting,
                        ) {
                            Text("Redeem premium trial")
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Travel verification", fontWeight = FontWeight.SemiBold)
                    Text(
                        "We verify using three signals: paid trip marker, trip-date window, and optional on-route location match.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(travelEvidence, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                locationClient.lastLocation
                                    .addOnSuccessListener { location ->
                                        travelEvidence = travelEvidenceSummary(
                                            plan = selectedPlan,
                                            history = selectedHistory,
                                            currentLat = location?.latitude,
                                            currentLon = location?.longitude,
                                            isPaidTrip = paidTripKeys.contains(selectedTripKey),
                                        )
                                    }
                                    .addOnFailureListener {
                                        travelEvidence = "Could not refresh location-based evidence."
                                    }
                            } else {
                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Check travel status")
                    }
                }
            }
        }
        if (feedbackLog.isNotEmpty()) {
            item {
                Text("Recent feedback", fontWeight = FontWeight.SemiBold)
            }
            items(feedbackLog.take(3)) { item ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.createdOn, style = MaterialTheme.typography.labelSmall)
                        Text("Overall ${item.overall}/5 • Itinerary ${item.itineraryQuality}/5 • Ease ${item.appEase}/5")
                        Text("Tokens earned: ${item.tokensAwarded}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Text(if (item.wouldRecommend) "Would recommend: Yes" else "Would recommend: No")
                        if (item.comments.isNotBlank()) {
                            Text(item.comments, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item { CopyrightNotice() }
    }
}

@Composable
private fun RatingSelector(
    label: String,
    rating: Int,
    enabled: Boolean = true,
    onRating: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { score ->
                val active = score == rating
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            },
                        )
                        .clickable(enabled = enabled) { onRating(score) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "$score",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactTabLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun HeroCard() {
    val compactLayout = LocalConfiguration.current.screenWidthDp < 390
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.secondary,
                        ),
                    ),
                )
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("TaraRumPum", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            HeroModeIcon(Icons.Filled.DirectionsCar, "Road")
                            HeroModeIcon(Icons.Filled.Train, "Rail")
                            HeroModeIcon(Icons.Filled.FlightTakeoff, "Fly")
                        }
                    }
                    Text(
                        "Roads to memories, planned right.",
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
                TravelHeroArtwork(
                    modifier = Modifier
                        .width(if (compactLayout) 104.dp else 124.dp)
                        .height(if (compactLayout) 84.dp else 96.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroModeIcon(icon: ImageVector, label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun TravelHeroArtwork(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(28f, 28f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = w * 0.17f,
                center = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.2f),
            )
            val routeColor = Color.White.copy(alpha = 0.70f)
            val routePoints = listOf(
                androidx.compose.ui.geometry.Offset(w * 0.14f, h * 0.72f),
                androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.52f),
                androidx.compose.ui.geometry.Offset(w * 0.54f, h * 0.62f),
                androidx.compose.ui.geometry.Offset(w * 0.76f, h * 0.34f),
            )
            routePoints.zipWithNext().forEach { (start, end) ->
                drawLine(
                    color = routeColor,
                    start = start,
                    end = end,
                    strokeWidth = 6f,
                )
            }
            routePoints.forEach { point ->
                drawCircle(color = Color.White, radius = 10f, center = point)
                drawCircle(color = accent.copy(alpha = 0.9f), radius = 5f, center = point)
            }
        }
        Icon(
            imageVector = Icons.Filled.DirectionsCar,
            contentDescription = "Road trip",
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 10.dp)
                .size(24.dp),
        )
        Icon(
            imageVector = Icons.Filled.Train,
            contentDescription = "Train trip",
            tint = Color.White.copy(alpha = 0.95f),
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (-8).dp, y = 6.dp)
                .size(26.dp),
        )
        Icon(
            imageVector = Icons.Filled.FlightTakeoff,
            contentDescription = "Flight trip",
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 14.dp)
                .size(24.dp),
        )
        Icon(
            imageVector = Icons.Filled.Map,
            contentDescription = "Trip planner",
            tint = Color.White.copy(alpha = 0.94f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 18.dp, top = 12.dp)
                .size(22.dp),
        )
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "loading-skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(animation = tween(700), repeatMode = RepeatMode.Reverse),
        label = "loading-alpha",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityAutoCompleteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    blocked: Set<String> = emptySet(),
    dense: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    val blockedNorm = blocked.map { it.trim().lowercase() }.toSet()
    val query = value.trim().lowercase()
    val allowSuggestions = query.length >= 2
    val suggestions = IndiaCitySuggestions
        .filter { city ->
            val cityLower = city.lowercase()
            cityLower !in blockedNorm && (
                allowSuggestions && (cityLower.startsWith(query) || cityLower.contains(query))
                )
        }
        .take(8)
    val showMenu = expanded && suggestions.isNotEmpty()
    ExposedDropdownMenuBox(
        expanded = showMenu,
        onExpandedChange = { expanded = !showMenu && allowSuggestions && suggestions.isNotEmpty() },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                expanded = it.trim().length >= 2
            },
            modifier = modifier
                .heightIn(min = if (dense) 50.dp else 56.dp)
                .fillMaxWidth()
                .menuAnchor(),
            label = { Text(label, style = if (dense) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            textStyle = if (dense) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(showMenu) },
        )
        ExposedDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { expanded = false },
        ) {
            suggestions.forEach { city ->
                DropdownMenuItem(
                    text = { Text(city) },
                    onClick = {
                        onValueChange(city)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun TravelDateField(
    value: String,
    onValueChange: (String) -> Unit,
    dense: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var openPicker by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val parsed = remember(value) { runCatching { LocalDate.parse(value) }.getOrDefault(today) }
    val safeInitialDate = if (parsed.isBefore(today)) today else parsed

    if (openPicker) {
        DisposableEffect(safeInitialDate) {
            val dialog = DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    onValueChange(LocalDate.of(year, month + 1, dayOfMonth).toString())
                },
                safeInitialDate.year,
                safeInitialDate.monthValue - 1,
                safeInitialDate.dayOfMonth,
            )
            dialog.datePicker.minDate = today
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            dialog.setOnDismissListener { openPicker = false }
            dialog.show()
            onDispose {
                dialog.dismiss()
            }
        }
    }

    OutlinedTextField(
        value = value,
        onValueChange = {},
        modifier = modifier
            .heightIn(min = if (dense) 50.dp else 56.dp)
            .fillMaxWidth()
            .clickable { openPicker = true },
        label = { Text(if (dense) "Date" else "Start date") },
        readOnly = true,
        singleLine = true,
        textStyle = if (dense) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
        trailingIcon = {
            IconButton(onClick = { openPicker = true }) {
                Icon(Icons.Filled.Event, contentDescription = "Pick start date")
            }
        },
    )
}

@Composable
private fun CounterStepper(
    label: String,
    value: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val iconSize = if (compact) 16.dp else 20.dp
    val labelStyle = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val valueStyle = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onMinus, modifier = Modifier.size(if (compact) 30.dp else 40.dp)) {
                Icon(Icons.Filled.Remove, contentDescription = "Decrease $label", modifier = Modifier.size(iconSize))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = labelStyle, maxLines = 1)
                Text(value.toString(), style = valueStyle, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            IconButton(onClick = onPlus, modifier = Modifier.size(if (compact) 30.dp else 40.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "Increase $label", modifier = Modifier.size(iconSize))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaceDropdown(
    pace: String,
    onPace: (String) -> Unit,
    dense: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        "Relaxed" to "Relaxed",
        "Balanced" to "Balanced",
        "Fast" to "Cover all tourist spots",
    )
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (dense) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Trip style", style = if (dense) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                options.forEach { (label, value) ->
                    ToggleChip(
                        label = label,
                        active = pace.equals(value, ignoreCase = true),
                        onToggle = { onPace(value) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    val bg = if (active) {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
            ),
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f),
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
            ),
        )
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(enabled = enabled) { onToggle() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                active -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
private fun TravelSummarySection(plan: ItineraryPlan) {
    val summary = plan.summary
    val season = bestTimeForCity(plan.destination.name)
    val weatherSummary = weatherSummaryText(plan.userDayPlan.ifEmpty { plan.recommendedDayPlan })
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val headerTint = MaterialTheme.colorScheme.primary
    val recommendation = if (summary.recommendedTripDays > summary.selectedTripDays) {
        "Add ${summary.recommendedTripDays - summary.selectedTripDays} more day(s) for a relaxed pace."
    } else if (summary.recommendedTripDays < summary.selectedTripDays) {
        "Trip can be completed in ${summary.recommendedTripDays} day(s) if needed."
    } else {
        "Selected days are aligned with the recommended duration."
    }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.18f),
                            tertiary.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f),
                        ),
                    ),
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Route", fontWeight = FontWeight.SemiBold, color = headerTint, style = MaterialTheme.typography.labelLarge)
            Text(summary.routeOverview, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                SummaryMetricColumn("Kms", "${summary.distanceKm}", headerTint, Modifier.weight(1f))
                SummaryMetricColumn("Time", "${summary.roadTimeHr} hr", headerTint, Modifier.weight(1f))
                SummaryMetricColumn("Mode", summary.bestTransportMode, headerTint, Modifier.weight(1f))
            }
            Text(
                "Trip style",
                style = MaterialTheme.typography.labelSmall,
                color = headerTint,
                fontWeight = FontWeight.SemiBold,
            )
            Text(summary.pace.replaceFirstChar { it.uppercaseChar() }, fontWeight = FontWeight.SemiBold)
            Text(
                "Recommendation",
                style = MaterialTheme.typography.labelSmall,
                color = headerTint,
                fontWeight = FontWeight.SemiBold,
            )
            Text(recommendation, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WbSunny, contentDescription = "Best season", tint = headerTint, modifier = Modifier.size(18.dp))
                Text("Best season: $season", style = MaterialTheme.typography.bodyMedium)
            }
            if (!weatherSummary.isNullOrBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Cloud, contentDescription = "Forecast", tint = headerTint, modifier = Modifier.size(18.dp))
                    Text("Forecast: $weatherSummary", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Caution note", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Start ${summary.recommendedStartTime} to beat the traffic. Avoid driving after ${summary.avoidNightDrivingAfter}.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricColumn(label: String, value: String, labelColor: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OverviewSection(plan: ItineraryPlan, includeRecommendation: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TransportModeIcon(modeFromLabel(plan.summary.bestTransportMode), tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                Text(
                    "Trip flow and essential stops",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        RouteConnectivity(plan)
        DayPlansSection(plan = plan, includeRecommended = includeRecommendation)

        ServiceSummaryRow(
            title = "Hospitals",
            icon = Icons.Filled.Event,
            items = curatedPois(plan.hospitals).take(3).map { "${it.name} (${poiPhone(it) ?: "108"})" },
        )
        ServiceSummaryRow(
            title = "Repair & Fuel",
            icon = Icons.Filled.DirectionsCar,
            items = (curatedPois(plan.repairShops).take(2) + curatedPois(plan.fuelStations).take(2))
                .map { "${it.name} (${it.area})" },
        )
        HotelHighlightsCard(curatedPois(plan.hotels).take(3))

        if (plan.ragInsights.isNotEmpty()) {
            var showInsights by rememberSaveable(plan.summary.routeOverview) { mutableStateOf(false) }
            TextButton(onClick = { showInsights = !showInsights }) {
                Text(if (showInsights) "Hide route insights" else "Show route insights")
            }
            AnimatedVisibility(showInsights) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    plan.ragInsights.take(3).forEach { insight ->
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(insight.title, fontWeight = FontWeight.SemiBold)
                                Text(insight.content, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text("Source: ${insight.source}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text(
                text = "Stops & Services",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                fontWeight = FontWeight.SemiBold,
            )
        }
        ServicesSection(plan)
    }
}

@Composable
private fun HotelHighlightsCard(hotels: List<PoiPoint>) {
    if (hotels.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Hotel recommendations", fontWeight = FontWeight.SemiBold)
            hotels.take(3).forEachIndexed { index, hotel ->
                val stars = hotel.tags["star_rating"] ?: "-"
                val rating = hotel.tags["review_rating"] ?: stars
                val fare = hotel.tags["nightly_fare_inr"]?.let { "INR $it/night" } ?: "Fare NA"
                val facilities = hotel.tags["facilities"]?.ifBlank { "Wi-Fi, AC, Breakfast" } ?: "Wi-Fi, AC, Breakfast"
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${index + 1}. ${hotel.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("Rating $rating • $stars★ • $fare", style = MaterialTheme.typography.bodySmall)
                    Text("Facilities: $facilities", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun RoundTripTimelineSection(
    heading: String,
    rows: List<DayPlan>,
    sourceName: String,
    destinationName: String,
    mode: TransportMode,
    lineColor: Color,
) {
    val forwardNodes = remember(rows, sourceName, destinationName, mode) {
        buildDayTimelineNodesFromRows(
            rows = rows,
            sourceName = sourceName,
            destinationName = destinationName,
            mode = mode,
            reverse = false,
        )
    }
    AlternatingTimeline(
        heading = "$heading • Source -> Destination",
        nodes = forwardNodes,
        lineColor = lineColor,
    )
}

@Composable
private fun RouteConnectivity(plan: ItineraryPlan) {
    val path = remember(plan) {
        listOf(plan.source.name) + plan.viaPoints.map { it.name } + listOf(plan.destination.name)
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        LazyRow(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(path.size) { idx ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(path[idx], style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
                if (idx < path.lastIndex) {
                    Text("→", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun DayDirectionTimeline(
    heading: String,
    rows: List<DayPlan>,
    sourceName: String,
    destinationName: String,
    mode: TransportMode,
    lineColor: Color,
) {
    var directionTab by rememberSaveable("$heading|$sourceName|$destinationName|${rows.size}") { mutableIntStateOf(0) }
    val labels = listOf("Source -> Destination", "Destination -> Source")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TabRow(selectedTabIndex = directionTab) {
            labels.forEachIndexed { idx, label ->
                Tab(
                    selected = directionTab == idx,
                    onClick = { directionTab = idx },
                    text = { CompactTabLabel(label) },
                )
            }
        }
        val reverse = directionTab == 1
        val nodes = remember(rows, sourceName, destinationName, reverse, mode) {
            buildDayTimelineNodesFromRows(
                rows = rows,
                sourceName = sourceName,
                destinationName = destinationName,
                mode = mode,
                reverse = reverse,
            )
        }
        AlternatingTimeline(
            heading = "$heading (${if (reverse) "destination -> source" else "source -> destination"})",
            nodes = nodes,
            lineColor = lineColor,
        )
    }
}

@Composable
private fun ServiceSummaryRow(title: String, items: List<String>, icon: ImageVector? = null) {
    if (items.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(title, fontWeight = FontWeight.SemiBold)
            }
            items.forEach { item ->
                Text("• $item", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AlternatingTimeline(
    heading: String,
    nodes: List<TimelineNode>,
    lineColor: Color,
    breakMarkers: List<BreakMarker> = emptyList(),
    safetyNotes: List<String> = emptyList(),
) {
    if (nodes.isEmpty()) {
        EmptyState(title = heading, subtitle = "No timeline data available for this route.")
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(heading, fontWeight = FontWeight.SemiBold)
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                nodes.forEachIndexed { index, node ->
                    VerticalTimelineNodeRow(
                        node = node,
                        isLast = index == nodes.lastIndex,
                        lineColor = lineColor,
                    )
                }
            }
        }

        if (breakMarkers.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Break plan", fontWeight = FontWeight.SemiBold)
                    breakMarkers.take(6).forEach { marker ->
                        val label = if (marker.isMeal) {
                            "${marker.mealLabel ?: "Meal"} • ${marker.timeLabel} • ${marker.minutes}m"
                        } else {
                            "Break • ${marker.timeLabel} • ${marker.minutes}m"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (marker.isMeal) Icons.Filled.TravelExplore else Icons.Filled.Event,
                                contentDescription = "Break marker",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        if (safetyNotes.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Road safety tips", fontWeight = FontWeight.SemiBold)
                    safetyNotes.take(4).forEach { note ->
                        Text("• $note", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalTimelineNodeRow(
    node: TimelineNode,
    isLast: Boolean,
    lineColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.width(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(lineColor),
                contentAlignment = Alignment.Center,
            ) {
                TransportModeIcon(node.mode, tint = Color.White, size = 12.dp)
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(72.dp)
                        .background(lineColor.copy(alpha = 0.45f)),
                )
            }
        }
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    node.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    node.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    node.detail,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun TimelineNodeItem(
    node: TimelineNode,
    isTop: Boolean,
    lineColor: Color,
    nodeWidth: androidx.compose.ui.unit.Dp,
) {
    val pulse = rememberInfiniteTransition(label = "timeline-pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(1200), repeatMode = RepeatMode.Reverse),
        label = "timeline-glow",
    )
    Column(
        modifier = Modifier.width(nodeWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isTop) {
            TimelineMiniCard(node)
        } else {
            Spacer(Modifier.height(86.dp))
        }
        Box(
            modifier = Modifier
                .height(10.dp)
                .width(2.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(lineColor.copy(alpha = glow)),
            contentAlignment = Alignment.Center,
        ) {
            TransportModeIcon(node.mode, tint = Color.White, size = 12.dp)
        }
        Box(
            modifier = Modifier
                .height(10.dp)
                .width(2.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        )
        if (!isTop) {
            TimelineMiniCard(node)
        } else {
            Spacer(Modifier.height(86.dp))
        }
        Text(
            node.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TimelineMiniCard(node: TimelineNode) {
    Card(
        modifier = Modifier
            .widthIn(min = 140.dp, max = 176.dp)
            .defaultMinSize(minHeight = 94.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TransportModeIcon(node.mode, tint = MaterialTheme.colorScheme.primary, size = 14.dp)
                Text(
                    node.subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                node.detail,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TransportModeIcon(mode: TransportMode, tint: Color, size: androidx.compose.ui.unit.Dp) {
    val icon = when (mode) {
        TransportMode.Car -> Icons.Filled.DirectionsCar
        TransportMode.Train -> Icons.Filled.Train
        TransportMode.Flight -> Icons.Filled.FlightTakeoff
    }
    Icon(
        imageVector = icon,
        contentDescription = mode.name,
        tint = tint,
        modifier = Modifier.size(size),
    )
}

private fun modeFromLabel(label: String): TransportMode {
    val lower = label.lowercase()
    return when {
        "flight" in lower || "air" in lower -> TransportMode.Flight
        "train" in lower -> TransportMode.Train
        else -> TransportMode.Car
    }
}

private fun buildDayTimelineNodesFromRows(
    rows: List<DayPlan>,
    sourceName: String,
    destinationName: String,
    mode: TransportMode,
    reverse: Boolean,
): List<TimelineNode> {
    val orderedRows = if (reverse) rows.asReversed() else rows
    val startCity = if (reverse) destinationName else sourceName
    val finishCity = if (reverse) sourceName else destinationName
    val nodes = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = startCity,
            detail = if (reverse) {
                "Return leg begins."
            } else {
                "Trip begins."
            },
            mode = mode,
        ),
    )
    orderedRows.forEachIndexed { index, day ->
        val dateTag = formatShortDate(day.dateIso)
        nodes += TimelineNode(
            title = "Day ${index + 1}",
            subtitle = day.baseCity,
            detail = "Date $dateTag • M: ${compactTimelineItems(day.morning)} | A: ${compactTimelineItems(day.afternoon)}",
            mode = mode,
        )
    }
    nodes += TimelineNode(
        title = "Trip end",
        subtitle = finishCity,
        detail = if (reverse) "Returned to source city." else "Reached destination city.",
        mode = mode,
    )
    return nodes
}

private fun buildCarTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val departureDate = plan.userDayPlan.firstOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val arrivalDate = plan.userDayPlan.lastOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val out = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = plan.source.name,
            detail = listOfNotNull(
                departureDate.takeIf { it.isNotBlank() },
                "Start ${plan.summary.recommendedStartTime}",
            ).joinToString(" • "),
            mode = TransportMode.Car,
        ),
    )
    val enrouteFood = curatedPois(plan.restaurants)
    val startHour = parseHourToDecimal(plan.summary.recommendedStartTime) ?: 7.0
    val totalDriveHr = plan.summary.roadTimeHr.coerceAtLeast(1.0)
    val mealStops = buildMealWindows(startHour, startHour + totalDriveHr)

    plan.travelSegments.forEach { segment ->
        out += TimelineNode(
            title = segment.toCity,
            subtitle = "Car • ${segment.roadDurationText}",
            detail = "${segment.fromCity} • ${segment.distanceKm} km",
            mode = TransportMode.Car,
        )
    }

    mealStops.forEach { window ->
        val options = selectTwoRestaurantOptionsForMeal(
            restaurants = enrouteFood,
            mealWindow = window,
            tripStartHour = startHour,
            totalDriveHr = totalDriveHr,
        )
        if (options.isNotEmpty()) {
            val option1 = options.getOrNull(0)
            val option2 = options.getOrNull(1)
            val detail = buildString {
                option1?.let { poi ->
                    append("Option 1: ${poi.name}")
                    poi.tags["eta_min"]?.toIntOrNull()?.let { eta -> append(" (ETA ${eta}m)") }
                }
                option2?.let { poi ->
                    if (isNotBlank()) append(" | ")
                    append("Option 2: ${poi.name}")
                    poi.tags["eta_min"]?.toIntOrNull()?.let { eta -> append(" (ETA ${eta}m)") }
                }
            }
            val subtitle = "${window.label} ${hourLabel(window.startHour)}-${hourLabel(window.endHour)}"
            out += TimelineNode(
                title = "${window.label} break",
                subtitle = subtitle,
                detail = detail.ifBlank { "Two enroute meal options available." },
                mode = TransportMode.Car,
            )
        }
    }

    if (out.lastOrNull()?.subtitle != plan.destination.name) {
        out += TimelineNode(
            title = "Finish",
            subtitle = plan.destination.name,
            detail = listOfNotNull(arrivalDate.takeIf { it.isNotBlank() }, "Arrive and check in").joinToString(" • "),
            mode = TransportMode.Car,
        )
    }
    return out
}

private fun buildTrainTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val departureDate = plan.userDayPlan.firstOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val arrivalDate = plan.userDayPlan.lastOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val out = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = "Rail route start",
            detail = listOfNotNull(departureDate.takeIf { it.isNotBlank() }, plan.source.name).joinToString(" • "),
            mode = TransportMode.Train,
        ),
    )
    plan.travelSegments.forEach { segment ->
        val train = segment.options.firstOrNull { option -> option.mode.contains("train", ignoreCase = true) }
        if (train != null) {
            out += TimelineNode(
                title = segment.toCity,
                subtitle = "Train • ${train.durationText}",
                detail = "${train.pickupPoint} -> ${train.dropPoint}",
                mode = TransportMode.Train,
            )
        } else {
            out += TimelineNode(
                title = segment.toCity,
                subtitle = "Train options limited",
                detail = "Prefer road for this leg.",
                mode = TransportMode.Train,
            )
        }
    }
    out += TimelineNode(
        title = "Finish",
        subtitle = plan.destination.name,
        detail = listOfNotNull(arrivalDate.takeIf { it.isNotBlank() }, "Arrival transfer").joinToString(" • "),
        mode = TransportMode.Train,
    )
    return out
}

private fun buildFlightTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val departureDate = plan.userDayPlan.firstOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val out = mutableListOf<TimelineNode>()
    val flightSegments = plan.travelSegments.filter { segment ->
        segment.options.any { option -> option.mode.contains("flight", ignoreCase = true) }
    }
    if (flightSegments.isEmpty()) {
        return listOf(
            TimelineNode(
                title = plan.source.name,
                subtitle = "Flight not required",
                detail = "Road/train is efficient for this route.",
                mode = TransportMode.Flight,
            ),
        )
    }
    out += TimelineNode(
        title = plan.source.name,
        subtitle = "Air route start",
        detail = listOfNotNull(departureDate.takeIf { it.isNotBlank() }, "Airport buffer").joinToString(" • "),
        mode = TransportMode.Flight,
    )
    flightSegments.forEach { segment ->
        val flight = segment.options.firstOrNull { option -> option.mode.contains("flight", ignoreCase = true) }
        if (flight != null) {
            out += TimelineNode(
                title = segment.toCity,
                subtitle = "Flight • ${flight.durationText}",
                detail = "${flight.pickupPoint} -> ${flight.dropPoint}",
                mode = TransportMode.Flight,
            )
        }
    }
    return out
}

private fun buildCarSafetyNotes(plan: ItineraryPlan): List<String> {
    val notes = mutableListOf<String>()
    notes += "Keep a 15-20 minute break every 2 hours."
    notes += "Meal windows: Breakfast 08:00-11:00, Lunch 12:00-14:30, Dinner 19:00-22:00."
    plan.hospitals.firstOrNull()?.let {
        val phone = poiPhone(it) ?: "108"
        notes += "Nearest medical stop: ${it.name} • Phone $phone"
    }
    plan.repairShops.firstOrNull()?.let { notes += "Repair backup: ${it.name} (${it.area})" }
    return notes.distinct().take(4)
}

private fun buildMealWindows(tripStartHour: Double, tripEndHour: Double): List<MealWindow> {
    val windows = listOf(
        MealWindow(label = "Breakfast", startHour = 8.0, endHour = 11.0, mealMinutes = 25),
        MealWindow(label = "Lunch", startHour = 12.0, endHour = 14.5, mealMinutes = 35),
        MealWindow(label = "Snacks", startHour = 16.0, endHour = 17.0, mealMinutes = 20),
        MealWindow(label = "Dinner", startHour = 19.0, endHour = 22.0, mealMinutes = 40),
    )
    return windows.filter { window ->
        window.endHour >= tripStartHour && window.startHour <= tripEndHour
    }
}

private fun selectTwoRestaurantOptionsForMeal(
    restaurants: List<PoiPoint>,
    mealWindow: MealWindow,
    tripStartHour: Double,
    totalDriveHr: Double,
): List<PoiPoint> {
    if (restaurants.isEmpty()) return emptyList()
    val safeDurationMin = (totalDriveHr * 60.0).toInt().coerceAtLeast(45)
    val targetHour = ((mealWindow.startHour + mealWindow.endHour) / 2.0)
        .coerceIn(tripStartHour, tripStartHour + totalDriveHr)
    val targetMin = ((targetHour - tripStartHour) * 60.0).toInt().coerceIn(0, safeDurationMin)
    fun mealSuitabilityScore(poi: PoiPoint): Double {
        val text = buildString {
            append(poi.name.lowercase(Locale.US))
            append(' ')
            append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
        }
        return when (mealWindow.label) {
            "Breakfast" -> if (listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery", "cafe").any { it in text }) 1.0 else 0.35
            "Lunch" -> if (listOf("lunch", "meal", "thali", "biryani", "family", "meals").any { it in text }) 1.0 else 0.45
            "Snacks" -> if (listOf("snack", "tea", "coffee", "bakery", "chaat", "vada", "dessert").any { it in text }) 1.0 else 0.42
            else -> if (listOf("dinner", "grill", "multicuisine", "fine dine", "bistro", "bar").any { it in text }) 1.0 else 0.5
        }
    }
    fun metadataScore(poi: PoiPoint): Double {
        var score = 0.0
        if (poiPhone(poi) != null) score += 0.25
        if (!poi.tags["cuisine"].isNullOrBlank()) score += 0.25
        if (!poi.tags["recommended_dishes"].isNullOrBlank()) score += 0.25
        if (!poi.tags["menu_highlights"].isNullOrBlank()) score += 0.25
        return score
    }
    val sortedByEta = restaurants
        .filter { poi ->
            val progress = poi.tags["route_progress"]?.toDoubleOrNull()
            progress == null || progress in 0.10..0.90
        }
        .sortedWith(
            compareBy<PoiPoint> {
                kotlin.math.abs((it.tags["eta_min"]?.toIntOrNull() ?: safeDurationMin) - targetMin)
            }.thenByDescending {
                (mealSuitabilityScore(it) * 0.7) + (metadataScore(it) * 0.3)
            },
        )
    val nearTarget = sortedByEta.take(8)
    if (nearTarget.isEmpty()) return emptyList()

    val option1 = nearTarget.first()
    val option1Eta = option1.tags["eta_min"]?.toIntOrNull() ?: targetMin
    val option2 = nearTarget
        .drop(1)
        .firstOrNull { poi ->
            val eta = poi.tags["eta_min"]?.toIntOrNull() ?: return@firstOrNull false
            val diff = kotlin.math.abs(eta - option1Eta)
            diff in 15..30
        } ?: nearTarget.getOrNull(1)

    return listOfNotNull(option1, option2).distinctBy { it.id }.take(2)
}

private fun buildDriveBreakMarkers(durationHr: Double, recommendedStartTime: String): List<BreakMarker> {
    val startHour = parseHourToDecimal(recommendedStartTime) ?: when {
        durationHr <= 3.5 -> 7.0
        durationHr <= 6.5 -> 6.5
        else -> 5.75
    }
    val markers = mutableListOf<BreakMarker>()
    var elapsed = 2.0
    while (elapsed < durationHr) {
        val breakMin = if (durationHr > 6.0 && elapsed >= 4.0) 20 else 15
        markers += BreakMarker(
            timeLabel = hourLabel(startHour + elapsed),
            minutes = breakMin,
            afterDriveHours = elapsed,
        )
        elapsed += 2.0
    }
    val tripEndHour = startHour + durationHr
    buildMealWindows(startHour, tripEndHour).forEach { meal ->
        val targetHour = ((meal.startHour + meal.endHour) / 2.0)
            .coerceIn(startHour + 0.4, tripEndHour - 0.2)
        val afterDrive = (targetHour - startHour).coerceAtLeast(0.1)
        markers += BreakMarker(
            timeLabel = hourLabel(targetHour),
            minutes = meal.mealMinutes,
            isMeal = true,
            mealLabel = meal.label,
            afterDriveHours = afterDrive,
        )
    }
    return markers
        .sortedBy { it.afterDriveHours }
        .distinctBy { "${it.timeLabel}-${it.minutes}-${it.isMeal}-${it.mealLabel.orEmpty()}" }
}

private fun parseHourToDecimal(label: String): Double? {
    val clean = label.trim()
    val amPmMatch = Regex("""^(\d{1,2}):(\d{2})\s*(AM|PM)$""", RegexOption.IGNORE_CASE).find(clean)
    if (amPmMatch != null) {
        val hourRaw = amPmMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = amPmMatch.groupValues[2].toIntOrNull() ?: return null
        val amPm = amPmMatch.groupValues[3].uppercase(Locale.US)
        val hour24 = when {
            amPm == "AM" && hourRaw == 12 -> 0
            amPm == "PM" && hourRaw != 12 -> hourRaw + 12
            else -> hourRaw
        }
        return hour24 + (minute / 60.0)
    }
    val parts = clean.split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    return hour + (minute / 60.0)
}

private fun hourLabel(hourValue: Double): String {
    val normalized = ((hourValue % 24) + 24) % 24
    var hour = normalized.toInt()
    var minute = ((normalized - hour) * 60).toInt()
    if (minute >= 60) {
        minute = 0
        hour = (hour + 1) % 24
    }
    return String.format("%02d:%02d", hour, minute)
}

private fun formatShortDate(dateIso: String): String {
    val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso.ifBlank { "-" }
    return "${parsed.dayOfMonth} ${parsed.month.name.take(3)}".replaceFirstChar { it.uppercaseChar() }
}

private data class DayAgendaEntry(
    val time: String,
    val dateLabel: String,
    val title: String,
    val detail: String,
    val imageQuery: String,
)

@Composable
private fun DayPlanVerticalTimelineCard(
    day: DayPlan,
    plan: ItineraryPlan,
    showHotels: Boolean,
) {
    val hotelsForCity = remember(day.baseCity, plan.hotels) {
        selectCityPois(day.baseCity, curatedPois(plan.hotels)).take(3)
    }
    val agendaRows = remember(day, plan.summary.routeOverview, showHotels) {
        buildDayAgendaEntries(
            day = day,
            plan = plan,
            showHotels = showHotels,
        )
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val weatherTag = buildList {
                if (day.dateIso.isNotBlank()) add(formatShortDate(day.dateIso))
                if (day.weatherShort.isNotBlank()) add(day.weatherShort)
                day.temperatureC?.let { add("${it}C") }
                day.rainfallMm?.let { add("${it}mm rain") }
            }.joinToString(" • ")
            val dayTitle = if (weatherTag.isBlank()) {
                "Day ${day.day} • ${day.baseCity}"
            } else {
                "Day ${day.day} • ${day.baseCity} ($weatherTag)"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(dayTitle, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }

            if (showHotels && hotelsForCity.isNotEmpty()) {
                OutlinedSectionPanel(title = "Hotel recommendation") {
                    val checkIn = hotelsForCity.firstOrNull()?.tags?.get("checkin") ?: "14:00"
                    val checkOut = hotelsForCity.firstOrNull()?.tags?.get("checkout") ?: "11:00"
                    Text("Check-in $checkIn • Check-out $checkOut", style = MaterialTheme.typography.bodySmall)
                    hotelsForCity.take(3).forEachIndexed { idx, hotel ->
                        val stars = hotel.tags["star_rating"]?.ifBlank { "-" } ?: "-"
                        val rating = hotel.tags["review_rating"] ?: stars
                        val fare = hotel.tags["nightly_fare_inr"]?.let { "INR $it/night" } ?: "Fare NA"
                        Text(
                            "${idx + 1}. ${hotel.name} • ${stars}★ • Rating $rating • $fare",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            OutlinedSectionPanel(title = "Day timeline") {
                agendaRows.forEachIndexed { idx, row ->
                    DayTimelineStop(
                        timeLabel = row.time,
                        dateLabel = row.dateLabel,
                        title = row.title,
                        detail = row.detail,
                        imageQuery = row.imageQuery,
                        city = day.baseCity,
                        isLast = idx == agendaRows.lastIndex,
                    )
                }
            }

            OutlinedSectionPanel(title = "Busy hours") {
                BusyHoursHistogramCard(day = day, embedded = true)
            }
        }
    }
}

private fun buildDayAgendaEntries(
    day: DayPlan,
    plan: ItineraryPlan,
    showHotels: Boolean,
): List<DayAgendaEntry> {
    val structuredEntries = day.agendaEvents
        .sortedBy { parseTime24Minutes(it.startTime24) ?: Int.MAX_VALUE }
        .filterNot { !showHotels && it.type.contains("hotel", ignoreCase = true) }
        .map { item ->
            DayAgendaEntry(
                time = formatDisplayTime(item.startTime24),
                dateLabel = formatShortDate(item.dateIso.ifBlank { day.dateIso }),
                title = item.title,
                detail = item.detail.ifBlank { item.city.ifBlank { "Planned stop" } },
                imageQuery = item.poiName.ifBlank { item.title },
            )
        }
    if (structuredEntries.isNotEmpty()) {
        return structuredEntries
    }
    val dateLabel = formatShortDate(day.dateIso)
    val sourceName = plan.source.name.ifBlank { "Start" }
    val timelineLines = (day.morning + day.afternoon + day.evening)
        .map { it.trim() }
        .filter { it.isNotBlank() }
    val parsedEntries = timelineLines.mapNotNull { line ->
        parseDayAgendaEntry(
            line = line,
            day = day,
            plan = plan,
            dateLabel = dateLabel,
            sourceName = sourceName,
            transportMode = plan.summary.bestTransportMode,
        )
    }
    val deduped = parsedEntries
        .sortedBy { parseHourToDecimal(it.time) ?: Double.MAX_VALUE }
        .distinctBy { "${it.time}|${it.title}|${it.detail}" }
        .filterNot { entry ->
            !showHotels && entry.title.contains("hotel", ignoreCase = true)
        }
    return if (deduped.isNotEmpty()) deduped else {
        listOf(
            DayAgendaEntry(
                time = plan.summary.recommendedStartTime.ifBlank { "07:00" },
                dateLabel = dateLabel,
                title = "Start from $sourceName",
                detail = "${sourceName} -> ${day.baseCity} • ${plan.summary.bestTransportMode}",
                imageQuery = day.baseCity,
            ),
        )
    }
}

private fun compactTimelineItems(items: List<String>): String {
    if (items.isEmpty()) return "Free time"
    return if (items.size <= 2) {
        items.joinToString(", ")
    } else {
        "${items.take(2).joinToString(", ")} +${items.size - 2} more"
    }
}

private fun parseDayAgendaEntry(
    line: String,
    day: DayPlan,
    plan: ItineraryPlan,
    dateLabel: String,
    sourceName: String,
    transportMode: String,
): DayAgendaEntry? {
    val match = Regex("""^(\d{2}:\d{2})(?:\s+(AM|PM))?\s+(.*)$""", RegexOption.IGNORE_CASE).find(line) ?: return null
    val time = if (match.groupValues[2].isNotBlank()) {
        "${match.groupValues[1]} ${match.groupValues[2].uppercase(Locale.US)}"
    } else {
        formatDisplayTime(match.groupValues[1])
    }
    val rawBody = match.groupValues[3].trim()
    val lower = rawBody.lowercase(Locale.US)
    if (lower.startsWith("stay options:")) return null

    fun mealEntry(mealLabel: String, venueText: String, placeholderText: String? = null): DayAgendaEntry {
        val options = extractVenueOptions(venueText).ifEmpty {
            fallbackMealOptionsForTimeline(
                plan = plan,
                day = day,
                mealLabel = mealLabel,
                rawBody = placeholderText ?: venueText,
                sourceName = sourceName,
            )
        }
        val primary = options.firstOrNull().orEmpty().ifBlank { "$mealLabel nearby" }
        val detail = buildString {
            append(primary)
            if (options.drop(1).isNotEmpty()) {
                append("\nOptions: ")
                append(options.drop(1).joinToString(" • "))
            }
        }
        return DayAgendaEntry(
            time = time,
            dateLabel = dateLabel,
            title = mealLabel,
            detail = detail,
            imageQuery = primary,
        )
    }

    return when {
        lower.startsWith("journey start:") -> {
            val route = rawBody.substringAfter(":", "").trim().ifBlank { "$sourceName -> ${day.baseCity}" }
            DayAgendaEntry(
                time = time,
                dateLabel = dateLabel,
                title = "Start from $sourceName",
                detail = "$route • $transportMode",
                imageQuery = route.substringAfter("->", day.baseCity).trim(),
            )
        }
        lower.startsWith("breakfast stop:") || lower.startsWith("breakfast at") || lower.startsWith("breakfast •") || lower.startsWith("breakfast window") ->
            mealEntry(
                "Breakfast",
                rawBody.substringAfter(":", rawBody.substringAfter("at", rawBody.substringAfter("•", ""))).trim(),
                placeholderText = rawBody,
            )
        lower.startsWith("lunch at") || lower.startsWith("lunch •") || lower.startsWith("lunch window") || lower.startsWith("late lunch •") || lower.startsWith("late lunch window") ->
            mealEntry(
                if (lower.startsWith("late lunch")) "Late lunch" else "Lunch",
                rawBody.substringAfter("at", rawBody.substringAfter("•", rawBody.substringAfter(":", ""))).trim(),
                placeholderText = rawBody,
            )
        lower.startsWith("snack stop:") || lower.startsWith("snacks at") || lower.startsWith("snack at") ->
            mealEntry("Snacks", rawBody.substringAfter(":", rawBody.substringAfter("at", "")).trim(), placeholderText = rawBody)
        lower.startsWith("dinner at") || lower.startsWith("dinner •") || lower.startsWith("dinner window") ->
            mealEntry(
                "Dinner",
                rawBody.substringAfter("at", rawBody.substringAfter("•", rawBody.substringAfter(":", ""))).trim(),
                placeholderText = rawBody,
            )
        lower.startsWith("reach ") -> {
            val city = rawBody.substringAfter("Reach", "").substringBefore("•").trim().ifBlank { day.baseCity }
            val detail = rawBody.substringAfter("•", "").trim().ifBlank { "Hotel check-in window" }
            DayAgendaEntry(
                time = time,
                dateLabel = dateLabel,
                title = "Reach $city + hotel check-in",
                detail = detail,
                imageQuery = city,
            )
        }
        lower.startsWith("quick stop:") ->
            buildActivityEntry(time, dateLabel, "Quick stop", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("excursion:") ->
            buildActivityEntry(time, dateLabel, "Excursion", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("continue:") ->
            buildActivityEntry(time, dateLabel, "Continue exploring", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("explore:") ->
            buildActivityEntry(time, dateLabel, "Explore", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("rest at hotel or light visit:") ->
            buildActivityEntry(time, dateLabel, "Light afternoon", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("optional:") ->
            buildActivityEntry(time, dateLabel, "Flexible window", rawBody.substringAfter(":", "").trim(), day.baseCity)
        lower.startsWith("drive onward to") -> {
            val destination = rawBody.substringAfter("to", "").trim().ifBlank { day.baseCity }
            DayAgendaEntry(
                time = time,
                dateLabel = dateLabel,
                title = "Return / onward drive",
                detail = destination,
                imageQuery = destination,
            )
        }
        else -> buildActivityEntry(time, dateLabel, "Planned stop", rawBody, day.baseCity)
    }
}

private fun parseTime24Minutes(value: String): Int? {
    val clean = value.trim()
    val match = Regex("""^(\d{1,2}):(\d{2})$""").find(clean) ?: return null
    val hour = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: return null
    val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: return null
    return (hour * 60) + minute
}

private fun formatDisplayTime(time24: String): String {
    val total = parseTime24Minutes(time24) ?: return time24
    val hour24 = total / 60
    val minute = total % 60
    val amPm = if (hour24 >= 12) "PM" else "AM"
    val hour12 = when (val value = hour24 % 12) {
        0 -> 12
        else -> value
    }
    return String.format(Locale.US, "%02d:%02d %s", hour12, minute, amPm)
}

private fun buildActivityEntry(
    time: String,
    dateLabel: String,
    fallbackTitle: String,
    content: String,
    city: String,
): DayAgendaEntry {
    val place = content.substringBefore("(").substringBefore("•").trim().ifBlank { fallbackTitle }
    val detail = content.substringAfter(place, "").trim().trimStart('•').trim().ifBlank { fallbackTitle }
    return DayAgendaEntry(
        time = time,
        dateLabel = dateLabel,
        title = place,
        detail = detail.ifBlank { fallbackTitle },
        imageQuery = if (place.equals(fallbackTitle, ignoreCase = true)) city else place,
    )
}

private fun fallbackMealOptionsForTimeline(
    plan: ItineraryPlan,
    day: DayPlan,
    mealLabel: String,
    rawBody: String,
    sourceName: String,
): List<String> {
    val cityKey = normalizeUiCityKey(day.baseCity)
    val sourceKey = normalizeUiCityKey(sourceName)
    val lower = rawBody.lowercase(Locale.US)
    val wantsEnroute = "route" in lower || "en route" in lower || "on the way" in lower
    val pool = plan.restaurants.filter { poi ->
        val poiCity = normalizeUiCityKey(poi.tags["city"].orEmpty())
        val poiArea = normalizeUiCityKey(poi.area)
        when {
            wantsEnroute -> {
                val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
                routeProgress != null &&
                    routeProgress in 0.12..0.88 &&
                    poiCity.isNotBlank() &&
                    poiCity != cityKey &&
                    poiCity != sourceKey
            }
            else -> poiCity == cityKey || poiArea.contains(cityKey)
        }
    }
    if (pool.isEmpty()) return emptyList()

    fun mealScore(poi: PoiPoint): Double {
        val text = buildString {
            append(poi.name.lowercase(Locale.US))
            append(' ')
            append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
        }
        val fit = when (mealLabel.lowercase(Locale.US)) {
            "breakfast" -> if (listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery", "cafe").any { it in text }) 1.0 else 0.22
            "lunch", "late lunch" -> if (listOf("lunch", "meal", "thali", "biryani", "meals", "family").any { it in text }) 1.0 else 0.32
            "snacks" -> if (listOf("snack", "tea", "coffee", "bakery", "chaat", "dessert").any { it in text }) 1.0 else 0.36
            else -> if (listOf("dinner", "grill", "fine dine", "multicuisine", "bistro").any { it in text }) 1.0 else 0.4
        }
        val distance = poi.tags["distance_km"]?.toDoubleOrNull() ?: 6.0
        val distanceScore = when {
            distance <= 1.5 -> 1.0
            distance <= 3.0 -> 0.86
            distance <= 5.0 -> 0.64
            else -> 0.4
        }
        return (fit * 0.7) + (distanceScore * 0.3)
    }

    return pool
        .sortedByDescending(::mealScore)
        .map { it.name.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .take(2)
}

private fun normalizeUiCityKey(city: String): String =
    city.trim().lowercase(Locale.US).substringBefore(",")

private fun extractVenueOptions(value: String): List<String> {
    val primary = value.substringBefore("• Alt:", value).substringBefore("(", value).trim().trimEnd('.')
    val optionMatches = Regex("""Option \d+:\s*([^;()]+)""", RegexOption.IGNORE_CASE)
        .findAll(value)
        .map { it.groupValues[1].trim().trimEnd('.') }
        .filter { it.isNotBlank() }
        .toList()
    val altMatches = value.substringAfter("• Alt:", "")
        .takeIf { it.isNotBlank() }
        ?.split("|")
        ?.map { it.trim().trimEnd('.') }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    return listOfNotNull(primary.takeIf { it.isNotBlank() }, *(optionMatches + altMatches).toTypedArray())
        .distinct()
        .take(4)
}

private fun weatherSummaryText(rows: List<DayPlan>): String? {
    if (rows.isEmpty()) return null
    val temps = rows.mapNotNull { it.temperatureC }
    val rain = rows.mapNotNull { it.rainfallMm }
    if (temps.isEmpty() && rain.isEmpty()) return null
    val parts = mutableListOf<String>()
    if (temps.isNotEmpty()) {
        parts += "Temp ${temps.minOrNull() ?: 0}-${temps.maxOrNull() ?: 0}C"
    }
    if (rain.isNotEmpty()) {
        parts += "Rain ${rain.minOrNull() ?: 0}-${rain.maxOrNull() ?: 0} mm/day"
    }
    return parts.joinToString(" • ")
}

private fun buildFeedbackTripChoices(
    currentPlanKey: String,
    history: List<SearchHistoryItem>,
): List<FeedbackTripChoice> {
    val out = mutableListOf<FeedbackTripChoice>()
    if (currentPlanKey != "no-plan") {
        out += FeedbackTripChoice(
            key = currentPlanKey,
            label = "Current itinerary",
            history = null,
        )
    }
    history.forEach { row ->
        val key = historyTripKey(row)
        out += FeedbackTripChoice(
            key = key,
            label = "${row.source} -> ${row.destination} (${row.startDateIso})",
            history = row,
        )
    }
    return out.distinctBy { it.key }
}

private fun buildDynamicFeedbackQuestions(
    plan: ItineraryPlan?,
    history: SearchHistoryItem?,
): List<DynamicFeedbackQuestion> {
    val out = mutableListOf(
        DynamicFeedbackQuestion(id = "overall", label = "Overall trip planning"),
        DynamicFeedbackQuestion(id = "app_ease", label = "App ease of use"),
    )
    if (plan == null && history == null) {
        return out
    }
    if (plan?.restaurants?.isNotEmpty() == true) {
        out += DynamicFeedbackQuestion(id = "meal_quality", label = "Meal recommendations quality")
    } else if (history != null) {
        out += DynamicFeedbackQuestion(id = "meal_quality", label = "Food suggestions quality")
    }
    if (plan?.hotels?.isNotEmpty() == true) {
        out += DynamicFeedbackQuestion(id = "hotel_quality", label = "Hotel recommendations quality")
    } else if (history != null) {
        out += DynamicFeedbackQuestion(id = "hotel_quality", label = "Stay planning quality")
    }
    if (plan?.hospitals?.isNotEmpty() == true || plan?.repairShops?.isNotEmpty() == true) {
        out += DynamicFeedbackQuestion(id = "safety_quality", label = "Safety/service stop coverage")
    } else if (history != null) {
        out += DynamicFeedbackQuestion(id = "safety_quality", label = "Safety guidance relevance")
    }
    if (plan?.viaPoints?.isNotEmpty() == true || (history?.viaStops?.isNotEmpty() == true)) {
        out += DynamicFeedbackQuestion(id = "via_quality", label = "Intermediate city planning quality")
    }
    if (plan != null) {
        val placeQuestions = mutableListOf<String>()
        val poiNames = (plan.touristSpots.map { it.name } + plan.restaurants.map { it.name })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(2)
        poiNames.forEach { place ->
            placeQuestions += "How was $place?"
        }
        plan.travelSegments.take(1).forEach { segment ->
            placeQuestions += "Did you take any stop between ${segment.fromCity} and ${segment.toCity}?"
        }
        placeQuestions.forEachIndexed { index, label ->
            out += DynamicFeedbackQuestion(
                id = "trip_specific_$index",
                label = label,
            )
        }
    }
    return out.distinctBy { it.id }.take(6)
}

private fun travelEvidenceSummary(
    plan: ItineraryPlan?,
    history: SearchHistoryItem?,
    currentLat: Double?,
    currentLon: Double?,
    isPaidTrip: Boolean,
): String {
    val start = when {
        plan != null -> plan.userDayPlan.firstOrNull()?.dateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        history != null -> runCatching { LocalDate.parse(history.startDateIso) }.getOrNull()
        else -> null
    }
    val end = when {
        plan != null -> plan.userDayPlan.lastOrNull()?.dateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        history != null && start != null -> start.plusDays((history.days - 1).coerceAtLeast(0).toLong())
        else -> null
    }
    if (start == null || end == null) return "No itinerary selected."
    val today = LocalDate.now()
    val dateSignal = when {
        else -> !today.isBefore(start) && !today.isAfter(end.plusDays(2))
    }
    val locationSignal = if (plan != null && currentLat != null && currentLon != null) {
        val sampled = sampleRouteForEvidence(plan.routePolyline)
        sampled.any { (lat, lon) ->
            haversineKm(currentLat, currentLon, lat, lon) <= 25.0
        }
    } else {
        false
    }
    val score = (if (dateSignal) 1 else 0) + (if (locationSignal) 1 else 0) + (if (isPaidTrip) 1 else 0)
    return when {
        score >= 3 -> "Likely traveled: very high confidence (payment + date + route match)."
        score >= 2 && isPaidTrip -> "Likely traveled: high confidence (payment + trip window)."
        score >= 2 -> "Likely traveled: high confidence (date + route proximity match)."
        score == 1 && locationSignal -> "Likely traveled: location near route detected."
        score == 1 && isPaidTrip -> "Likely traveled: payment marker found for this trip."
        score == 1 && dateSignal -> "Possible travel: current date is inside trip window."
        else -> "Travel not yet confirmed. Trip may be upcoming."
    }
}

private fun sampleRouteForEvidence(polyline: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
    if (polyline.size <= 24) return polyline
    val stride = (polyline.size / 24).coerceAtLeast(1)
    return polyline.filterIndexed { idx, _ -> idx % stride == 0 } + listOf(polyline.last())
}

private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    return 2 * r * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
}

private fun planPlanKey(plan: ItineraryPlan?): String? {
    val current = plan ?: return null
    val start = current.userDayPlan.firstOrNull()?.dateIso.orEmpty()
    return "${current.summary.routeOverview}|$start|${current.summary.selectedTripDays}"
}

private fun historyTripKey(row: SearchHistoryItem): String =
    "${row.source} -> ${row.destination}|${row.startDateIso}|${row.days}"

private fun premiumStatusLabel(premiumUntilIso: String?, paidTripKeys: List<String>): String {
    val premiumDate = premiumUntilIso
        ?.takeIf { it.isNotBlank() }
        ?.let { raw ->
            runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
        }
    val hasPaidTrip = paidTripKeys.isNotEmpty()
    return when {
        premiumDate != null && !premiumDate.isBefore(LocalDate.now()) -> "Pro user"
        hasPaidTrip -> "Pro access"
        else -> "Free"
    }
}

@Composable
private fun DayPlansSection(plan: ItineraryPlan, includeRecommended: Boolean) {
    val flightTrip = isFlightTrip(plan)
    if (!includeRecommended) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (flightTrip) {
                FlightTravelTimelineCard(plan = plan)
            }
            plan.userDayPlan.forEachIndexed { index, row ->
                DayPlanVerticalTimelineCard(
                    day = row,
                    plan = plan,
                    showHotels = index == 0 || plan.userDayPlan.getOrNull(index - 1)?.baseCity != row.baseCity,
                )
            }
        }
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("User plan", "Recommended")
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TabRow(selectedTabIndex = tab) {
            labels.forEachIndexed { idx, label ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { CompactTabLabel(label) })
            }
        }
        val rows = if (tab == 0) plan.userDayPlan else plan.recommendedDayPlan
        if (tab == 0 && flightTrip) {
            FlightTravelTimelineCard(plan = plan)
        }
        rows.forEachIndexed { index, row ->
            DayPlanVerticalTimelineCard(
                day = row,
                plan = plan,
                showHotels = tab == 0 && (index == 0 || rows.getOrNull(index - 1)?.baseCity != row.baseCity),
            )
        }
    }
}

@Composable
private fun FlightTravelTimelineCard(plan: ItineraryPlan) {
    val destinationHotels = remember(plan.destination.name, plan.hotels) {
        selectCityPois(plan.destination.name, curatedPois(plan.hotels)).take(2)
    }
    val destinationFood = remember(plan.destination.name, plan.restaurants) {
        selectCityPois(plan.destination.name, curatedPois(plan.restaurants)).take(3)
    }
    val startTime = plan.summary.recommendedStartTime.ifBlank { "07:00" }
    val t0Travel = shiftClock(startTime, 0.0)
    val t0Airport = shiftClock(startTime, 1.0)
    val t0Depart = shiftClock(startTime, 2.0)
    val t0Land = shiftClock(startTime, 4.1)
    val t0Checkin = destinationHotels.firstOrNull()?.tags?.get("checkin")?.ifBlank { shiftClock(startTime, 5.0) } ?: shiftClock(startTime, 5.0)
    val mealTag = mealTagForHour(parseHourToDecimal(t0Land) ?: 13.0)
    val returnStart = shiftClock(startTime, 10.0)
    val returnAirport = shiftClock(startTime, 11.0)
    val returnDepart = shiftClock(startTime, 12.0)
    val returnLand = shiftClock(startTime, 14.1)
    val departureDate = plan.userDayPlan.firstOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    val returnDate = plan.userDayPlan.lastOrNull()?.dateIso?.let(::formatShortDate).orEmpty()
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Flight logistics", fontWeight = FontWeight.SemiBold)
            Text("${departureDate.ifBlank { "Departure" }} • ${plan.source.name} -> ${plan.destination.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text("$t0Travel Home -> ${plan.source.name} Airport", style = MaterialTheme.typography.bodySmall)
            Text("$t0Airport Airport check-in", style = MaterialTheme.typography.bodySmall)
            Text("$t0Depart Flight departs", style = MaterialTheme.typography.bodySmall)
            Text("$t0Land Land at ${plan.destination.name}", style = MaterialTheme.typography.bodySmall)
            if (destinationHotels.isNotEmpty()) {
                Text("$t0Checkin Hotel: ${destinationHotels.first().name}", style = MaterialTheme.typography.bodySmall)
            }
            if (destinationFood.isNotEmpty()) {
                Text("$mealTag • ${destinationFood.joinToString(" | ") { it.name }}", style = MaterialTheme.typography.bodySmall)
            }
            Text("${returnDate.ifBlank { "Return" }} • ${plan.destination.name} -> ${plan.source.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text("$returnStart Hotel -> ${plan.destination.name} Airport", style = MaterialTheme.typography.bodySmall)
            Text("$returnAirport Airport check-in", style = MaterialTheme.typography.bodySmall)
            Text("$returnDepart Flight departs", style = MaterialTheme.typography.bodySmall)
            Text("$returnLand Land at ${plan.source.name}", style = MaterialTheme.typography.bodySmall)
            Text(
                "Verify the airline schedule before travel.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun isFlightTrip(plan: ItineraryPlan): Boolean {
    if (plan.summary.bestTransportMode.contains("flight", ignoreCase = true)) return true
    return plan.travelSegments.any { segment ->
        segment.optimalMode.contains("flight", ignoreCase = true) ||
            segment.options.any { it.isOptimal && it.mode.contains("flight", ignoreCase = true) }
    }
}

private fun shiftClock(base: String, addHours: Double): String {
    val start = parseHourToDecimal(base) ?: 7.0
    return hourLabel(start + addHours)
}

private fun mealTagForHour(hour: Double): String {
    val normalized = ((hour % 24.0) + 24.0) % 24.0
    return when {
        normalized < 11.0 -> "Breakfast nearby"
        normalized < 15.0 -> "Lunch nearby"
        normalized < 18.0 -> "Snack break"
        else -> "Dinner nearby"
    }
}

@Composable
private fun DayTimelineStop(
    timeLabel: String,
    dateLabel: String,
    title: String,
    detail: String,
    imageQuery: String,
    city: String,
    isLast: Boolean,
) {
    val compactLayout = LocalConfiguration.current.screenWidthDp < 390
    val imageSize = if (compactLayout) 58.dp else 76.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(56.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                )
            }
        }
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Row(
                modifier = Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "$dateLabel • $timeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                AsyncImage(
                    model = activityImageUrl(imageQuery, city),
                    contentDescription = "$title inspiration",
                    modifier = Modifier
                        .size(imageSize)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun BusyHoursHistogramCard(day: DayPlan, embedded: Boolean = false) {
    val buckets = remember(day) { estimateBusyHourBuckets(day) }
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!embedded) {
                Text("Busy hours (estimated)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                buckets.forEach { bucket ->
                    val bucketColor = when {
                        bucket.level < 0.45f -> Color(0xFF22C55E)
                        bucket.level < 0.72f -> Color(0xFF3B82F6)
                        else -> Color(0xFFEF4444)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height((20 + (56 * bucket.level)).dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bucketColor.copy(alpha = 0.45f + (0.45f * bucket.level))),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(bucket.label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
    if (embedded) {
        content()
    } else {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            content()
        }
    }
}

private fun estimateBusyHourBuckets(day: DayPlan): List<BusyHourBucket> {
    val narrative = (day.morning + day.afternoon + day.evening).joinToString(" ").lowercase(Locale.US)
    val seed = kotlin.math.abs((day.baseCity + narrative).hashCode())

    var morning = 0.40f + (seed % 18) / 100f
    var midday = 0.46f + ((seed / 7) % 22) / 100f
    var afternoon = 0.38f + ((seed / 11) % 20) / 100f
    var evening = 0.44f + ((seed / 13) % 24) / 100f

    if ("temple" in narrative || "palace" in narrative || "museum" in narrative || "fort" in narrative) {
        morning += 0.20f
        midday += 0.14f
    }
    if ("market" in narrative || "dinner" in narrative || "sunset" in narrative || "food" in narrative) {
        evening += 0.22f
    }
    if ("lunch" in narrative || "cafe" in narrative || "restaurant" in narrative) {
        midday += 0.18f
    }
    if ("rest" in narrative) {
        afternoon -= 0.12f
    }

    fun clamp(v: Float): Float = v.coerceIn(0.15f, 1f)
    return listOf(
        BusyHourBucket("8-11 AM", clamp(morning)),
        BusyHourBucket("11 AM-2 PM", clamp(midday)),
        BusyHourBucket("2-5 PM", clamp(afternoon)),
        BusyHourBucket("5-8 PM", clamp(evening)),
    )
}

@Composable
private fun MealOptionsCard(
    label: String,
    options: List<PoiPoint>,
    onView: (PoiPoint) -> Unit,
) {
    if (options.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            options.take(3).forEachIndexed { idx, poi ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${idx + 1}. ${poi.name}", style = MaterialTheme.typography.bodySmall)
                        val dishes = poi.tags["recommended_dishes"].orEmpty()
                        if (dishes.isNotBlank()) {
                            Text(dishes, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        "View",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onView(poi) },
                    )
                }
            }
        }
    }
}

private fun selectCityPois(city: String, points: List<PoiPoint>): List<PoiPoint> {
    if (points.isEmpty()) return points
    val cityLower = city.trim().lowercase(Locale.US)
    if (cityLower.isBlank()) return points
    val cityMatch = points.filter { poi ->
        val poiCity = poi.tags["city"].orEmpty().lowercase(Locale.US)
        poiCity.contains(cityLower) ||
            poi.area.lowercase(Locale.US).contains(cityLower) ||
            poi.name.lowercase(Locale.US).contains(cityLower)
    }
    return if (cityMatch.isNotEmpty()) cityMatch else points
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServicesSection(plan: ItineraryPlan) {
    var selectedPoi by remember { mutableStateOf<Pair<PoiPoint, String>?>(null) }
    val restaurants = remember(plan.restaurants) { curatedPois(plan.restaurants) }
    val hospitals = remember(plan.hospitals) { curatedPois(plan.hospitals) }
    val repairs = remember(plan.repairShops) { curatedPois(plan.repairShops) }
    val fuel = remember(plan.fuelStations) { curatedPois(plan.fuelStations) }
    val hotels = remember(plan.hotels) { curatedPois(plan.hotels) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ServiceList("Restaurants", restaurants, sectionKey = "restaurants") { selectedPoi = it to "restaurants" }
        ServiceList("Hospitals", hospitals, sectionKey = "hospitals") { selectedPoi = it to "hospitals" }
        ServiceList("Repair shops", repairs, sectionKey = "repair") { selectedPoi = it to "repair" }
        ServiceList("Fuel stations", fuel, sectionKey = "fuel") { selectedPoi = it to "fuel" }
        ServiceList("Hotels", hotels, sectionKey = "hotels") { selectedPoi = it to "hotels" }
    }

    val selected = selectedPoi
    if (selected != null) {
        PoiDetailsSheet(
            poi = selected.first,
            section = selected.second,
            onDismiss = { selectedPoi = null },
        )
    }
}

@Composable
private fun ServiceList(
    title: String,
    items: List<PoiPoint>,
    sectionKey: String,
    onPoiSelected: (PoiPoint) -> Unit,
) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (items.isEmpty()) {
                Text("No data available.")
            } else {
                items.take(5).forEach { poi ->
                    val phone = when (sectionKey) {
                        "hospitals" -> poiPhone(poi) ?: "108"
                        "hotels" -> poiPhone(poi)
                        else -> null
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                            .clickable { onPoiSelected(poi) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val stars = if (sectionKey == "hotels") {
                                " • ${poi.tags["star_rating"] ?: poi.tags["stars"] ?: "-"}★"
                            } else {
                                ""
                            }
                            Text("${poi.name} • ${poi.area}$stars")
                            if (sectionKey == "hotels") {
                                val fare = poi.tags["nightly_fare_inr"]?.let { "INR $it/night" } ?: "Fare NA"
                                val rating = poi.tags["review_rating"] ?: (poi.tags["star_rating"] ?: "-")
                                Text(
                                    "Rating $rating • $fare",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (phone != null) {
                                Text(
                                    "Phone: $phone",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { openDialer(context, phone) },
                                )
                            }
                        }
                        Text("View", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PoiDetailsSheet(
    poi: PoiPoint,
    section: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val phone = poiPhone(poi)
    val website = poi.tags["website"]?.takeIf { it.isNotBlank() }
        ?: poi.tags["contact:website"]?.takeIf { it.isNotBlank() }
        ?: poi.tags["url"]?.takeIf { it.isNotBlank() }
    val checkIn = poi.tags["checkin"]?.takeIf { it.isNotBlank() } ?: "14:00"
    val checkOut = poi.tags["checkout"]?.takeIf { it.isNotBlank() } ?: "11:00"
    val star = poi.tags["star_rating"]?.takeIf { it.isNotBlank() } ?: poi.tags["stars"]?.takeIf { it.isNotBlank() } ?: "-"
    val rating = poi.tags["review_rating"]?.takeIf { it.isNotBlank() } ?: star
    val fare = poi.tags["nightly_fare_inr"]?.takeIf { it.isNotBlank() }?.let { "INR $it/night" } ?: "Fare NA"
    val facilities = poi.tags["facilities"]?.takeIf { it.isNotBlank() } ?: "Wi-Fi, AC, Breakfast"
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(poi.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Category: ${poi.category}")
            Text("Area: ${poi.area}")
            if (section == "hospitals") {
                val dialPhone = phone ?: "108"
                Text(
                    "Phone: $dialPhone",
                    modifier = Modifier.clickable { openDialer(context, dialPhone) },
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (section == "restaurants") {
                val dishes = poi.tags["recommended_dishes"].orEmpty()
                val menu = poi.tags["menu_highlights"].orEmpty()
                if (dishes.isNotBlank()) {
                    Text("Popular dishes: $dishes")
                }
                if (menu.isNotBlank()) {
                    Text("Menu highlights: $menu")
                }
            }
            if (section == "hotels") {
                Text("Star class: $star")
                Text("Guest rating: $rating")
                Text("Room fare: $fare")
                Text("Facilities: $facilities")
                Text("Check-in: $checkIn • Check-out: $checkOut")
                phone?.let {
                    Text(
                        "Phone: $it",
                        modifier = Modifier.clickable { openDialer(context, it) },
                        color = MaterialTheme.colorScheme.primary,
                    )
                } ?: Text("Phone: NA")
                if (website != null) {
                    Text(
                        text = website,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            openExternalUrl(context, website)
                        },
                    )
                }
                val booking = poi.tags["booking_url"]?.takeIf { it.isNotBlank() }
                if (booking != null) {
                    Text(
                        text = "Book now",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            openExternalUrl(context, booking)
                        },
                    )
                }
            }
            if (poi.tags.isNotEmpty()) {
                Text("Details", fontWeight = FontWeight.SemiBold)
                poi.tags.entries
                    .filterNot { (key, _) -> key in setOf("recommended_dishes", "menu_highlights") }
                    .take(10)
                    .forEach { (key, value) ->
                        Text("$key: $value")
                    }
            }
        }
    }
}

@Composable
private fun CompactPoiList(title: String, items: List<PoiPoint>) {
    Text(title, fontWeight = FontWeight.SemiBold)
    if (items.isEmpty()) {
        Text("No data", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val includePhone = title.contains("hospital", ignoreCase = true)
    items.take(4).forEach { poi ->
        val phoneText = if (includePhone) {
            poiPhone(poi)?.let { " • $it" } ?: " • 108"
        } else {
            ""
        }
        Text("• ${poi.name} (${poi.area})$phoneText")
    }
}

@Composable
private fun StopsCategoryCard(
    title: String,
    icon: ImageVector,
    items: List<PoiPoint>,
    includePhone: Boolean,
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
                Text(title, fontWeight = FontWeight.SemiBold)
            }
            if (items.isEmpty()) {
                Text("No data", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            items.take(5).forEach { poi ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            poi.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (poi.area.isNotBlank() && poi.area != "-") poi.area else "Area unavailable",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (includePhone) {
                            Text(
                                "Phone: ${poiPhone(poi) ?: if (title.contains("Hospital", ignoreCase = true)) "108" else "NA"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun poiPhone(poi: PoiPoint): String? {
    return poi.tags["phone"]
        ?.takeIf { it.isNotBlank() }
        ?: poi.tags["contact:phone"]?.takeIf { it.isNotBlank() }
        ?: poi.tags["mobile"]?.takeIf { it.isNotBlank() }
        ?: poi.tags["contact:mobile"]?.takeIf { it.isNotBlank() }
}

private fun curatedPois(items: List<PoiPoint>): List<PoiPoint> {
    return items
        .filter { poi -> poi.name.isNotBlank() && !poi.name.equals("Nearby option", ignoreCase = true) }
        .distinctBy { poi -> "${poi.name.lowercase()}|${poi.area.lowercase()}" }
}

@Composable
private fun InspirationSection(plan: ItineraryPlan) {
    val context = LocalContext.current
    val chronology = remember(plan.summary.routeOverview) {
        plan.userDayPlan.ifEmpty { plan.recommendedDayPlan }
    }
    if (chronology.isEmpty()) {
        EmptyState(title = "No inspiration yet", subtitle = "Generate a route first.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chronology.forEach { day ->
            val city = day.baseCity.trim().ifBlank { plan.destination.name }
            val videoIds = cityVideoIds(city).take(2)
            val dayActivities = (day.morning + day.afternoon + day.evening)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)
            val cityHotels = selectCityPois(city, curatedPois(plan.hotels)).take(2)
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Map,
                            contentDescription = "City stop",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        val heading = if (day.dateIso.isNotBlank()) {
                            "Day ${day.day}: $city • ${formatShortDate(day.dateIso)}"
                        } else {
                            "Day ${day.day}: $city"
                        }
                        Text(heading, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Best time: ${bestTimeForCity(city)}", style = MaterialTheme.typography.bodySmall)
                    if (dayActivities.isNotEmpty()) {
                        Text("Planned highlights", fontWeight = FontWeight.SemiBold)
                        dayActivities.forEach { activity ->
                            AsyncImage(
                                model = activityImageUrl(activity, city),
                                contentDescription = activity,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Text("• $activity", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("YouTube links", fontWeight = FontWeight.SemiBold)
                    videoIds.forEach { videoId ->
                        Text(
                            text = youtubeWatchUrl(videoId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { openExternalUrl(context, youtubeWatchUrl(videoId)) },
                        )
                    }
                    if (cityHotels.isNotEmpty()) {
                        Text("Stay recommendations", fontWeight = FontWeight.SemiBold)
                        cityHotels.forEach { hotel ->
                            Text("• ${hotel.name} (${hotel.area})", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeMapSection(
    plan: ItineraryPlan,
    restaurants: List<PoiPoint>,
    hospitals: List<PoiPoint>,
    repairs: List<PoiPoint>,
    fuel: List<PoiPoint>,
    hotels: List<PoiPoint>,
) {
    val context = LocalContext.current
    val mapHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(320.dp, 640.dp)
    val mapView = remember {
        MapView(context).apply {
            setTileSource(bestOpenTileSource())
            setMultiTouchControls(true)
            controller.setZoom(6.0)
        }
    }
    DisposableEffect(mapView) {
        onDispose {
            runCatching {
                mapView.onPause()
                mapView.onDetach()
            }
        }
    }
    var mapError by remember(plan.summary.routeOverview) { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxWidth()
                .height(mapHeight),
            update = { map ->
                runCatching {
                    map.setTileSource(bestOpenTileSource())
                    map.onResume()
                    map.overlays.clear()
                    val routePoints = sanitizeRoutePolyline(plan.routePolyline)
                    if (plan.routeGeometryReliable && routePoints.size >= 2) {
                        val line = Polyline().apply {
                            outlinePaint.color = android.graphics.Color.parseColor("#0ea5e9")
                            outlinePaint.strokeWidth = 7f
                            setPoints(routePoints)
                        }
                        map.overlays.add(line)
                    }

                    addMarker(map, plan.source.lat, plan.source.lon, "Source: ${plan.source.name}", android.graphics.Color.parseColor("#16a34a"))
                    addMarker(map, plan.destination.lat, plan.destination.lon, "Destination: ${plan.destination.name}", android.graphics.Color.parseColor("#dc2626"))
                    plan.viaPoints.forEachIndexed { idx, point ->
                        addMarker(map, point.lat, point.lon, "Via ${idx + 1}: ${point.name}", android.graphics.Color.parseColor("#2563eb"))
                    }
                    plan.selectedRouteStops.take(6).forEach {
                        addMarker(map, it.lat, it.lon, "Selected stop: ${it.name}", android.graphics.Color.parseColor("#f59e0b"))
                    }
                    restaurants.take(5).forEach { addMarker(map, it.lat, it.lon, "Restaurant: ${it.name}", android.graphics.Color.parseColor("#f59e0b")) }
                    hospitals.take(5).forEach {
                        val phone = poiPhone(it) ?: "108"
                        addMarker(map, it.lat, it.lon, "Hospital: ${it.name} ($phone)", android.graphics.Color.parseColor("#ef4444"))
                    }
                    repairs.take(5).forEach { addMarker(map, it.lat, it.lon, "Repair: ${it.name}", android.graphics.Color.parseColor("#8b5cf6")) }
                    fuel.take(5).forEach { addMarker(map, it.lat, it.lon, "Fuel: ${it.name}", android.graphics.Color.parseColor("#3b82f6")) }
                    hotels.take(5).forEach { addMarker(map, it.lat, it.lon, "Hotel: ${it.name}", android.graphics.Color.parseColor("#14b8a6")) }

                    val anchorPoints = if (routePoints.isNotEmpty()) {
                        routePoints
                    } else {
                        listOfNotNull(
                            safeGeoPoint(plan.source.lat, plan.source.lon),
                            safeGeoPoint(plan.destination.lat, plan.destination.lon),
                        )
                    }
                    val bounds = boundingBoxForGeoPoints(anchorPoints)
                    if (bounds != null) {
                        map.post {
                            runCatching { map.zoomToBoundingBox(bounds, true, 56) }.getOrElse {
                                centerMapFallback(map, plan)
                            }
                        }
                    } else {
                        centerMapFallback(map, plan)
                    }
                    map.invalidate()
                }.onSuccess {
                    mapError = if (plan.routeGeometryReliable) null else "Validated road geometry unavailable for this trip. Stops are shown, but the route line is hidden."
                }.onFailure { err ->
                    mapError = "Map preview unavailable. ${err.message ?: "Try regenerating itinerary."}"
                }
            },
        )
    }
    if (!mapError.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
            Text(
                text = mapError.orEmpty(),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun bestOpenTileSource() =
    XYTileSource(
        "CartoVoyager",
        0,
        20,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://d.basemaps.cartocdn.com/rastertiles/voyager/",
        ),
        "© OpenStreetMap contributors © CARTO",
    )

@Composable
private fun Legend() {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Map legend", fontWeight = FontWeight.SemiBold)
            LegendRow("Restaurants", Color(0xFFF59E0B))
            LegendRow("Hospitals", Color(0xFFEF4444))
            LegendRow("Repair shops", Color(0xFF8B5CF6))
            LegendRow("Fuel stations", Color(0xFF3B82F6))
            LegendRow("Hotels", Color(0xFF14B8A6))
        }
    }
}

@Composable
private fun LegendRow(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(label)
    }
}

private fun addMarker(map: MapView, lat: Double, lon: Double, title: String, color: Int) {
    val point = safeGeoPoint(lat, lon) ?: return
    val marker = Marker(map)
    marker.position = point
    marker.title = title
    marker.subDescription = "Tap marker for details"
    marker.icon = markerBitmapDrawable(map.context, color)
    map.overlays.add(marker)
}

private fun onRoutePois(points: List<PoiPoint>, totalDriveMinutes: Int): List<PoiPoint> {
    if (points.isEmpty()) return points
    val minEta = 15
    val maxEta = (totalDriveMinutes - 15).coerceAtLeast(minEta + 10)
    val filtered = points.filter { poi ->
        val eta = poi.tags["eta_min"]?.toIntOrNull() ?: return@filter false
        eta in minEta..maxEta
    }
    return if (filtered.isNotEmpty()) filtered else points
}

private fun buildRouteAssistantEntries(
    restaurants: List<PoiPoint>,
    hospitals: List<PoiPoint>,
    repairs: List<PoiPoint>,
    fuels: List<PoiPoint>,
): List<RouteAssistantEntry> {
    val entries = mutableListOf<RouteAssistantEntry>()
    val sortedRestaurants = restaurants.sortedBy { it.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE }
    val sortedFuels = fuels.sortedBy { it.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE }
    val sortedHospitals = hospitals.sortedBy { it.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE }
    val sortedRepairs = repairs.sortedBy { it.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE }

    sortedRestaurants.firstOrNull()?.let { poi ->
        entries += RouteAssistantEntry(
            title = "Next meal stop",
            subtitle = "${poi.name} • ${etaText(poi)}",
        )
    }
    sortedFuels.firstOrNull()?.let { poi ->
        entries += RouteAssistantEntry(
            title = "Fuel backup",
            subtitle = "${poi.name} • ${etaText(poi)}",
        )
    }
    sortedRepairs.firstOrNull()?.let { poi ->
        entries += RouteAssistantEntry(
            title = "Vehicle support",
            subtitle = "${poi.name} • ${etaText(poi)}",
        )
    }
    sortedHospitals.firstOrNull()?.let { poi ->
        val phone = poiPhone(poi) ?: "108"
        entries += RouteAssistantEntry(
            title = "Emergency hospital",
            subtitle = "${poi.name} • ${etaText(poi)} • $phone",
            phone = phone,
        )
    }
    return entries.take(4)
}

private fun etaText(poi: PoiPoint): String {
    val etaMin = poi.tags["eta_min"]?.toIntOrNull() ?: return "On route"
    if (etaMin <= 0) return "On route"
    val hours = etaMin / 60
    val mins = etaMin % 60
    return if (hours > 0) {
        "~${hours}h ${mins}m from start"
    } else {
        "~${mins}m from start"
    }
}

private fun sanitizeRoutePolyline(points: List<Pair<Double, Double>>, maxPoints: Int = 700): List<GeoPoint> {
    val valid = points.mapNotNull { (lat, lon) -> safeGeoPoint(lat, lon) }
    if (valid.size <= maxPoints) return valid
    val stride = (valid.size.toDouble() / maxPoints).toInt().coerceAtLeast(1)
    val reduced = mutableListOf<GeoPoint>()
    var index = 0
    while (index < valid.size) {
        reduced.add(valid[index])
        index += stride
    }
    val last = valid.last()
    val needsLast = reduced.lastOrNull()?.let { it.latitude != last.latitude || it.longitude != last.longitude } ?: true
    if (needsLast) reduced.add(last)
    return reduced
}

private fun boundingBoxForGeoPoints(points: List<GeoPoint>): BoundingBox? {
    if (points.isEmpty()) return null
    var minLat = Double.POSITIVE_INFINITY
    var maxLat = Double.NEGATIVE_INFINITY
    var minLon = Double.POSITIVE_INFINITY
    var maxLon = Double.NEGATIVE_INFINITY
    points.forEach { point ->
        val lat = point.latitude
        val lon = point.longitude
        if (!lat.isFinite() || !lon.isFinite()) return@forEach
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@forEach
        minLat = minOf(minLat, lat)
        maxLat = maxOf(maxLat, lat)
        minLon = minOf(minLon, lon)
        maxLon = maxOf(maxLon, lon)
    }
    if (minLat.isInfinite() || minLon.isInfinite()) return null
    if (!minLat.isFinite() || !minLon.isFinite() || !maxLat.isFinite() || !maxLon.isFinite()) return null
    if (maxLat < minLat || maxLon < minLon) return null
    val latPad = ((maxLat - minLat) * 0.08).coerceAtLeast(0.03)
    val lonPad = ((maxLon - minLon) * 0.08).coerceAtLeast(0.03)
    return BoundingBox(
        (maxLat + latPad).coerceAtMost(90.0),
        (maxLon + lonPad).coerceAtMost(180.0),
        (minLat - latPad).coerceAtLeast(-90.0),
        (minLon - lonPad).coerceAtLeast(-180.0),
    )
}

private fun centerMapFallback(map: MapView, plan: ItineraryPlan) {
    val source = safeGeoPoint(plan.source.lat, plan.source.lon)
    val destination = safeGeoPoint(plan.destination.lat, plan.destination.lon)
    val center = when {
        source != null && destination != null -> GeoPoint(
            (source.latitude + destination.latitude) / 2.0,
            (source.longitude + destination.longitude) / 2.0,
        )
        source != null -> source
        destination != null -> destination
        else -> GeoPoint(20.5937, 78.9629)
    }
    map.controller.setCenter(center)
    map.controller.setZoom(6.8)
}

private fun openGoogleMapsNavigation(
    context: Context,
    plan: ItineraryPlan,
    currentLat: Double? = null,
    currentLon: Double? = null,
): String {
    val waypointList = buildList {
        plan.viaPoints.forEach { add("${it.lat},${it.lon}") }
        plan.selectedRouteStops.take(4).forEach { add("${it.lat},${it.lon}") }
        if (plan.selectedRouteStops.isEmpty()) {
            plan.restaurants.take(2).forEach { add("${it.lat},${it.lon}") }
            plan.fuelStations.take(1).forEach { add("${it.lat},${it.lon}") }
        }
    }.take(8)
    val sourceDistanceKm = if (currentLat != null && currentLon != null) {
        haversineKm(currentLat, currentLon, plan.source.lat, plan.source.lon)
    } else {
        Double.MAX_VALUE
    }
    val useCurrentAsOrigin = sourceDistanceKm.isFinite() && sourceDistanceKm <= 25.0
    val origin = if (useCurrentAsOrigin) {
        "$currentLat,$currentLon"
    } else {
        "${plan.source.lat},${plan.source.lon}"
    }
    val uriBuilder = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("destination", "${plan.destination.lat},${plan.destination.lon}")
        .appendQueryParameter("travelmode", "driving")
    uriBuilder.appendQueryParameter("origin", origin)
    if (waypointList.isNotEmpty()) {
        uriBuilder.appendQueryParameter("waypoints", waypointList.joinToString("|"))
    }
    val intent = Intent(Intent.ACTION_VIEW, uriBuilder.build()).apply {
        setPackage("com.google.android.apps.maps")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.getOrElse {
        val fallback = Intent(Intent.ACTION_VIEW, uriBuilder.build()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
    return if (useCurrentAsOrigin) {
        "Navigation started from current location (close to trip source)."
    } else {
        "Navigation started from trip source (current location is far from source)."
    }
}

private fun markerBitmapDrawable(context: Context, color: Int): android.graphics.drawable.Drawable {
    val size = 38
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    canvas.drawOval(RectF(4f, 4f, (size - 4).toFloat(), (size - 4).toFloat()), paint)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

private fun safeGeoPoint(lat: Double, lon: Double): GeoPoint? {
    if (!lat.isFinite() || !lon.isFinite()) return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return GeoPoint(lat, lon)
}

private fun bestTimeForCity(city: String): String {
    val c = city.lowercase()
    return when {
        c.contains("goa") || c.contains("kochi") -> "November to February"
        c.contains("shimla") || c.contains("manali") || c.contains("ooty") -> "September to March"
        else -> "October to March"
    }
}

private fun applyInterestToggle(selected: List<String>, toggled: String): List<String> {
    val normalized = toggled.trim()
    if (normalized.isBlank()) return selected
    if (selected.any { it.equals(normalized, ignoreCase = true) }) {
        val reduced = selected.filterNot { it.equals(normalized, ignoreCase = true) }.toMutableList()
        if (reduced.any { it.equals("Explore", ignoreCase = true) } &&
            reduced.none { !it.equals("Explore", ignoreCase = true) }
        ) {
            reduced += "Nature"
        }
        return reduced.distinctBy { it.lowercase(Locale.US) }
    }
    val incompatibility = mapOf(
        "Snow" to setOf("Desert", "Beaches"),
        "Desert" to setOf("Snow", "Beaches"),
        "Beaches" to setOf("Snow", "Desert"),
    )
    val next = selected
        .filterNot { item ->
            incompatibility[normalized]?.any { blocked -> blocked.equals(item, ignoreCase = true) } == true ||
                incompatibility[item]?.any { blocked -> blocked.equals(normalized, ignoreCase = true) } == true
        }
        .toMutableList()
    next += normalized
    if (next.any { it.equals("Explore", ignoreCase = true) } &&
        next.none { !it.equals("Explore", ignoreCase = true) }
    ) {
        next += "Nature"
    }
    return next.distinctBy { it.lowercase(Locale.US) }
}

private fun suggestDestinationsByInterest(fromCity: String, interests: List<String>): List<String> {
    val pool = linkedMapOf(
        "Heritage" to listOf("Jaipur", "Udaipur", "Varanasi", "Hampi", "Mysuru", "Khajuraho"),
        "Nature" to listOf("Coorg", "Munnar", "Gangtok", "Shillong", "Ooty", "Rishikesh"),
        "Pilgrimage" to listOf("Varanasi", "Tirupati", "Rameswaram", "Haridwar", "Amritsar", "Puri"),
        "Snow" to listOf("Manali", "Gulmarg", "Auli", "Leh", "Shimla", "Tawang"),
        "Desert" to listOf("Jaisalmer", "Bikaner", "Jodhpur", "Kutch", "Pushkar", "Barmer"),
        "Beaches" to listOf("Goa", "Gokarna", "Kochi", "Alappuzha", "Pondicherry", "Visakhapatnam"),
        "Mountain" to listOf("Manali", "Shimla", "Darjeeling", "Nainital", "Gangtok", "Munnar"),
        "Explore" to listOf("Spiti", "Tawang", "Ziro", "Mawlynnong", "Gokarna", "Chopta", "Majuli"),
    )
    val normalized = interests.map { it.trim() }.filter { it.isNotBlank() }
    if (normalized.isEmpty()) return emptyList()
    val score = linkedMapOf<String, Int>()
    normalized.forEach { interest ->
        pool[interest].orEmpty().forEachIndexed { idx, city ->
            score[city] = (score[city] ?: 0) + (10 - idx)
        }
    }
    val ranked = score.keys
        .sortedByDescending { score[it] ?: 0 }
        .filterNot { it.equals(fromCity.trim(), ignoreCase = true) }
        .toMutableList()
    val rotated = if (normalized.any { it.equals("Explore", ignoreCase = true) }) {
        val offbeat = pool["Explore"].orEmpty()
        (offbeat + ranked).distinctBy { it.lowercase(Locale.US) }.toMutableList()
    } else {
        ranked
    }
    val offset = kotlin.math.abs(fromCity.trim().lowercase(Locale.US).hashCode()) % rotated.size.coerceAtLeast(1)
    val ordered = if (rotated.isEmpty()) emptyList() else rotated.drop(offset) + rotated.take(offset)
    return ordered.distinctBy { it.lowercase(Locale.US) }.take(7)
}

@Composable
private fun DayExperienceSummaryCard(plan: DayExperiencePlan) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(plan.subtitle, style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SummaryPill(plan.originLabel)
                SummaryPill(plan.destinationLabel)
                SummaryPill("${formatOneDecimal(plan.distanceKm)} km")
                SummaryPill(plan.driveTimeText)
            }
        }
    }
}

@Composable
private fun DayExperienceTimelineCard(plan: DayExperiencePlan) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(plan.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "${formatDayExperienceDate(plan.dateIso)} • ${plan.originLabel} -> ${plan.destinationLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            plan.timeline.forEachIndexed { index, item ->
                DayExperienceTimelineStop(
                    item = item,
                    timelineCity = plan.destinationLabel,
                    isLast = index == plan.timeline.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun DiningDayExperienceCard(
    plan: DayExperiencePlan,
    onViewPoi: (PoiPoint) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(plan.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "${formatDayExperienceDate(plan.dateIso)} • ${plan.originLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            plan.mealSections.forEach { section ->
                OutlinedSectionPanel(title = section.title) {
                    section.options.take(4).forEachIndexed { index, poi ->
                        DiningOptionRow(
                            index = index,
                            poi = poi,
                            onViewPoi = onViewPoi,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiningOptionRow(
    index: Int,
    poi: PoiPoint,
    onViewPoi: (PoiPoint) -> Unit,
) {
    val context = LocalContext.current
    val compactLayout = LocalConfiguration.current.screenWidthDp < 390
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "${index + 1}. ${poi.name}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        val meta = buildList {
            poi.tags["distance_km"]?.takeIf { it.isNotBlank() }?.let { add("$it km away") }
            poi.tags["cuisine"]?.takeIf { it.isNotBlank() }?.let { add(it) }
            poi.area.takeIf { it.isNotBlank() && it != "-" }?.let { add(it) }
        }.joinToString(" • ")
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        poi.tags["recommended_dishes"]?.takeIf { it.isNotBlank() }?.let { dishes ->
            Text(
                "Popular: $dishes",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (compactLayout) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactActionChip(label = "View") { onViewPoi(poi) }
                CompactActionChip(label = "Map") { openExternalUrl(context, poi.tags["map_url"] ?: googleMapsSearchUrl(poi)) }
                CompactActionChip(label = "Zomato") { openZomato(context, poi.tags["zomato_url"] ?: zomatoSearchUrl(poi)) }
                CompactActionChip(label = "Swiggy") { openSwiggy(context, poi.tags["swiggy_url"] ?: swiggySearchUrl(poi)) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onViewPoi(poi) }, modifier = Modifier.weight(1f)) {
                    Text("View", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { openExternalUrl(context, poi.tags["map_url"] ?: googleMapsSearchUrl(poi)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Map", maxLines = 1)
                }
                Button(
                    onClick = { openZomato(context, poi.tags["zomato_url"] ?: zomatoSearchUrl(poi)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Zomato", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { openSwiggy(context, poi.tags["swiggy_url"] ?: swiggySearchUrl(poi)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Swiggy", maxLines = 1)
                }
            }
        }
        if (index < 3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            )
        }
    }
}

@Composable
private fun CompactActionChip(
    label: String,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DayExperienceTimelineStop(
    item: DayExperienceTimelineItem,
    timelineCity: String,
    isLast: Boolean,
) {
    val context = LocalContext.current
    val compactLayout = LocalConfiguration.current.screenWidthDp < 390
    val imageSize = if (compactLayout) 58.dp else 72.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.width(if (compactLayout) 50.dp else 60.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Text(
                text = item.time,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(if (item.foodMode) 72.dp else 56.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                )
            }
        }
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            item.detail,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    AsyncImage(
                        model = activityImageUrl(item.title, timelineCity),
                        contentDescription = "${item.title} inspiration",
                        modifier = Modifier
                            .size(imageSize)
                            .clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop,
                    )
                }
                item.poi?.let { poi ->
                    val mapUrl = poi.tags["map_url"] ?: googleMapsSearchUrl(poi)
                    if (item.foodMode && compactLayout) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, mapUrl) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Map", maxLines = 1) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { openZomato(context, poi.tags["zomato_url"] ?: zomatoSearchUrl(poi)) },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Zomato", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                OutlinedButton(
                                    onClick = { openSwiggy(context, poi.tags["swiggy_url"] ?: swiggySearchUrl(poi)) },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Swiggy", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    } else if (item.foodMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, mapUrl) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Map", maxLines = 1) }
                            Button(
                                onClick = { openZomato(context, poi.tags["zomato_url"] ?: zomatoSearchUrl(poi)) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Zomato", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            OutlinedButton(
                                onClick = { openSwiggy(context, poi.tags["swiggy_url"] ?: swiggySearchUrl(poi)) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Swiggy", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { openExternalUrl(context, mapUrl) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Open in map", maxLines = 1) }
                    }
                }
            }
        }
    }
}

private fun formatDayExperienceDate(dateIso: String): String =
    runCatching { LocalDate.parse(dateIso) }
        .map { "${it.dayOfMonth} ${it.month.name.lowercase(Locale.US).replaceFirstChar { ch -> ch.uppercase() }} ${it.year}" }
        .getOrDefault(dateIso)

@SuppressLint("MissingPermission")
private suspend fun acquirePreciseCurrentLocation(
    context: Context,
    locationClient: com.google.android.gms.location.FusedLocationProviderClient,
): PreciseLocationFix? {
    val fromCurrentRequest = runCatching {
        suspendCancellableCoroutine<Location?> { continuation ->
            val handler = Handler(Looper.getMainLooper())
            var completed = false
            var bestLocation: Location? = null
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.locations.forEach { candidate ->
                        if (bestLocation == null || chooseMorePreciseLocation(bestLocation, candidate) === candidate) {
                            bestLocation = candidate
                        }
                        if (isGoodEnoughLocation(candidate, maxAgeMs = 30_000L, maxAccuracyMeters = 75f)) {
                            finish(candidate)
                        }
                    }
                }

                fun finish(location: Location?) {
                    if (completed) return
                    completed = true
                    handler.removeCallbacksAndMessages(null)
                    locationClient.removeLocationUpdates(this)
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }
            }

            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                .setMinUpdateIntervalMillis(500L)
                .setWaitForAccurateLocation(true)
                .setMaxUpdates(6)
                .setDurationMillis(8_000L)
                .build()

            locationClient.lastLocation
                .addOnSuccessListener { last ->
                    if (last != null && isReasonableLocation(last, maxAgeMs = 90_000L, maxAccuracyMeters = 150f)) {
                        bestLocation = chooseMorePreciseLocation(bestLocation, last)
                    }
                }

            locationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener {
                    callback.finish(bestLocation)
                }

            handler.postDelayed({
                callback.finish(bestLocation)
            }, 8_500L)

            continuation.invokeOnCancellation {
                handler.removeCallbacksAndMessages(null)
                locationClient.removeLocationUpdates(callback)
            }
        }
    }.getOrNull()

    val fallbackCurrent = if (fromCurrentRequest == null) {
        runCatching {
            suspendCancellableCoroutine<Location?> { continuation ->
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                    .setDurationMillis(8_000L)
                    .setMaxUpdateAgeMillis(10_000L)
                    .build()
                val cancellationTokenSource = CancellationTokenSource()
                continuation.invokeOnCancellation { cancellationTokenSource.cancel() }
                locationClient.getCurrentLocation(request, cancellationTokenSource.token)
                    .addOnSuccessListener { location ->
                        if (continuation.isActive) continuation.resume(location)
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) continuation.resume(null)
                    }
            }
        }.getOrNull()
    } else {
        null
    }

    val best = chooseMorePreciseLocation(fromCurrentRequest, fallbackCurrent)
        ?.takeIf { isReasonableLocation(it, maxAgeMs = 120_000L, maxAccuracyMeters = 220f) }
        ?: return null

    return PreciseLocationFix(
        latitude = best.latitude,
        longitude = best.longitude,
        accuracyMeters = best.accuracy,
        capturedAtEpochMs = System.currentTimeMillis(),
    )
}

private fun locationAgeMs(location: Location): Long {
    val realtimeAge = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
    return if (realtimeAge > 0) realtimeAge / 1_000_000L else Long.MAX_VALUE
}

private fun isGoodEnoughLocation(location: Location, maxAgeMs: Long, maxAccuracyMeters: Float): Boolean =
    isReasonableLocation(location, maxAgeMs = maxAgeMs, maxAccuracyMeters = maxAccuracyMeters) &&
        location.accuracy <= maxAccuracyMeters

private fun isReasonableLocation(location: Location, maxAgeMs: Long, maxAccuracyMeters: Float): Boolean {
    if (!location.latitude.isFinite() || !location.longitude.isFinite()) return false
    val ageMs = locationAgeMs(location)
    if (ageMs > maxAgeMs) return false
    return !location.hasAccuracy() || location.accuracy <= maxAccuracyMeters
}

private fun chooseMorePreciseLocation(current: Location?, candidate: Location?): Location? {
    if (candidate == null) return current
    if (current == null) return candidate
    val currentScore = (current.accuracy.takeIf { current.hasAccuracy() } ?: 200f) + (locationAgeMs(current) / 5_000.0)
    val candidateScore = (candidate.accuracy.takeIf { candidate.hasAccuracy() } ?: 200f) + (locationAgeMs(candidate) / 5_000.0)
    return if (candidateScore < currentScore) candidate else current
}

private fun resolveCurrentAreaLabel(
    context: Context,
    lat: Double,
    lon: Double,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): String {
    return reverseGeocodeArea(context, lat, lon)
        ?: inferNearbyAreaLabel(lat, lon, offlinePoiIndex, seededCatalog)
}

private fun distinctNearbyDiningPois(items: List<PoiPoint>): List<PoiPoint> =
    items
        .map { poi ->
            val tags = poi.tags.toMutableMap()
            val distanceKm = tags["distance_km"]?.toDoubleOrNull() ?: Double.MAX_VALUE
            if (distanceKm.isFinite()) {
                tags["distance_km"] = formatOneDecimal(distanceKm)
            }
            tags["map_url"] = tags["map_url"] ?: googleMapsSearchUrl(poi)
            poi.copy(tags = tags.toMap())
        }
        .distinctBy { "${it.name.trim().lowercase(Locale.US)}|${it.area.trim().lowercase(Locale.US)}" }

private fun rankNearbyDiningPois(items: List<PoiPoint>): List<PoiPoint> {
    fun distanceBand(poi: PoiPoint): Int {
        val distance = poi.tags["distance_km"]?.toDoubleOrNull() ?: 20.0
        return when {
            distance <= 1.5 -> 0
            distance <= 3.0 -> 1
            distance <= 5.0 -> 2
            distance <= 8.0 -> 3
            else -> 4
        }
    }

    fun completeness(poi: PoiPoint): Double {
        var score = 0.0
        if (poiPhone(poi) != null) score += 0.25
        if (!poi.tags["cuisine"].isNullOrBlank()) score += 0.25
        if (!poi.tags["recommended_dishes"].isNullOrBlank()) score += 0.2
        if (!poi.tags["menu_highlights"].isNullOrBlank()) score += 0.2
        if (!poi.tags["opening_hours"].isNullOrBlank()) score += 0.1
        return score
    }

    fun sourceWeight(poi: PoiPoint): Double {
        return when (poi.tags["source_quality"]) {
            "karnataka-pack" -> 1.0
            "overpass-live" -> 1.0
            "curated-offline" -> 0.85
            "seeded" -> 0.6
            else -> 0.5
        }
    }

    return items.sortedWith(
        compareBy<PoiPoint> { distanceBand(it) }
            .thenByDescending { poi ->
                val distance = poi.tags["distance_km"]?.toDoubleOrNull() ?: 20.0
                val distanceScore = when {
                    distance <= 1.5 -> 1.0
                    distance <= 3.0 -> 0.86
                    distance <= 5.0 -> 0.64
                    distance <= 8.0 -> 0.38
                    else -> 0.1
                }
                (distanceScore * 0.58) + (completeness(poi) * 0.24) + (sourceWeight(poi) * 0.18)
            },
    )
}

private suspend fun liveNearbyDiningExperiencePois(
    lat: Double,
    lon: Double,
    preferredLimit: Int,
): List<PoiPoint> = withContext(Dispatchers.IO) {
    val endpoints = BuildConfig.OVERPASS_ENDPOINTS
        .split(",")
        .mapNotNull { it.trim().takeIf(String::isNotBlank) }
        .distinct()
    if (endpoints.isEmpty()) return@withContext emptyList()

    val merged = linkedMapOf<String, PoiPoint>()
    val radiiMeters = listOf(1_500, 3_000, 5_000, 8_000)
    for (radiusM in radiiMeters) {
        val batch = queryNearbyDiningOverpass(
            lat = lat,
            lon = lon,
            radiusM = radiusM,
            limit = preferredLimit.coerceIn(8, 18),
            endpoints = endpoints,
        )
        batch.forEach { poi ->
            val key = poi.id.ifBlank { "${poi.name.trim().lowercase(Locale.US)}|${poi.area.trim().lowercase(Locale.US)}" }
            merged.putIfAbsent(key, poi)
        }
        if (merged.size >= preferredLimit) break
    }
    rankNearbyDiningPois(distinctNearbyDiningPois(merged.values.toList()))
}

private fun queryNearbyDiningOverpass(
    lat: Double,
    lon: Double,
    radiusM: Int,
    limit: Int,
    endpoints: List<String>,
): List<PoiPoint> {
    val query = """
        [out:json][timeout:8];
        (
          node["amenity"~"restaurant|cafe|fast_food|food_court"](around:$radiusM,$lat,$lon);
          way["amenity"~"restaurant|cafe|fast_food|food_court"](around:$radiusM,$lat,$lon);
          relation["amenity"~"restaurant|cafe|fast_food|food_court"](around:$radiusM,$lat,$lon);
          node["shop"="bakery"](around:$radiusM,$lat,$lon);
          way["shop"="bakery"](around:$radiusM,$lat,$lon);
          relation["shop"="bakery"](around:$radiusM,$lat,$lon);
        );
        out center tags;
    """.trimIndent()

    endpoints.forEach { endpoint ->
        runCatching {
            val request = Request.Builder()
                .url(endpoint)
                .header("User-Agent", BuildConfig.APP_USER_AGENT)
                .post(query.toRequestBody("text/plain".toMediaType()))
                .build()
            dayExperienceHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    emptyList<PoiPoint>()
                } else {
                    val payload = JSONObject(response.body?.string().orEmpty())
                    parseNearbyDiningOverpassPayload(payload, lat, lon, limit)
                }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    return emptyList()
}

private fun parseNearbyDiningOverpassPayload(
    payload: JSONObject,
    lat: Double,
    lon: Double,
    limit: Int,
): List<PoiPoint> {
    val elements = payload.optJSONArray("elements") ?: JSONArray()
    val parsed = mutableListOf<PoiPoint>()
    for (i in 0 until elements.length()) {
        val row = elements.optJSONObject(i) ?: continue
        val tagsObj = row.optJSONObject("tags") ?: JSONObject()
        val latVal = when {
            row.has("lat") -> row.optDouble("lat", Double.NaN)
            row.has("center") -> row.optJSONObject("center")?.optDouble("lat", Double.NaN) ?: Double.NaN
            else -> Double.NaN
        }
        val lonVal = when {
            row.has("lon") -> row.optDouble("lon", Double.NaN)
            row.has("center") -> row.optJSONObject("center")?.optDouble("lon", Double.NaN) ?: Double.NaN
            else -> Double.NaN
        }
        if (!latVal.isFinite() || !lonVal.isFinite()) continue
        val tags = mutableMapOf<String, String>()
        tagsObj.keys().forEach { key ->
            val value = tagsObj.optString(key).trim()
            if (value.isNotBlank()) tags[key] = value
        }
        val name = cleanPoiName(tags["name"])
        val distanceKm = haversineKm(lat, lon, latVal, lonVal)
        if (distanceKm > 8.0) continue
        tags["distance_km"] = formatOneDecimal(distanceKm)
        tags["map_url"] = googleMapsSearchUrl(PoiPoint("", name, latVal, lonVal, "restaurant", overpassPoiArea(tags), emptyMap()))
        tags["source_quality"] = "overpass-live"
        normalizePoiPhone(tags)?.let { tags["phone"] = it }
        enrichDiningPoiTags(tags, PoiPoint("", name, latVal, lonVal, "restaurant", overpassPoiArea(tags), tags.toMap()))
        parsed += PoiPoint(
            id = "${row.optString("type", "node")}:${row.optLong("id")}",
            name = name,
            lat = latVal,
            lon = lonVal,
            category = "restaurant",
            area = overpassPoiArea(tags),
            tags = tags.toMap(),
        )
        if (parsed.size >= limit) break
    }
    return parsed
}

private fun cleanPoiName(name: String?): String {
    val text = name?.trim().orEmpty()
    if (text.isBlank()) return "Nearby option"
    return if (text.lowercase(Locale.US).startsWith("unnamed")) "Nearby option" else text
}

private fun overpassPoiArea(tags: Map<String, String>): String {
    val keys = listOf("addr:suburb", "addr:neighbourhood", "addr:city", "addr:district", "addr:state", "addr:street")
    return keys.firstNotNullOfOrNull { key -> tags[key]?.takeIf { it.isNotBlank() } } ?: "-"
}

private fun normalizePoiPhone(tags: Map<String, String>): String? {
    val raw = listOf(
        tags["phone"],
        tags["contact:phone"],
        tags["mobile"],
        tags["contact:mobile"],
        tags["contact:telephone"],
    ).firstOrNull { !it.isNullOrBlank() } ?: return null
    val cleaned = raw.replace(Regex("[^0-9+\\-\\s]"), " ").replace(Regex("\\s+"), " ").trim()
    val digits = cleaned.count { it.isDigit() }
    return cleaned.takeIf { digits >= 8 }
}

private fun hasPlannerNotificationPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun showPlannerReadyNotification(
    context: Context,
    routeLabel: String,
    notificationPermissionGranted: Boolean,
) {
    if (!notificationPermissionGranted) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            PlannerReadyNotificationChannelId,
            "Itinerary alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Alerts when itinerary planning finishes."
        }
        manager.createNotificationChannel(channel)
    }
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra("open_tab", PlannerTab.Itinerary.name)
    } ?: return
    val pendingIntent = PendingIntent.getActivity(
        context,
        PlannerReadyNotificationId,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, PlannerReadyNotificationChannelId)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("Itinerary ready")
        .setContentText(routeLabel)
        .setStyle(NotificationCompat.BigTextStyle().bigText("Your itinerary for $routeLabel is ready."))
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .build()
    runCatching {
        NotificationManagerCompat.from(context).notify(PlannerReadyNotificationId, notification)
    }
}

private fun dayExperienceCacheKey(
    lat: Double,
    lon: Double,
    currentArea: String,
    experience: DayExperienceKind,
    cuisine: DiningCuisine,
    mealFocuses: List<String>,
    scenicFocus: String,
): String = listOf(
    "%.3f".format(Locale.US, lat),
    "%.3f".format(Locale.US, lon),
    currentArea.trim().lowercase(Locale.US),
    experience.name,
    cuisine.name,
    mealFocuses.sorted().joinToString(","),
    scenicFocus.trim().lowercase(Locale.US),
).joinToString("|")

private suspend fun ensureDayExperienceKarnatakaPackReady(
    repository: KarnatakaPackRepository,
): Boolean {
    val metadata = runCatching { repository.metadata() }.getOrNull()
    if (metadata != null && metadata.poiCount > 0) return true
    return runCatching { repository.installBundledBaseline().poiCount > 0 }.getOrDefault(false)
}

private data class ActiveDayExperienceLocation(
    val latitude: Double,
    val longitude: Double,
    val areaLabel: String,
    val capturedAtEpochMs: Long,
)

private suspend fun resolveActiveDayExperienceLocation(
    context: Context,
    locationClient: com.google.android.gms.location.FusedLocationProviderClient,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
    cachedLat: Double?,
    cachedLon: Double?,
    cachedArea: String,
    cachedCapturedAtMs: Long,
    onLocatingChanged: (Boolean) -> Unit,
    onStatus: (String) -> Unit,
): ActiveDayExperienceLocation? {
    val now = System.currentTimeMillis()
    val cachedIsFresh = cachedLat != null &&
        cachedLon != null &&
        cachedCapturedAtMs > 0L &&
        (now - cachedCapturedAtMs) <= 2 * 60_000L
    if (cachedIsFresh) {
        return ActiveDayExperienceLocation(
            latitude = cachedLat!!,
            longitude = cachedLon!!,
            areaLabel = cachedArea,
            capturedAtEpochMs = cachedCapturedAtMs,
        )
    }
    onLocatingChanged(true)
    onStatus("Refreshing current location before curating nearby options.")
    val fix = acquirePreciseCurrentLocation(context, locationClient)
    onLocatingChanged(false)
    if (fix == null) return null
    val areaLabel = withContext(Dispatchers.Default) {
        offlinePoiIndex.preloadFor(
            lat = fix.latitude,
            lon = fix.longitude,
            radiusM = 15_000,
        )
        resolveCurrentAreaLabel(
            context = context,
            lat = fix.latitude,
            lon = fix.longitude,
            offlinePoiIndex = offlinePoiIndex,
            seededCatalog = seededCatalog,
        )
    }
    val accuracyLabel = fix.accuracyMeters
        ?.takeIf { it.isFinite() }
        ?.let { " (${it.toInt()} m accuracy)" }
        .orEmpty()
    onStatus("Using live location near $areaLabel$accuracyLabel.")
    return ActiveDayExperienceLocation(
        latitude = fix.latitude,
        longitude = fix.longitude,
        areaLabel = areaLabel,
        capturedAtEpochMs = fix.capturedAtEpochMs,
    )
}

private suspend fun buildDayExperiencePlan(
    lat: Double,
    lon: Double,
    currentArea: String,
    experience: DayExperienceKind,
    cuisine: DiningCuisine,
    mealFocuses: List<String>,
    scenicFocus: String,
    karnatakaPackRepository: KarnatakaPackRepository?,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): DayExperiencePlan? = coroutineScope {
    val nearbyRestaurantsDeferred = async {
        nearbyDiningExperiencePois(
            lat = lat,
            lon = lon,
            karnatakaPackRepository = karnatakaPackRepository,
            offlinePoiIndex = offlinePoiIndex,
            seededCatalog = seededCatalog,
        )
    }
    val nearbyTouristDeferred = async {
        when (experience) {
            DayExperienceKind.Dining -> emptyList()
            else -> nearbyScenicExperiencePois(
                lat = lat,
                lon = lon,
                experience = experience,
                scenicFocus = scenicFocus,
                karnatakaPackRepository = karnatakaPackRepository,
                offlinePoiIndex = offlinePoiIndex,
                seededCatalog = seededCatalog,
            )
        }
    }
    val nearbyRestaurants = nearbyRestaurantsDeferred.await()
    val nearbyTourist = nearbyTouristDeferred.await()
    when (experience) {
        DayExperienceKind.Dining -> buildDiningDayExperience(
            currentArea = currentArea,
            restaurants = nearbyRestaurants,
            preferredCuisine = cuisine,
            mealFocuses = mealFocuses,
        )
        DayExperienceKind.Picnic -> buildScenicDayExperience(
            currentArea = currentArea,
            currentLat = lat,
            currentLon = lon,
            experience = experience,
            spots = nearbyTourist,
            restaurants = nearbyRestaurants,
            scenicFocus = scenicFocus,
        )
        DayExperienceKind.Heritage -> buildScenicDayExperience(
            currentArea = currentArea,
            currentLat = lat,
            currentLon = lon,
            experience = experience,
            spots = nearbyTourist,
            restaurants = nearbyRestaurants,
            scenicFocus = scenicFocus,
        )
        DayExperienceKind.TempleTrail -> buildScenicDayExperience(
            currentArea = currentArea,
            currentLat = lat,
            currentLon = lon,
            experience = experience,
            spots = nearbyTourist,
            restaurants = nearbyRestaurants,
            scenicFocus = scenicFocus,
        )
        DayExperienceKind.NatureDrive -> buildScenicDayExperience(
            currentArea = currentArea,
            currentLat = lat,
            currentLon = lon,
            experience = experience,
            spots = nearbyTourist,
            restaurants = nearbyRestaurants,
            scenicFocus = scenicFocus,
        )
        DayExperienceKind.Explore -> buildScenicDayExperience(
            currentArea = currentArea,
            currentLat = lat,
            currentLon = lon,
            experience = experience,
            spots = nearbyTourist,
            restaurants = nearbyRestaurants,
            scenicFocus = scenicFocus,
        )
    }
}

private fun buildDiningDayExperience(
    currentArea: String,
    restaurants: List<PoiPoint>,
    preferredCuisine: DiningCuisine,
    mealFocuses: List<String>,
): DayExperiencePlan? {
    if (restaurants.isEmpty()) return null
    val requestedMeals = effectiveMealFocuses(mealFocuses)
    val usedIds = mutableSetOf<String>()
    val mealSections = requestedMeals.mapNotNull { meal ->
        val picks = pickDiningOptionsForMeal(
            restaurants = restaurants,
            preferredCuisine = preferredCuisine,
            meal = meal,
            usedIds = usedIds,
        )
        if (picks.isEmpty()) {
            null
        } else {
            DayExperienceMealSection(
                title = meal,
                options = picks,
            )
        }
    }
    if (mealSections.isEmpty()) return null
    val maxDistanceKm = mealSections
        .flatMap { it.options }
        .maxOfOrNull { it.tags["distance_km"]?.toDoubleOrNull() ?: 8.0 } ?: 8.0
    val today = LocalDate.now().toString()
    return DayExperiencePlan(
        title = "Dining circuit near $currentArea",
        subtitle = "Nearby meal picks with short travel and direct ordering links.",
        dateIso = today,
        originLabel = currentArea,
        destinationLabel = preferredCuisine.label,
        distanceKm = maxDistanceKm.coerceAtMost(120.0),
        driveTimeText = estimateDriveText(maxDistanceKm),
        mealSections = mealSections,
    )
}

private fun buildScenicDayExperience(
    currentArea: String,
    currentLat: Double,
    currentLon: Double,
    experience: DayExperienceKind,
    spots: List<PoiPoint>,
    restaurants: List<PoiPoint>,
    scenicFocus: String,
): DayExperiencePlan? {
    val filteredSpots = spots.filter { matchesDayExperience(it, experience, scenicFocus) }.take(8)
    val primary = filteredSpots.firstOrNull() ?: return null
    val secondary = filteredSpots.getOrNull(1)
    val breakfast = restaurants.firstOrNull()
    val lunch = restaurants.firstOrNull { poi ->
        haversineKm(primary.lat, primary.lon, poi.lat, poi.lon) <= 20.0
    } ?: restaurants.getOrNull(1)
    val destinationDistance = haversineKm(currentLat, currentLon, primary.lat, primary.lon).coerceAtMost(120.0)
    val title = when (experience) {
        DayExperienceKind.Picnic -> "Picnic day from $currentArea"
        DayExperienceKind.Heritage -> "Heritage day from $currentArea"
        DayExperienceKind.TempleTrail -> "Temple trail from $currentArea"
        DayExperienceKind.NatureDrive -> "Nature drive from $currentArea"
        DayExperienceKind.Explore -> "Offbeat day from $currentArea"
        DayExperienceKind.Dining -> "Day trip from $currentArea"
    }
    val subtitle = when (experience) {
        DayExperienceKind.Picnic -> "Keep it relaxed: breakfast, one major outdoor stop, lunch and a daylight return."
        DayExperienceKind.Heritage -> "Use the morning for monuments and the afternoon for one smaller heritage stop."
        DayExperienceKind.TempleTrail -> "Start early, avoid rush windows, and leave enough time for darshan plus lunch."
        DayExperienceKind.NatureDrive -> "Prioritize the drive, one main nature halt and a comfortable return before dark."
        DayExperienceKind.Explore -> "Offbeat nearby ideas with lighter crowds and less tourist-heavy pacing."
        DayExperienceKind.Dining -> ""
    }
    val today = LocalDate.now().toString()
    return DayExperiencePlan(
        title = title,
        subtitle = subtitle,
        dateIso = today,
        originLabel = currentArea,
        destinationLabel = primary.name,
        distanceKm = destinationDistance,
        driveTimeText = estimateDriveText(destinationDistance),
        timeline = buildList {
            add(
                DayExperienceTimelineItem(
                    "08:00",
                    "Leave $currentArea",
                    "Start after breakfast time opens and stay inside the 120 km radius.",
                ),
            )
            add(
                DayExperienceTimelineItem(
                    "09:00",
                    "Breakfast stop${breakfast?.let { " • ${it.name}" } ?: ""}",
                    breakfast?.let { "Pause at ${it.name}${it.area.takeIf { area -> area != "-" }?.let { area -> " in $area" } ?: ""} before the main outing." }
                        ?: "Keep a short breakfast halt before the destination drive.",
                    poi = breakfast,
                    foodMode = breakfast != null,
                ),
            )
            add(
                DayExperienceTimelineItem(
                    "10:30",
                    "Main stop: ${primary.name}",
                    primary.tags["recommended_window"] ?: "Spend the core morning here.",
                    poi = primary,
                ),
            )
            if (secondary != null) {
                add(
                    DayExperienceTimelineItem(
                        "13:30",
                        "Secondary stop: ${secondary.name}",
                        secondary.tags["recommended_window"] ?: "Use this as the post-lunch visit.",
                        poi = secondary,
                    ),
                )
            }
            add(
                DayExperienceTimelineItem(
                    "15:00",
                    "Lunch${lunch?.let { " • ${it.name}" } ?: ""}",
                    lunch?.let { "Choose ${it.name} for lunch before heading back." } ?: "Keep lunch flexible near the destination.",
                    poi = lunch,
                    foodMode = lunch != null,
                ),
            )
            add(
                DayExperienceTimelineItem(
                    "18:30",
                    "Return to $currentArea",
                    "Wrap before late night driving and keep the return leg straightforward.",
                ),
            )
        },
    )
}

private fun mergedNearbyExperiencePois(
    lat: Double,
    lon: Double,
    radiusKm: Double,
    category: String,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): List<PoiPoint> {
    val offline = offlinePoiIndex.queryNear(
        lat = lat,
        lon = lon,
        categories = setOf(category),
        radiusM = (radiusKm * 1000).toInt(),
        limit = 40,
    )
    val seeded = seededCatalog.filter { poi ->
        poi.category.equals(category, ignoreCase = true) &&
            haversineKm(lat, lon, poi.lat, poi.lon) <= radiusKm
    }.map { poi ->
        poi.copy(
            tags = poi.tags.toMutableMap().apply {
                put("source_quality", "seeded")
            },
        )
    }
    return (seeded + offline)
        .map { poi ->
            val distanceKm = haversineKm(lat, lon, poi.lat, poi.lon)
            val tags = poi.tags.toMutableMap()
            tags["distance_km"] = formatOneDecimal(distanceKm)
            tags["map_url"] = googleMapsSearchUrl(poi)
            tags.putIfAbsent("source_quality", if (tags["offline_source"] == "true") "curated-offline" else "seeded")
            if (poi.category.equals("restaurant", ignoreCase = true)) {
                enrichDiningPoiTags(tags, poi)
            }
            poi.copy(tags = tags.toMap())
        }
        .distinctBy { "${it.name.trim().lowercase(Locale.US)}|${it.area.trim().lowercase(Locale.US)}" }
        .sortedBy { it.tags["distance_km"]?.toDoubleOrNull() ?: Double.MAX_VALUE }
}

private suspend fun nearbyDiningExperiencePois(
    lat: Double,
    lon: Double,
    karnatakaPackRepository: KarnatakaPackRepository?,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): List<PoiPoint> {
    val combined = mutableListOf<PoiPoint>()
    if (karnatakaPackRepository != null) {
        combined += searchKarnatakaPackPois(
            repository = karnatakaPackRepository,
            lat = lat,
            lon = lon,
            radiusKm = 8.0,
            type = "RESTAURANT",
            query = "",
            limit = 18,
        )
        val ranked = rankNearbyDiningPois(distinctNearbyDiningPois(combined))
        if (ranked.size >= 10) {
            return ranked.take(16)
        }
    }
    for (radius in listOf(1.5, 3.0, 5.0)) {
        combined += mergedNearbyExperiencePois(
            lat = lat,
            lon = lon,
            radiusKm = radius,
            category = "restaurant",
            offlinePoiIndex = offlinePoiIndex,
            seededCatalog = seededCatalog,
        )
        val ranked = rankNearbyDiningPois(distinctNearbyDiningPois(combined))
        if (ranked.size >= 10) {
            return ranked.take(16)
        }
    }
    val baseRanked = rankNearbyDiningPois(distinctNearbyDiningPois(combined))
    val shouldUseLiveFallback = baseRanked.size < 6 || baseRanked.none { it.tags["source_quality"] == "karnataka-pack" }
    val liveNearby = if (shouldUseLiveFallback) {
        liveNearbyDiningExperiencePois(
            lat = lat,
            lon = lon,
            preferredLimit = (12 - baseRanked.size).coerceAtLeast(8),
        )
    } else {
        emptyList()
    }
    val extended = combined + liveNearby + mergedNearbyExperiencePois(
        lat = lat,
        lon = lon,
        radiusKm = 8.0,
        category = "restaurant",
        offlinePoiIndex = offlinePoiIndex,
        seededCatalog = seededCatalog,
    )
    return rankNearbyDiningPois(distinctNearbyDiningPois(extended)).take(16)
}

private suspend fun nearbyScenicExperiencePois(
    lat: Double,
    lon: Double,
    experience: DayExperienceKind,
    scenicFocus: String,
    karnatakaPackRepository: KarnatakaPackRepository?,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): List<PoiPoint> {
    val combined = mutableListOf<PoiPoint>()
    if (karnatakaPackRepository != null) {
        combined += searchKarnatakaPackPois(
            repository = karnatakaPackRepository,
            lat = lat,
            lon = lon,
            radiusKm = 120.0,
            type = "ATTRACTION",
            query = scenicExperienceSearchQuery(experience, scenicFocus),
            limit = 24,
        )
        if (combined.size >= 8) {
            return combined
                .distinctBy { "${it.name.trim().lowercase(Locale.US)}|${it.area.trim().lowercase(Locale.US)}" }
                .sortedBy { it.tags["distance_km"]?.toDoubleOrNull() ?: Double.MAX_VALUE }
                .take(16)
        }
    }
    return mergedNearbyExperiencePois(
        lat = lat,
        lon = lon,
        radiusKm = 120.0,
        category = "tourist",
        offlinePoiIndex = offlinePoiIndex,
        seededCatalog = seededCatalog,
    )
}

private suspend fun searchKarnatakaPackPois(
    repository: KarnatakaPackRepository,
    lat: Double,
    lon: Double,
    radiusKm: Double,
    type: String,
    query: String,
    limit: Int,
): List<PoiPoint> {
    val response = runCatching {
        repository.search(
            SearchFilters(
                query = query,
                lat = lat,
                lon = lon,
                radiusKm = radiusKm,
                type = type,
                limit = limit,
            ),
        )
    }.getOrNull() ?: return emptyList()
    return response.results.map { it.toPoiPoint() }
}

private fun scenicExperienceSearchQuery(
    experience: DayExperienceKind,
    scenicFocus: String,
): String = when (experience) {
    DayExperienceKind.Picnic -> when (scenicFocus) {
        "Water body" -> "lake waterfall river dam reservoir park"
        "Mountain" -> "hill viewpoint peak mountain"
        "Museum" -> "museum gallery heritage"
        "Garden" -> "garden park botanical"
        "Fort" -> "fort palace monument heritage"
        else -> "park lake viewpoint nature"
    }
    DayExperienceKind.Heritage -> "heritage fort palace museum monument market"
    DayExperienceKind.TempleTrail -> "temple shrine pilgrimage"
    DayExperienceKind.NatureDrive -> "waterfall hill viewpoint garden wildlife nature"
    DayExperienceKind.Explore -> "trail craft viewpoint museum fort market"
    DayExperienceKind.Dining -> ""
}

private fun SearchResult.toPoiPoint(): PoiPoint {
    val entity = poi
    val tags = parseCompactPoiTags(entity.tagsCompact).toMutableMap()
    entity.locality?.takeIf(String::isNotBlank)?.let { tags.putIfAbsent("locality", it) }
    entity.city.takeIf(String::isNotBlank)?.let { tags.putIfAbsent("city", it) }
    entity.district?.takeIf(String::isNotBlank)?.let { tags.putIfAbsent("district", it) }
    entity.phone?.takeIf(String::isNotBlank)?.let { tags["phone"] = it }
    entity.website?.takeIf(String::isNotBlank)?.let { tags["website"] = it }
    entity.openingHours?.takeIf(String::isNotBlank)?.let { tags["opening_hours"] = it }
    entity.cuisine?.takeIf(String::isNotBlank)?.let { tags["cuisine"] = it }
    entity.priceBand?.takeIf(String::isNotBlank)?.let { tags["price_band"] = it }
    entity.subtype?.takeIf(String::isNotBlank)?.let { tags["type"] = it }
    entity.description?.takeIf(String::isNotBlank)?.let { tags["description"] = it }
    this.distanceKm?.takeIf { it.isFinite() }?.let { tags["distance_km"] = formatOneDecimal(it) }
    tags["map_url"] = googleMapsSearchUrl(
        PoiPoint(
            id = entity.stableId,
            name = entity.name,
            lat = entity.lat,
            lon = entity.lon,
            category = entity.type.lowercase(Locale.US),
            area = entity.locality ?: entity.city,
            tags = emptyMap(),
        ),
    )
    tags["source_quality"] = "karnataka-pack"
    tags["source"] = entity.source
    tags["last_updated"] = Instant.ofEpochMilli(entity.lastUpdated).toString()
    val category = when (entity.type.uppercase(Locale.US)) {
        "RESTAURANT" -> "restaurant"
        "HOTEL" -> "hotel"
        "ATTRACTION" -> "tourist"
        "TRANSIT" -> "transit"
        else -> "amenity"
    }
    val point = PoiPoint(
        id = entity.stableId,
        name = entity.name,
        lat = entity.lat,
        lon = entity.lon,
        category = category,
        area = entity.locality ?: entity.city,
        tags = tags.toMap(),
    )
    return if (category == "restaurant") {
        point.copy(tags = point.tags.toMutableMap().apply { enrichDiningPoiTags(this, point) }.toMap())
    } else {
        point
    }
}

private fun parseCompactPoiTags(tagsCompact: String?): Map<String, String> {
    if (tagsCompact.isNullOrBlank()) return emptyMap()
    return tagsCompact.split("|")
        .mapNotNull { token ->
            val idx = token.indexOf('=')
            if (idx <= 0 || idx == token.lastIndex) {
                null
            } else {
                token.substring(0, idx).trim() to token.substring(idx + 1).trim()
            }
        }
        .filter { it.first.isNotBlank() && it.second.isNotBlank() }
        .toMap()
}

private fun enrichDiningPoiTags(tags: MutableMap<String, String>, poi: PoiPoint) {
    val cuisine = tags["cuisine"].orEmpty().ifBlank { inferCuisineFromName(poi.name) }
    if (cuisine.isNotBlank()) {
        tags["cuisine"] = cuisine
    }
    if (tags["recommended_dishes"].isNullOrBlank()) {
        tags["recommended_dishes"] = cuisineDishHighlights(cuisine).joinToString(", ")
    }
    if (tags["menu_highlights"].isNullOrBlank()) {
        tags["menu_highlights"] = cuisineMenuHighlights(cuisine).joinToString(", ")
    }
    tags["zomato_url"] = zomatoSearchUrl(poi)
    tags["swiggy_url"] = swiggySearchUrl(poi)
}

private fun classifyDiningCuisine(poi: PoiPoint): DiningCuisine {
    val text = buildString {
        append(poi.name.lowercase(Locale.US))
        append(' ')
        append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
    }
    return when {
        listOf("south", "karnataka", "andhra", "idli", "dosa", "filter coffee").any { it in text } ->
            DiningCuisine.SouthIndian
        listOf("north", "punjabi", "mughlai", "rajasthani", "thali").any { it in text } ->
            DiningCuisine.NorthIndian
        listOf("chinese", "dimsum", "noodle", "schezwan").any { it in text } ->
            DiningCuisine.Chinese
        listOf("japanese", "ramen", "sushi", "tempura").any { it in text } ->
            DiningCuisine.Japanese
        else -> DiningCuisine.Multicuisine
    }
}

private fun matchesDayExperience(poi: PoiPoint, experience: DayExperienceKind, scenicFocus: String): Boolean {
    val type = poi.tags["type"].orEmpty().lowercase(Locale.US)
    val text = "${poi.name.lowercase(Locale.US)} $type ${poi.area.lowercase(Locale.US)}"
    return when (experience) {
        DayExperienceKind.Picnic -> {
            val focusTerms = when (scenicFocus) {
                "Water body" -> listOf("lake", "water", "dam", "river")
                "Mountain" -> listOf("hill", "mountain", "viewpoint", "peak")
                "Museum" -> listOf("museum", "gallery", "heritage")
                "Garden" -> listOf("garden", "park", "nature")
                "Fort" -> listOf("fort", "palace", "monument")
                else -> listOf("picnic", "lake", "garden", "park", "viewpoint", "nature")
            }
            focusTerms.any { it in text }
        }
        DayExperienceKind.Heritage -> listOf("heritage", "fort", "palace", "monument", "craft").any { it in text }
        DayExperienceKind.TempleTrail -> listOf("temple", "pilgrimage", "shrine").any { it in text }
        DayExperienceKind.NatureDrive -> listOf("nature", "hill", "viewpoint", "waterfall", "bird", "garden").any { it in text }
        DayExperienceKind.Explore -> listOf("explore", "offbeat", "trail", "craft", "viewpoint", "trek").any { it in text }
        DayExperienceKind.Dining -> false
    }
}

private fun effectiveMealFocuses(selection: List<String>): List<String> {
    if (selection.isEmpty() || selection.contains("Full day")) {
        return listOf("Breakfast", "Lunch", "Dinner")
    }
    return selection
}

private fun updateMealFocusSelection(
    current: List<String>,
    meal: String,
): List<String> {
    if (meal == "Full day") return listOf("Full day")
    val next = current.filterNot { it == "Full day" }.toMutableList()
    if (next.contains(meal)) {
        next.remove(meal)
    } else {
        next += meal
    }
    return if (next.isEmpty()) listOf("Full day") else next.distinct()
}

private fun pickDiningOptionsForMeal(
    restaurants: List<PoiPoint>,
    preferredCuisine: DiningCuisine,
    meal: String,
    usedIds: MutableSet<String>,
): List<PoiPoint> {
    fun localDistanceBand(poi: PoiPoint): Int {
        val distance = poi.tags["distance_km"]?.toDoubleOrNull() ?: 20.0
        return when {
            distance <= 1.5 -> 0
            distance <= 3.0 -> 1
            distance <= 5.0 -> 2
            distance <= 8.0 -> 3
            else -> 4
        }
    }
    fun cuisineAffinity(poi: PoiPoint): Double {
        val classified = classifyDiningCuisine(poi)
        val preferredScore = if (classified == preferredCuisine) 1.0 else 0.0
        return when (meal) {
            "Breakfast" -> {
                when (classified) {
                    DiningCuisine.SouthIndian -> 1.0
                    DiningCuisine.NorthIndian -> 0.72
                    DiningCuisine.Multicuisine -> 0.56
                    else -> preferredScore * 0.35
                }
            }
            "Lunch" -> {
                if (classified == preferredCuisine) 1.0 else if (classified == DiningCuisine.Multicuisine) 0.7 else 0.45
            }
            "Dinner" -> {
                if (classified == preferredCuisine) 1.0 else if (classified == DiningCuisine.Multicuisine) 0.82 else 0.4
            }
            else -> preferredScore
        }
    }
    fun distanceScore(poi: PoiPoint): Double {
        val distance = poi.tags["distance_km"]?.toDoubleOrNull() ?: 10.0
        return when {
            distance <= 1.5 -> 1.0
            distance <= 3.0 -> 0.88
            distance <= 5.0 -> 0.7
            distance <= 8.0 -> 0.48
            else -> 0.12
        }
    }
    fun mealSuitabilityScore(poi: PoiPoint): Double {
        val text = buildString {
            append(poi.name.lowercase(Locale.US))
            append(' ')
            append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
            append(' ')
            append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
        }
        return when (meal) {
            "Breakfast" -> when {
                listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery", "cafe").any { it in text } -> 1.0
                else -> 0.45
            }
            "Lunch" -> when {
                listOf("lunch", "meal", "thali", "biryani", "family", "meals").any { it in text } -> 1.0
                else -> 0.52
            }
            "Dinner" -> when {
                listOf("dinner", "grill", "multicuisine", "fine dine", "bistro", "bar").any { it in text } -> 1.0
                else -> 0.58
            }
            else -> 0.5
        }
    }
    fun metadataScore(poi: PoiPoint): Double {
        var score = 0.0
        if (poiPhone(poi) != null) score += 0.28
        if (!poi.tags["cuisine"].isNullOrBlank()) score += 0.22
        if (!poi.tags["menu_highlights"].isNullOrBlank()) score += 0.2
        if (!poi.tags["recommended_dishes"].isNullOrBlank()) score += 0.2
        if (!poi.tags["website"].isNullOrBlank() || !poi.tags["contact:website"].isNullOrBlank()) score += 0.1
        return score.coerceIn(0.0, 1.0)
    }
    fun sourceScore(poi: PoiPoint): Double {
        return when (poi.tags["source_quality"]) {
            "overpass-live" -> 1.0
            "curated-offline" -> 0.86
            "seeded" -> 0.64
            else -> 0.5
        }
    }
    val ordered = restaurants
        .sortedWith(
            compareBy<PoiPoint> { localDistanceBand(it) }
                .thenByDescending { poi ->
                    (distanceScore(poi) * 0.34) +
                        (mealSuitabilityScore(poi) * 0.28) +
                        (cuisineAffinity(poi) * 0.2) +
                        (metadataScore(poi) * 0.1) +
                        (sourceScore(poi) * 0.08)
                },
        )
        .distinctBy { it.id.ifBlank { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" } }
    val picks = mutableListOf<PoiPoint>()
    ordered.forEach { poi ->
        val stableId = poi.id.ifBlank { "${poi.name.lowercase(Locale.US)}|${poi.area.lowercase(Locale.US)}" }
        if (!usedIds.contains(stableId) || picks.size >= 2) {
            picks += poi
            usedIds += stableId
        }
        if (picks.size == 4) return picks
    }
    return picks.take(4)
}

private fun inferNearbyAreaLabel(
    lat: Double,
    lon: Double,
    offlinePoiIndex: OfflinePoiIndex,
    seededCatalog: List<PoiPoint>,
): String {
    val nearestOffline = offlinePoiIndex.queryNear(
        lat = lat,
        lon = lon,
        categories = emptySet(),
        radiusM = 5000,
        limit = 1,
    ).firstOrNull()
    nearestOffline?.takeIf { haversineKm(lat, lon, it.lat, it.lon) <= 5.0 }
        ?.area
        ?.takeIf { it.isNotBlank() && it != "-" }
        ?.let { return it }
    val nearestSeed = seededCatalog.minByOrNull { poi -> haversineKm(lat, lon, poi.lat, poi.lon) }
    if (nearestSeed != null && haversineKm(lat, lon, nearestSeed.lat, nearestSeed.lon) <= 5.0) {
        nearestSeed.area.takeIf { it.isNotBlank() && it != "-" }?.let { return it }
    }
    return "Near your location"
}

private fun reverseGeocodeArea(context: Context, lat: Double, lon: Double): String? {
    if (!Geocoder.isPresent()) return null
    return runCatching {
        val geocoder = Geocoder(context, Locale.getDefault())
        val result = geocoder.getFromLocation(lat, lon, 3)?.firstOrNull()
        result?.subLocality
            ?: result?.locality
            ?: result?.featureName
            ?: result?.thoroughfare
            ?: result?.subAdminArea
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

private fun nearestExperienceHub(lat: Double, lon: Double): String {
    val hubs = listOf(
        Triple("Bengaluru", 12.9716, 77.5946),
        Triple("Mysuru", 12.2958, 76.6394),
        Triple("Chennai", 13.0827, 80.2707),
        Triple("Hyderabad", 17.3850, 78.4867),
        Triple("Mumbai", 19.0760, 72.8777),
        Triple("Delhi", 28.6139, 77.2090),
        Triple("Jaipur", 26.9124, 75.7873),
        Triple("Goa", 15.2993, 74.1240),
        Triple("Leh", 34.1526, 77.5771),
    )
    return hubs.minByOrNull { (_, hubLat, hubLon) -> haversineKm(lat, lon, hubLat, hubLon) }?.first ?: "Current location"
}

private fun estimateDriveText(distanceKm: Double): String {
    val minutes = (distanceKm / 32.0 * 60.0).toInt().coerceAtLeast(20)
    val hours = minutes / 60
    val mins = minutes % 60
    return when {
        hours <= 0 -> "$mins min drive"
        mins == 0 -> "$hours hr drive"
        else -> "$hours hr $mins min drive"
    }
}

private fun formatOneDecimal(value: Double): String =
    String.format(Locale.US, "%.1f", value)

private fun inferCuisineFromName(name: String): String {
    val text = name.lowercase(Locale.US)
    return when {
        listOf("bhavan", "mtr", "idli", "dosa", "mylari").any { it in text } -> "south_indian"
        listOf("punjab", "thali", "north").any { it in text } -> "north_indian"
        listOf("yauatcha", "dimsum", "schezwan", "manchurian").any { it in text } -> "chinese"
        listOf("harima", "ramen", "sushi", "izakaya").any { it in text } -> "japanese"
        else -> "multicuisine"
    }
}

private fun cuisineDishHighlights(cuisine: String): List<String> {
    val text = cuisine.lowercase(Locale.US)
    return when {
        "south" in text || "karnataka" in text || "andhra" in text ->
            listOf("Dosa", "Idli", "Filter coffee")
        "north" in text || "punjabi" in text || "mughlai" in text ->
            listOf("Paneer tikka", "Butter naan", "Dal makhani")
        "chinese" in text ->
            listOf("Dimsum", "Noodles", "Fried rice")
        "japanese" in text ->
            listOf("Dimsum", "Ramen", "Sushi rolls")
        else -> listOf("Chef specials", "Seasonal mains", "Dessert platter")
    }
}

private fun cuisineMenuHighlights(cuisine: String): List<String> {
    val text = cuisine.lowercase(Locale.US)
    return when {
        "south" in text || "karnataka" in text || "andhra" in text ->
            listOf("Breakfast combo", "Meals", "Coffee")
        "north" in text || "punjabi" in text || "mughlai" in text ->
            listOf("Starters", "Curries", "Breads")
        "chinese" in text ->
            listOf("Small plates", "Noodles", "Rice bowl")
        "japanese" in text ->
            listOf("Small plates", "Noodles", "Rice bowl")
        else -> listOf("Soup", "Mains", "Dessert")
    }
}

private fun zomatoSearchUrl(poi: PoiPoint): String =
    "https://www.zomato.com/search?q=${Uri.encode("${poi.name} ${poi.area}")}"

private fun swiggySearchUrl(poi: PoiPoint): String =
    "https://www.swiggy.com/search?query=${Uri.encode("${poi.name} ${poi.area}")}"

private fun googleMapsSearchUrl(poi: PoiPoint): String =
    "https://www.google.com/maps/search/?api=1&query=${Uri.encode("${poi.name}, ${poi.lat}, ${poi.lon}")}"

private fun isDeviceLocationEnabled(context: Context): Boolean {
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
    return runCatching {
        locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)
}

private fun openLocationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun installedOfflineBundleKeys(context: Context): Set<String> {
    val root = OfflinePoiIndex.downloadableBundleDirectory(context)
    return root.listFiles()
        ?.filter { it.isDirectory && File(it, "index.json").exists() }
        ?.map { it.name }
        ?.toSet()
        .orEmpty()
}

private suspend fun installOfflineBundlePreset(
    context: Context,
    plannerRepository: PlannerRepository,
    preset: OfflineBundlePreset,
): String = withContext(Dispatchers.IO) {
    val manifestText = runCatching {
        context.assets.open("locality_packs/index.json").bufferedReader().use { it.readText() }
    }.getOrNull() ?: return@withContext "Offline bundle manifest is missing."
    val packs = JSONObject(manifestText).optJSONArray("packs") ?: JSONArray()
    val selected = buildList {
        for (i in 0 until packs.length()) {
            val row = packs.optJSONObject(i) ?: continue
            if (preset.packKeys.contains(row.optString("key"))) {
                add(row)
            }
        }
    }
    if (selected.isEmpty()) return@withContext "No pack files matched ${preset.label}."

    val bundleRoot = OfflinePoiIndex.downloadableBundleDirectory(context).apply { mkdirs() }
    val bundleDir = File(bundleRoot, preset.key).apply { mkdirs() }
    selected.forEach { row ->
        val assetName = row.optString("asset").trim()
        if (assetName.isBlank()) return@forEach
        val target = File(bundleDir, File(assetName).name)
        context.assets.open(assetName).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
    val bundleManifest = JSONObject().apply {
        put("version", 1)
        put("generated_at", Instant.now().toString())
        put("packs", JSONArray(selected))
    }
    File(bundleDir, "index.json").writeText(bundleManifest.toString(2) + "\n")
    plannerRepository.refreshOfflineBundles()
    "${preset.label} installed (${selected.size} packs)."
}

private suspend fun importOfflineBundleTree(
    context: Context,
    plannerRepository: PlannerRepository,
    treeUri: Uri,
): String = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
    val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: return@withContext "Bundle folder could not be opened."
    val bundleFiles = root.listFiles()
        .filter { it.isFile && it.name?.endsWith(".json", ignoreCase = true) == true }
    val manifestDoc = bundleFiles.firstOrNull { it.name.equals("index.json", ignoreCase = true) }
        ?: return@withContext "Pick a folder that contains index.json."
    val targetDirName = buildString {
        append(
            root.name
                ?.lowercase(Locale.US)
                ?.replace(Regex("[^a-z0-9_\\-]+"), "_")
                ?.trim('_')
                ?.takeIf { it.isNotBlank() }
                ?: "imported_bundle",
        )
        append('_')
        append(System.currentTimeMillis())
    }
    val targetDir = File(OfflinePoiIndex.downloadableBundleDirectory(context), targetDirName).apply { mkdirs() }
    bundleFiles.forEach { file ->
        val target = File(targetDir, file.name ?: return@forEach)
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
    if (!File(targetDir, "index.json").exists()) {
        manifestDoc.let { file ->
            context.contentResolver.openInputStream(file.uri)?.use { input ->
                File(targetDir, "index.json").outputStream().use { output -> input.copyTo(output) }
            }
        }
    }
    plannerRepository.refreshOfflineBundles()
    "Imported offline bundle from ${root.name ?: "selected folder"}."
}

private fun dayExperienceSeedCatalog(): List<PoiPoint> = listOf(
    PoiPoint(
        id = "seed_rest_blr_vb",
        name = "Vidyarthi Bhavan",
        lat = 12.9416,
        lon = 77.5737,
        category = "restaurant",
        area = "Basavanagudi",
        tags = mapOf(
            "cuisine" to "south_indian",
            "recommended_dishes" to "Masala dosa, Vada, Filter coffee",
            "menu_highlights" to "Breakfast combo, Dosa, Coffee",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_airlines",
        name = "Airlines Hotel",
        lat = 12.9718,
        lon = 77.6008,
        category = "restaurant",
        area = "Lavelle Road",
        tags = mapOf(
            "cuisine" to "south_indian",
            "recommended_dishes" to "Idli-vada, Benne dosa, Filter coffee",
            "menu_highlights" to "Breakfast combo, Tiffin, Coffee",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_punjab",
        name = "Punjab Grill Bengaluru",
        lat = 12.9719,
        lon = 77.6412,
        category = "restaurant",
        area = "Indiranagar",
        tags = mapOf(
            "cuisine" to "north_indian",
            "recommended_dishes" to "Paneer tikka, Dal makhani, Butter naan",
            "menu_highlights" to "Starters, Curries, Breads",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_rajdhani",
        name = "Rajdhani Thali",
        lat = 12.9716,
        lon = 77.5950,
        category = "restaurant",
        area = "UB City",
        tags = mapOf(
            "cuisine" to "north_indian",
            "recommended_dishes" to "Rajasthani thali, Dal baati, Chaas",
            "menu_highlights" to "Thali, Rotis, Desserts",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_harima",
        name = "Harima",
        lat = 12.9752,
        lon = 77.6031,
        category = "restaurant",
        area = "Residency Road",
        tags = mapOf(
            "cuisine" to "japanese",
            "recommended_dishes" to "Sushi, Tempura, Ramen",
            "menu_highlights" to "Sushi, Small plates, Noodles",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_yauatcha",
        name = "Yauatcha Bengaluru",
        lat = 12.9718,
        lon = 77.5946,
        category = "restaurant",
        area = "MG Road",
        tags = mapOf(
            "cuisine" to "chinese",
            "recommended_dishes" to "Dimsum, Bao, Noodles",
            "menu_highlights" to "Dimsum, Small plates, Rice bowl",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_pumphouse",
        name = "The Pump House",
        lat = 12.9077,
        lon = 77.5851,
        category = "restaurant",
        area = "JP Nagar",
        tags = mapOf(
            "cuisine" to "multicuisine",
            "recommended_dishes" to "Wood-fired pizza, Grill platter, Mocktails",
            "menu_highlights" to "Appetizers, Mains, Desserts",
        ),
    ),
    PoiPoint(
        id = "seed_rest_blr_olive",
        name = "Olive Beach",
        lat = 12.9709,
        lon = 77.6032,
        category = "restaurant",
        area = "Ashok Nagar",
        tags = mapOf(
            "cuisine" to "multicuisine",
            "recommended_dishes" to "Pasta, Seafood, Tiramisu",
            "menu_highlights" to "Soup, Mains, Dessert",
        ),
    ),
    PoiPoint(
        id = "seed_spot_blr_nandi",
        name = "Nandi Hills",
        lat = 13.3702,
        lon = 77.6835,
        category = "tourist",
        area = "Chikkaballapur",
        tags = mapOf("type" to "nature", "recommended_window" to "Reach by mid-morning for the viewpoint and cool weather."),
    ),
    PoiPoint(
        id = "seed_spot_blr_skandagiri",
        name = "Skandagiri",
        lat = 13.3810,
        lon = 77.7190,
        category = "tourist",
        area = "Chikkaballapur",
        tags = mapOf("type" to "explore", "recommended_window" to "Keep this for a light trail and scenic ridge views."),
    ),
    PoiPoint(
        id = "seed_spot_blr_savan",
        name = "Savandurga",
        lat = 12.9188,
        lon = 77.2947,
        category = "tourist",
        area = "Magadi Road",
        tags = mapOf("type" to "picnic", "recommended_window" to "Use the late morning for the hill base and open views."),
    ),
    PoiPoint(
        id = "seed_spot_blr_shivagange",
        name = "Shivagange",
        lat = 13.1077,
        lon = 77.2383,
        category = "tourist",
        area = "Tumakuru Road",
        tags = mapOf("type" to "temple", "recommended_window" to "Early visit works best for darshan and the climb sections."),
    ),
    PoiPoint(
        id = "seed_spot_blr_devanahalli",
        name = "Devanahalli Fort",
        lat = 13.2430,
        lon = 77.7118,
        category = "tourist",
        area = "Devanahalli",
        tags = mapOf("type" to "heritage", "recommended_window" to "Spend the morning here before the traffic builds up."),
    ),
    PoiPoint(
        id = "seed_spot_blr_bhoga",
        name = "Bhoga Nandeeshwara Temple",
        lat = 13.3958,
        lon = 77.7075,
        category = "tourist",
        area = "Nandi",
        tags = mapOf("type" to "pilgrimage", "recommended_window" to "Pair this with Nandi-side breakfast and a calm temple visit."),
    ),
    PoiPoint(
        id = "seed_spot_mys_brindavan",
        name = "Brindavan Gardens",
        lat = 12.4244,
        lon = 76.5724,
        category = "tourist",
        area = "Mysuru",
        tags = mapOf("type" to "picnic", "recommended_window" to "Good for a relaxed afternoon and early evening."),
    ),
    PoiPoint(
        id = "seed_spot_mys_ranganathittu",
        name = "Ranganathittu Bird Sanctuary",
        lat = 12.4218,
        lon = 76.6553,
        category = "tourist",
        area = "Srirangapatna",
        tags = mapOf("type" to "nature", "recommended_window" to "Mid-morning works well for the sanctuary and boat rides."),
    ),
    PoiPoint(
        id = "seed_spot_mys_somanathapura",
        name = "Somanathapura Temple",
        lat = 12.2761,
        lon = 76.8814,
        category = "tourist",
        area = "Mysuru",
        tags = mapOf("type" to "heritage", "recommended_window" to "Best used as a heritage-focused half-day stop."),
    ),
)

private fun cityVideoIds(city: String): List<String> {
    val normalized = city.trim().lowercase(Locale.US)
    return when {
        "bengaluru" in normalized || "bangalore" in normalized -> listOf("QTIxARZFnEY", "zn7ALOMZNv0", "srTXDlFCrh4")
        "mysuru" in normalized || "mysore" in normalized -> listOf("zn7ALOMZNv0", "srTXDlFCrh4", "QTIxARZFnEY")
        "goa" in normalized -> listOf("srTXDlFCrh4", "zn7ALOMZNv0", "QTIxARZFnEY")
        "delhi" in normalized || "jaipur" in normalized || "mumbai" in normalized ->
            listOf("QTIxARZFnEY", "srTXDlFCrh4", "zn7ALOMZNv0")
        else -> listOf("QTIxARZFnEY", "zn7ALOMZNv0", "srTXDlFCrh4")
    }
}

private fun cityImageUrl(city: String): String {
    val c = city.lowercase()
    return when {
        "bengaluru" in c || "bangalore" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/1/1d/Vidhana_Soudha%2C_Bangalore.jpg/1280px-Vidhana_Soudha%2C_Bangalore.jpg"
        "mysuru" in c || "mysore" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/Mysore_Palace_Morning.jpg/1280px-Mysore_Palace_Morning.jpg"
        "mumbai" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4f/Gateway_of_India_Mumbai.jpg/1280px-Gateway_of_India_Mumbai.jpg"
        "goa" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/d/d5/Palolem_Beach%2C_Goa.jpg/1280px-Palolem_Beach%2C_Goa.jpg"
        "delhi" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/India_Gate_in_New_Delhi_03-2016.jpg/1280px-India_Gate_in_New_Delhi_03-2016.jpg"
        "jaipur" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Hawa_Mahal_2011.jpg/1280px-Hawa_Mahal_2011.jpg"
        "kochi" in c || "cochin" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/5/5f/Chinese_fishing_nets_at_sunset%2C_Fort_Kochi%2C_Kerala%2C_India.jpg/1280px-Chinese_fishing_nets_at_sunset%2C_Fort_Kochi%2C_Kerala%2C_India.jpg"
        "manali" in c ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a4/Manali_valley.jpg/1280px-Manali_valley.jpg"
        else ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/d/da/Taj-Mahal.jpg/1280px-Taj-Mahal.jpg"
    }
}

private fun activityImageUrl(activity: String, city: String): String {
    val normalized = activity.lowercase(Locale.US)
    return when {
        "chamundi" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/0/05/Chamundeshwari_Temple.jpg/1280px-Chamundeshwari_Temple.jpg"
        "mysore palace" in normalized || "mysuru palace" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/Mysore_Palace_Morning.jpg/1280px-Mysore_Palace_Morning.jpg"
        "palace" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/Mysore_Palace_Morning.jpg/1280px-Mysore_Palace_Morning.jpg"
        "beach" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/d/d5/Palolem_Beach%2C_Goa.jpg/1280px-Palolem_Beach%2C_Goa.jpg"
        "temple" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/0/05/Chamundeshwari_Temple.jpg/1280px-Chamundeshwari_Temple.jpg"
        "hill" in normalized || "mountain" in normalized ->
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a4/Manali_valley.jpg/1280px-Manali_valley.jpg"
        else -> cityImageUrl(city)
    }
}

private fun shareViaWhatsApp(context: Context, uri: Uri): Boolean {
    val packageManager = context.packageManager
    val packageName = when {
        packageManager.getLaunchIntentForPackage("com.whatsapp") != null -> "com.whatsapp"
        packageManager.getLaunchIntentForPackage("com.whatsapp.w4b") != null -> "com.whatsapp.w4b"
        else -> null
    }

    val baseIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "TaraRumPum itinerary")
        putExtra(Intent.EXTRA_TEXT, "Trip itinerary PDF from TaraRumPum.")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    return if (packageName != null) {
        val intent = baseIntent.apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
        true
    } else {
        val chooser = Intent.createChooser(baseIntent, "Share itinerary PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        false
    }
}

private fun openExternalUrl(context: Context, url: String) {
    val safeUrl = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        else -> "https://$url"
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openZomato(context: Context, url: String) {
    openAppFirstUrl(
        context = context,
        url = url,
        packageName = "com.application.zomato",
    )
}

private fun openSwiggy(context: Context, url: String) {
    openAppFirstUrl(
        context = context,
        url = url,
        packageName = "in.swiggy.android",
    )
}

private fun openAppFirstUrl(context: Context, url: String, packageName: String) {
    val safeUrl = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        else -> "https://$url"
    }
    val packageManager = context.packageManager
    val appLinkedIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
        `package` = packageName
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val resolvedIntent = when {
        appLinkedIntent.resolveActivity(packageManager) != null -> appLinkedIntent
        else -> packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    if (resolvedIntent != null) {
        runCatching {
            context.startActivity(resolvedIntent)
        }.onSuccess {
            return
        }
    }
    val storeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(storeIntent)
    }
}

private fun appShareProxyUrl(): String = "https://tararumpum.app/share"

private fun openDialer(context: Context, rawPhone: String) {
    val cleaned = rawPhone.filter { it.isDigit() || it == '+' }
    if (cleaned.isBlank()) return
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openUpiPaymentIntent(
    context: Context,
    upiId: String,
    payeeName: String,
    amountInr: Double,
    note: String,
): Boolean {
    val uri = Uri.Builder()
        .scheme("upi")
        .authority("pay")
        .appendQueryParameter("pa", upiId)
        .appendQueryParameter("pn", payeeName)
        .appendQueryParameter("tn", note)
        .appendQueryParameter("am", String.format(Locale.US, "%.2f", amountInr.coerceAtLeast(1.0)))
        .appendQueryParameter("cu", "INR")
        .build()
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrElse { false }
}

private fun youtubeWatchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

private fun epochToDateTime(epochMillis: Long): String =
    runCatching {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
    }.getOrDefault("-")

@Composable
private fun CopyrightNotice() {
    Text(
        text = stringResource(id = R.string.copyright_notice),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        textAlign = TextAlign.Center,
    )
}
