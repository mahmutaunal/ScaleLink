package com.alpwarestudio.scalelink.scale

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alpwarestudio.scalelink.ScaleLinkApplication
import kotlinx.coroutines.flow.first

/** Receives only results matching the exact saved MAC filter registered with Bluetooth. */
class PendingIntentScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PendingIntentPresenceMonitor.ACTION_SCALE_FOUND) return
        if (intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0) != 0) return
        val results = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(
                BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT,
                ScanResult::class.java,
            )
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT)
        }.orEmpty()
        val address = results.firstOrNull()?.device?.address ?: return
        val request = OneTimeWorkRequestBuilder<AutomaticSyncWorker>()
            .setInputData(workDataOf(AutomaticSyncWorker.KEY_ADDRESS to address))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            AutomaticSyncWorker.WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}

/** Fallback execution host for Android builds without companion presence support. */
class AutomaticSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val address = inputData.getString(KEY_ADDRESS) ?: return Result.failure()
        val container = (applicationContext as ScaleLinkApplication).container
        val current = container.settingsRepository.settings.first()
        if (!current.automaticSync || !address.equals(current.savedScaleAddress, true)) {
            return Result.success()
        }
        container.automaticMeasurementSession.run(address)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "automatic-scale-measurement"
        const val KEY_ADDRESS = "scale_address"
    }
}
