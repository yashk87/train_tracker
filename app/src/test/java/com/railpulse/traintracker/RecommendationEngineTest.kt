package com.railpulse.traintracker

import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.ClassAvailability
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import com.railpulse.traintracker.data.provider.DemoTrainProvider
import com.railpulse.traintracker.data.provider.FetchResult
import com.railpulse.traintracker.data.provider.TrainAvailabilityProvider
import com.railpulse.traintracker.domain.RecommendationEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecommendationEngineTest {

    @Test
    fun `demo provider rejects identical origin and destination`() = runTest {
        val engine = RecommendationEngine(DemoTrainProvider())
        val result = engine.searchWithRecommendations(
            fromCode = "NDLS",
            toCode = "NDLS",
            desiredDate = LocalDate.of(2026, 12, 10),
            today = LocalDate.of(2026, 12, 4)
        )
        assertTrue(result is FetchResult.Error)
    }

    @Test
    fun `recommendations exclude dates before today`() = runTest {
        val today = LocalDate.of(2026, 12, 4)
        val engine = RecommendationEngine(DemoTrainProvider())
        val recs = engine.findNearbyDateRecommendations(
            fromCode = "NDLS",
            toCode = "CSMT",
            desiredDate = today,
            today = today,
            windowDays = 3
        )
        assertTrue(recs.all { LocalDate.parse(it.dateIso) >= today })
        assertTrue(recs.all { it.dayOffset > 0 })
    }

    @Test
    fun `sortByBestAvailability places confirmed trains first then RAC then WL`() = runTest {
        val wlTrain = sampleTrain("10001", AvailabilityStatus.WAITLIST, 0)
        val racTrain = sampleTrain("10002", AvailabilityStatus.RAC, 0)
        val avlTrain = sampleTrain("10003", AvailabilityStatus.AVAILABLE, 25)

        val fakeProvider = object : TrainAvailabilityProvider {
            override suspend fun fetchTrainsForDate(
                fromCode: String,
                toCode: String,
                date: LocalDate
            ): FetchResult<List<TrainAvailability>> = FetchResult.Success(
                listOf(wlTrain, racTrain, avlTrain),
                "Test"
            )
        }

        val engine = RecommendationEngine(fakeProvider)
        val res = engine.searchWithRecommendations(
            fromCode = "NDLS",
            toCode = "CSMT",
            desiredDate = LocalDate.of(2026, 12, 10),
            today = LocalDate.of(2026, 12, 4),
            windowDays = 1
        ) as FetchResult.Success

        assertEquals(listOf("10003", "10002", "10001"), res.data.trains.map { it.trainNumber })
        assertEquals(25, res.data.totalVacantOnDesiredDate)
    }

    private fun sampleTrain(
        number: String,
        status: AvailabilityStatus,
        vacantCount: Int
    ): TrainAvailability {
        return TrainAvailability(
            trainNumber = number,
            trainName = "Test Express $number",
            trainType = "Superfast",
            fromStation = "NDLS",
            toStation = "CSMT",
            departureTime = "10:00",
            arrivalTime = "22:00",
            duration = "12h 00m",
            travelDateIso = "2026-12-10",
            classes = listOf(
                ClassAvailability(
                    trainClass = TrainClass.THREE_A,
                    status = status,
                    rawStatusText = status.name,
                    vacantCount = vacantCount,
                    fareInr = 1500
                )
            )
        )
    }
}
