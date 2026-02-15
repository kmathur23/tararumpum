package com.tararumpum.mobile.ui

import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tararumpum.mobile.BuildConfig
import com.tararumpum.mobile.R
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import com.tararumpum.mobile.planner.OnDeviceModelStore
import com.tararumpum.mobile.repo.AppContainer
import com.tararumpum.mobile.repo.SearchHistoryItem
import com.tararumpum.mobile.util.ItineraryPdfExporter
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@Composable
fun TaraRumPumNativeApp(container: AppContainer) {
    val userIdFlow = container.authRepository.loggedInUserId()
    val userIdState = userIdFlow.collectAsState(initial = null)
    val userId = userIdState.value

    if (userId == null) {
        AuthShell(container)
    } else {
        PlannerShell(container, userId)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AuthShell(container: AppContainer) {
    var showRegister by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(title = { BrandTitle(if (showRegister) "Register" else "Login") })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            if (showRegister) {
                var fullName by rememberSaveable { mutableStateOf("") }
                var email by rememberSaveable { mutableStateOf("") }
                var password by rememberSaveable { mutableStateOf("") }
                OutlinedTextField(fullName, { fullName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Full name") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") })
                Spacer(Modifier.height(12.dp))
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
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showRegister = false }) { Text("Already registered? Login") }
            } else {
                var email by rememberSaveable { mutableStateOf("") }
                var password by rememberSaveable { mutableStateOf("") }
                OutlinedTextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") })
                Spacer(Modifier.height(12.dp))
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
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showRegister = true }) { Text("New user? Register") }
            }
            if (loading) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator()
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(message)
            }
            Spacer(Modifier.height(14.dp))
            CopyrightNotice()
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PlannerShell(container: AppContainer, userId: Long) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val historyFlow = container.historyRepository.recentSearches(userId, limit = 3)
    val historyState = historyFlow.collectAsState(initial = emptyList())
    val endpointState = container.session.endpointSettings.collectAsState(initial = EndpointSettings())

    var source by rememberSaveable { mutableStateOf("Bengaluru") }
    var destination by rememberSaveable { mutableStateOf("Mysuru") }
    var startDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var days by rememberSaveable { mutableIntStateOf(5) }
    var pace by rememberSaveable { mutableStateOf("Balanced") }
    var interests by rememberSaveable { mutableStateOf("Food, Heritage") }
    var optimizeWaypoints by rememberSaveable { mutableStateOf(true) }
    var avoidNight by rememberSaveable { mutableStateOf(true) }
    val viaStops = remember { mutableStateListOf<ViaStop>() }
    var nextViaCity by rememberSaveable { mutableStateOf("") }
    var nextViaDays by rememberSaveable { mutableIntStateOf(1) }

    var nominatimUrl by rememberSaveable { mutableStateOf(endpointState.value.nominatimUrl ?: "") }
    var osrmUrl by rememberSaveable { mutableStateOf(endpointState.value.osrmUrl ?: "") }
    var overpassEndpoints by rememberSaveable { mutableStateOf(endpointState.value.overpassEndpointsCsv ?: "") }
    var ollamaUrl by rememberSaveable { mutableStateOf(endpointState.value.ollamaUrl ?: "") }
    var llamaModel by rememberSaveable { mutableStateOf(endpointState.value.llamaModel ?: "") }
    var onDeviceModelUrl by rememberSaveable { mutableStateOf(endpointState.value.onDeviceModelUrl ?: BuildConfig.ONDEVICE_MODEL_URL) }
    var onDeviceModelFile by rememberSaveable { mutableStateOf(endpointState.value.onDeviceModelFile ?: BuildConfig.ONDEVICE_MODEL_FILE) }

    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<ItineraryPlan?>(null) }
    var sectionTab by rememberSaveable { mutableIntStateOf(0) }
    var modelInstalling by remember { mutableStateOf(false) }
    var modelStatusMessage by remember { mutableStateOf("") }
    var modelInstalled by remember { mutableStateOf(false) }
    var modelSizeMb by remember { mutableLongStateOf(0L) }
    var autoInstallAttempted by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(endpointState.value) {
        if (nominatimUrl.isBlank()) nominatimUrl = endpointState.value.nominatimUrl.orEmpty()
        if (osrmUrl.isBlank()) osrmUrl = endpointState.value.osrmUrl.orEmpty()
        if (overpassEndpoints.isBlank()) overpassEndpoints = endpointState.value.overpassEndpointsCsv.orEmpty()
        if (ollamaUrl.isBlank()) ollamaUrl = endpointState.value.ollamaUrl.orEmpty()
        if (llamaModel.isBlank()) llamaModel = endpointState.value.llamaModel.orEmpty()
        if (onDeviceModelUrl.isBlank()) onDeviceModelUrl = endpointState.value.onDeviceModelUrl.orEmpty()
        if (onDeviceModelFile.isBlank()) {
            onDeviceModelFile = endpointState.value.onDeviceModelFile.orEmpty().ifBlank { BuildConfig.ONDEVICE_MODEL_FILE }
        }
    }

    LaunchedEffect(onDeviceModelFile) {
        val size = OnDeviceModelStore.installedModelSizeBytes(appContext, onDeviceModelFile.ifBlank { BuildConfig.ONDEVICE_MODEL_FILE })
        modelInstalled = size > 0L
        modelSizeMb = if (size > 0L) size / (1024L * 1024L) else 0L
    }

    LaunchedEffect(onDeviceModelUrl, onDeviceModelFile, modelInstalled) {
        val downloadUrl = onDeviceModelUrl.ifBlank { BuildConfig.ONDEVICE_MODEL_URL }
        val modelFileName = onDeviceModelFile.ifBlank { BuildConfig.ONDEVICE_MODEL_FILE }
        if (autoInstallAttempted || modelInstalled || downloadUrl.isBlank() || modelInstalling) {
            return@LaunchedEffect
        }
        autoInstallAttempted = true
        modelInstalling = true
        modelStatusMessage = "Setting up offline AI pack..."
        try {
            withContext(Dispatchers.IO) {
                OnDeviceModelStore.installFromUrl(
                    context = appContext,
                    url = downloadUrl,
                    fileName = modelFileName,
                    userAgent = BuildConfig.APP_USER_AGENT,
                )
            }
            val size = OnDeviceModelStore.installedModelSizeBytes(appContext, modelFileName)
            modelInstalled = size > 0L
            modelSizeMb = if (size > 0L) size / (1024L * 1024L) else 0L
            modelStatusMessage = if (modelInstalled) "Offline AI pack ready." else "Offline AI pack not available."
        } catch (_: Throwable) {
            modelStatusMessage = "Offline AI pack not installed. You can retry from settings."
        } finally {
            modelInstalling = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { BrandTitle("TaraRumPum Native Planner") },
                actions = {
                    TextButton(onClick = { scope.launch { container.authRepository.logout() } }) { Text("Logout") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Plan your route", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(source, { source = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Source city") })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(destination, { destination = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Destination city") })
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("Start date (YYYY-MM-DD)") },
                    )
                    OutlinedTextField(
                        value = days.toString(),
                        onValueChange = { days = (it.toIntOrNull() ?: days).coerceIn(1, 14) },
                        modifier = Modifier.width(92.dp),
                        label = { Text("Days") },
                    )
                }
                Spacer(Modifier.height(8.dp))
                PaceDropdown(pace = pace, onPace = { pace = it })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = interests,
                    onValueChange = { interests = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Interests (comma separated)") },
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleChip("Optimize via order", optimizeWaypoints) { optimizeWaypoints = !optimizeWaypoints }
                    ToggleChip("Avoid night driving", avoidNight) { avoidNight = !avoidNight }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Intermediate cities", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = nextViaCity,
                                onValueChange = { nextViaCity = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("City") },
                            )
                            OutlinedTextField(
                                value = nextViaDays.toString(),
                                onValueChange = { nextViaDays = (it.toIntOrNull() ?: 1).coerceIn(0, 14) },
                                modifier = Modifier.width(92.dp),
                                label = { Text("Days") },
                            )
                            Button(
                                onClick = {
                                    if (nextViaCity.isNotBlank() && viaStops.size < 4) {
                                        viaStops.add(ViaStop(nextViaCity.trim(), nextViaDays))
                                        nextViaCity = ""
                                        nextViaDays = 1
                                    }
                                },
                            ) { Text("Add") }
                        }
                        viaStops.forEachIndexed { index, stop ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${index + 1}. ${stop.city} (${stop.days} day)")
                                TextButton(onClick = { viaStops.removeAt(index) }) { Text("Remove") }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Local engine settings", fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(nominatimUrl, { nominatimUrl = it }, Modifier.fillMaxWidth(), label = { Text("Nominatim URL") })
                        OutlinedTextField(osrmUrl, { osrmUrl = it }, Modifier.fillMaxWidth(), label = { Text("OSRM URL") })
                        OutlinedTextField(overpassEndpoints, { overpassEndpoints = it }, Modifier.fillMaxWidth(), label = { Text("Overpass endpoints (CSV)") })
                        OutlinedTextField(ollamaUrl, { ollamaUrl = it }, Modifier.fillMaxWidth(), label = { Text("Ollama URL") })
                        OutlinedTextField(llamaModel, { llamaModel = it }, Modifier.fillMaxWidth(), label = { Text("Llama model") })
                        HorizontalDivider()
                        Text("Offline AI pack (Option 2)", fontWeight = FontWeight.Medium)
                        OutlinedTextField(
                            onDeviceModelUrl,
                            { onDeviceModelUrl = it },
                            Modifier.fillMaxWidth(),
                            label = { Text("Model download URL") },
                        )
                        OutlinedTextField(
                            onDeviceModelFile,
                            { onDeviceModelFile = it },
                            Modifier.fillMaxWidth(),
                            label = { Text("Model file name") },
                        )
                        Text(
                            if (modelInstalled) "Installed on device ($modelSizeMb MB)." else "Model not installed on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (modelInstalled) Color(0xFF047857) else Color(0xFF9A3412),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        container.session.saveEndpoints(
                                            nominatimUrl = nominatimUrl,
                                            osrmUrl = osrmUrl,
                                            overpassEndpoints = overpassEndpoints,
                                            ollamaUrl = ollamaUrl,
                                            llamaModel = llamaModel,
                                            onDeviceModelUrl = onDeviceModelUrl,
                                            onDeviceModelFile = onDeviceModelFile,
                                        )
                                        message = "Local endpoint settings saved."
                                    }
                                },
                            ) { Text("Save settings") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val downloadUrl = onDeviceModelUrl.ifBlank { BuildConfig.ONDEVICE_MODEL_URL }
                                        val modelFileName = onDeviceModelFile.ifBlank { BuildConfig.ONDEVICE_MODEL_FILE }
                                        if (downloadUrl.isBlank()) {
                                            modelStatusMessage = "Set model URL first, then install."
                                            return@launch
                                        }
                                        modelInstalling = true
                                        modelStatusMessage = "Installing offline AI pack..."
                                        try {
                                            withContext(Dispatchers.IO) {
                                                OnDeviceModelStore.installFromUrl(
                                                    context = appContext,
                                                    url = downloadUrl,
                                                    fileName = modelFileName,
                                                    userAgent = BuildConfig.APP_USER_AGENT,
                                                )
                                            }
                                            val size = OnDeviceModelStore.installedModelSizeBytes(appContext, modelFileName)
                                            modelInstalled = size > 0L
                                            modelSizeMb = if (size > 0L) size / (1024L * 1024L) else 0L
                                            modelStatusMessage = "Offline AI pack installed."
                                        } catch (t: Throwable) {
                                            modelStatusMessage = "Model install failed: ${t.message ?: "unknown error"}"
                                        } finally {
                                            modelInstalling = false
                                        }
                                    }
                                },
                                enabled = !modelInstalling,
                            ) { Text(if (modelInstalling) "Installing..." else "Install model") }
                        }
                        if (modelInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        }
                        if (modelStatusMessage.isNotBlank()) {
                            Text(modelStatusMessage, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item {
                Text("Recent searches", fontWeight = FontWeight.SemiBold)
                if (historyState.value.isEmpty()) {
                    Text("No previous searches yet.")
                } else {
                    historyState.value.forEach { row ->
                        HistoryRow(row = row) {
                            source = row.source
                            destination = row.destination
                            startDate = row.startDateIso
                            days = row.days
                            viaStops.clear()
                            viaStops.addAll(row.viaStops)
                        }
                    }
                }
            }

            item {
                val readyPlan = plan
                Button(
                    onClick = {
                        val parsedDate = try {
                            LocalDate.parse(startDate)
                        } catch (_: DateTimeParseException) {
                            null
                        }
                        if (parsedDate == null) {
                            message = "Invalid date format. Use YYYY-MM-DD."
                            return@Button
                        }
                        loading = true
                        message = ""
                        scope.launch {
                            try {
                                val req = TripRequest(
                                    source = source.trim(),
                                    destination = destination.trim(),
                                    viaStops = viaStops.toList(),
                                    startDate = parsedDate,
                                    days = days,
                                    pace = pace,
                                    interests = interests.split(",").map { it.trim() }.filter { it.isNotBlank() },
                                    optimizeWaypoints = optimizeWaypoints,
                                    avoidNightDriving = avoidNight,
                                )
                                val endpoints = container.session.endpointSettings.first()
                                val generated = withContext(Dispatchers.IO) {
                                    container.plannerRepository.generatePlan(req, endpoints)
                                }
                                plan = generated
                                container.historyRepository.saveSearch(userId, req)
                                message = "Itinerary generated."
                                sectionTab = 0
                            } catch (t: Throwable) {
                                message = "Failed to generate itinerary: ${t.message ?: "unknown error"}"
                            } finally {
                                loading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading,
                ) {
                    Text("Generate itinerary")
                }
                if (loading) {
                    Spacer(Modifier.height(8.dp))
                    CircularProgressIndicator()
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message)
                }
                if (readyPlan != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            ItineraryPdfExporter.exportToDownloads(appContext, readyPlan)
                                        }
                                        message = "PDF saved: ${result.locationLabel}"
                                    } catch (t: Throwable) {
                                        message = "PDF export failed: ${t.message ?: "unknown error"}"
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Download PDF") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        val shareable = withContext(Dispatchers.IO) {
                                            ItineraryPdfExporter.exportToShareCache(appContext, readyPlan)
                                        }
                                        val directWhatsApp = shareViaWhatsApp(appContext, shareable.uri)
                                        message = if (directWhatsApp) {
                                            "Opened WhatsApp with itinerary PDF."
                                        } else {
                                            "WhatsApp not found. Opened share sheet."
                                        }
                                    } catch (t: Throwable) {
                                        message = "WhatsApp share failed: ${t.message ?: "unknown error"}"
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Send on WhatsApp") }
                    }
                }
            }

            item {
                val currentPlan = plan
                if (currentPlan == null) {
                    Text("Generate a trip to view itinerary details.")
                } else {
                    val tabs = listOf("Overview", "Day Plans", "Map", "Services", "Inspiration")
                    TabRow(selectedTabIndex = sectionTab) {
                        tabs.forEachIndexed { index, title ->
                            Tab(selected = index == sectionTab, onClick = { sectionTab = index }, text = { Text(title) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (sectionTab) {
                        0 -> OverviewSection(currentPlan)
                        1 -> DayPlansSection(currentPlan)
                        2 -> NativeMapSection(currentPlan)
                        3 -> ServicesSection(currentPlan)
                        else -> InspirationSection(currentPlan)
                    }
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                CopyrightNotice()
            }
        }
    }
}

@Composable
private fun HistoryRow(row: SearchHistoryItem, onLoad: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${row.source} -> ${row.destination}", fontWeight = FontWeight.SemiBold)
                Text("Start: ${row.startDateIso} | Days: ${row.days}")
            }
            TextButton(onClick = onLoad) { Text("Load") }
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
    val bg = if (active) Color(0xFFD1FAE5) else Color(0xFFF3F4F6)
    val border = if (active) Color(0xFF10B981) else Color(0xFF9CA3AF)
    Box(
        modifier = Modifier
            .border(1.dp, border, MaterialTheme.shapes.small)
            .background(bg, MaterialTheme.shapes.small)
            .clickable { onToggle() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OverviewSection(plan: ItineraryPlan) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(plan.summary.routeOverview, fontWeight = FontWeight.Bold)
                Text("Distance: ${plan.summary.distanceKm} km | Drive: ${plan.summary.roadTimeHr} hr")
                Text("Selected days: ${plan.summary.selectedTripDays} | Recommended: ${plan.summary.recommendedTripDays}")
                Text("Start by: ${plan.summary.recommendedStartTime} | Avoid after: ${plan.summary.avoidNightDrivingAfter}")
                Text("Suggested transport: ${plan.summary.bestTransportMode}")
                Text("Planner model: ${plan.summary.plannerModel}")
                Text(plan.summary.dayFitMessage)
            }
        }

        Text("Recommended timeline", fontWeight = FontWeight.SemiBold)
        plan.recommendedDayPlan.forEach { day ->
            TimelineCard(day = day)
        }

        if (plan.ragInsights.isNotEmpty()) {
            Text("Insights for this route", fontWeight = FontWeight.SemiBold)
            plan.ragInsights.forEach { insight ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text(insight.title, fontWeight = FontWeight.SemiBold)
                        Text(insight.content)
                        Text("Source: ${insight.source}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineCard(day: DayPlan) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Day ${day.day} | ${day.baseCity}", fontWeight = FontWeight.SemiBold)
            Text("Morning: ${day.morning.joinToString(", ")}")
            Text("Afternoon: ${day.afternoon.joinToString(", ")}")
            Text("Evening: ${day.evening.joinToString(", ")}")
        }
    }
}

@Composable
private fun DayPlansSection(plan: ItineraryPlan) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("User plan", "Recommended plan")
    TabRow(selectedTabIndex = tab) {
        labels.forEachIndexed { idx, label ->
            Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label) })
        }
    }
    Spacer(Modifier.height(8.dp))
    val rows = if (tab == 0) plan.userDayPlan else plan.recommendedDayPlan
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row -> TimelineCard(row) }
    }
}

@Composable
private fun ServicesSection(plan: ItineraryPlan) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ServiceList("Restaurants", plan.restaurants)
        ServiceList("Hospitals", plan.hospitals)
        ServiceList("Repair shops", plan.repairShops)
        ServiceList("Fuel stations", plan.fuelStations)
        ServiceList("Hotels", plan.hotels)
    }
}

@Composable
private fun ServiceList(title: String, items: List<PoiPoint>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (items.isEmpty()) {
                Text("No data available.")
            } else {
                items.take(5).forEach { poi ->
                    Text("${poi.name} • ${poi.area} • ${poi.category}")
                }
            }
        }
    }
}

@Composable
private fun InspirationSection(plan: ItineraryPlan) {
    val cities = (plan.viaPoints.map { it.name } + plan.destination.name).distinct()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cities.forEach { city ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(city, fontWeight = FontWeight.SemiBold)
                    Text("YouTube inspiration")
                    Text(
                        "https://www.youtube.com/results?search_query=${Uri.encode("$city travel guide")}",
                        color = Color(0xFF2563EB),
                    )
                    Text("Best time: ${bestTimeForCity(city)}")
                }
            }
        }
    }
}

@Composable
private fun NativeMapSection(plan: ItineraryPlan) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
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
                    outlinePaint.color = android.graphics.Color.parseColor("#1d4ed8")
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
                plan.repairShops.take(5).forEach { addMarker(map, it.lat, it.lon, "Repair: ${it.name}", android.graphics.Color.parseColor("#7c3aed")) }
                plan.fuelStations.take(5).forEach { addMarker(map, it.lat, it.lon, "Fuel: ${it.name}", android.graphics.Color.parseColor("#2563eb")) }
                plan.hotels.take(5).forEach { addMarker(map, it.lat, it.lon, "Hotel: ${it.name}", android.graphics.Color.parseColor("#14b8a6")) }

                val centerLat = (plan.source.lat + plan.destination.lat) / 2.0
                val centerLon = (plan.source.lon + plan.destination.lon) / 2.0
                map.controller.setCenter(GeoPoint(centerLat, centerLon))
                map.invalidate()
            },
        )
    }
    Spacer(Modifier.height(8.dp))
    Legend()
}

@Composable
private fun Legend() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Map legend", fontWeight = FontWeight.SemiBold)
            LegendRow("Restaurants", Color(0xFFF59E0B))
            LegendRow("Hospitals", Color(0xFFEF4444))
            LegendRow("Repair shops", Color(0xFF7C3AED))
            LegendRow("Fuel stations", Color(0xFF2563EB))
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
                .background(color, MaterialTheme.shapes.small),
        )
        Text(label)
    }
}

private fun addMarker(map: MapView, lat: Double, lon: Double, title: String, color: Int) {
    val marker = Marker(map)
    marker.position = GeoPoint(lat, lon)
    marker.title = title
    marker.icon = markerBitmapDrawable(color)
    map.overlays.add(marker)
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

private fun shareViaWhatsApp(context: android.content.Context, uri: Uri): Boolean {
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
            painter = painterResource(id = R.drawable.app_logo),
            contentDescription = "TaraRumPum logo",
            modifier = Modifier.size(28.dp),
            contentScale = ContentScale.Crop,
        )
        Text(text)
    }
}

@Composable
private fun CopyrightNotice() {
    Text(
        text = stringResource(id = R.string.copyright_notice),
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF6B7280),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        textAlign = TextAlign.Center,
    )
}
