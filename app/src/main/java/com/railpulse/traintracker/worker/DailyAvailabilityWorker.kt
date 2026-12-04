package com.railpulse.traintracker.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.DataSourceMode
import com.railpulse.traintracker.data.provider.CustomBackendProvider
import com.railpulse.traintracker.data.provider.DemoTrainProvider
import com.railpulse.traintracker.data.provider.FetchResult
import com.railpulse.traintracker.data.provider.RapidApiIrctcProvider
import com.railpulse.traintracker.data.repository.TrackerPreferencesRepository
import com.railpulse.traintracker.domain.RecommendationEngine
import com.railpulse.traintracker.notifications.NotificationHelper
import java.time.LocalDate

class DailyAvailabilityWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = TrackerPreferencesRepository(applicationContext)
        val settings = repo.getSettings()
        val trackedRoutes = repo.getTrackedRoutes().filter { it.alertsEnabled }

        if (trackedRoutes.isEmpty()) {
            val isManualTest = inputData.getBoolean(KEY_MANUAL_TEST, false)
            if (isManualTest) {
                NotificationHelper.showDailySummaryNotification(
                    context = applicationContext,
                    notificationId = 9001,
                    title = "RailPulse Daily Check Ready",
                    shortText = "Track a route to receive daily vacant seat alerts.",
                    expandedBody = "Search for any route and tap 'Track Daily' to get daily updates on every available train and nearby-date recommendations."
                )
            }
            return Result.success()
        }

        val provider = when (settings.dataSourceMode) {
            DataSourceMode.DEMO -> DemoTrainProvider()
            DataSourceMode.RAPID_API -> RapidApiIrctcProvider { repo.getSettings().rapidApiKey }
            DataSourceMode.CUSTOM_BACKEND -> CustomBackendProvider { repo.getSettings().customBackendUrl }
        }
        val engine = RecommendationEngine(provider)

        val summaryLines = mutableListOf<String>()
        var grandTotalVacant = 0

        for (route in trackedRoutes) {
            val desiredDate = runCatching { LocalDate.parse(route.desiredDateIso) }.getOrNull() ?: continue
            when (val res = engine.searchWithRecommendations(route.fromCode, route.toCode, desiredDate)) {
                is FetchResult.Success -> {
                    val bundle = res.data
                    val availableTrains = bundle.trains.filter { it.hasConfirmedSeats }
                    val vacant = bundle.totalVacantOnDesiredDate
                    grandTotalVacant += vacant

                    val routeSummary = if (vacant > 0) {
                        val trainDetails = availableTrains.joinToString("; ") { t ->
                            val cls = t.classes
                                .filter { it.status == AvailabilityStatus.AVAILABLE && it.vacantCount > 0 }
                                .joinToString(", ") { "${it.trainClass.code}:${it.vacantCount}" }
                            "${t.trainNumber} ${t.trainName} ($cls)"
                        }
                        repo.updateRouteCheckSummary(
                            route.id,
                            "$vacant vacant across ${availableTrains.size} train(s)",
                            vacant
                        )
                        "${route.fromCode}->${route.toCode} (${route.desiredDateIso}): $vacant seats — $trainDetails"
                    } else {
                        val bestRec = bundle.recommendations.firstOrNull()
                        val recText = if (bestRec != null) {
                            val dir = if (bestRec.dayOffset < 0) "${-bestRec.dayOffset}d earlier" else "${bestRec.dayOffset}d later"
                            "Try ${bestRec.dateIso} ($dir): ${bestRec.totalVacantSeats} vacant seats"
                        } else {
                            "All waitlisted nearby"
                        }
                        repo.updateRouteCheckSummary(route.id, "0 vacant • $recText", 0)
                        "${route.fromCode}->${route.toCode} (${route.desiredDateIso}): Waitlisted. $recText"
                    }
                    summaryLines.add(routeSummary)
                }
                is FetchResult.Error -> {
                    repo.updateRouteCheckSummary(route.id, "Check failed: ${res.message}", 0)
                    summaryLines.add("${route.fromCode}->${route.toCode}: ${res.message}")
                }
            }
        }

        if (summaryLines.isNotEmpty()) {
            val title = if (grandTotalVacant > 0) {
                "$grandTotalVacant Vacant Train Seats Found"
            } else {
                "Daily Train Ticket Update"
            }
            val shortText = summaryLines.first()
            val expanded = summaryLines.joinToString("\n\n")
            NotificationHelper.showDailySummaryNotification(
                context = applicationContext,
                notificationId = 1001,
                title = title,
                shortText = shortText,
                expandedBody = expanded
            )
        }

        return Result.success()
    }

    companion object {
        const val KEY_MANUAL_TEST = "manual_test"
    }
}
