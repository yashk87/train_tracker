package com.railpulse.traintracker.data.provider

import com.railpulse.traintracker.data.model.TrainAvailability
import java.time.LocalDate

sealed interface FetchResult<out T> {
    data class Success<T>(val data: T, val sourceLabel: String) : FetchResult<T>
    data class Error(val message: String) : FetchResult<Nothing>
}

interface TrainAvailabilityProvider {
    suspend fun fetchTrainsForDate(
        fromCode: String,
        toCode: String,
        date: LocalDate
    ): FetchResult<List<TrainAvailability>>
}
