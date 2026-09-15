package com.alpwarestudio.scalelink.scale

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class BleScaleScanner(private val context: Context) {
    private val adapter: BluetoothAdapter? get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    @SuppressLint("MissingPermission")
    fun scan(scanMode: Int = ScanSettings.SCAN_MODE_LOW_LATENCY): Flow<ScanResult> = callbackFlow {
        if (!hasScanPermission()) {
            close(SecurityException("BLUETOOTH_SCAN permission is missing"))
            return@callbackFlow
        }
        val scanner = adapter?.bluetoothLeScanner
            ?: run { close(IllegalStateException("Bluetooth LE scanner unavailable")); return@callbackFlow }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result)
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("BLE scan failed: $errorCode"))
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(scanMode).build(), callback)
        awaitClose { scanner.stopScan(callback) }
    }

    private fun hasScanPermission(): Boolean = if (android.os.Build.VERSION.SDK_INT >= 31) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }
}
