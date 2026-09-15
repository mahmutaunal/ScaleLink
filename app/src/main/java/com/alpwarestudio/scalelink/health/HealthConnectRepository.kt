package com.alpwarestudio.scalelink.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import com.alpwarestudio.scalelink.model.ScaleCapabilities
import com.alpwarestudio.scalelink.model.ScaleMeasurement
import java.time.ZoneId

/** Thin boundary around Health Connect. Scale drivers remain platform-agnostic. */
class HealthConnectRepository(private val context: Context) {
    val availability: Int get() = HealthConnectClient.getSdkStatus(context)
    private val client: HealthConnectClient?
        get() = if (availability == HealthConnectClient.SDK_AVAILABLE) HealthConnectClient.getOrCreate(
            context
        ) else null

    /** Returns only the write permissions required by the selected scale's real capabilities. */
    fun permissionsFor(capabilities: ScaleCapabilities): Set<String> = buildSet {
        if (capabilities.weight) add(HealthPermission.getWritePermission(WeightRecord::class))
        if (capabilities.bodyFat) add(HealthPermission.getWritePermission(BodyFatRecord::class))
        if (capabilities.leanBodyMass) add(HealthPermission.getWritePermission(LeanBodyMassRecord::class))
        if (capabilities.boneMass) add(HealthPermission.getWritePermission(BoneMassRecord::class))
        if (capabilities.bodyWaterMass) add(HealthPermission.getWritePermission(BodyWaterMassRecord::class))
        if (capabilities.basalMetabolicRate) add(
            HealthPermission.getWritePermission(
                BasalMetabolicRateRecord::class
            )
        )
    }

    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    suspend fun hasPermissions(required: Set<String>): Boolean {
        val hc = client ?: return false
        return hc.permissionController.getGrantedPermissions().containsAll(required)
    }

    suspend fun write(measurement: ScaleMeasurement): Result<Unit> = runCatching {
        val hc = requireNotNull(client) { "Health Connect is unavailable" }
        val time = measurement.timestamp
        val zoneOffset = ZoneId.systemDefault().rules.getOffset(time)
        val metadata = Metadata.autoRecorded(
            device = Device(
                type = Device.TYPE_SCALE,
                manufacturer = measurement.device.manufacturer,
                model = measurement.device.model,
            )
        )
        val records = mutableListOf<Record>()
        measurement.weightKg?.let {
            records += WeightRecord(
                time,
                zoneOffset,
                Mass.kilograms(it),
                metadata
            )
        }
        measurement.bodyFatPercent?.let {
            records += BodyFatRecord(
                time,
                zoneOffset,
                Percentage(it),
                metadata
            )
        }
        measurement.leanBodyMassKg?.let {
            records += LeanBodyMassRecord(
                time,
                zoneOffset,
                Mass.kilograms(it),
                metadata
            )
        }
        measurement.boneMassKg?.let {
            records += BoneMassRecord(
                time,
                zoneOffset,
                Mass.kilograms(it),
                metadata
            )
        }
        measurement.bodyWaterMassKg?.let {
            records += BodyWaterMassRecord(
                time,
                zoneOffset,
                Mass.kilograms(it),
                metadata
            )
        }
        // Health Connect models BMR as power. kcal/day is converted to watts without inventing data.
        measurement.basalMetabolicRateKcalPerDay?.let { kcalPerDay ->
            records += BasalMetabolicRateRecord(
                time,
                zoneOffset,
                Power.kilocaloriesPerDay(kcalPerDay),
                metadata
            )
        }
        require(records.isNotEmpty()) { "Measurement has no Health Connect compatible fields" }
        hc.insertRecords(records)
    }
}
