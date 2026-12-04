package com.railpulse.traintracker.data.model

import kotlinx.serialization.Serializable

enum class TrainClass(val code: String, val displayName: String) {
    SL("SL", "Sleeper"),
    THREE_E("3E", "AC 3 Economy"),
    THREE_A("3A", "AC 3 Tier"),
    TWO_A("2A", "AC 2 Tier"),
    ONE_A("1A", "AC First Class"),
    CC("CC", "AC Chair Car"),
    EC("EC", "Exec. Chair Car"),
    TWO_S("2S", "Second Sitting");

    companion object {
        fun fromCode(code: String): TrainClass =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: SL
    }
}

enum class AvailabilityStatus {
    AVAILABLE,
    RAC,
    WAITLIST,
    NOT_AVAILABLE
}

@Serializable
data class ClassAvailability(
    val trainClass: TrainClass,
    val status: AvailabilityStatus,
    val rawStatusText: String,
    val vacantCount: Int,
    val fareInr: Int
)

@Serializable
data class TrainAvailability(
    val trainNumber: String,
    val trainName: String,
    val trainType: String,
    val fromStation: String,
    val toStation: String,
    val departureTime: String,
    val arrivalTime: String,
    val duration: String,
    val travelDateIso: String,
    val classes: List<ClassAvailability>
) {
    val totalVacantSeats: Int
        get() = classes.filter { it.status == AvailabilityStatus.AVAILABLE }.sumOf { it.vacantCount }

    val hasConfirmedSeats: Boolean
        get() = classes.any { it.status == AvailabilityStatus.AVAILABLE && it.vacantCount > 0 }

    val hasRacSeats: Boolean
        get() = classes.any { it.status == AvailabilityStatus.RAC }
}

@Serializable
data class DateRecommendation(
    val dateIso: String,
    val dayOffset: Int,
    val availableTrainsCount: Int,
    val totalVacantSeats: Int,
    val bestClassesSummary: String,
    val sampleTrainName: String
)

@Serializable
data class TrackedRoute(
    val id: String,
    val fromCode: String,
    val fromName: String,
    val toCode: String,
    val toName: String,
    val desiredDateIso: String,
    val alertsEnabled: Boolean = true,
    val lastCheckedSummary: String = "Not checked yet",
    val lastVacantCount: Int = 0,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class Station(
    val code: String,
    val name: String,
    val city: String
)

enum class DataSourceMode {
    DEMO,
    RAPID_API,
    CUSTOM_BACKEND
}

@Serializable
data class AppSettings(
    val dataSourceMode: DataSourceMode = DataSourceMode.DEMO,
    val rapidApiKey: String = "",
    val customBackendUrl: String = "",
    val dailyNotificationHour: Int = 8,
    val dailyNotificationMinute: Int = 0,
    val hapticsEnabled: Boolean = true
)
