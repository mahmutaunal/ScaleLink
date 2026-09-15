package com.alpwarestudio.scalelink.ui

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpwarestudio.scalelink.BuildConfig
import com.alpwarestudio.scalelink.R
import com.alpwarestudio.scalelink.data.LanguageMode
import com.alpwarestudio.scalelink.data.ThemeMode
import com.alpwarestudio.scalelink.health.HealthConnectRepository
import com.alpwarestudio.scalelink.model.ScaleDevice
import com.alpwarestudio.scalelink.model.SupportLevel
import com.alpwarestudio.scalelink.scale.MeasureState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private enum class Tab(val icon: ImageVector, val selectedIcon: ImageVector, val label: Int) {
    HOME(Icons.Outlined.Home, Icons.Outlined.Home, R.string.home),
    DEVICES(Icons.Outlined.Devices, Icons.Outlined.Devices, R.string.devices),
    SETTINGS(Icons.Outlined.Settings, Icons.Outlined.Settings, R.string.settings),
}

@Composable
fun ScaleLinkApp(vm: MainViewModel, health: HealthConnectRepository) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var showCompatibility by rememberSaveable { mutableStateOf(false) }
    val companionAssociationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) vm.completeCompanionAssociation()
    }
    LaunchedEffect(vm) {
        vm.companionAssociationRequests.collect { intentSender ->
            companionAssociationLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
        }
    }
    LaunchedEffect(tab) {
        if (tab != Tab.DEVICES && scanning) {
            scanning = false
            vm.stopScan()
        }
    }

    if (showCompatibility) {
        BackHandler { showCompatibility = false }
        CompatibilityScreen(onBack = { showCompatibility = false })
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 0.dp,
            ) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(if (tab == item) item.selectedIcon else item.icon, null) },
                        label = { Text(stringResource(item.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        AnimatedContent(targetState = tab, label = "main-navigation") { destination ->
            when (destination) {
                Tab.HOME -> HomeScreen(state, vm, health, { tab = Tab.DEVICES }, Modifier.padding(padding))
                Tab.DEVICES -> DevicesScreen(
                    s = state,
                    scanning = scanning,
                    onScanningChange = { scanning = it },
                    vm = vm,
                    modifier = Modifier.padding(padding),
                )
                Tab.SETTINGS -> SettingsScreen(
                    state,
                    vm,
                    health,
                    openCompatibility = { showCompatibility = true },
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

@Composable
private fun Screen(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val horizontalPadding = if (maxWidth >= 600.dp) 40.dp else 20.dp
        val list: @Composable () -> Unit = {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineLarge)
                        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                content()
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
        if (onRefresh != null) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
                content = { list() },
            )
        } else list()
    }
}

@Composable
private fun HomeScreen(s: AppUiState, vm: MainViewModel, health: HealthConnectRepository, openDevices: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permissionDialog by remember { mutableStateOf<PermissionKind?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val requiredHealthPermissions = vm.healthPermissionsFor(s.savedScale)
    val healthLauncher = rememberLauncherForActivityResult(health.permissionContract()) {
        scope.launch {
            if (health.hasPermissions(requiredHealthPermissions)) {
                if (isBluetoothEnabled(context)) vm.measure()
                else permissionDialog = PermissionKind.BLUETOOTH_OFF
            }
        }
    }
    fun checkHealthAndMeasure() {
        scope.launch {
            if (health.availability != HealthConnectClient.SDK_AVAILABLE) {
                permissionDialog = PermissionKind.HEALTH_UNAVAILABLE
            } else if (!health.hasPermissions(requiredHealthPermissions)) {
                permissionDialog = PermissionKind.HEALTH
            } else {
                vm.measure()
            }
        }
    }
    val bluetoothLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        vm.refresh()
        if (result.values.all { it }) {
            if (isBluetoothEnabled(context)) checkHealthAndMeasure()
            else permissionDialog = PermissionKind.BLUETOOTH_OFF
        }
    }
    val bluetoothSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refresh()
        if (isBluetoothEnabled(context)) checkHealthAndMeasure()
    }
    fun requestMeasurement() {
        val bluetoothReady = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        when {
            !bluetoothReady -> permissionDialog = PermissionKind.BLUETOOTH
            !isBluetoothEnabled(context) -> permissionDialog = PermissionKind.BLUETOOTH_OFF
            else -> checkHealthAndMeasure()
        }
    }
    Screen(
        title = stringResource(R.string.home_greeting),
        subtitle = stringResource(if (s.savedScale == null) R.string.home_subtitle_setup else R.string.home_subtitle_ready),
        modifier = modifier,
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            vm.refresh()
            scope.launch {
                delay(500)
                refreshing = false
            }
        },
    ) {
        if (s.savedScale == null) {
            item { SetupHero(onAddScale = openDevices) }
            item {
                SectionHeader(stringResource(R.string.how_it_works), stringResource(R.string.three_simple_steps))
            }
            item {
                StepList(
                    listOf(
                        Triple(Icons.AutoMirrored.Outlined.BluetoothSearching, R.string.step_pair_title, R.string.step_pair_body),
                        Triple(Icons.Outlined.Scale, R.string.step_measure_title, R.string.step_measure_body),
                        Triple(Icons.Outlined.FavoriteBorder, R.string.step_sync_title, R.string.step_sync_body),
                    )
                )
            }
        } else {
            item { MeasurementHero(s, ::requestMeasurement) }
            item {
                SectionHeader(stringResource(R.string.connection_overview), stringResource(R.string.everything_at_a_glance))
            }
            item { ConnectionOverview(s.automaticSync, s.bluetoothEnabled) }
        }
        item { PrivacyBanner() }
    }
    permissionDialog?.let { kind ->
        PermissionDialog(
            kind = kind,
            onDismiss = { permissionDialog = null },
            onContinue = {
                permissionDialog = null
                when (kind) {
                    PermissionKind.BLUETOOTH -> bluetoothLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                    PermissionKind.BLUETOOTH_OFF -> bluetoothSettingsLauncher.launch(
                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    )
                    PermissionKind.HEALTH -> if (health.availability == HealthConnectClient.SDK_AVAILABLE) {
                        healthLauncher.launch(requiredHealthPermissions)
                    }
                    PermissionKind.HEALTH_UNAVAILABLE -> Unit
                }
            },
        )
    }
}

@Composable
private fun SetupHero(onAddScale: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            IconBadge(Icons.Rounded.Scale, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surface)
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .8f))
            Button(onClick = onAddScale, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Outlined.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_your_scale))
            }
        }
    }
}

@Composable
private fun MeasurementHero(s: AppUiState, onMeasure: () -> Unit) {
    val waiting = s.measureState is MeasureState.Waiting
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(if (waiting) stringResource(R.string.listening) else stringResource(R.string.ready), waiting)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.BluetoothConnected, null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(28.dp))
            AnimatedContent(s.measureState, label = "measurement-state") { measureState ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when (measureState) {
                        MeasureState.Idle -> {
                            Icon(Icons.Rounded.Scale, null, Modifier.size(54.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(14.dp))
                            Text(stringResource(R.string.ready_to_measure), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                            Text(s.savedScale?.model.orEmpty(), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f))
                        }
                        MeasureState.Waiting -> {
                            CircularProgressIndicator(Modifier.size(54.dp), strokeWidth = 5.dp)
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.step_on_scale), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                            Text(stringResource(R.string.waiting_measurement), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f))
                        }
                        is MeasureState.Success -> {
                            Text(stringResource(R.string.weight_value, measureState.measurement.weightKg ?: 0.0), style = MaterialTheme.typography.displayMedium)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.synced), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        is MeasureState.Error -> {
                            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(50.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.measurement_failed), style = MaterialTheme.typography.titleLarge)
                            Text(measureState.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            Button(
                onClick = onMeasure, enabled = !waiting,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(if (s.measureState is MeasureState.Error) Icons.Outlined.Refresh else Icons.Outlined.Scale, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (s.measureState is MeasureState.Error) R.string.try_again else R.string.measure_now))
            }
        }
    }
}

@Composable
private fun ConnectionOverview(automaticSync: Boolean, bluetoothEnabled: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniStatusCard(
            Modifier.weight(1f),
            if (bluetoothEnabled) Icons.Outlined.BluetoothConnected else Icons.Outlined.BluetoothDisabled,
            stringResource(R.string.bluetooth),
            stringResource(if (bluetoothEnabled) R.string.on else R.string.off),
            bluetoothEnabled,
        )
        MiniStatusCard(
            Modifier.weight(1f), Icons.Outlined.Sync,
            stringResource(R.string.auto_sync_short),
            stringResource(if (automaticSync) R.string.on else R.string.off), automaticSync,
        )
    }
}

@Composable
private fun MiniStatusCard(modifier: Modifier, icon: ImageVector, title: String, value: String, positive: Boolean) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = if (positive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun DevicesScreen(s: AppUiState, scanning: Boolean, onScanningChange: (Boolean) -> Unit, vm: MainViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val permissionDenied = stringResource(R.string.scan_permission_missing)
    val scope = rememberCoroutineScope()
    var showForgetDialog by rememberSaveable { mutableStateOf(false) }
    var showBluetoothPermissionDialog by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val nearbyScales = s.scanResults.filterNot { result ->
        result.address.equals(s.savedScale?.address, ignoreCase = true)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            onScanningChange(true)
            vm.startScan()
        } else scope.launch { snackbar.showSnackbar(permissionDenied) }
    }
    fun toggleScan() {
        if (scanning) {
            onScanningChange(false)
            vm.stopScan()
        } else {
            val permissions = if (Build.VERSION.SDK_INT >= 31) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            if (permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                onScanningChange(true)
                vm.startScan()
            } else showBluetoothPermissionDialog = true
        }
    }

    Box(modifier.fillMaxSize()) {
        Screen(
            title = stringResource(R.string.devices),
            subtitle = stringResource(R.string.devices_subtitle),
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                vm.refresh()
                val permissions = if (Build.VERSION.SDK_INT >= 31) {
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                } else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                if (permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                    onScanningChange(true)
                    vm.startScan()
                } else showBluetoothPermissionDialog = true
                scope.launch {
                    delay(700)
                    refreshing = false
                }
            },
        ) {
            s.savedScale?.let { saved ->
                item {
                    SectionHeader(stringResource(R.string.connected_scale), stringResource(R.string.primary_device))
                }
                item {
                    SavedDeviceCard(saved, s.automaticSync, onForget = { showForgetDialog = true })
                }
            }
            item {
                Button(
                    onClick = ::toggleScan,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = if (scanning) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
                ) {
                    Icon(if (scanning) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.BluetoothSearching, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (scanning) R.string.stop_scanning else R.string.scan_for_scales))
                }
            }
            item {
                SectionHeader(stringResource(R.string.nearby_scales), if (scanning) stringResource(R.string.scanning_nearby) else stringResource(R.string.start_scan_hint))
            }
            if (scanning) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (nearbyScales.isEmpty()) {
                item { EmptyDevices(scanning) }
            } else {
                items(nearbyScales, key = { it.address }) { device ->
                    NearbyDeviceCard(device) {
                        vm.addScale(device)
                        onScanningChange(false)
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (showForgetDialog) {
        AlertDialog(
            onDismissRequest = { showForgetDialog = false },
            icon = { Icon(Icons.Outlined.LinkOff, null) },
            title = { Text(stringResource(R.string.forget_scale_title)) },
            text = { Text(stringResource(R.string.forget_scale_body)) },
            confirmButton = {
                TextButton(onClick = { vm.forgetScale(); showForgetDialog = false }) {
                    Text(stringResource(R.string.forget), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showForgetDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showBluetoothPermissionDialog) {
        PermissionDialog(
            kind = PermissionKind.BLUETOOTH,
            onDismiss = { showBluetoothPermissionDialog = false },
            onContinue = {
                showBluetoothPermissionDialog = false
                permissionLauncher.launch(
                    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                )
            },
        )
    }
}

@Composable
private fun SavedDeviceCard(device: ScaleDevice, automaticSync: Boolean, onForget: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Outlined.Scale, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surface)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(device.model, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(device.manufacturer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = .7f))
                }
                StatusPill(stringResource(R.string.connected), false)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = .12f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                InfoValue(stringResource(R.string.support_status), supportLabel(device.supportLevel))
                InfoValue(stringResource(R.string.background_sync), stringResource(if (automaticSync) R.string.on else R.string.off), Alignment.End)
            }
            OutlinedButton(onClick = onForget, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.LinkOff, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.forget_scale))
            }
        }
    }
}

@Composable
private fun NearbyDeviceCard(device: ScaleDevice, onAdd: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Scale, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(device.model, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${device.manufacturer} · ${signalLabel(device.rssi)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(supportLabel(device.supportLevel), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            }
            FilledTonalIconButton(onClick = onAdd) { Icon(Icons.Outlined.Add, stringResource(R.string.add_scale)) }
        }
    }
}

@Composable
private fun EmptyDevices(scanning: Boolean) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (scanning) Icons.Outlined.Radar else Icons.AutoMirrored.Outlined.BluetoothSearching, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(if (scanning) R.string.searching_scales else R.string.ready_to_scan), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(if (scanning) R.string.searching_scales_body else R.string.ready_to_scan_body), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class HealthPermissionState { CHECKING, READY, REQUIRED, UNAVAILABLE }
private enum class PermissionKind { BLUETOOTH, BLUETOOTH_OFF, HEALTH, HEALTH_UNAVAILABLE }

private const val STUDIO_WEBSITE = "https://www.alpwarestudio.com"
private const val STUDIO_APPS = "https://play.google.com/store/apps/dev?id=5245599652065968716"
private const val STUDIO_EMAIL = "mailto:contact@alpwarestudio.com"

@Composable
private fun SettingsScreen(
    s: AppUiState,
    vm: MainViewModel,
    health: HealthConnectRepository,
    openCompatibility: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var healthState by remember { mutableStateOf(HealthPermissionState.CHECKING) }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    var permissionDialog by remember { mutableStateOf<PermissionKind?>(null) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showAutoSyncBluetoothWarning by remember { mutableStateOf(false) }
    LaunchedEffect(s.savedScale, permissionRefresh) {
        healthState = if (health.availability != HealthConnectClient.SDK_AVAILABLE) HealthPermissionState.UNAVAILABLE
        else if (health.hasPermissions(vm.healthPermissionsFor(s.savedScale))) HealthPermissionState.READY
        else HealthPermissionState.REQUIRED
    }
    val healthPermissionLauncher = rememberLauncherForActivityResult(health.permissionContract()) { permissionRefresh++ }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        vm.refresh()
        if (grants.values.all { it }) {
            if (isBluetoothEnabled(context)) vm.setAutomaticSync(true)
            else showAutoSyncBluetoothWarning = true
        }
    }
    val bluetoothSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refresh()
        vm.setAutomaticSync(true)
    }
    val setAutoSync: (Boolean) -> Unit = { enabled ->
        val bluetoothPermissions = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        when {
            !enabled -> vm.setAutomaticSync(false)
            bluetoothPermissions.any {
                context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            } -> permissionDialog = PermissionKind.BLUETOOTH
            !isBluetoothEnabled(context) -> showAutoSyncBluetoothWarning = true
            else -> vm.setAutomaticSync(true)
        }
    }

    Screen(stringResource(R.string.settings), stringResource(R.string.settings_subtitle), modifier) {
        item { SectionHeader(stringResource(R.string.sync_and_health), stringResource(R.string.data_destination)) }
        item {
            SettingsGroup {
                SettingSwitchRow(Icons.Outlined.Sync, stringResource(R.string.automatic_sync), stringResource(R.string.automatic_sync_desc), s.automaticSync, s.savedScale != null, setAutoSync)
                GroupDivider()
                HealthConnectRow(healthState) {
                    permissionDialog = PermissionKind.HEALTH
                }
            }
        }
        item { SectionHeader(stringResource(R.string.appearance), stringResource(R.string.make_it_yours)) }
        item {
            SettingsGroup {
                ListRow(Icons.Outlined.Palette, stringResource(R.string.theme), stringResource(R.string.dynamic_color_desc))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = s.themeMode == mode,
                            onClick = { vm.setTheme(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        ) { Text(stringResource(when (mode) { ThemeMode.SYSTEM -> R.string.system_default; ThemeMode.LIGHT -> R.string.light; ThemeMode.DARK -> R.string.dark })) }
                    }
                }
                GroupDivider()
                ListRow(
                    Icons.Outlined.Language,
                    stringResource(R.string.language),
                    languageLabel(s.languageMode),
                    trailing = { Icon(Icons.Outlined.ChevronRight, null) },
                    onClick = { showLanguageDialog = true },
                )
            }
        }
        item { SectionHeader(stringResource(R.string.privacy_and_about), stringResource(R.string.transparency_matters)) }
        item {
            SettingsGroup {
                ListRow(
                    Icons.Outlined.Devices,
                    stringResource(R.string.compatibility_title),
                    stringResource(R.string.compatibility_settings_body),
                    trailing = { Icon(Icons.Outlined.ChevronRight, null) },
                    onClick = openCompatibility,
                )
                GroupDivider()
                ListRow(Icons.Outlined.Shield, stringResource(R.string.privacy_title), stringResource(R.string.privacy_short), trailing = { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary) })
                GroupDivider()
                ListRow(Icons.Outlined.Info, stringResource(R.string.about), "${stringResource(R.string.app_name)} · ${stringResource(R.string.version, BuildConfig.VERSION_NAME)}", trailing = { Text(stringResource(R.string.open_source), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) })
            }
        }
        item { SectionHeader(stringResource(R.string.developer), stringResource(R.string.alpware_studio)) }
        item {
            SettingsGroup {
                ListRow(Icons.Outlined.Language, stringResource(R.string.website), stringResource(R.string.alpware_studio), trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) }, onClick = { uriHandler.openUri(STUDIO_WEBSITE) })
                GroupDivider()
                ListRow(Icons.Outlined.Email, stringResource(R.string.contact), "contact@alpwarestudio.com", trailing = { Icon(Icons.Outlined.ChevronRight, null) }, onClick = { uriHandler.openUri(STUDIO_EMAIL) })
                GroupDivider()
                ListRow(Icons.Outlined.Apps, stringResource(R.string.other_apps), stringResource(R.string.discover_our_apps), trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) }, onClick = { uriHandler.openUri(STUDIO_APPS) })
            }
        }
    }

    permissionDialog?.let { kind ->
        PermissionDialog(
            kind = kind,
            onDismiss = { permissionDialog = null },
            onContinue = {
                permissionDialog = null
                when (kind) {
                    PermissionKind.HEALTH -> if (health.availability == HealthConnectClient.SDK_AVAILABLE) {
                        healthPermissionLauncher.launch(vm.healthPermissionsFor(s.savedScale))
                    }
                    PermissionKind.BLUETOOTH -> bluetoothPermissionLauncher.launch(
                        if (Build.VERSION.SDK_INT >= 31) {
                            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    )
                    PermissionKind.BLUETOOTH_OFF -> bluetoothSettingsLauncher.launch(
                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    )
                    PermissionKind.HEALTH_UNAVAILABLE -> Unit
                }
            },
        )
    }
    if (showLanguageDialog) {
        LanguageDialog(
            selected = s.languageMode,
            onDismiss = { showLanguageDialog = false },
            onSelect = { vm.setLanguage(it); showLanguageDialog = false },
        )
    }
    if (showAutoSyncBluetoothWarning) {
        AlertDialog(
            onDismissRequest = { showAutoSyncBluetoothWarning = false },
            icon = { Icon(Icons.Outlined.BluetoothDisabled, null) },
            title = { Text(stringResource(R.string.auto_sync_bluetooth_title)) },
            text = { Text(stringResource(R.string.auto_sync_bluetooth_body)) },
            confirmButton = {
                Button(onClick = {
                    showAutoSyncBluetoothWarning = false
                    bluetoothSettingsLauncher.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }) { Text(stringResource(R.string.open_bluetooth_settings)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAutoSyncBluetoothWarning = false
                    vm.setAutomaticSync(true)
                }) { Text(stringResource(R.string.enable_anyway)) }
            },
            shape = MaterialTheme.shapes.extraLarge,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompatibilityScreen(onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compatibility_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.compatibility_intro),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                CompatibilityDeviceCard(
                    title = "Xiaomi Mi Smart Scale 2",
                    subtitle = "XMTZC04HM · MI SCALE2",
                    status = stringResource(R.string.supported),
                    supported = true,
                    details = listOf(
                        stringResource(R.string.compatibility_weight),
                        stringResource(R.string.compatibility_manual),
                        stringResource(R.string.compatibility_automatic),
                        stringResource(R.string.compatibility_verified),
                    ),
                )
            }
            item {
                CompatibilityDeviceCard(
                    title = stringResource(R.string.other_xiaomi_scales),
                    subtitle = "MIBCS · MIBFS · MI_SCALE*",
                    status = stringResource(R.string.experimental),
                    supported = false,
                    details = listOf(
                        stringResource(R.string.compatibility_detected),
                        stringResource(R.string.compatibility_not_verified),
                    ),
                )
            }
            item {
                ListRow(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.other_ble_scales),
                    body = stringResource(R.string.other_ble_scales_body),
                    container = MaterialTheme.colorScheme.surfaceContainerLow,
                )
            }
        }
    }
}

@Composable
private fun CompatibilityDeviceCard(
    title: String,
    subtitle: String,
    status: String,
    supported: Boolean,
    details: List<String>,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (supported) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(status, supported)
            }
            HorizontalDivider()
            details.forEach { detail ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (supported) Icons.Rounded.CheckCircle else Icons.Outlined.Science,
                        null,
                        Modifier.size(19.dp),
                        tint = if (supported) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(detail, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun HealthConnectRow(state: HealthPermissionState, onGrant: () -> Unit) {
    ListRow(
        icon = Icons.Outlined.FavoriteBorder,
        title = stringResource(R.string.health_connect),
        body = stringResource(when (state) {
            HealthPermissionState.CHECKING -> R.string.checking_permissions
            HealthPermissionState.READY -> R.string.health_connected_desc
            HealthPermissionState.REQUIRED -> R.string.health_permission_required_desc
            HealthPermissionState.UNAVAILABLE -> R.string.health_connect_unavailable
        }),
        trailing = {
            when (state) {
                HealthPermissionState.CHECKING -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                HealthPermissionState.READY -> Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary)
                HealthPermissionState.REQUIRED -> FilledTonalButton(onClick = onGrant, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(stringResource(R.string.allow)) }
                HealthPermissionState.UNAVAILABLE -> Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
private fun PermissionDialog(kind: PermissionKind, onDismiss: () -> Unit, onContinue: () -> Unit) {
    val icon = when (kind) {
        PermissionKind.BLUETOOTH -> Icons.Outlined.Bluetooth
        PermissionKind.BLUETOOTH_OFF -> Icons.Outlined.BluetoothDisabled
        PermissionKind.HEALTH, PermissionKind.HEALTH_UNAVAILABLE -> Icons.Outlined.HealthAndSafety
    }
    val title = when (kind) {
        PermissionKind.BLUETOOTH -> R.string.bluetooth_permission_title
        PermissionKind.BLUETOOTH_OFF -> R.string.bluetooth_off_title
        PermissionKind.HEALTH -> R.string.health_permission_title
        PermissionKind.HEALTH_UNAVAILABLE -> R.string.health_unavailable_title
    }
    val body = when (kind) {
        PermissionKind.BLUETOOTH -> R.string.bluetooth_permission_dialog_body
        PermissionKind.BLUETOOTH_OFF -> R.string.bluetooth_off_measurement_body
        PermissionKind.HEALTH -> R.string.health_permission_dialog_body
        PermissionKind.HEALTH_UNAVAILABLE -> R.string.health_unavailable_dialog_body
    }
    val actionable = kind != PermissionKind.HEALTH_UNAVAILABLE
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
        },
        title = { Text(stringResource(title), textAlign = TextAlign.Center) },
        text = { Text(stringResource(body), textAlign = TextAlign.Center) },
        confirmButton = {
            Button(onClick = if (actionable) onContinue else onDismiss) {
                Text(stringResource(when {
                    !actionable -> R.string.close_label
                    kind == PermissionKind.BLUETOOTH_OFF -> R.string.open_bluetooth_settings
                    else -> R.string.continue_label
                }))
            }
        },
        dismissButton = if (actionable) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.not_now)) } }
        } else null,
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun LanguageDialog(selected: LanguageMode, onDismiss: () -> Unit, onSelect: (LanguageMode) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Language, null) },
        title = { Text(stringResource(R.string.choose_language)) },
        text = {
            Column {
                LanguageMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onSelect(mode) }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == mode, onClick = { onSelect(mode) })
                        Spacer(Modifier.width(10.dp))
                        Text(languageLabel(mode), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow),
        content = content,
    )
}

@Composable
private fun SettingSwitchRow(icon: ImageVector, title: String, body: String, checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    ListRow(icon, title, body, trailing = { Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled) })
}

@Composable
private fun ListRow(
    icon: ImageVector,
    title: String,
    body: String,
    trailing: @Composable (() -> Unit)? = null,
    container: Color = Color.Transparent,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(container)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.let { Spacer(Modifier.width(12.dp)); it() }
    }
}

@Composable
private fun languageLabel(mode: LanguageMode): String = stringResource(
    when (mode) {
        LanguageMode.SYSTEM -> R.string.language_system
        LanguageMode.TURKISH -> R.string.turkish
        LanguageMode.ENGLISH -> R.string.english
    }
)

@Composable
private fun IconBadge(icon: ImageVector, tint: Color, container: Color) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun StatusPill(label: String, active: Boolean) {
    val background = if (active) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = .8f)
    Row(Modifier.clip(CircleShape).background(background).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
        Spacer(Modifier.width(7.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StepList(steps: List<Triple<ImageVector, Int, Int>>) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        steps.forEachIndexed { index, step ->
            ListRow(step.first, "${index + 1}. ${stringResource(step.second)}", stringResource(step.third))
            if (index < steps.lastIndex) GroupDivider()
        }
    }
}

@Composable
private fun PrivacyBanner() {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.tertiaryContainer).padding(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(R.string.private_local_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(stringResource(R.string.private_local_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = .78f))
        }
    }
}

@Composable
private fun GroupDivider() = HorizontalDivider(Modifier.padding(start = 80.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))

@Composable
private fun InfoValue(label: String, value: String, alignment: Alignment.Horizontal = Alignment.Start) {
    Column(horizontalAlignment = alignment) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = .7f))
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun supportLabel(level: SupportLevel): String = stringResource(
    when (level) {
        SupportLevel.MAINTAINER_TESTED -> R.string.maintainer_tested
        SupportLevel.COMMUNITY_VERIFIED -> R.string.community_verified
        SupportLevel.EXPERIMENTAL -> R.string.experimental
        SupportLevel.UNKNOWN -> R.string.unknown
    }
)

@Composable
private fun signalLabel(rssi: Int): String = stringResource(
    when {
        rssi == Int.MIN_VALUE -> R.string.signal_unknown
        rssi >= -60 -> R.string.signal_strong
        rssi >= -75 -> R.string.signal_good
        else -> R.string.signal_weak
    }
)

private fun isBluetoothEnabled(context: android.content.Context): Boolean = try {
    if (Build.VERSION.SDK_INT >= 31 &&
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
        PackageManager.PERMISSION_GRANTED
    ) return false
    context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
} catch (_: SecurityException) {
    false
}
