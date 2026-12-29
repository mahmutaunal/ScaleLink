package com.alpwarestudio.scalelink.scale

import android.annotation.SuppressLint
import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.alpwarestudio.scalelink.data.SettingsRepository
import com.alpwarestudio.scalelink.health.HealthConnectRepository
import com.alpwarestudio.scalelink.model.ScaleDevice
import com.alpwarestudio.scalelink.model.ScaleMeasurement
import com.alpwarestudio.scalelink.model.SupportLevel
import com.alpwarestudio.scalelink.scale.xiaomi.AppContextHolder

sealed interface MeasureState {
    data object Idle : MeasureState;
    data object Waiting : MeasureState;
    data class Success(val measurement: ScaleMeasurement) : MeasureState;
    data class Error(val message: String) : MeasureState
}

/** Coordinates scanning, a selected driver, duplicate prevention, and Health Connect writes. */
class ScaleRepository(
    private val context: Context,
    private val scanner: BleScaleScanner,
    private val registry: ScaleDriverRegistry,
    private val health: HealthConnectRepository,
    private val settings: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _scanResults = MutableStateFlow<List<ScaleDevice>>(emptyList())
    val scanResults: StateFlow<List<ScaleDevice>> = _scanResults.asStateFlow()
    private val _measureState = MutableStateFlow<MeasureState>(MeasureState.Idle)
    val measureState: StateFlow<MeasureState> = _measureState.asStateFlow()
    private var scanJob: Job? = null
    private var activeDriver: ScaleDriver? = null
    private var activeMeasurementJob: Job? = null
    private val measurementMutex = Mutex()

    init {
        AppContextHolder.context = context.applicationContext
    }

    fun startScan() {
        scanJob?.cancel(); _scanResults.value = emptyList()
        scanJob = scope.launch {
            scanner.scan().collect { result ->
                val identified = registry.identify(result)?.first ?: return@collect
                val merged = _scanResults.value.associateBy { it.address }.toMutableMap()
                merged[identified.address] = identified
                _scanResults.value = merged.values.sortedByDescending { it.rssi }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel(); scanJob = null
    }

    suspend fun add(device: ScaleDevice) {
        settings.saveScale(device.address, device.name)
        stopScan()
    }

    suspend fun forget() {
        disconnectActiveDriver()
        settings.forgetScale()
        _measureState.value = MeasureState.Idle
    }

    @SuppressLint("MissingPermission")
    fun measure(saved: ScaleDevice) {
        scope.launch {
            runCatching { measureOnce(saved) }.onFailure {
                _measureState.value = MeasureState.Error(it.message ?: "Could not connect to scale")
            }
        }
    }

    suspend fun measureAutomatically(address: String) {
        val current = settings.settings.first()
        val savedAddress = current.savedScaleAddress ?: return
        if (!current.automaticSync || !address.equals(savedAddress, ignoreCase = true)) return
        // MacAddress.toString() is lowercase, but getRemoteDevice() only accepts uppercase.
        val identity = savedIdentity(savedAddress, current.savedScaleName ?: "MI SCALE2")
        try {
            measureOnce(identity)
        } catch (error: Exception) {
            _measureState.value = MeasureState.Error(
                error.message ?: "Automatic measurement failed"
            )
            throw error
        }
    }

    private suspend fun measureOnce(saved: ScaleDevice) = measurementMutex.withLock {
        requireBluetoothConnectPermission()
        _measureState.value = MeasureState.Waiting
        val manager = requireNotNull(context.getSystemService(BluetoothManager::class.java))
        val adapter = requireNotNull(manager.adapter) { "Bluetooth is unavailable" }
        val remote = try {
            adapter.getRemoteDevice(saved.address)
        } catch (error: SecurityException) {
            throw SecurityException("BLUETOOTH_CONNECT permission is missing", error)
        }
        val driver = registry.create(remote, saved)
        val ownerJob = currentCoroutineContext()[Job]
        activeMeasurementJob = ownerJob
        activeDriver = driver
        try {
            val measurement = coroutineScope {
                val pendingMeasurement = async { driver.measurements().first() }
                driver.connect()
                pendingMeasurement.await()
            }
            val fingerprint = measurement.fingerprint()
            if (!settings.isLastMeasurement(fingerprint)) {
                health.write(measurement).getOrThrow()
                settings.rememberMeasurement(fingerprint)
            }
            _measureState.value = MeasureState.Success(measurement)
        } finally {
            runCatching { driver.disconnect() }
            if (activeDriver === driver) activeDriver = null
            if (activeMeasurementJob === ownerJob) activeMeasurementJob = null
        }
    }

    suspend fun disconnectActiveDriver() {
        val caller = currentCoroutineContext()[Job]
        activeMeasurementJob?.takeIf { it !== caller }?.cancel()
        val driver = activeDriver ?: return
        runCatching { driver.disconnect() }
        if (activeDriver === driver) activeDriver = null
    }

    private fun requireBluetoothConnectPermission() {
        if (Build.VERSION.SDK_INT >= 31 &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) throw SecurityException("BLUETOOTH_CONNECT permission is missing")
    }

    fun capabilitiesFor(device: ScaleDevice) = registry.capabilities(device)

    fun savedIdentity(address: String, name: String): ScaleDevice = ScaleDevice(
        address,
        name,
        "Xiaomi",
        if (name.equals("MI SCALE2", true)) "Mi Smart Scale 2" else name,
        SupportLevel.MAINTAINER_TESTED
    )
}
