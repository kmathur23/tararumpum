package com.tararumpum.mobile.ui

import android.Manifest
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.location.Geocoder
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.tararumpum.mobile.R
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import com.tararumpum.mobile.repo.AppContainer
import com.tararumpum.mobile.repo.AuthUser
import com.tararumpum.mobile.repo.SearchHistoryItem
import com.tararumpum.mobile.util.ItineraryPdfExporter
import coil.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

private enum class PlannerTab(val label: String) {
    Home("Home"),
    Itinerary("Itinerary"),
    Map("Map"),
    Profile("Profile"),
}

private enum class TransportMode {
    Car,
    Train,
    Flight,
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
    val afterDriveHours: Double = 0.0,
)

private val AppSpacing = 8.dp
private val IndiaCitySuggestions = listOf(
    "Agra",
    "Ahmedabad",
    "Amritsar",
    "Bengaluru",
    "Bhopal",
    "Chandigarh",
    "Chennai",
    "Coimbatore",
    "Dehradun",
    "Delhi",
    "Goa",
    "Guwahati",
    "Hyderabad",
    "Indore",
    "Jaipur",
    "Jodhpur",
    "Kochi",
    "Kolkata",
    "Lucknow",
    "Madurai",
    "Manali",
    "Mangalore",
    "Mumbai",
    "Munnar",
    "Mysuru",
    "Nagpur",
    "Nashik",
    "Ooty",
    "Pune",
    "Rishikesh",
    "Shimla",
    "Srinagar",
    "Surat",
    "Udaipur",
    "Varanasi",
    "Vijayawada",
    "Visakhapatnam",
)

private val InterestSuggestions = listOf(
    "Food",
    "Heritage",
    "Nature",
    "Temples",
    "Adventure",
    "Family",
    "Photography",
    "Shopping",
    "Nightlife",
    "Wellness",
    "Wildlife",
)

@Composable
fun TaraRumPumNativeApp(container: AppContainer) {
    val userId = container.authRepository.loggedInUserId().collectAsState(initial = null).value
    if (userId == null) {
        AuthShell(container)
    } else {
        PlannerShell(container = container, userId = userId)
    }
}

@Composable
private fun AuthShell(container: AppContainer) {
    var showRegister by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
                BrandTitle("TaraRumPum Travel Planner")
                Text(
                    if (showRegister) "Create your account" else "Welcome back",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                if (showRegister) {
                    var fullName by rememberSaveable { mutableStateOf("") }
                    var email by rememberSaveable { mutableStateOf("") }
                    var password by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(fullName, { fullName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Full name") })
                    OutlinedTextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") })
                    OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") })
                    Button(
                        onClick = {
                            loading = true
                            message = ""
                            scope.launch {
                                val result = container.authRepository.register(fullName, email, password)
                                message = result.message
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loading,
                    ) { Text("Create account") }
                    TextButton(onClick = { showRegister = false }) { Text("Already registered? Login") }
                } else {
                    var email by rememberSaveable { mutableStateOf("") }
                    var password by rememberSaveable { mutableStateOf("") }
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
                    ) { Text("Login") }
                    TextButton(onClick = { showRegister = true }) { Text("New user? Register") }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannerShell(container: AppContainer, userId: Long) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val locationClient = remember(context) { LocationServices.getFusedLocationProviderClient(context) }

    val history = container.historyRepository.recentSearches(userId, limit = 3).collectAsState(initial = emptyList()).value
    val user = produceState<AuthUser?>(initialValue = null, userId) {
        value = container.authRepository.getUserById(userId)
    }.value

    var source by rememberSaveable { mutableStateOf("Bengaluru") }
    var destination by rememberSaveable { mutableStateOf("Mysuru") }
    var startDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var days by rememberSaveable { mutableIntStateOf(5) }
    var travelers by rememberSaveable { mutableIntStateOf(2) }
    var pace by rememberSaveable { mutableStateOf("Balanced") }
    val selectedInterests = remember { mutableStateListOf("Food", "Heritage") }
    var customInterests by rememberSaveable { mutableStateOf("") }
    var optimizeWaypoints by rememberSaveable { mutableStateOf(true) }
    var avoidNight by rememberSaveable { mutableStateOf(true) }
    val viaStops = remember { mutableStateListOf<ViaStop>() }
    var nextViaCity by rememberSaveable { mutableStateOf("") }
    var nextViaDays by rememberSaveable { mutableIntStateOf(1) }

    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loadingStage by remember { mutableStateOf("") }
    var loadingProgress by remember { mutableFloatStateOf(0f) }
    var plan by remember { mutableStateOf<ItineraryPlan?>(null) }
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val activeTab = PlannerTab.entries[tabIndex]

    fun resolveCurrentCity() {
        locationClient.lastLocation
            .addOnSuccessListener { location ->
                if (location == null) {
                    message = "Current location unavailable. Enable GPS and retry."
                    return@addOnSuccessListener
                }
                scope.launch {
                    val city = withContext(Dispatchers.IO) {
                        reverseGeocodeCity(context, location.latitude, location.longitude)
                    }
                    if (city.isNullOrBlank()) {
                        message = "Could not detect city from current location."
                    } else {
                        source = city
                        message = "Source set to current location: $city"
                    }
                }
            }
            .addOnFailureListener {
                message = "Location fetch failed. Please check location settings."
            }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            resolveCurrentCity()
        } else {
            message = "Location permission denied. Enable while-in-use permission to use current location."
        }
    }

    val onLoadFromHistory: (SearchHistoryItem) -> Unit = { row ->
        source = row.source
        destination = row.destination
        startDate = row.startDateIso
        days = row.days
        viaStops.clear()
        viaStops.addAll(row.viaStops)
        message = "Loaded previous trip draft."
    }

    val onGenerate: () -> Unit = onGenerate@{
        val parsedDate = try {
            LocalDate.parse(startDate)
        } catch (_: DateTimeParseException) {
            null
        }
        if (parsedDate == null) {
            message = "Invalid date format. Use YYYY-MM-DD."
            return@onGenerate
        }

        loading = true
        message = "Planning..."
        loadingProgress = 0.08f
        loadingStage = "Starting route scan"
        scope.launch {
            try {
                val req = TripRequest(
                    source = source.trim(),
                    destination = destination.trim(),
                    viaStops = viaStops.toList(),
                    startDate = parsedDate,
                    days = days,
                    pace = pace,
                    interests = (
                        selectedInterests +
                            customInterests.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        ).distinct().ifEmpty { listOf("Food", "Heritage") },
                    optimizeWaypoints = optimizeWaypoints,
                    avoidNightDriving = avoidNight,
                )
                val endpoints = container.session.endpointSettings.first()
                val generated = withContext(Dispatchers.IO) {
                    container.plannerRepository.generatePlan(req, endpoints)
                }
                plan = generated
                container.historyRepository.saveSearch(userId, req)
                loadingProgress = 1f
                loadingStage = "Done"
                message = "Trip ready. Best time: ${bestTimeForCity(generated.destination.name)}."
                tabIndex = PlannerTab.Itinerary.ordinal
            } catch (t: Throwable) {
                message = "Failed to generate itinerary: ${t.message ?: "unknown error"}"
            } finally {
                delay(220)
                loading = false
                loadingProgress = 0f
                loadingStage = ""
            }
        }
    }

    LaunchedEffect(loading) {
        if (!loading) {
            return@LaunchedEffect
        }
        val steps = listOf(
            "Finding best route",
            "Checking stays and food",
            "Adding safety stops",
            "Building day plan",
        )
        var idx = 0
        while (loading) {
            loadingStage = steps[idx % steps.size]
            val target = (0.2f + (idx % steps.size) * 0.18f).coerceAtMost(0.92f)
            if (loadingProgress < target) {
                loadingProgress = target
            }
            idx += 1
            delay(900)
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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 860.dp

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { BrandTitle(activeTab.label) },
                )
            },
            bottomBar = {
                if (!useRail) {
                    PlannerBottomBar(selected = tabIndex, onSelected = { tabIndex = it })
                }
            },
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (useRail) {
                    PlannerRail(selected = tabIndex, onSelected = { tabIndex = it })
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
                                startDate = startDate,
                                days = days,
                                travelers = travelers,
                                pace = pace,
                                selectedInterests = selectedInterests,
                                customInterests = customInterests,
                                optimizeWaypoints = optimizeWaypoints,
                                avoidNight = avoidNight,
                                viaStops = viaStops,
                                nextViaCity = nextViaCity,
                                nextViaDays = nextViaDays,
                                loading = loading,
                                message = message,
                                history = history,
                                bestTimeSuggestion = plan?.destination?.name?.let { bestTimeForCity(it) },
                                onUseCurrentLocation = {
                                    val hasPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPermission) {
                                        resolveCurrentCity()
                                    } else {
                                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                    }
                                },
                                onSource = { source = it },
                                onDestination = { destination = it },
                                onStartDate = { startDate = it },
                                onDaysDelta = { delta -> days = (days + delta).coerceIn(1, 14) },
                                onTravelersDelta = { delta -> travelers = (travelers + delta).coerceIn(1, 12) },
                                onPace = { pace = it },
                                onToggleInterest = { interest ->
                                    if (selectedInterests.contains(interest)) {
                                        selectedInterests.remove(interest)
                                    } else if (selectedInterests.size < 6) {
                                        selectedInterests.add(interest)
                                    }
                                },
                                onCustomInterests = { customInterests = it },
                                onToggleOptimize = { optimizeWaypoints = !optimizeWaypoints },
                                onToggleAvoidNight = { avoidNight = !avoidNight },
                                onNextViaCity = { nextViaCity = it },
                                onNextViaDaysDelta = { delta -> nextViaDays = (nextViaDays + delta).coerceIn(1, 14) },
                                onAddVia = {
                                    if (nextViaCity.isNotBlank() && viaStops.size < 4) {
                                        viaStops.add(ViaStop(nextViaCity.trim(), nextViaDays))
                                        nextViaCity = ""
                                        nextViaDays = 1
                                    }
                                },
                                onRemoveVia = { idx -> viaStops.removeAt(idx) },
                                onLoadHistory = onLoadFromHistory,
                                onGenerate = onGenerate,
                                loadingStage = loadingStage,
                                loadingProgress = loadingProgress,
                            )

                            PlannerTab.Itinerary -> ItineraryScreen(
                                plan = plan,
                                loading = loading,
                                onDownloadPdf = onDownloadPdf,
                                onShareWhatsapp = onShareWhatsapp,
                            )

                            PlannerTab.Map -> MapScreen(plan = plan)

                            PlannerTab.Profile -> ProfileScreen(
                                user = user,
                                history = history,
                                onLoadHistory = onLoadFromHistory,
                                onLogout = {
                                    scope.launch { container.authRepository.logout() }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannerBottomBar(selected: Int, onSelected: (Int) -> Unit) {
    NavigationBar {
        PlannerTab.entries.forEachIndexed { index, tab ->
            NavigationBarItem(
                selected = index == selected,
                onClick = { onSelected(index) },
                icon = { PlannerTabIcon(tab = tab, selected = index == selected) },
                label = { Text(tab.label) },
            )
        }
    }
}

@Composable
private fun PlannerRail(selected: Int, onSelected: (Int) -> Unit) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
    ) {
        Spacer(Modifier.height(8.dp))
        PlannerTab.entries.forEachIndexed { index, tab ->
            NavigationRailItem(
                selected = index == selected,
                onClick = { onSelected(index) },
                icon = { PlannerTabIcon(tab = tab, selected = index == selected) },
                label = { Text(tab.label) },
            )
        }
    }
}

@Composable
private fun PlannerTabIcon(tab: PlannerTab, selected: Boolean) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val icon = when (tab) {
        PlannerTab.Home -> Icons.Filled.Home
        PlannerTab.Itinerary -> Icons.Filled.TravelExplore
        PlannerTab.Map -> Icons.Filled.Map
        PlannerTab.Profile -> Icons.Filled.Person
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
    startDate: String,
    days: Int,
    travelers: Int,
    pace: String,
    selectedInterests: List<String>,
    customInterests: String,
    optimizeWaypoints: Boolean,
    avoidNight: Boolean,
    viaStops: List<ViaStop>,
    nextViaCity: String,
    nextViaDays: Int,
    loading: Boolean,
    message: String,
    history: List<SearchHistoryItem>,
    bestTimeSuggestion: String?,
    onUseCurrentLocation: () -> Unit,
    onSource: (String) -> Unit,
    onDestination: (String) -> Unit,
    onStartDate: (String) -> Unit,
    onDaysDelta: (Int) -> Unit,
    onTravelersDelta: (Int) -> Unit,
    onPace: (String) -> Unit,
    onToggleInterest: (String) -> Unit,
    onCustomInterests: (String) -> Unit,
    onToggleOptimize: () -> Unit,
    onToggleAvoidNight: () -> Unit,
    onNextViaCity: (String) -> Unit,
    onNextViaDaysDelta: (Int) -> Unit,
    onAddVia: () -> Unit,
    onRemoveVia: (Int) -> Unit,
    onLoadHistory: (SearchHistoryItem) -> Unit,
    onGenerate: () -> Unit,
    loadingStage: String,
    loadingProgress: Float,
) {
    var showStopsEditor by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeroCard()
        }

        item {
            SuggestedRoutes(
                onPick = { from, to ->
                    onSource(from)
                    onDestination(to)
                },
            )
        }

        if (!bestTimeSuggestion.isNullOrBlank()) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Text(
                        text = "Best season suggestion: $bestTimeSuggestion",
                        modifier = Modifier.padding(12.dp),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing),
                ) {
                    Text("Search", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    CityAutoCompleteField(
                        value = source,
                        onValueChange = onSource,
                        label = "From",
                    )
                    TextButton(onClick = onUseCurrentLocation) {
                        Text("Use my current location")
                    }
                    CityAutoCompleteField(
                        value = destination,
                        onValueChange = onDestination,
                        label = "To",
                        blocked = setOf(source.trim()),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing), modifier = Modifier.fillMaxWidth()) {
                        TravelDateField(
                            value = startDate,
                            onValueChange = onStartDate,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing), modifier = Modifier.fillMaxWidth()) {
                        CounterStepper(
                            label = "Days",
                            value = days,
                            modifier = Modifier.weight(1f),
                            onMinus = { onDaysDelta(-1) },
                            onPlus = { onDaysDelta(1) },
                        )
                        CounterStepper(
                            label = "People",
                            value = travelers,
                            modifier = Modifier.weight(1f),
                            onMinus = { onTravelersDelta(-1) },
                            onPlus = { onTravelersDelta(1) },
                        )
                    }

                    PaceDropdown(pace = pace, onPace = onPace)
                    Text("Interests", fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(InterestSuggestions) { interest ->
                            ToggleChip(
                                label = interest,
                                active = selectedInterests.contains(interest),
                                onToggle = { onToggleInterest(interest) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customInterests,
                        onValueChange = onCustomInterests,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("More interests (comma separated)") },
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing)) {
                        ToggleChip("Smart route", optimizeWaypoints, onToggleOptimize)
                        ToggleChip("No night drive", avoidNight, onToggleAvoidNight)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Intermediate stops", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showStopsEditor = !showStopsEditor }) {
                            Text(if (showStopsEditor) "Hide" else "Edit")
                        }
                    }

                    if (viaStops.isEmpty()) {
                        Text("No stops yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        viaStops.forEachIndexed { index, stop ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${index + 1}. ${stop.city} • ${stop.days}d")
                                TextButton(onClick = { onRemoveVia(index) }) { Text("Remove") }
                            }
                        }
                    }

                    AnimatedVisibility(showStopsEditor) {
                        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing)) {
                            CityAutoCompleteField(
                                value = nextViaCity,
                                onValueChange = onNextViaCity,
                                label = "Intermediate city",
                                blocked = (viaStops.map { it.city } + source + destination).toSet(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing), modifier = Modifier.fillMaxWidth()) {
                                CounterStepper(
                                    label = "Stay days",
                                    value = nextViaDays,
                                    modifier = Modifier.weight(1f),
                                    onMinus = { onNextViaDaysDelta(-1) },
                                    onPlus = { onNextViaDaysDelta(1) },
                                )
                                Button(
                                    onClick = onAddVia,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                ) { Text("Add") }
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onGenerate,
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading,
            ) {
                Text(if (loading) "Planning..." else "Plan with AI")
            }
            if (loading) {
                Spacer(Modifier.height(10.dp))
                Text(loadingStage.ifBlank { "Planning your trip..." }, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(
                    progress = { loadingProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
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
                    if (history.isEmpty()) {
                        Text("No previous searches yet.")
                    } else {
                        history.forEach { row ->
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
                                    Text("Start: ${row.startDateIso} • ${row.days} day(s)")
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

@Composable
private fun ItineraryScreen(
    plan: ItineraryPlan?,
    loading: Boolean,
    onDownloadPdf: () -> Unit,
    onShareWhatsapp: () -> Unit,
) {
    if (loading && plan == null) {
        LoadingSkeleton()
        return
    }
    if (plan == null) {
        EmptyState(
            title = "No itinerary yet",
            subtitle = "Generate a trip from Home to see day plans, services and inspiration.",
        )
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("Travel Plan", "Excursion", "Stops", "Inspire", "Booking")

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onDownloadPdf, modifier = Modifier.weight(1f)) { Text("Download PDF") }
            OutlinedButton(onClick = onShareWhatsapp, modifier = Modifier.weight(1f)) { Text("Send on WhatsApp") }
        }
        TabRow(selectedTabIndex = tab) {
            labels.forEachIndexed { idx, label ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label) })
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (tab) {
                0 -> ScrollableSection { OverviewSection(plan) }
                1 -> DayPlansSection(plan)
                2 -> ScrollableSection { ServicesSection(plan) }
                3 -> ScrollableSection { InspirationSection(plan) }
                else -> ScrollableSection { BookingSection() }
            }
        }
        CopyrightNotice()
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
    var showStops by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { openGoogleMapsNavigation(context, plan, preferCurrentLocation = true) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Start navigation")
                }
                OutlinedButton(onClick = { showStops = true }, modifier = Modifier.weight(1f)) {
                    Text("Show stops")
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${plan.source.name} -> ${plan.destination.name}", fontWeight = FontWeight.SemiBold)
                    Text("${plan.summary.distanceKm} km • ${plan.summary.roadTimeHr} hr")
                    Text("Tap markers for source, destination and stop details.")
                }
            }
        }
        item { NativeMapSection(plan) }
        item { CopyrightNotice() }
    }

    if (showStops) {
        ModalBottomSheet(onDismissRequest = { showStops = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Stops", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                CompactPoiList("Food", plan.restaurants)
                CompactPoiList("Hospitals", plan.hospitals)
                CompactPoiList("Repair", plan.repairShops)
                CompactPoiList("Fuel", plan.fuelStations)
                CompactPoiList("Hotels", plan.hotels)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ProfileScreen(
    user: AuthUser?,
    history: List<SearchHistoryItem>,
    onLoadHistory: (SearchHistoryItem) -> Unit,
    onLogout: () -> Unit,
) {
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
                    Text(user?.fullName ?: "Traveler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(user?.email ?: "")
                    Text("Tap a trip to reload.")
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
                    Text("Recent searches", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (history.isEmpty()) {
                        Text("No search history available.")
                    } else {
                        history.forEach { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f))
                                    .clickable { onLoadHistory(row) }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${row.source} -> ${row.destination}", fontWeight = FontWeight.SemiBold)
                                    Text("${row.startDateIso} • ${row.days} day(s)")
                                }
                                Text("Load", color = MaterialTheme.colorScheme.primary)
                            }
                        }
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
private fun BookingSection() {
    val context = LocalContext.current
    val partners = listOf(
        "IRCTC Trains" to "https://www.irctc.co.in/",
        "MakeMyTrip" to "https://www.makemytrip.com/",
        "Goibibo" to "https://www.goibibo.com/",
        "Booking.com Hotels" to "https://www.booking.com/",
        "Yatra" to "https://www.yatra.com/",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Travel partners", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        partners.forEach { (label, url) ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    },
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, fontWeight = FontWeight.SemiBold)
                    Text("Open", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun HeroCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary,
                        ),
                    ),
                )
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("India Intercity Planner", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Route, stays, safety and map in one compact plan.",
                    color = Color.White.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
private fun SuggestedRoutes(onPick: (String, String) -> Unit) {
    val routes = listOf(
        "Bengaluru" to "Mysuru",
        "Mumbai" to "Goa",
        "Delhi" to "Jaipur",
        "Kochi" to "Munnar",
        "Chandigarh" to "Manali",
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Popular routes", fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(routes) { (from, to) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .clickable { onPick(from, to) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text("$from → $to")
                    }
                }
            }
        }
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
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    val blockedNorm = blocked.map { it.trim().lowercase() }.toSet()
    val query = value.trim().lowercase()
    val suggestions = IndiaCitySuggestions
        .filter { city ->
            val cityLower = city.lowercase()
            cityLower !in blockedNorm && (
                query.isBlank() || cityLower.startsWith(query) || cityLower.contains(query)
                )
        }
        .take(8)
    val showMenu = expanded && suggestions.isNotEmpty()
    ExposedDropdownMenuBox(
        expanded = showMenu,
        onExpandedChange = { expanded = !showMenu && suggestions.isNotEmpty() },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                expanded = true
            },
            modifier = modifier
                .fillMaxWidth()
                .menuAnchor(),
            label = { Text(label) },
            singleLine = true,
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var openPicker by remember { mutableStateOf(false) }
    val parsed = remember(value) { runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now()) }

    if (openPicker) {
        DisposableEffect(parsed) {
            val dialog = DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    onValueChange(LocalDate.of(year, month + 1, dayOfMonth).toString())
                },
                parsed.year,
                parsed.monthValue - 1,
                parsed.dayOfMonth,
            )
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
            .fillMaxWidth()
            .clickable { openPicker = true },
        label = { Text("Start date") },
        readOnly = true,
        singleLine = true,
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
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onMinus) {
                Icon(Icons.Filled.Remove, contentDescription = "Decrease $label")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.bodySmall)
                Text(value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onPlus) {
                Icon(Icons.Filled.Add, contentDescription = "Increase $label")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaceDropdown(pace: String, onPace: (String) -> Unit) {
    val options = listOf("Relaxed", "Balanced", "Cover all tourist spots")
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = pace,
            onValueChange = {},
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
            readOnly = true,
            label = { Text("Trip style") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onPace(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ToggleChip(label: String, active: Boolean, onToggle: () -> Unit) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun OverviewSection(plan: ItineraryPlan) {
    val hasFlightSegment = plan.travelSegments.any { segment ->
        segment.options.any { option -> option.mode.contains("flight", ignoreCase = true) }
    }
    var timelineTab by rememberSaveable(plan.summary.routeOverview) { mutableIntStateOf(0) }
    val labels = buildList {
        add("Days")
        add("Car")
        add("Train")
        if (hasFlightSegment) add("Flight")
    }
    if (timelineTab >= labels.size) {
        timelineTab = 0
    }
    val bestMode = modeFromLabel(plan.summary.bestTransportMode)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(plan.summary.routeOverview, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text("${plan.summary.distanceKm} km • ${plan.summary.roadTimeHr} hr drive")
                Text("${plan.summary.selectedTripDays}d selected • ${plan.summary.recommendedTripDays}d suggested")
                Text("Start ${plan.summary.recommendedStartTime} • Stop by ${plan.summary.avoidNightDrivingAfter}")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportModeIcon(bestMode, tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                    Text("Mode: ${plan.summary.bestTransportMode}")
                }
                Text(plan.summary.dayFitMessage)
            }
        }
        RouteConnectivity(plan)

        TabRow(selectedTabIndex = timelineTab) {
            labels.forEachIndexed { idx, label ->
                Tab(selected = timelineTab == idx, onClick = { timelineTab = idx }, text = { Text(label) })
            }
        }

        when (labels[timelineTab]) {
            "Days" -> {
                AlternatingTimeline(
                    heading = "Recommended day timeline",
                    nodes = buildDayTimelineNodes(plan),
                    lineColor = MaterialTheme.colorScheme.primary,
                )
            }

            "Car" -> {
                AlternatingTimeline(
                    heading = "Car timeline",
                    nodes = buildCarTimelineNodes(plan),
                    lineColor = Color(0xFFFF9933),
                    breakMarkers = buildDriveBreakMarkers(
                        durationHr = plan.summary.roadTimeHr,
                        recommendedStartTime = plan.summary.recommendedStartTime,
                    ),
                    safetyNotes = buildCarSafetyNotes(plan),
                )
            }

            "Train" -> {
                AlternatingTimeline(
                    heading = "Train timeline",
                    nodes = buildTrainTimelineNodes(plan),
                    lineColor = Color(0xFF138808),
                )
            }

            else -> {
                AlternatingTimeline(
                    heading = "Flight timeline",
                    nodes = buildFlightTimelineNodes(plan),
                    lineColor = Color(0xFF1F3B73),
                )
            }
        }

        ServiceSummaryRow(
            title = "Hospitals",
            items = curatedPois(plan.hospitals).take(3).map { "${it.name} (${poiPhone(it) ?: "Contact at desk"})" },
        )
        ServiceSummaryRow(
            title = "Repair & Fuel",
            items = (curatedPois(plan.repairShops).take(2) + curatedPois(plan.fuelStations).take(2))
                .map { "${it.name} (${it.area})" },
        )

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
    }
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
private fun ServiceSummaryRow(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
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

    val scrollState = rememberScrollState()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(heading, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val nodeWidth = if (maxWidth < 420.dp) 142.dp else 156.dp
            val requiredWidth = (nodes.size * (nodeWidth.value + 10f)).dp
            val contentWidth = maxWidth.coerceAtLeast(requiredWidth)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
            ) {
                Box(
                    modifier = Modifier
                        .width(contentWidth)
                        .height(252.dp)
                        .padding(horizontal = 8.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = size.height * 0.5f
                        drawLine(
                            color = lineColor.copy(alpha = 0.35f),
                            start = androidx.compose.ui.geometry.Offset(24f, y),
                            end = androidx.compose.ui.geometry.Offset(size.width - 24f, y),
                            strokeWidth = 8f,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        nodes.forEachIndexed { index, node ->
                            TimelineNodeItem(
                                node = node,
                                isTop = index % 2 == 0,
                                lineColor = lineColor,
                                nodeWidth = nodeWidth,
                            )
                        }
                    }
                }
            }
        }

        if (breakMarkers.isNotEmpty()) {
            val breaksScroll = rememberScrollState()
            Row(
                modifier = Modifier.horizontalScroll(breaksScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                breakMarkers.take(6).forEach { marker ->
                    val bg = if (marker.isMeal) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    Card(
                        shape = RoundedCornerShape(999.dp),
                        colors = CardDefaults.cardColors(containerColor = bg),
                    ) {
                        Text(
                            text = if (marker.isMeal) "Meal ${marker.timeLabel} (${marker.minutes}m)" else "Break ${marker.timeLabel} (${marker.minutes}m)",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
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
            .widthIn(min = 126.dp, max = 162.dp)
            .defaultMinSize(minHeight = 78.dp),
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
                maxLines = 2,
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

private fun buildDayTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val mode = modeFromLabel(plan.summary.bestTransportMode)
    val nodes = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = plan.source.name,
            detail = "Trip begins ${plan.summary.recommendedStartTime}.",
            mode = mode,
        ),
    )
    plan.recommendedDayPlan.forEach { day ->
        nodes += TimelineNode(
            title = "Day ${day.day}",
            subtitle = day.baseCity,
            detail = "M: ${compactTimelineItems(day.morning)} | A: ${compactTimelineItems(day.afternoon)}",
            mode = mode,
        )
    }
    nodes += TimelineNode(
        title = "Finish",
        subtitle = plan.destination.name,
        detail = "Journey complete with planned arrivals.",
        mode = mode,
    )
    return nodes
}

private fun buildCarTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val out = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = plan.source.name,
            detail = "Start ${plan.summary.recommendedStartTime}. ${plan.summary.dayFitMessage}",
            mode = TransportMode.Car,
        )
    )
    val enrouteFood = curatedPois(plan.restaurants).take(3)
    var foodIndex = 0
    plan.travelSegments.forEach { segment ->
        out += TimelineNode(
            title = segment.toCity,
            subtitle = "Car • ${segment.roadDurationText}",
            detail = "From ${segment.fromCity} • ${segment.distanceKm} km",
            mode = TransportMode.Car,
        )
        val food = enrouteFood.getOrNull(foodIndex)
        if (food != null) {
            out += TimelineNode(
                title = "Food stop",
                subtitle = food.name,
                detail = food.tags["recommended_dishes"]?.take(70) ?: "Quick enroute meal break",
                mode = TransportMode.Car,
            )
            foodIndex = (foodIndex + 1).coerceAtMost(enrouteFood.lastIndex)
        }
    }
    if (out.lastOrNull()?.subtitle != plan.destination.name) {
        out += TimelineNode(
            title = "Finish",
            subtitle = plan.destination.name,
            detail = "Arrive and check in.",
            mode = TransportMode.Car,
        )
    }
    return out
}

private fun buildTrainTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
    val out = mutableListOf(
        TimelineNode(
            title = "Start",
            subtitle = "Rail route start",
            detail = "From ${plan.source.name}. Compare rail comfort and transfer times.",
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
        detail = "Arrival station transfer and check-in.",
        mode = TransportMode.Train,
    )
    return out
}

private fun buildFlightTimelineNodes(plan: ItineraryPlan): List<TimelineNode> {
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
        detail = "Use airport transfer buffer before departure.",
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
    if (plan.summary.roadTimeHr >= 5.0) {
        notes += "Add one 30-35 minute meal break around mid-route."
    }
    plan.hospitals.firstOrNull()?.let { notes += "Nearest medical stop: ${it.name} (${it.area})" }
    plan.repairShops.firstOrNull()?.let { notes += "Repair backup: ${it.name} (${it.area})" }
    return notes.distinct().take(4)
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
    if (durationHr >= 5.0) {
        val mealAfter = minOf(durationHr * 0.55, durationHr - 1.0)
        markers += BreakMarker(
            timeLabel = hourLabel(startHour + mealAfter),
            minutes = 35,
            isMeal = true,
            afterDriveHours = mealAfter,
        )
    }
    return markers
        .sortedBy { it.afterDriveHours }
        .distinctBy { "${it.timeLabel}-${it.minutes}-${it.isMeal}" }
}

private fun parseHourToDecimal(label: String): Double? {
    val parts = label.split(":")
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

@Composable
private fun DayPlanVerticalTimelineCard(day: DayPlan) {
    val stops = remember(day) {
        buildList {
            day.morning.forEach { add("Morning" to it) }
            day.afternoon.forEach { add("Afternoon" to it) }
            day.evening.forEach { add("Evening" to it) }
        }.ifEmpty { listOf("Day plan" to "Free time") }
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val weatherTag = buildString {
                if (day.dateIso.isNotBlank()) append(day.dateIso)
                if (day.weatherShort.isNotBlank()) {
                    if (isNotBlank()) append(" • ")
                    append(day.weatherShort)
                }
            }
            val dayTitle = if (weatherTag.isBlank()) {
                "Day ${day.day} • ${day.baseCity}"
            } else {
                "Day ${day.day} • ${day.baseCity} ($weatherTag)"
            }
            Text(dayTitle, fontWeight = FontWeight.SemiBold)
            stops.forEachIndexed { index, (slot, activity) ->
                DayTimelineStop(
                    slot = slot,
                    activity = activity,
                    city = day.baseCity,
                    isLast = index == stops.lastIndex,
                )
            }
        }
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

@Composable
private fun DayPlansSection(plan: ItineraryPlan) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("User plan", "Recommended")
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            labels.forEachIndexed { idx, label ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label) })
            }
        }
        val rows = if (tab == 0) plan.userDayPlan else plan.recommendedDayPlan
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows) { row ->
                DayPlanVerticalTimelineCard(row)
            }
        }
    }
}

@Composable
private fun DayTimelineStop(
    slot: String,
    activity: String,
    city: String,
    isLast: Boolean,
) {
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(slot, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(activity, style = MaterialTheme.typography.bodyMedium)
                }
                AsyncImage(
                    model = cityImageUrl(city),
                    contentDescription = "$city inspiration",
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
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
        val poi = selected.first
        val section = selected.second
        val phone = poiPhone(poi)
        ModalBottomSheet(onDismissRequest = { selectedPoi = null }) {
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
                    Text("Phone: ${phone ?: "Not listed"}")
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
                if (poi.tags.isNotEmpty()) {
                    Text("Details", fontWeight = FontWeight.SemiBold)
                    poi.tags.entries.take(8).forEach { (key, value) ->
                        Text("$key: $value")
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceList(
    title: String,
    items: List<PoiPoint>,
    sectionKey: String,
    onPoiSelected: (PoiPoint) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (items.isEmpty()) {
                Text("No data available.")
            } else {
                items.take(5).forEach { poi ->
                    val phone = if (sectionKey == "hospitals") poiPhone(poi) else null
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
                            Text("${poi.name} • ${poi.area}")
                            if (phone != null) {
                                Text("Phone: $phone", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text("View", color = MaterialTheme.colorScheme.primary)
                    }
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
    items.take(4).forEach { poi ->
        Text("• ${poi.name} (${poi.area})")
    }
}

private fun poiPhone(poi: PoiPoint): String? {
    return poi.tags["phone"]
        ?.takeIf { it.isNotBlank() }
        ?: poi.tags["contact:phone"]?.takeIf { it.isNotBlank() }
}

private fun curatedPois(items: List<PoiPoint>): List<PoiPoint> {
    return items
        .filter { poi -> poi.name.isNotBlank() && !poi.name.equals("Nearby option", ignoreCase = true) }
        .distinctBy { poi -> "${poi.name.lowercase()}|${poi.area.lowercase()}" }
}

@Composable
private fun InspirationSection(plan: ItineraryPlan) {
    val cities = (plan.viaPoints.map { it.name } + plan.destination.name).distinct()
    if (cities.isEmpty()) {
        EmptyState(title = "No inspiration yet", subtitle = "Generate a route first.")
        return
    }
    var cityIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedCity = cities[cityIndex.coerceIn(0, cities.lastIndex)]
    val videoQueries = listOf(
        "$selectedCity top attractions",
        "$selectedCity food guide",
        "$selectedCity things to do",
    )
    val cityHotels = plan.hotels.filter { hotel ->
        hotel.area.equals("-", ignoreCase = true).not() || hotel.name.contains(selectedCity, ignoreCase = true)
    }.take(3)
    val citySpots = plan.touristSpots.filter { spot ->
        spot.name.contains(selectedCity, ignoreCase = true) || spot.area.contains(selectedCity, ignoreCase = true)
    }.take(5)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TabRow(selectedTabIndex = cityIndex) {
            cities.forEachIndexed { idx, city ->
                Tab(
                    selected = cityIndex == idx,
                    onClick = { cityIndex = idx },
                    text = { Text(city.take(10)) },
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(selectedCity, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                AsyncImage(
                    model = cityImageUrl(selectedCity),
                    contentDescription = "$selectedCity highlight",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                )
                Text("Best time: ${bestTimeForCity(selectedCity)}")
                if (citySpots.isNotEmpty()) {
                    Text("Popular things to do", fontWeight = FontWeight.SemiBold)
                    citySpots.forEach { spot ->
                        Text("• ${spot.name}")
                    }
                }
                Text("Video inspiration", fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(videoQueries) { query ->
                        Card(
                            modifier = Modifier
                                .width(300.dp)
                                .height(190.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            YoutubeEmbed(
                                query = query,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                if (cityHotels.isNotEmpty()) {
                    Text("Stay recommendations", fontWeight = FontWeight.SemiBold)
                    cityHotels.forEach { hotel ->
                        Text("• ${hotel.name} (${hotel.area})")
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeMapSection(plan: ItineraryPlan) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        AndroidView(
            factory = {
                MapView(context).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(6.0)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
            update = { map ->
                map.overlays.clear()
                val line = Polyline().apply {
                    outlinePaint.color = android.graphics.Color.parseColor("#0ea5e9")
                    outlinePaint.strokeWidth = 7f
                    setPoints(plan.routePolyline.map { GeoPoint(it.first, it.second) })
                }
                map.overlays.add(line)

                addMarker(map, plan.source.lat, plan.source.lon, "Source: ${plan.source.name}", android.graphics.Color.parseColor("#16a34a"))
                addMarker(map, plan.destination.lat, plan.destination.lon, "Destination: ${plan.destination.name}", android.graphics.Color.parseColor("#dc2626"))
                plan.viaPoints.forEachIndexed { idx, point ->
                    addMarker(map, point.lat, point.lon, "Via ${idx + 1}: ${point.name}", android.graphics.Color.parseColor("#2563eb"))
                }
                plan.restaurants.take(5).forEach { addMarker(map, it.lat, it.lon, "Restaurant: ${it.name}", android.graphics.Color.parseColor("#f59e0b")) }
                plan.hospitals.take(5).forEach { addMarker(map, it.lat, it.lon, "Hospital: ${it.name}", android.graphics.Color.parseColor("#ef4444")) }
                plan.repairShops.take(5).forEach { addMarker(map, it.lat, it.lon, "Repair: ${it.name}", android.graphics.Color.parseColor("#8b5cf6")) }
                plan.fuelStations.take(5).forEach { addMarker(map, it.lat, it.lon, "Fuel: ${it.name}", android.graphics.Color.parseColor("#3b82f6")) }
                plan.hotels.take(5).forEach { addMarker(map, it.lat, it.lon, "Hotel: ${it.name}", android.graphics.Color.parseColor("#14b8a6")) }

                val bounds = boundingBoxForPolyline(plan.routePolyline)
                if (bounds != null) {
                    map.zoomToBoundingBox(bounds, true, 56)
                } else {
                    val centerLat = (plan.source.lat + plan.destination.lat) / 2.0
                    val centerLon = (plan.source.lon + plan.destination.lon) / 2.0
                    map.controller.setCenter(GeoPoint(centerLat, centerLon))
                    map.controller.setZoom(7.2)
                }
                map.invalidate()
            },
        )
    }
    Spacer(Modifier.height(8.dp))
    Legend()
}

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
    val marker = Marker(map)
    marker.position = GeoPoint(lat, lon)
    marker.title = title
    marker.subDescription = "Tap marker for details"
    marker.icon = markerBitmapDrawable(color)
    map.overlays.add(marker)
}

private fun boundingBoxForPolyline(points: List<Pair<Double, Double>>): BoundingBox? {
    if (points.isEmpty()) return null
    var minLat = Double.POSITIVE_INFINITY
    var maxLat = Double.NEGATIVE_INFINITY
    var minLon = Double.POSITIVE_INFINITY
    var maxLon = Double.NEGATIVE_INFINITY
    points.forEach { (lat, lon) ->
        minLat = minOf(minLat, lat)
        maxLat = maxOf(maxLat, lat)
        minLon = minOf(minLon, lon)
        maxLon = maxOf(maxLon, lon)
    }
    if (minLat.isInfinite() || minLon.isInfinite()) return null
    return BoundingBox(maxLat, maxLon, minLat, minLon)
}

private fun openGoogleMapsNavigation(context: Context, plan: ItineraryPlan, preferCurrentLocation: Boolean) {
    val waypointList = buildList {
        plan.viaPoints.forEach { add("${it.lat},${it.lon}") }
        plan.restaurants.take(2).forEach { add("${it.lat},${it.lon}") }
        plan.fuelStations.take(1).forEach { add("${it.lat},${it.lon}") }
    }.take(8)
    val uriBuilder = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("destination", "${plan.destination.lat},${plan.destination.lon}")
        .appendQueryParameter("travelmode", "driving")
    if (!preferCurrentLocation) {
        uriBuilder.appendQueryParameter("origin", "${plan.source.lat},${plan.source.lon}")
    } else {
        uriBuilder.appendQueryParameter("origin", "Current Location")
    }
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
}

private fun markerBitmapDrawable(color: Int): android.graphics.drawable.Drawable {
    val size = 38
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    canvas.drawOval(RectF(4f, 4f, (size - 4).toFloat(), (size - 4).toFloat()), paint)
    return android.graphics.drawable.BitmapDrawable(null, bitmap)
}

private fun bestTimeForCity(city: String): String {
    val c = city.lowercase()
    return when {
        c.contains("goa") || c.contains("kochi") -> "November to February"
        c.contains("shimla") || c.contains("manali") || c.contains("ooty") -> "September to March"
        else -> "October to March"
    }
}

@Composable
private fun YoutubeEmbed(query: String, modifier: Modifier = Modifier) {
    val encoded = Uri.encode(query)
    val embedUrl = "https://www.youtube.com/embed?listType=search&list=$encoded"
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadUrl(embedUrl)
            }
        },
        modifier = modifier,
        update = { webView ->
            if (webView.url != embedUrl) {
                webView.loadUrl(embedUrl)
            }
        },
    )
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

private fun reverseGeocodeCity(context: Context, lat: Double, lon: Double): String? {
    return runCatching {
        val geocoder = Geocoder(context, Locale.getDefault())
        @Suppress("DEPRECATION")
        val addresses = geocoder.getFromLocation(lat, lon, 1)
        val first = addresses?.firstOrNull()
        first?.locality
            ?: first?.subAdminArea
            ?: first?.adminArea
            ?: first?.countryName
    }.getOrNull()?.takeIf { it.isNotBlank() }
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

@Composable
private fun BrandTitle(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_vacation_foreground),
            contentDescription = "TaraRumPum logo",
            modifier = Modifier.size(34.dp),
            contentScale = ContentScale.Fit,
        )
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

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
