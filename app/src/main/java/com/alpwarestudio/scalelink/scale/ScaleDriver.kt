package com.alpwarestudio.scalelink.scale

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanResult
import kotlinx.coroutines.flow.Flow
import com.alpwarestudio.scalelink.model.ScaleCapabilities
import com.alpwarestudio.scalelink.model.ScaleDevice
import com.alpwarestudio.scalelink.model.ScaleMeasurement

interface ScaleDriverFactory {
    fun identify(result: ScanResult): ScaleDevice?
    fun supports(identity: ScaleDevice): Boolean
    fun capabilities(identity: ScaleDevice): ScaleCapabilities
    fun create(device: BluetoothDevice, identity: ScaleDevice): ScaleDriver
}

interface ScaleDriver {
    val identity: ScaleDevice
    val capabilities: ScaleCapabilities
    fun measurements(): Flow<ScaleMeasurement>
    suspend fun connect()
    suspend fun disconnect()
}

class ScaleDriverRegistry(private val factories: List<ScaleDriverFactory>) {
    fun identify(result: ScanResult): Pair<ScaleDevice, ScaleDriverFactory>? =
        factories.firstNotNullOfOrNull { factory ->
            factory.identify(result)?.let { it to factory }
        }

    fun capabilities(identity: ScaleDevice): ScaleCapabilities =
        requireNotNull(factories.firstOrNull { it.supports(identity) }) { "No driver for ${identity.model}" }
            .capabilities(identity)

    fun create(device: BluetoothDevice, identity: ScaleDevice): ScaleDriver =
        requireNotNull(factories.firstOrNull { it.supports(identity) }) { "No driver for ${identity.model}" }
            .create(device, identity)
}
