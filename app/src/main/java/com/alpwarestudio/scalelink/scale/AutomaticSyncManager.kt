package com.alpwarestudio.scalelink.scale

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.work.WorkManager
import com.alpwarestudio.scalelink.data.SettingsRepository
import com.alpwarestudio.scalelink.model.ScaleDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

internal enum class PresenceApi { API_36, API_31_TO_35, FILTERED_PENDING_INTENT }

internal fun presenceApiFor(sdk: Int, companionFeatureAvailable: Boolean): PresenceApi = when {
    sdk >= 36 && companionFeatureAvailable -> PresenceApi.API_36
    sdk >= 31 && companionFeatureAvailable -> PresenceApi.API_31_TO_35
    else -> PresenceApi.FILTERED_PENDING_INTENT
}

/** Owns companion association and presence registration; it never keeps an app component alive. */
class AutomaticSyncManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scaleRepository: ScaleRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val companionManager: CompanionDeviceManager?
        get() = context.getSystemService(CompanionDeviceManager::class.java)
    private val pendingIntentMonitor = PendingIntentPresenceMonitor(context)
    private val associationRequestChannel = Channel<IntentSender>(Channel.BUFFERED)
    val associationRequests: Flow<IntentSender> = associationRequestChannel.receiveAsFlow()

    suspend fun restoreIfEnabled() {
        val current = settings.settings.first()
        if (!current.automaticSync) return
        val address = current.savedScaleAddress
        if (address == null) {
            settings.setAutomaticSync(false)
            return
        }
        val device = scaleRepository.savedIdentity(address, current.savedScaleName ?: "MI SCALE2")
        runCatching { requestEnable(device) }
            .onFailure { settings.setAutomaticSync(false) }
    }

    suspend fun requestEnable(device: ScaleDevice) {
        requireBluetoothPermissions()
        when (selectedApi()) {
            PresenceApi.FILTERED_PENDING_INTENT -> enableFallback(device.address)
            PresenceApi.API_36, PresenceApi.API_31_TO_35 -> {
                val manager = companionManager ?: return enableFallback(device.address)
                val existing = findAssociation(manager, device.address)
                if (existing != null) {
                    activateCompanionObservation(manager, device.address, existing)
                } else {
                    requestAssociation(manager, device)
                }
            }
        }
    }

    suspend fun completeAssociation(address: String) {
        if (Build.VERSION.SDK_INT >= 33) return
        val manager = companionManager ?: return
        val association = findAssociation(manager, address) ?: return
        activateCompanionObservation(manager, address, association)
    }

    suspend fun disable(address: String?) {
        settings.setAutomaticSync(false)
        WorkManager.getInstance(context).cancelUniqueWork(AutomaticSyncWorker.WORK_NAME)
        pendingIntentMonitor.stop()
        address?.let { stopCompanionObservation(it) }
        scaleRepository.disconnectActiveDriver()
    }

    suspend fun forget(address: String?) {
        disable(address)
        if (address == null || Build.VERSION.SDK_INT < 31) return
        val manager = companionManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                findAssociation(manager, address)?.let { manager.disassociate(it.id) }
            } else {
                @Suppress("DEPRECATION")
                if (manager.associations.any { it.equals(address, true) }) manager.disassociate(address)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestAssociation(manager: CompanionDeviceManager, device: ScaleDevice) {
        val filter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(ScanFilter.Builder().setDeviceAddress(device.address).build())
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(true)
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                associationRequestChannel.trySend(intentSender)
            }

            @Deprecated("Required only for Android 12 and 12L")
            override fun onDeviceFound(intentSender: IntentSender) {
                associationRequestChannel.trySend(intentSender)
            }

            @RequiresApi(33)
            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                scope.launch {
                    activateCompanionObservation(
                        manager,
                        device.address,
                        AssociationRef(associationInfo.id),
                    )
                }
            }

            override fun onFailure(error: CharSequence?) = Unit
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                manager.associate(request, Executor { it.run() }, callback)
            } else {
                @Suppress("DEPRECATION")
                manager.associate(request, callback, null)
            }
        } catch (_: SecurityException) {
            // A revoked runtime permission must leave automatic sync disabled.
        }
    }

    private suspend fun activateCompanionObservation(
        manager: CompanionDeviceManager,
        address: String,
        association: AssociationRef,
    ) {
        val started = runCatching {
            when {
                Build.VERSION.SDK_INT >= 36 && hasCompanionFeature() ->
                    startObservationApi36(manager, association.id)
                Build.VERSION.SDK_INT >= 31 && hasCompanionFeature() ->
                    startObservationLegacy(manager, address)
                else -> return enableFallback(address)
            }
        }.isSuccess
        if (started) settings.setAutomaticSync(true) else enableFallback(address)
    }

    private suspend fun stopCompanionObservation(address: String) {
        if (Build.VERSION.SDK_INT < 31 || !hasCompanionFeature()) return
        val manager = companionManager ?: return
        val association = findAssociation(manager, address) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                stopObservationApi36(manager, association.id)
            } else {
                stopObservationLegacy(manager, address)
            }
        }
    }

    @RequiresApi(36)
    private fun startObservationApi36(manager: CompanionDeviceManager, associationId: Int) {
        manager.startObservingDevicePresence(
            ObservingDevicePresenceRequest.Builder().setAssociationId(associationId).build()
        )
    }

    @RequiresApi(36)
    private fun stopObservationApi36(manager: CompanionDeviceManager, associationId: Int) {
        manager.stopObservingDevicePresence(
            ObservingDevicePresenceRequest.Builder().setAssociationId(associationId).build()
        )
    }

    @RequiresApi(31)
    @Suppress("DEPRECATION")
    private fun startObservationLegacy(manager: CompanionDeviceManager, address: String) =
        manager.startObservingDevicePresence(address)

    @RequiresApi(31)
    @Suppress("DEPRECATION")
    private fun stopObservationLegacy(manager: CompanionDeviceManager, address: String) =
        manager.stopObservingDevicePresence(address)

    private suspend fun enableFallback(address: String) {
        if (pendingIntentMonitor.start(address)) settings.setAutomaticSync(true)
    }

    private fun selectedApi() = presenceApiFor(Build.VERSION.SDK_INT, hasCompanionFeature())

    private fun hasCompanionFeature() = context.packageManager.hasSystemFeature(
        PackageManager.FEATURE_COMPANION_DEVICE_SETUP
    )

    private fun requireBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) throw SecurityException("Bluetooth permissions are missing")
        } else if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Location permission is missing")
        }
    }

    @Suppress("DEPRECATION")
    private fun findAssociation(manager: CompanionDeviceManager, address: String): AssociationRef? =
        if (Build.VERSION.SDK_INT >= 33) {
            manager.myAssociations.firstOrNull {
                it.deviceMacAddress?.toString()?.equals(address, true) == true
            }?.let { AssociationRef(it.id) }
        } else {
            manager.associations.firstOrNull { it.equals(address, true) }?.let { AssociationRef(-1) }
        }

    private data class AssociationRef(val id: Int)
}

internal class PendingIntentPresenceMonitor(private val context: Context) {
    private val scanner: BluetoothLeScanner?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    private val callbackIntent: PendingIntent
        get() = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, PendingIntentScanReceiver::class.java).setAction(ACTION_SCALE_FOUND),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        )

    @SuppressLint("MissingPermission")
    fun start(address: String): Boolean = try {
        val filter = ScanFilter.Builder().setDeviceAddress(address).build()
        scanner?.startScan(
            listOf(filter),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(),
            callbackIntent,
        ) == 0
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        runCatching { scanner?.stopScan(callbackIntent) }
        callbackIntent.cancel()
    }

    companion object {
        const val ACTION_SCALE_FOUND = "com.alpwarestudio.scalelink.action.AUTOMATIC_SCALE_FOUND"
        private const val REQUEST_CODE = 2301
    }
}
