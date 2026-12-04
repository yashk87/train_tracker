package com.railpulse.traintracker.domain

import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.DateRecommendation
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.provider.FetchResult
import com.railpulse.traintracker.data.provider.TrainAvailabilityProvider
import java.time.LocalDate
import kotlin.math.abs

data class SearchBundle(
    val trains: List<TrainAvailability>,
    val recommendations: List<DateRecommendation>,
    val sourceLabel: String,
    val totalVacantOnDesiredDate: Int
)

class RecommendationEngine(
    private val provider: TrainAvailabilityProvider
) {
    suspend fun searchWithRecommendations(
        fromCode: String,
        toCode: String,
        desiredDate: LocalDate,
        today: LocalDate = LocalDate.now(),
        windowDays: Int = 3
    ): FetchResult<SearchBundle> {
        val primaryResult = provider.fetchTrainsForDate(fromCode, toCode, desiredDate)
        if (primaryResult is FetchResult.Error) {
            return primaryResult
        }
        val primarySuccess = primaryResult as FetchResult.Success
        val sortedTrains = sortByBestAvailability(primarySuccess.data)
        val totalVacant = sortedTrains.sumOf { it.totalVacantSeats }

        val recommendations = findNearbyDateRecommendations(
            fromCode = fromCode,
            toCode = toCode,
            desiredDate = desiredDate,
            today = today,
            windowDays = windowDays
        )

        return FetchResult.Success(
            data = SearchBundle(
                trains = sortedTrains,
                recommendations = recommendations,
                sourceLabel = primarySuccess.sourceLabel,
                totalVacantOnDesiredDate = totalVacant
            ),
            sourceLabel = primarySuccess.sourceLabel
        )
    }

    suspend fun findNearbyDateRecommendations(
        fromCode: String,
        toCode: String,
        desiredDate: LocalDate,
        today: LocalDate = LocalDate.now(),
        windowDays: Int = 3
    ): List<DateRecommendation> {
        val offsets = (-windowDays..windowDays).filter { it != 0 }
        val recommendations = mutableListOf<DateRecommendation>()

        for (offset in offsets) {
            val candidateDate = desiredDate.plusDays(offset.toLong())
            if (candidateDate.isBefore(today)) continue

            val result = provider.fetchTrainsForDate(fromCode, toCode, candidateDate)
            if (result is FetchResult.Success) {
                val availableTrains = result.data.filter { it.hasConfirmedSeats }
                val totalSeats = availableTrains.sumOf { it.totalVacantSeats }
                if (availableTrains.isNotEmpty() && totalSeats > 0) {
                    val classCodes = availableTrains
                        .flatMap { it.classes }
                        .filter { it.status == AvailabilityStatus.AVAILABLE && it.vacantCount > 0 }
                        .map { it.trainClass.code }
                        .distinct()
                        .take(3)
                        .joinToString(", ")

                    recommendations.add(
                        DateRecommendation(
                            dateIso = candidateDate.toString(),
                            dayOffset = offset,
                            availableTrainsCount = availableTrains.size,
                            totalVacantSeats = totalSeats,
                            bestClassesSummary = classCodes,
                            sampleTrainName = availableTrains.maxByOrNull { it.totalVacantSeats }?.trainName ?: ""
                        )
                    )
                }
            }
        }

        return recommendations.sortedWith(
            compareBy<DateRecommendation> { abs(it.dayOffset) }
                .thenByDescending { it.totalVacantSeats }
        )
    }

    fun sortByBestAvailability(trains: List<TrainAvailability>): List<TrainAvailability> {
        return trains.sortedWith(
            compareByDescending<TrainAvailability> { it.hasConfirmedSeats }
                .thenByDescending { it.totalVacantSeats }
                .thenByDescending { it.hasRacSeats }
                .thenBy { it.departureTime }
        )
    }
}
