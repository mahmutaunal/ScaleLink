package com.alpwarestudio.scalelink.model

import java.time.Instant

enum class SupportLevel { MAINTAINER_TESTED, COMMUNITY_VERIFIED, EXPERIMENTAL, UNKNOWN }

data class ScaleDevice(
    val address: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val supportLevel: SupportLevel,
    val rssi: Int = Int.MIN_VALUE,
)

data class ScaleCapabilities(
    val weight: Boolean = true,
    val bodyFat: Boolean = false,
    val leanBodyMass: Boolean = false,
    val boneMass: Boolean = false,
    val bodyWaterMass: Boolean = false,
    val basalMetabolicRate: Boolean = false,
    val automaticSync: Boolean = false,
)

/**
 * Canonical app-level measurement model. Drivers never depend on Health Connect types.
 * Values must only be populated when the physical scale actually reports them.
 */
data class ScaleMeasurement(
    val device: ScaleDevice,
    val timestamp: Instant,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val bodyWaterMassKg: Double? = null,
    val basalMetabolicRateKcalPerDay: Double? = null,
) {
    fun fingerprint(): String = buildString {
        append(device.address)
        append('|')
        append(timestamp.epochSecond / 10)
        append('|')
        append(weightKg?.let { "%.2f".format(java.util.Locale.US, it) })
    }
}
