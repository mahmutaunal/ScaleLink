package com.alpwarestudio.scalelink.scale.xiaomi

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanResult
import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import com.alpwarestudio.scalelink.model.ScaleCapabilities
import com.alpwarestudio.scalelink.model.ScaleDevice
import com.alpwarestudio.scalelink.model.ScaleMeasurement
import com.alpwarestudio.scalelink.model.SupportLevel
import com.alpwarestudio.scalelink.scale.ScaleDriver
import com.alpwarestudio.scalelink.scale.ScaleDriverFactory
import android.os.Handler
import android.os.Looper
import java.time.LocalDateTime
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MiSmartScale2DriverFactory : ScaleDriverFactory {
    override fun identify(result: ScanResult): ScaleDevice? {
        val name = result.scanRecord?.deviceName
            ?: if (
                android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
                androidx.core.content.ContextCompat.checkSelfPermission(
                    AppContextHolder.context,
                    android.Manifest.permission.BLUETOOTH_CONNECT
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    result.device.name
                } catch (_: SecurityException) {
                    null
                }
            } else {
                null
            }
            ?: return null
        val normalized = name.uppercase()
        if (normalized != "MI SCALE2" && !normalized.startsWith("MI_SCALE") && normalized != "MIBCS" && normalized != "MIBFS") return null
        return ScaleDevice(
            address = result.device.address,
            name = name,
            manufacturer = "Xiaomi",
            model = if (normalized == "MI SCALE2") "Mi Smart Scale 2" else name,
            supportLevel = if (normalized == "MI SCALE2") SupportLevel.MAINTAINER_TESTED else SupportLevel.EXPERIMENTAL,
            rssi = result.rssi,
        )
    }

    override fun supports(identity: ScaleDevice): Boolean =
        identity.manufacturer.equals("Xiaomi", ignoreCase = true)

    override fun capabilities(identity: ScaleDevice): ScaleCapabilities =
        ScaleCapabilities(weight = true, automaticSync = true)

    override fun create(device: BluetoothDevice, identity: ScaleDevice): ScaleDriver =
        MiSmartScale2Driver(device, identity)
}

/**
 * Xiaomi Mi Smart Scale 2 GATT driver.
 *
 * The driver deliberately publishes only values emitted by the scale. It does not estimate body
 * composition from user attributes. The weight-only XMTZC04HM path is the initial maintainer target and requires physical-device verification before being marked stable.
 */
@SuppressLint("MissingPermission")
class MiSmartScale2Driver(
    private val bluetoothDevice: BluetoothDevice,
    override val identity: ScaleDevice,
) : ScaleDriver {
    override val capabilities = ScaleCapabilities(weight = true, automaticSync = true)
    private val output = MutableSharedFlow<ScaleMeasurement>(extraBufferCapacity = 8)
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null

    override fun measurements(): Flow<ScaleMeasurement> = output.asSharedFlow()

    override suspend fun connect() = suspendCancellableCoroutine { continuation ->
        var resumed = false
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!resumed) {
                        resumed =
                            true; continuation.resumeWithException(IllegalStateException("GATT error $status"))
                    }
                    g.close(); return
                }
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> g.discoverServices()
                    BluetoothProfile.STATE_DISCONNECTED -> if (!resumed) {
                        resumed =
                            true; continuation.resumeWithException(IllegalStateException("Scale disconnected"))
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!resumed) {
                        resumed =
                            true; continuation.resumeWithException(IllegalStateException("Service discovery failed: $status"))
                    }
                    return
                }
                runCatching { initialise(g) }
                    .onSuccess {
                        if (!resumed) {
                            resumed = true; continuation.resume(Unit)
                        }
                    }
                    .onFailure {
                        if (!resumed) {
                            resumed = true; continuation.resumeWithException(it)
                        }
                    }
            }

            @Deprecated("Kept for Android versions before API 33")
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                handleFrame(characteristic.value ?: return)
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                handleFrame(value)
            }
        }
        gatt = bluetoothDevice.connectGatt(
            AppContextHolder.context,
            false,
            callback,
            BluetoothDevice.TRANSPORT_LE
        )
        continuation.invokeOnCancellation {
            handler.removeCallbacksAndMessages(null)
            runCatching { gatt?.disconnect(); gatt?.close() }; gatt = null
        }
    }

    override suspend fun disconnect() {
        handler.removeCallbacksAndMessages(null)
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun initialise(g: BluetoothGatt) {
        val service = g.getService(SERVICE_WEIGHT) ?: g.getService(SERVICE_BODY)
        ?: error("Compatible Xiaomi scale service not found")
        val history = service.getCharacteristic(CHAR_HISTORY)
        history?.let { enableNotifications(g, it) }
        service.getCharacteristic(CHAR_WEIGHT)?.let { enableNotifications(g, it) }

        // Android's BluetoothGatt allows only one ATT operation at a time. Xiaomi firmware is also
        // sensitive to command order, so setup writes are deliberately spaced instead of fired in
        // one burst. Live frames can still arrive as soon as notifications are enabled.
        service.getCharacteristic(CHAR_CURRENT_TIME)?.let { timeChar ->
            handler.postDelayed(
                { if (gatt === g) write(g, timeChar, currentTimePayload()) },
                350L
            )
        }
        history?.let { h ->
            handler.postDelayed({
                if (gatt !== g) return@postDelayed
                write(
                    g,
                    h,
                    byteArrayOf(0x01, 0x96.toByte(), 0x8A.toByte(), 0xBD.toByte(), 0x62)
                )
            }, 700L)
            handler.postDelayed({
                if (gatt !== g) return@postDelayed
                write(
                    g,
                    h,
                    byteArrayOf(0x01, 0xFF.toByte(), 0xFF.toByte(), 0x00, 0x01)
                )
            }, 1_050L)
            handler.postDelayed({ if (gatt === g) write(g, h, byteArrayOf(0x02)) }, 1_400L)
        }
    }

    private fun handleFrame(data: ByteArray) {
        val frames = when (data.size) {
            26 -> listOf(data.copyOfRange(0, 13), data.copyOfRange(13, 26))
            else -> listOf(data)
        }
        frames.forEach { frame ->
            val parsed = when (frame.size) {
                13 -> MiScaleProtocol.parseLive13(frame)
                10 -> MiScaleProtocol.parseHistory10(frame)
                else -> null
            } ?: return@forEach
            output.tryEmit(ScaleMeasurement(identity, parsed.instant, weightKg = parsed.kilograms))
        }
    }

    private fun enableNotifications(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(c, true)
        c.getDescriptor(CCCD)?.let { descriptor ->
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION") g.writeDescriptor(descriptor)
        }
    }

    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, payload: ByteArray) {
        c.value = payload
        @Suppress("DEPRECATION") g.writeCharacteristic(c)
    }

    private fun currentTimePayload(): ByteArray {
        val now = LocalDateTime.now()
        return byteArrayOf(
            (now.year and 0xFF).toByte(),
            ((now.year shr 8) and 0xFF).toByte(),
            now.monthValue.toByte(),
            now.dayOfMonth.toByte(),
            now.hour.toByte(),
            now.minute.toByte(),
            now.second.toByte(),
            0,
            0,
            1,
        )
    }

    companion object {
        private val SERVICE_WEIGHT = uuid16(0x181D)
        private val SERVICE_BODY = uuid16(0x181B)
        private val CHAR_CURRENT_TIME = uuid16(0x2A2B)
        private val CHAR_WEIGHT = uuid16(0x2A9D)
        private val CHAR_HISTORY = UUID.fromString("00002a2f-0000-3512-2118-0009af100700")
        private val CCCD = uuid16(0x2902)
        private fun uuid16(value: Int) =
            UUID.fromString("0000%04x-0000-1000-8000-00805f9b34fb".format(value))
    }
}

/** Internal application context bridge used by driver instances created outside Android components. */
@SuppressLint("StaticFieldLeak")
internal object AppContextHolder {
    lateinit var context: Context
}
