package com.alpwarestudio.scalelink.di

import android.content.Context
import com.alpwarestudio.scalelink.data.SettingsRepository
import com.alpwarestudio.scalelink.health.HealthConnectRepository
import com.alpwarestudio.scalelink.scale.BleScaleScanner
import com.alpwarestudio.scalelink.scale.BluetoothStateMonitor
import com.alpwarestudio.scalelink.scale.AutomaticMeasurementSession
import com.alpwarestudio.scalelink.scale.AutomaticSyncManager
import com.alpwarestudio.scalelink.scale.ScaleDriverRegistry
import com.alpwarestudio.scalelink.scale.ScaleRepository
import com.alpwarestudio.scalelink.scale.xiaomi.MiSmartScale2DriverFactory

/**
 * Composition root for app-wide dependencies.
 * Keeping object creation here makes dependencies explicit without adding a DI framework.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val settingsRepository = SettingsRepository(appContext)
    val healthConnectRepository = HealthConnectRepository(appContext)
    val scanner = BleScaleScanner(appContext)
    val bluetoothStateMonitor = BluetoothStateMonitor(appContext)
    val driverRegistry = ScaleDriverRegistry(listOf(MiSmartScale2DriverFactory()))
    val scaleRepository = ScaleRepository(appContext, scanner, driverRegistry, healthConnectRepository, settingsRepository)
    internal val automaticMeasurementSession = AutomaticMeasurementSession(
        measure = scaleRepository::measureAutomatically,
        cleanup = scaleRepository::disconnectActiveDriver,
    )
    val automaticSyncManager = AutomaticSyncManager(appContext, settingsRepository, scaleRepository)
}
