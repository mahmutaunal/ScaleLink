package com.alpwarestudio.scalelink.scale

import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import androidx.annotation.RequiresApi
import com.alpwarestudio.scalelink.ScaleLinkApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** System-bound only while the associated scale is present; this is never a started service. */
@RequiresApi(31)
class ScaleCompanionDeviceService : CompanionDeviceService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var measurementJob: Job? = null
    private val container get() = (application as ScaleLinkApplication).container

    @Deprecated("Compatibility callback for Android 12 and 12L")
    override fun onDeviceAppeared(address: String) = startSession(address)

    @Deprecated("Compatibility callback for Android 13 through 15")
    @RequiresApi(33)
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        associationInfo.deviceMacAddress?.toString()?.let(::startSession)
    }

    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (Build.VERSION.SDK_INT < 36) return
        if (event.event != DevicePresenceEvent.EVENT_BLE_APPEARED &&
            event.event != DevicePresenceEvent.EVENT_BT_CONNECTED
        ) return
        val manager = getSystemService(CompanionDeviceManager::class.java)
        manager.myAssociations.firstOrNull { it.id == event.associationId }
            ?.deviceMacAddress?.toString()?.let(::startSession)
    }

    @Deprecated("Compatibility callback for Android 12 and 12L")
    override fun onDeviceDisappeared(address: String) = stopSession()

    @Deprecated("Compatibility callback for Android 13 through 15")
    @RequiresApi(33)
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) = stopSession()

    private fun startSession(address: String) {
        if (measurementJob?.isActive == true) return
        measurementJob = scope.launch { container.automaticMeasurementSession.run(address) }
    }

    private fun stopSession() {
        measurementJob?.cancel()
        measurementJob = null
    }

    override fun onDestroy() {
        stopSession()
        scope.cancel()
        super.onDestroy()
    }
}
