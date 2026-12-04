package com.railpulse.traintracker.data.provider

import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.ClassAvailability
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.abs

/**
 * 100% free offline/demo provider that generates realistic Indian Railways train schedules
 * and deterministic seat availability per route + date so nearby-date recommendations work
 * reliably out of the box.
 */
class DemoTrainProvider : TrainAvailabilityProvider {

    private data class TrainTemplate(
        val number: String,
        val name: String,
        val type: String,
        val dep: String,
        val arr: String,
        val duration: String,
        val classes: List<Pair<TrainClass, Int>>
    )

    private val templates = listOf(
        TrainTemplate(
            number = "12951",
            name = "Tejas Rajdhani Express",
            type = "Rajdhani",
            dep = "16:55",
            arr = "08:32",
            duration = "15h 37m",
            classes = listOf(
                TrainClass.THREE_A to 2150,
                TrainClass.TWO_A to 3050,
                TrainClass.ONE_A to 5120
            )
        ),
        TrainTemplate(
            number = "22435",
            name = "Vande Bharat Express",
            type = "Vande Bharat",
            dep = "06:00",
            arr = "14:00",
            duration = "8h 00m",
            classes = listOf(
                TrainClass.CC to 1760,
                TrainClass.EC to 3310
            )
        ),
        TrainTemplate(
            number = "12259",
            name = "Duronto Superfast Express",
            type = "Duronto",
            dep = "20:15",
            arr = "12:10",
            duration = "15h 55m",
            classes = listOf(
                TrainClass.SL to 690,
                TrainClass.THREE_E to 1690,
                TrainClass.THREE_A to 1840,
                TrainClass.TWO_A to 2640
            )
        ),
        TrainTemplate(
            number = "12627",
            name = "Superfast Mail Express",
            type = "Superfast",
            dep = "11:20",
            arr = "05:45",
            duration = "18h 25m",
            classes = listOf(
                TrainClass.TWO_S to 320,
                TrainClass.SL to 580,
                TrainClass.THREE_E to 1450,
                TrainClass.THREE_A to 1560,
                TrainClass.TWO_A to 2240
            )
        ),
        TrainTemplate(
            number = "19019",
            name = "Janata Express",
            type = "Express",
            dep = "23:40",
            arr = "21:15",
            duration = "21h 35m",
            classes = listOf(
                TrainClass.TWO_S to 275,
                TrainClass.SL to 495,
                TrainClass.THREE_A to 1390
            )
        )
    )

    override suspend fun fetchTrainsForDate(
        fromCode: String,
        toCode: String,
        date: LocalDate
    ): FetchResult<List<TrainAvailability>> {
        delay(180)
        val from = fromCode.uppercase()
        val to = toCode.uppercase()
        if (from == to) {
            return FetchResult.Error("Origin and destination stations cannot be the same.")
        }

        val routeHash = abs((from + to).hashCode())
        val daySeed = date.toEpochDay().toInt()
        val dateIso = date.toString()

        // Create realistic rush pattern: some days are tight/waitlisted, adjacent days have seats
        val dayCycle = abs((routeHash + daySeed) % 5)

        val trains = templates.mapIndexed { idx, tpl ->
            val classAvailabilities = tpl.classes.mapIndexed { cIdx, (trainClass, fare) ->
                generateClassAvailability(
                    trainClass = trainClass,
                    fare = fare,
                    dayCycle = dayCycle,
                    trainIndex = idx,
                    classIndex = cIdx,
                    routeHash = routeHash,
                    daySeed = daySeed
                )
            }
            TrainAvailability(
                trainNumber = tpl.number,
                trainName = tpl.name,
                trainType = tpl.type,
                fromStation = from,
                toStation = to,
                departureTime = tpl.dep,
                arrivalTime = tpl.arr,
                duration = tpl.duration,
                travelDateIso = dateIso,
                classes = classAvailabilities
            )
        }

        return FetchResult.Success(trains, sourceLabel = "Demo Mode (100% Free Offline)")
    }

    private fun generateClassAvailability(
        trainClass: TrainClass,
        fare: Int,
        dayCycle: Int,
        trainIndex: Int,
        classIndex: Int,
        routeHash: Int,
        daySeed: Int
    ): ClassAvailability {
        val roll = abs((routeHash * 31 + daySeed * 17 + trainIndex * 13 + classIndex * 7) % 100)

        // dayCycle 0 or 3 -> heavy rush (mostly WL/RAC) so recommendations highlight adjacent days
        return when {
            dayCycle == 0 || dayCycle == 3 -> {
                when {
                    roll < 15 -> ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.RAC,
                        rawStatusText = "RAC-${(roll % 18) + 2}",
                        vacantCount = 0,
                        fareInr = fare
                    )
                    else -> ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.WAITLIST,
                        rawStatusText = "WL-${(roll % 45) + 5}",
                        vacantCount = 0,
                        fareInr = fare
                    )
                }
            }
            dayCycle == 1 -> {
                if (roll < 55) {
                    val seats = (roll % 38) + 4
                    ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.AVAILABLE,
                        rawStatusText = "AVL-$seats",
                        vacantCount = seats,
                        fareInr = fare
                    )
                } else if (roll < 80) {
                    ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.RAC,
                        rawStatusText = "RAC-${(roll % 12) + 1}",
                        vacantCount = 0,
                        fareInr = fare
                    )
                } else {
                    ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.WAITLIST,
                        rawStatusText = "WL-${(roll % 24) + 3}",
                        vacantCount = 0,
                        fareInr = fare
                    )
                }
            }
            else -> {
                if (roll < 72) {
                    val seats = (roll % 64) + 8
                    ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.AVAILABLE,
                        rawStatusText = "AVL-$seats",
                        vacantCount = seats,
                        fareInr = fare
                    )
                } else {
                    ClassAvailability(
                        trainClass = trainClass,
                        status = AvailabilityStatus.RAC,
                        rawStatusText = "RAC-${(roll % 10) + 1}",
                        vacantCount = 0,
                        fareInr = fare
                    )
                }
            }
        }
    }
}
